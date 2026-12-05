import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';
import 'package:musica/src/music_app.dart';
import 'package:musica/src/data/local_music_database.dart';
import 'package:musica/src/platform/diagnostics_service.dart';
import 'package:musica/src/models/track.dart';
import 'package:musica/src/screens/library_screen.dart';
import 'package:musica/src/screens/collection_detail_screen.dart';

const _nativeChannel = MethodChannel('com.musicaplayer/native');

// Widget tests use the no-isolate FFI factory. The default FFI factory
// delegates database work to another isolate, whose responses cannot be
// driven reliably by WidgetTest's fake-async scheduler.
Future<void> _pumpWithStartupIo(
  WidgetTester tester, [
  Duration duration = const Duration(milliseconds: 50),
]) async {
  await tester.pump(duration);
}

void main() {
  setUpAll(() {
    sqfliteFfiInit();
    databaseFactory = databaseFactoryFfiNoIsolate;
  });
  setUp(() => SharedPreferences.setMockInitialValues({}));
  tearDown(() async {
    // Cancel the five-second diagnostics debounce and await its final write
    // before closing the database used by the widget tests.
    await DiagnosticsService.instance.flush();
    await LocalMusicDatabase.instance.close();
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
      // This test verifies the navigation shell only. Database startup, SAF
      // restoration, and playback channels are covered by dedicated tests.
      debugPrint('[navigation-smoke] before pumpWidget');
      await tester.pumpWidget(const MusicaApp(initializeLocalState: false));
      debugPrint('[navigation-smoke] after pumpWidget');
      await tester.pump();
      debugPrint('[navigation-smoke] after first frame');
      expect(find.text('Tu música, en un solo lugar'), findsOneWidget);
      expect(find.text('Inicio'), findsOneWidget);
      expect(find.text('Biblioteca'), findsOneWidget);
      debugPrint('[navigation-smoke] assertions passed');
    } finally {
      debugPrint('[navigation-smoke] before dispose pumpWidget');
      await tester.pumpWidget(const SizedBox.shrink());
      debugPrint('[navigation-smoke] after dispose pumpWidget');
      await tester.pump();
      debugPrint('[navigation-smoke] after dispose frame');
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

  testWidgets('Deslizar a la izquierda quita la canción solo de su lista', (tester) async {
    const track = MusicTrack(uri: 'content://track/swipe-remove', title: 'Conservar en biblioteca');
    String? removedPlaylist;
    String? removedUri;
    final libraryTracks = <MusicTrack>[track];
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: LibraryScreen(
      tracks: libraryTracks, favorites: <String>{}, initialFilter: 'Listas',
      playlists: const {'Mi lista': ['content://track/swipe-remove']},
      onPlay: (_) {}, onChooseFolder: () {}, onFavorite: (_) {},
      onCreatePlaylist: (_) {}, onAddToPlaylist: (_, __) {},
      onPlayPlaylist: (_) {}, onLoadArtwork: (_) async => null,
      onRemoveFromPlaylist: (playlist, item) {
        removedPlaylist = playlist;
        removedUri = item.uri;
      },
    ))));
    await tester.tap(find.text('Mi lista'));
    await tester.pump(const Duration(milliseconds: 300));

    await tester.drag(
      find.byKey(const ValueKey('library-add-Mi lista-content://track/swipe-remove')),
      const Offset(-500, 0),
    );
    await tester.pumpAndSettle();

    expect(removedPlaylist, 'Mi lista');
    expect(removedUri, track.uri);
    // Removing from a playlist does not remove the original catalog entry.
    expect(libraryTracks, contains(track));
  });

  testWidgets('Deslizar a la derecha añade a cola y conserva la canción en lista', (tester) async {
    const track = MusicTrack(uri: 'content://track/swipe-queue', title: 'Sigue en mi lista');
    String? queuedUri;
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: LibraryScreen(
      tracks: const [track], favorites: <String>{}, initialFilter: 'Listas',
      playlists: const {'Mi lista': ['content://track/swipe-queue']},
      onPlay: (_) {}, onChooseFolder: () {}, onFavorite: (_) {},
      onCreatePlaylist: (_) {}, onAddToPlaylist: (_, __) {},
      onPlayPlaylist: (_) {}, onLoadArtwork: (_) async => null,
      onAddToQueue: (item) => queuedUri = item.uri,
      onRemoveFromPlaylist: (_, __) {},
    ))));
    await tester.tap(find.text('Mi lista'));
    await tester.pump(const Duration(milliseconds: 300));

    final dismissible = find.byKey(
      const ValueKey('library-add-Mi lista-content://track/swipe-queue'),
    );
    await tester.drag(dismissible, const Offset(500, 0));
    await tester.pumpAndSettle();

    expect(queuedUri, track.uri);
    expect(find.text('Sigue en mi lista'), findsOneWidget);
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
    final trackMenu = find.byKey(const ValueKey('playlist-track-menu-content://track/first'));
    await tester.ensureVisible(trackMenu);
    await tester.tap(trackMenu);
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
        debugPrint('[mini-player] before seed database');
        await LocalMusicDatabase.instance.saveLibrary([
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
        ]);
        debugPrint('[mini-player] after seed database');
        await tester.pumpWidget(const MusicaApp());
        debugPrint('[mini-player] after pumpWidget');
        await _pumpWithStartupIo(tester, const Duration(milliseconds: 100));
        await _pumpWithStartupIo(tester, const Duration(milliseconds: 100));
        debugPrint('[mini-player] after initial startup frames');

        // Target the navigation label, not the matching library icon in the empty-state card.
        await tester.tap(find.text('Biblioteca'));
        debugPrint('[mini-player] after library navigation tap');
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
        debugPrint('[mini-player] library row visible');

        final libraryTrack = find.byKey(const ValueKey(
          'library-track-content://track/instant-mini-player',
        ));
        await tester.ensureVisible(libraryTrack);
        await tester.tap(libraryTrack);
        debugPrint('[mini-player] library row tap completed; waiting for native playQueue');
        await playStarted.future.timeout(const Duration(seconds: 5));
        debugPrint('[mini-player] native playQueue started');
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

        finishPlay.complete();
        for (var frame = 0; frame < 6; frame++) {
          await tester.pump(const Duration(milliseconds: 80));
        }
        expect(find.byTooltip('Pausar'), findsOneWidget,
            reason: 'El control de pausa aparece al confirmarse la orden nativa.');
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
      await LocalMusicDatabase.instance.saveLibrary([
        MusicTrack.fromMap(trackData),
      ]);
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
        await tester.pump(const Duration(milliseconds: 50));
      }
      expect(find.text('Canción en caché'), findsOneWidget);
      expect(pendingSnapshot.isCompleted, isFalse,
          reason: 'La biblioteca en caché debe mostrarse sin esperar la sesión.');

    } finally {
      if (!pendingSnapshot.isCompleted) pendingSnapshot.complete(null);
      await tester.pumpWidget(const SizedBox.shrink());
      await tester.pump();
      // syncPlaybackSnapshot records a debounced diagnostics event. Advance
      // fake time after disposal so its coalesced persistence timer can fire.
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
      await LocalMusicDatabase.instance.loadLibrary();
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
