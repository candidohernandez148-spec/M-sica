import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';
import 'package:musica/src/music_app.dart';
import 'package:musica/src/data/local_music_database.dart';
import 'package:musica/src/models/track.dart';
import 'package:musica/src/screens/library_screen.dart';
import 'package:musica/src/screens/collection_detail_screen.dart';
import 'package:musica/src/platform/native_bridge.dart';

const _nativeChannel = MethodChannel('com.musicaplayer/native');
const _playbackEventsChannel = MethodChannel('com.musicaplayer/playback_events');

// sqflite_common_ffi performs real asynchronous I/O. WidgetTest's fake-async
// clock does not advance that I/O, so let the real event loop drain before
// pumping frames that depend on startup database reads.
Future<void> _pumpWithStartupIo(
  WidgetTester tester, [
  Duration duration = const Duration(milliseconds: 50),
]) async {
  await tester.runAsync(
    () => Future<void>.delayed(const Duration(milliseconds: 10)),
  );
  await tester.pump(duration);
}

void main() {
  setUpAll(() {
    sqfliteFfiInit();
    databaseFactory = databaseFactoryFfi;
  });
  setUp(() {
    SharedPreferences.setMockInitialValues({});
    // Scan state is process-wide; reset it so one widget test cannot leak a
    // completed/failed phase into the next first-install scenario.
    NativeBridge.scanState.value = const LibraryScanState();
    // Every MusicaApp instance subscribes to this EventChannel, not only the
    // startup-navigation test. Keep the platform stream mocked for the whole
    // widget-test lifecycle so other app tests do not raise MissingPluginException.
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(_playbackEventsChannel, (call) async => null);
  });
  tearDown(() async {
    // Diagnostics persistence is best-effort and is flushed by the app shell
    // itself. Awaiting SharedPreferences here can deadlock widget-test teardown
    // while an app initialization/disposal write is still in flight.
    await LocalMusicDatabase.instance.close().timeout(
      const Duration(seconds: 5),
      onTimeout: () => throw TimeoutException('SQLite close timed out'),
    );
    await Future<void>.delayed(Duration.zero);
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(_playbackEventsChannel, null);
  });

  test('La reproducción comienza con la pista seleccionada por URI', () {
    const first = MusicTrack(uri: 'content://track/first', title: 'Primera');
    const secondInLibrary = MusicTrack(uri: 'content://track/second', title: 'Segunda');
    const searchResult = MusicTrack(uri: 'content://track/second', title: 'Segunda desde búsqueda');

    final match = buildQueueForTrack([first, secondInLibrary], searchResult);
    expect(match.index, 1);
    expect(match.items[match.index].uri, searchResult.uri);
    expect(match.items[match.index].title, 'Segunda');

    const outsideLibrary = MusicTrack(uri: 'content://track/external', title: 'Seleccionada');
    final fallback = buildQueueForTrack([first, secondInLibrary], outsideLibrary);
    expect(fallback.index, 0);
    expect(fallback.items.first.uri, outsideLibrary.uri);
    expect(fallback.items.skip(1).map((track) => track.uri),
        [first.uri, secondInLibrary.uri]);
  });

  test('restaura los metadatos completos de la cola desde la biblioteca', () {
    const libraryTrack = MusicTrack(
      uri: 'content://track/one', title: 'Canción completa',
      artist: 'Artista', album: 'Álbum', durationMs: 245000,
      format: 'FLAC', genre: 'Rock', lyrics: 'Letra incrustada',
    );
    const savedTrack = MusicTrack(
      uri: 'content://track/one', title: 'Canción', artist: 'Artista',
    );
    const externalTrack = MusicTrack(
      uri: 'content://track/external', title: 'Pista externa',
    );

    final restored = restoreQueueWithLibrary(
      [savedTrack, externalTrack], [libraryTrack],
    );

    expect(restored.first.title, 'Canción completa');
    expect(restored.first.durationMs, 245000);
    expect(restored.first.format, 'FLAC');
    expect(restored.first.lyrics, 'Letra incrustada');
    expect(restored.last.uri, externalTrack.uri);
  });

  testWidgets('Música muestra navegación principal', (tester) async {
    // The real Android channel is unavailable in widget tests. Return a
    // deterministic empty library and no active playback so startup work and
    // the periodic playback poll cannot leave pending platform calls.
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(_nativeChannel, (call) async {
      switch (call.method) {
        case 'hasFolder':
          return false;
        case 'cachedLibrary':
          return <Object?>[];
        case 'playbackSnapshot':
          return null;
        default:
          return null;
      }
    });

    try {
      // Initialize the FFI-backed SQLite connection outside the widget fake-
      // async zone. The app's first frame then waits only for an already-open
      // local database, not filesystem/plugin startup.
      debugPrint('[nav-test] before database load');
      await tester.runAsync(() => LocalMusicDatabase.instance.loadLibrary())
          .timeout(const Duration(seconds: 15), onTimeout: () => throw TimeoutException('database load timed out'));
      debugPrint('[nav-test] database loaded');
      await tester.pumpWidget(const MusicaApp());
      debugPrint('[nav-test] app pumped');
      for (var frame = 0;
          frame < 40 && find.text('Tu música, en un solo lugar').evaluate().isEmpty;
          frame++) {
        await tester.pump(const Duration(milliseconds: 50));
      }
      debugPrint('[nav-test] startup pump loop complete');
      expect(find.text('Tu música, en un solo lugar'), findsOneWidget);
      expect(find.text('Inicio'), findsOneWidget);
      expect(find.text('Biblioteca'), findsOneWidget);
    } finally {
      // Explicitly dispose the app shell so its periodic timers are cancelled
      // before the test process exits.
      debugPrint('[nav-test] before app disposal');
      await tester.pumpWidget(const SizedBox.shrink());
      debugPrint('[nav-test] app disposed');
      await tester.pump();
      // Let the debounced diagnostics write finish after async startup work
      // has been cancelled by disposing the app shell.
      await tester.pump(const Duration(milliseconds: 300));
      debugPrint('[nav-test] before clearing channels');
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(_nativeChannel, null);
    }
  });

  testWidgets('Reproducir lista envía todas sus canciones a la cola', (tester) async {
    // The library order is deliberately reversed; the playlist order
    // below remains the order selected by the user.
    final tracks = [
      const MusicTrack(uri: 'content://track/2', title: 'Segunda'),
      const MusicTrack(uri: 'content://track/1', title: 'Primera'),
    ];
    List<MusicTrack>? receivedQueue;
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: LibraryScreen(
      tracks: tracks, favorites: <String>{}, initialFilter: 'Listas',
      playlists: const {'Mi lista': ['content://track/1', 'content://track/2']},
      onPlay: (_) {}, onChooseFolder: () {}, onFavorite: (_) {},
      onCreatePlaylist: (_) {}, onAddToPlaylist: (_, __) {},
      onPlayPlaylist: (queue) => receivedQueue = queue,
      onLoadArtwork: (_) async => null,
    ))));
    await tester.tap(find.byTooltip('Reproducir lista'));
    expect(receivedQueue, hasLength(2));
    expect(receivedQueue!.map((track) => track.title), ['Primera', 'Segunda']);
  });

  testWidgets('Mover una canción cambia su posición en la lista local', (tester) async {
    const first = MusicTrack(uri: 'content://track/first', title: 'Primera');
    const second = MusicTrack(uri: 'content://track/second', title: 'Segunda');
    String? movedUri;
    int? offset;
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: LibraryScreen(
      tracks: const [first, second], favorites: <String>{}, initialFilter: 'Listas',
      playlists: const {'Mi lista': ['content://track/first', 'content://track/second']},
      onPlay: (_) {}, onChooseFolder: () {}, onFavorite: (_) {},
      onCreatePlaylist: (_) {}, onAddToPlaylist: (_, __) {},
      onPlayPlaylist: (_) {}, onLoadArtwork: (_) async => null,
      onMoveInPlaylist: (_, track, direction) { movedUri = track.uri; offset = direction; },
    ))));
    await tester.tap(find.text('Mi lista'));
    await tester.pump(const Duration(milliseconds: 300));
    final firstTrackMenu = find.byKey(const ValueKey('playlist-track-menu-content://track/first'));
    await tester.ensureVisible(firstTrackMenu);
    // Tap the keyed IconButton hit target, not its tooltip's layout surrogate.
    await tester.tap(firstTrackMenu);
    await tester.pump(const Duration(milliseconds: 300));
    await tester.tap(find.text('Mover abajo'));
    expect(movedUri, 'content://track/first');
    expect(offset, 1);
  });

  testWidgets('Quitar una canción de una lista no afecta la biblioteca', (tester) async {
    const track = MusicTrack(uri: 'content://track/remove', title: 'Conservar canción');
    String? removedUri;
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: LibraryScreen(
      tracks: const [track], favorites: <String>{}, initialFilter: 'Listas',
      playlists: const {'Mi lista': ['content://track/remove']},
      onPlay: (_) {}, onChooseFolder: () {}, onFavorite: (_) {},
      onCreatePlaylist: (_) {}, onAddToPlaylist: (_, __) {},
      onPlayPlaylist: (_) {}, onLoadArtwork: (_) async => null,
      onRemoveFromPlaylist: (_, item) => removedUri = item.uri,
    ))));
    await tester.tap(find.text('Mi lista'));
    await tester.pump(const Duration(milliseconds: 300));
    final trackMenu = find.byKey(const ValueKey('playlist-track-menu-content://track/remove'));
    await tester.ensureVisible(trackMenu);
    // Tap the keyed IconButton hit target, not its tooltip's layout surrogate.
    await tester.tap(trackMenu);
    await tester.pump(const Duration(milliseconds: 300));
    await tester.tap(find.text('Quitar de esta lista'));
    expect(removedUri, 'content://track/remove');
    expect(find.text('Conservar canción'), findsOneWidget);
  });

  testWidgets('La carátula de una colección se solicita una sola vez al reconstruir', (tester) async {
    var artworkLoads = 0;
    const track = MusicTrack(uri: 'content://track/artwork', title: 'Canción',
      artist: 'Artista', album: 'Álbum');
    final screen = CollectionDetailScreen(title: 'Álbum', tracks: const [track],
      isArtist: false, onPlay: (_) {}, onPlayTrack: (_) {},
      onLoadArtwork: (_) async { artworkLoads++; return null; });
    await tester.pumpWidget(MaterialApp(home: screen));
    await tester.pump();
    await tester.pumpWidget(MaterialApp(home: screen));
    await tester.pump();
    expect(artworkLoads, 1);
  });

  testWidgets(
    'el minirreproductor aparece antes de que termine la orden nativa',
    (tester) async {
      tester.view.physicalSize = const Size(360, 640);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);

      final playStarted = Completer<void>();
      final finishPlay = Completer<void>();
      const trackData = <String, Object?>{
        'uri': 'content://track/instant-mini-player',
        'title': 'Canción de prueba',
        'artist': 'Artista local',
        'album': 'Álbum local',
        'durationMs': 180000,
        'format': 'flac',
      };
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(_nativeChannel, (call) async {
        switch (call.method) {
          case 'hasFolder':
            return true;
          case 'folderInfo':
            return <String, Object?>{'name': 'Tarjeta SD'};
          case 'listAudioFiles':
            return <String, Object?>{
              'complete': true,
              'files': <Object?>[
                <String, Object?>{
                  'uri': trackData['uri'],
                  'name': 'Canción de prueba.flac',
                  'size': 1024,
                  'lastModified': 1,
                  'format': 'flac',
                },
              ],
            };
          case 'readMetadataBatch':
            return <Object?>[trackData];
          case 'playbackSnapshot':
            return null;
          case 'playQueue':
            if (!playStarted.isCompleted) playStarted.complete();
            await finishPlay.future;
            return null;
          case 'loadArtwork':
            return null;
          default:
            return null;
        }
      });

      try {
        // Seed the same durable row the startup cache is expected to paint.
        // Matching the SAF signature makes this test independent of metadata
        // extraction and isolates the mini-player's immediate local response.
        await tester.runAsync(() => LocalMusicDatabase.instance.saveLibrary([
          const MusicTrack(
            uri: 'content://track/instant-mini-player',
            title: 'Canción de prueba',
            artist: 'Artista local',
            album: 'Álbum local',
            durationMs: 180000,
            format: 'flac',
            sizeBytes: 1024,
            lastModifiedMs: 1,
          ),
        ]));
        await tester.pumpWidget(const MusicaApp());
        await _pumpWithStartupIo(tester, const Duration(milliseconds: 100));
        await _pumpWithStartupIo(tester, const Duration(milliseconds: 100));

        // Target the navigation label, not the matching library icon in the empty-state card.
        await tester.tap(find.text('Biblioteca'));
        // The app has a periodic playback poll; advance a bounded amount of
        // fake time instead of waiting for every animation to settle.
        for (var frame = 0; frame < 8; frame++) {
          await _pumpWithStartupIo(tester, const Duration(milliseconds: 80));
        }
        // Startup restores the cached SAF catalog asynchronously. Wait for the
        // real library row instead of assuming database initialization finishes
        // within two short frames on every CI runner.
        for (var frame = 0;
            frame < 40 && find.text('Canción de prueba').evaluate().isEmpty;
            frame++) {
          await _pumpWithStartupIo(tester, const Duration(milliseconds: 100));
        }
        expect(find.text('Canción de prueba'), findsOneWidget);

        await tester.tap(find.text('Canción de prueba'));
        // MethodChannel completion runs on the real event loop, while widget
        // frames use fake time. Pump both so the native mock can receive the
        // play request instead of awaiting its Completer indefinitely.
        for (var frame = 0; frame < 40 && !playStarted.isCompleted; frame++) {
          await _pumpWithStartupIo(tester, const Duration(milliseconds: 50));
        }
        expect(playStarted.isCompleted, isTrue,
            reason: 'La orden nativa de reproducción debe iniciarse.');
        await tester.pump();

        // Media3 is intentionally still pending here. The Flutter mini player
        // must already expose the selected track and its playback controls.
        expect(find.byTooltip('Iniciando'), findsOneWidget);
        expect(find.text('Canción de prueba'), findsWidgets);
        expect(tester.takeException(), isNull,
            reason: 'El minirreproductor debe caber en una pantalla compacta.');

        // Let the mini player's AnimatedSize entrance finish before testing
        // its tap target; its height starts at zero when playback is selected.
        await tester.pump(const Duration(milliseconds: 220));

        // Both player surfaces share the same Hero tag so artwork expands
        // smoothly from the mini player into the full-screen player.
        final artworkTag = const ValueKey<String>(
          'player-artwork:content://track/instant-mini-player',
        );
        final miniArtwork = find.byWidgetPredicate(
          (widget) => widget is Hero && widget.tag == artworkTag,
        );
        expect(miniArtwork, findsOneWidget);

        // Tap the mini-player track label, which is inside its full-width
        // InkWell. The 44 px Hero artwork can sit partially outside the
        // test viewport in compact layouts and is not a stable tap target.
        final miniPlayerTitle = find.text('Canción de prueba').last;
        await tester.tap(miniPlayerTitle);
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 420));
        expect(find.text('REPRODUCIENDO DESDE'), findsOneWidget);
        expect(tester.takeException(), isNull,
            reason: 'El reproductor completo no debe desbordar la pantalla compacta.');
        expect(
          find.byWidgetPredicate(
            (widget) => widget is Hero && widget.tag == artworkTag,
          ),
          findsOneWidget,
        );

        // openNowPlaying pushes a PageRouteBuilder without a Cupertino
        // back button. Pop that exact route through its own widget context.
        Navigator.of(tester.element(find.text('REPRODUCIENDO DESDE'))).pop();
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 300));

        finishPlay.complete();
        // Completing the native MethodChannel mock resumes real asynchronous
        // work (including the SQLite recent-track write). Drain that I/O while
        // advancing widget frames before asserting the confirmed player state.
        for (var frame = 0;
            frame < 60 && find.byTooltip('Pausar').evaluate().isEmpty;
            frame++) {
          await _pumpWithStartupIo(tester, const Duration(milliseconds: 50));
        }
        expect(find.byTooltip('Pausar'), findsOneWidget,
            reason: 'El control de pausa aparece al confirmarse la orden nativa.');
        expect(find.byTooltip('Iniciando'), findsNothing);
      } finally {
        if (!finishPlay.isCompleted) finishPlay.complete();
        await tester.pumpWidget(const SizedBox.shrink());
        await tester.pump();
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
            .setMockMethodCallHandler(_nativeChannel, null);
      }
    },
    timeout: const Timeout(Duration(seconds: 20)),
  );

  testWidgets('el escaneo incremental no espera a restaurar la sesión de reproducción', (tester) async {
    final pendingSnapshot = Completer<Object?>();
    final scanStarted = Completer<void>();
    const trackData = <String, Object?>{
      'uri': 'content://track/startup-cache',
      'title': 'Canción en caché',
      'artist': 'Artista local',
      'album': 'Álbum local',
      'durationMs': 180000,
      'format': 'flac',
      // Match the SAF stat signature below so this test exercises the
      // unchanged-file reconciliation path rather than an unmocked metadata
      // batch read.
      'sizeBytes': 1024,
      'lastModifiedMs': 1,
    };
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(_nativeChannel, (call) async {
      switch (call.method) {
        case 'hasFolder':
          return true;
        case 'folderInfo':
          return <String, Object?>{'name': 'Tarjeta SD'};
        case 'cachedLibrary':
          return <Object?>[trackData];
        case 'playbackSnapshot':
          return pendingSnapshot.future;
        case 'listAudioFiles':
          if (!scanStarted.isCompleted) scanStarted.complete();
          return <String, Object?>{
            'complete': true,
            'files': <Object?>[
              <String, Object?>{
                'uri': trackData['uri'],
                'name': 'Canción en caché.flac',
                'size': 1024,
                'lastModified': 1,
                'format': 'flac',
              },
            ],
          };
        case 'readMetadataBatch':
          return <Object?>[trackData];
        case 'loadArtwork':
          return null;
        default:
          return null;
      }
    });

    try {
      await tester.runAsync(() => LocalMusicDatabase.instance.saveLibrary([
        MusicTrack.fromMap(trackData),
      ]));
      await tester.pumpWidget(const MusicaApp());
      for (var frame = 0; frame < 30 && !scanStarted.isCompleted; frame++) {
        await _pumpWithStartupIo(tester);
      }

      expect(scanStarted.isCompleted, isTrue,
          reason: 'El escaneo debe comenzar aunque playbackSnapshot siga pendiente.');

      await tester.tap(find.text('Biblioteca').first);
      for (var frame = 0;
          frame < 20 && find.text('Canción en caché').evaluate().isEmpty;
          frame++) {
        await _pumpWithStartupIo(tester, const Duration(milliseconds: 50));
      }
      expect(find.text('Canción en caché'), findsOneWidget);
      expect(pendingSnapshot.isCompleted, isFalse,
          reason: 'La biblioteca en caché debe mostrarse sin esperar la sesión.');

      // The scan itself must also finish while playback restoration remains
      // deliberately unresolved. This prevents teardown from closing SQLite
      // underneath a live reconciliation transaction.
      for (var frame = 0;
          frame < 40 &&
              NativeBridge.scanState.value.phase != LibraryScanPhase.completed &&
              NativeBridge.scanState.value.phase != LibraryScanPhase.failed;
          frame++) {
        await _pumpWithStartupIo(tester);
      }
      expect(NativeBridge.scanState.value.phase, LibraryScanPhase.completed,
          reason: 'El escaneo incremental debe finalizar sin esperar playbackSnapshot.');
      expect(pendingSnapshot.isCompleted, isFalse);

    } finally {
      if (!pendingSnapshot.isCompleted) pendingSnapshot.complete(null);
      await tester.pumpWidget(const SizedBox.shrink());
      await tester.pump();
      // Drain async playback/diagnostics cleanup before the shared database
      // connection is closed by tearDown.
      for (var frame = 0; frame < 4; frame++) {
        await _pumpWithStartupIo(tester);
      }
      await tester.pump(const Duration(milliseconds: 300));
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(_nativeChannel, null);
    }
  });


  testWidgets('la primera instalación muestra el escaneo y publica canciones sin reiniciar', (tester) async {
    final scanStarted = Completer<void>();
    final finishScan = Completer<List<Object?>>();
    const trackData = <String, Object?>{
      'uri': 'content://track/first-install',
      'title': 'Primera canción',
      'artist': 'Artista local',
      'album': 'Álbum local',
      'durationMs': 180000,
      'format': 'flac',
    };
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(_nativeChannel, (call) async {
      switch (call.method) {
        case 'hasFolder':
          return true;
        case 'folderInfo':
          return <String, Object?>{'name': 'Tarjeta SD'};
        case 'cachedLibrary':
          return <Object?>[];
        case 'playbackSnapshot':
          return null;
        case 'listAudioFiles':
          if (!scanStarted.isCompleted) scanStarted.complete();
          return <String, Object?>{
            'complete': true,
            'files': <Object?>[
              <String, Object?>{
                'uri': trackData['uri'],
                'name': 'Primera canción.flac',
                'size': 1024,
                'lastModified': 1,
                'format': 'flac',
              },
            ],
          };
        case 'readMetadataBatch':
          return finishScan.future;
        case 'loadArtwork':
          return null;
        default:
          return null;
      }
    });

    try {
      // This scenario must start from an empty durable catalog even when a
      // previous test seeded SQLite with a playable track.
      await tester.runAsync(() => LocalMusicDatabase.instance.saveLibrary(const []));
      await tester.runAsync(() => LocalMusicDatabase.instance.loadLibrary());
      await tester.pumpWidget(const MusicaApp());
      for (var frame = 0; frame < 40 && !scanStarted.isCompleted; frame++) {
        await _pumpWithStartupIo(tester);
      }
      expect(scanStarted.isCompleted, isTrue);
      // The mocked native call can start at the end of the previous pump;
      // render the setState scheduled by scanLibraryIncrementally before
      // asserting that the loading indicator is visible.
      await tester.pump();
      expect(find.text('Buscando tu música'), findsOneWidget);

      await tester.tap(find.text('Biblioteca').first);
      await tester.pump();
      expect(find.text('Buscando canciones…'), findsOneWidget);
      expect(find.text('No hay canciones todavía'), findsNothing);

      finishScan.complete(<Object?>[trackData]);
      for (var frame = 0;
          frame < 30 && find.text('Primera canción').evaluate().isEmpty;
          frame++) {
        await _pumpWithStartupIo(tester);
      }
      expect(find.text('Primera canción'), findsOneWidget);
      expect(find.text('Buscando canciones…'), findsNothing);
      for (var frame = 0;
          frame < 40 &&
              NativeBridge.scanState.value.phase != LibraryScanPhase.completed &&
              NativeBridge.scanState.value.phase != LibraryScanPhase.failed;
          frame++) {
        await _pumpWithStartupIo(tester);
      }
      expect(NativeBridge.scanState.value.phase, LibraryScanPhase.completed,
          reason: 'El escaneo debe finalizar antes de cerrar SQLite.');
      // The completed scan triggers a background DB refresh. Await a read on
      // the same connection in the real async zone so no sqflite timeout timer
      // is left pending when WidgetTest disposes the shell.
      await tester.runAsync(() => LocalMusicDatabase.instance.loadLibrary());
      await tester.pump();
      expect(tester.takeException(), isNull);
    } finally {
      if (!finishScan.isCompleted) finishScan.complete(<Object?>[]);
      await tester.pumpWidget(const SizedBox.shrink());
      await tester.pump(const Duration(milliseconds: 300));
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(_nativeChannel, null);
    }
  });

}
