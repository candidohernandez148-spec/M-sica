import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:musica/src/data/objectbox_experiment/objectbox_catalog.dart';

void main() {
  late Directory directory;
  late ObjectBoxCatalog catalog;

  setUp(() {
    directory = Directory.systemTemp.createTempSync('musica-objectbox-');
    catalog = ObjectBoxCatalog.open(directory: directory.path);
  });

  tearDown(() {
    catalog.close();
    directory.deleteSync(recursive: true);
  });

  test('guarda FLAC, busca por metadatos y conserva relaciones y favoritos', () {
    catalog.putTrack(
      uri: 'content://sdcard/Music/album/track01.flac',
      title: 'Everything In Its Right Place',
      artist: 'Radiohead',
      album: 'Kid A',
      lyrics: 'embedded lyrics',
      favorite: true,
    );
    catalog.putTrack(
      uri: 'content://sdcard/Music/album/track02.flac',
      title: 'How to Disappear Completely',
      artist: 'Radiohead',
      album: 'Kid A',
    );

    expect(catalog.trackCount, 2);
    expect(catalog.search('everything').single.title,
        'Everything In Its Right Place');
    expect(catalog.search('radiohead'), hasLength(2));
    expect(catalog.search('kid a'), hasLength(2));
    expect(catalog.favorites().single.favorite, isTrue);
    expect(catalog.tracksForAlbum('Kid A'), hasLength(2));

    final track = catalog.search('everything').single;
    expect(track.artist.target?.name, 'Radiohead');
    expect(track.album.target?.name, 'Kid A');
    expect(track.lyrics, 'embedded lyrics');
    expect(track.format, 'flac');
  });

  test('persiste el catálogo al cerrar y volver a abrir ObjectBox', () {
    catalog.putTrack(
      uri: 'content://sdcard/Music/reopen.flac',
      title: 'Persistente',
      artist: 'Artista',
      album: 'Álbum',
      favorite: true,
    );
    catalog.close();

    catalog = ObjectBoxCatalog.open(directory: directory.path);
    expect(catalog.trackCount, 1);
    expect(catalog.search('persistente').single.uri,
        'content://sdcard/Music/reopen.flac');
    expect(catalog.favorites(), hasLength(1));
  });

  test('carga 500 canciones y registra tiempos de escritura y búsqueda', () {
    final writeTimer = Stopwatch()..start();
    for (var index = 0; index < 500; index++) {
      catalog.putTrack(
        uri: 'content://sdcard/Music/track-$index.flac',
        title: 'Pista $index',
        artist: 'Artista ${index % 10}',
        album: 'Álbum ${index % 20}',
      );
    }
    writeTimer.stop();

    final searchTimer = Stopwatch()..start();
    final results = catalog.search('Pista 49');
    searchTimer.stop();

    expect(catalog.trackCount, 500);
    expect(results, isNotEmpty);
    expect(catalog.tracksForAlbum('Álbum 3'), hasLength(25));
    // The durations are emitted in CI logs for later comparison with the
    // equivalent SQLite workload; no machine-specific speed threshold is used.
    // ignore: avoid_print
    print('OBJECTBOX_BENCHMARK tracks=500 '
        'write_ms=${writeTimer.elapsedMilliseconds} '
        'search_ms=${searchTimer.elapsedMilliseconds}');
  });
}
