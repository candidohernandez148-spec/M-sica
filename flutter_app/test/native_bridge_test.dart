import 'dart:async';
import 'dart:typed_data';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:path/path.dart' as p;
import 'package:sqflite/sqflite.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';
import 'package:musica/src/data/local_music_database.dart';
import 'package:musica/src/models/track.dart';
import 'package:musica/src/platform/native_bridge.dart';
import 'package:musica/src/platform/rust_engine.dart';

const _channel = MethodChannel('com.musicaplayer/native');

class _DatabaseAccessForbidden implements DatabaseFactory {
  @override
  dynamic noSuchMethod(Invocation invocation) =>
      throw StateError('playQueue no debe depender de SQLite');
}

Future<List<MusicTrack>> _scanWithTimeout() => NativeBridge.scan().timeout(
  const Duration(seconds: 10),
  onTimeout: () => throw TimeoutException(
    'NativeBridge.scan() no terminó en 10 s. Revisa listAudioFiles, '
    'readMetadataBatch y la persistencia SQLite; el enriquecimiento Rust '
    'debe continuar en segundo plano.',
  ),
);

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  setUpAll(() {
    sqfliteFfiInit();
    databaseFactory = databaseFactoryFfi;
  });

  setUp(() async {
    await LocalMusicDatabase.instance.close();
    final root = await getDatabasesPath();
    await deleteDatabase(p.join(root, 'library.db'));
    await deleteDatabase(p.join(root, 'musica_library.db'));
  });

  tearDown(() async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(_channel, null);
    await LocalMusicDatabase.instance.close();
  });

  test('el análisis Rust procesa un lote en worker isolate y tolera biblioteca ausente', () async {
    final parsed = await extractFlacTagsBatchInBackground(
      <Uint8List>[Uint8List.fromList(<int>[1, 2, 3])],
    );

    expect(parsed, hasLength(1));
    // En el runner Flutter de escritorio no se empaqueta la .so Android.
    // La capa debe fallar de forma aislada y conservar los metadatos Android.
    expect(parsed.single, isEmpty);
  });

  test('solicitudes simultáneas de la misma carátula comparten una sola carga nativa', () async {
    var artworkCalls = 0;
    final completer = Completer<String?>();
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(_channel, (call) async {
      if (call.method == 'loadArtwork') {
        artworkCalls++;
        return completer.future;
      }
      return null;
    });

    final first = NativeBridge.loadArtwork('content://music/shared.flac');
    final second = NativeBridge.loadArtwork('content://music/shared.flac');
    await Future<void>.delayed(Duration.zero);
    expect(artworkCalls, 1);

    completer.complete('/tmp/shared-artwork.jpg');
    expect(await first, '/tmp/shared-artwork.jpg');
    expect(await second, '/tmp/shared-artwork.jpg');

    // A later screen rebuild must reuse the completed path, not reopen the
    // SAF document and decode the same embedded image again.
    expect(await NativeBridge.loadArtwork('content://music/shared.flac'),
        '/tmp/shared-artwork.jpg');
    expect(artworkCalls, 1);
  });

  test('playQueue envía metadata disponible sin esperar una consulta SQLite', () async {
    MethodCall? received;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(_channel, (call) async {
      received = call;
      return null;
    });

    final originalFactory = databaseFactory;
    databaseFactory = _DatabaseAccessForbidden();
    try {
      await NativeBridge.playQueue(const [
        MusicTrack(uri: 'content://music/track.flac', title: 'Canción',
          artist: 'Artista', album: 'Álbum local'),
      ], 0).timeout(const Duration(seconds: 2));
    } finally {
      databaseFactory = originalFactory;
    }

    expect(received?.method, 'playQueue');
    final arguments = Map<Object?, Object?>.from(received!.arguments as Map);
    expect(arguments['titles'], ['Canción']);
    expect(arguments['artists'], ['Artista']);
    expect(arguments['albums'], ['Álbum local']);
  });


  test('el escaneo incremental lee solo cambios y protege una lista vacía inesperada', () async {
    var metadataCalls = 0;
    var returnEmpty = false;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(_channel, (call) async {
      if (call.method == 'listAudioFiles') {
        return <String, Object?>{
          'complete': true,
          'files': returnEmpty ? <Object?>[] : <Object?>[
            <String, Object?>{
              'uri': 'content://music/incremental.flac',
              'name': 'Incremental.flac',
              'size': 1000,
              'lastModified': 1700000000000,
              'format': 'flac',
            },
          ],
        };
      }
      if (call.method == 'readMetadataBatch') {
        metadataCalls++;
        return <Object?>[
          <String, Object?>{
            'uri': 'content://music/incremental.flac',
            'title': 'Incremental',
            'artist': 'Artista',
            'album': 'Álbum',
            'needsRust': true,
          },
        ];
      }
      return null;
    });

    final first = await _scanWithTimeout();
    expect(first.single.title, 'Incremental');
    expect(first.single.needsRust, isTrue,
        reason: 'scan() devuelve la pista antes de completar el enriquecimiento Rust.');
    expect(metadataCalls, 1);

    final second = await _scanWithTimeout();
    expect(second.single.uri, first.single.uri);
    expect(metadataCalls, 1, reason: 'Un archivo sin cambios no vuelve a leer metadatos');

    returnEmpty = true;
    await expectLater(_scanWithTimeout(), throwsA(isA<StateError>()));
    expect(
      (await LocalMusicDatabase.instance.loadLibrary()).single.uri,
      'content://music/incremental.flac',
    );
  }, timeout: const Timeout(Duration(seconds: 15)));

  test('añadir a la cola envía la pista sin reconstruir la cola actual', () async {
    MethodCall? received;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(_channel, (call) async {
      received = call;
      return null;
    });

    await NativeBridge.addToQueue(const MusicTrack(
      uri: 'content://music/new.flac', title: 'Nueva',
      artist: 'Artista nuevo', album: 'Álbum nuevo',
    ));

    expect(received?.method, 'addToQueue');
    final args = Map<Object?, Object?>.from(received!.arguments as Map);
    expect(args['uri'], 'content://music/new.flac');
    expect(args['title'], 'Nueva');
    expect(args['artist'], 'Artista nuevo');
    expect(args['album'], 'Álbum nuevo');
  });

  test('la actualización de cola conserva posición y modo de reproducción', () async {
    MethodCall? received;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(_channel, (call) async {
      received = call;
      return null;
    });

    await NativeBridge.updateQueue(const [
      MusicTrack(uri: 'content://music/one', title: 'Una'),
      MusicTrack(uri: 'content://music/two', title: 'Dos'),
    ], 1, 42000, playWhenReady: true, shuffleEnabled: true, repeatMode: 2);

    expect(received?.method, 'updateQueue');
    final args = Map<Object?, Object?>.from(received!.arguments as Map);
    expect(args['index'], 1);
    expect(args['positionMs'], 42000);
    expect(args['playWhenReady'], true);
    expect(args['shuffleEnabled'], true);
    expect(args['repeatMode'], 2);
    expect(args['uris'], ['content://music/one', 'content://music/two']);
  });

  test('restaurar el caché SAF no vuelve a escribir toda la biblioteca en SQLite', () async {
    const cachedTrack = <String, Object?>{
      'uri': 'content://music/cached.flac',
      'title': 'Desde caché SAF',
      'artist': 'Artista',
      'album': 'Álbum',
      'durationMs': 180000,
      'format': 'flac',
    };
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(_channel, (call) async {
      if (call.method == 'cachedLibrary') return <Object?>[cachedTrack];
      return null;
    });

    final restored = await NativeBridge.cachedLibrary();

    expect(restored.single.title, 'Desde caché SAF');
    expect(await LocalMusicDatabase.instance.loadLibrary(), isEmpty);
  });

  test('el caché SAF solo restaura formatos de audio admitidos', () async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(_channel, (call) async {
      if (call.method == 'cachedLibrary') {
        return <Object?>[
          <String, Object?>{
            'uri': 'content://music/song.flac',
            'title': 'Canción',
            'format': 'FLAC',
          },
          <String, Object?>{
            'uri': 'content://music/cover.jpg',
            'title': 'Carátula',
            'format': 'jpg',
          },
          <String, Object?>{
            'uri': 'content://music/video.mp4',
            'title': 'Vídeo',
            'format': 'mp4',
          },
        ];
      }
      return null;
    });

    final restored = await NativeBridge.cachedLibrary();

    expect(restored, hasLength(1));
    expect(restored.single.format, 'FLAC');
    expect(restored.single.title, 'Canción');
  });

  test('un caché SAF vacío no se sustituye por canciones SQLite antiguas', () async {
    await LocalMusicDatabase.instance.saveLibrary(const [
      MusicTrack(uri: 'content://old-folder/track.flac', title: 'Canción antigua'),
    ]);

    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(_channel, (call) async {
      if (call.method == 'cachedLibrary') return <Object?>[];
      return null;
    });

    final cached = await NativeBridge.cachedLibrary();

    expect(cached, isEmpty);
    // SQLite can still hold the old snapshot, but it must not hide the need
    // for Android to perform the first scan of the currently selected folder.
    expect(await LocalMusicDatabase.instance.loadLibrary(), hasLength(1));
  });
}
