import 'package:flutter_test/flutter_test.dart';
import 'package:path/path.dart' as p;
import 'package:sqflite/sqflite.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';
import 'package:musica/src/data/local_music_database.dart';
import 'package:musica/src/models/track.dart';

void main() {
  setUpAll(() {
    sqfliteFfiInit();
    databaseFactory = databaseFactoryFfi;
  });

  setUp(() async {
    await LocalMusicDatabase.instance.close();
    final root = await getDatabasesPath();
    await deleteDatabase(p.join(root, 'musica_library.db'));
  });

  tearDown(() => LocalMusicDatabase.instance.close());

  test('configura SQLite con WAL y espera ante bloqueos transitorios', () async {
    final db = await LocalMusicDatabase.instance.database;
    final journalMode = await db.rawQuery('PRAGMA journal_mode');
    final busyTimeout = await db.rawQuery('PRAGMA busy_timeout');
    final synchronous = await db.rawQuery('PRAGMA synchronous');
    final foreignKeys = await db.rawQuery('PRAGMA foreign_keys');

    expect(journalMode.single.values.single.toString().toLowerCase(), 'wal');
    expect(busyTimeout.single.values.single, 5000);
    expect(synchronous.single.values.single, 1);
    expect(foreignKeys.single.values.single, 1);
  });

  test('comparte una única conexión cuando SQLite se abre concurrentemente', () async {
    final database = LocalMusicDatabase.instance;
    final connections = await Future.wait(
      List.generate(8, (_) => database.database),
    );

    expect(connections, hasLength(8));
    for (final connection in connections.skip(1)) {
      expect(identical(connection, connections.first), isTrue);
    }
  });

  test('un escaneo reemplaza canciones eliminadas sin borrar favoritos', () async {
    final database = LocalMusicDatabase.instance;
    await database.saveLibrary(const [
      MusicTrack(uri: 'content://music/one', title: 'Uno'),
      MusicTrack(uri: 'content://music/two', title: 'Dos'),
    ]);
    await database.saveFavorites({'content://music/one'});

    await database.saveLibrary(const [
      MusicTrack(uri: 'content://music/two', title: 'Dos actualizado'),
      MusicTrack(uri: 'content://music/three', title: 'Tres'),
    ]);

    final library = await database.loadLibrary();
    expect(library.map((track) => track.uri).toSet(),
        {'content://music/two', 'content://music/three'});
    expect(library.singleWhere((track) => track.uri == 'content://music/two').title,
        'Dos actualizado');
    expect(await database.loadFavorites(), {'content://music/one'});
  });

  test('un escaneo no reescribe filas cuya metadata no cambió', () async {
    final database = LocalMusicDatabase.instance;
    const track = MusicTrack(
      uri: 'content://music/unchanged.flac',
      title: 'Sin cambios',
      artist: 'Artista',
      album: 'Álbum',
      genre: 'Rock',
      lyrics: 'Letra incrustada',
      tags: {'CUSTOM': 'valor'},
    );
    await database.saveLibrary(const [track]);
    final db = await database.database;
    final before = (await db.query('tracks',
        columns: ['updated_at'], where: 'uri = ?', whereArgs: [track.uri])).single;
    await Future<void>.delayed(const Duration(milliseconds: 20));

    await database.saveLibrary(const [track]);

    final after = (await db.query('tracks',
        columns: ['updated_at'], where: 'uri = ?', whereArgs: [track.uri])).single;
    expect(after['updated_at'], before['updated_at']);
    expect((await database.loadLibrary()).single.lyrics, 'Letra incrustada');
  });

  test('un escaneo vacío limpia la biblioteca', () async {
    final database = LocalMusicDatabase.instance;
    await database.saveLibrary(const [
      MusicTrack(uri: 'content://music/one', title: 'Uno'),
    ]);

    await database.saveLibrary(const []);

    expect(await database.loadLibrary(), isEmpty);
  });
  test('normaliza artistas, álbumes y géneros compartidos', () async {
    final database = LocalMusicDatabase.instance;
    await database.saveLibrary(const [
      MusicTrack(uri: 'content://music/a', title: 'Pista A',
          artist: 'Radiohead', album: 'OK Computer',
          albumArtist: 'Radiohead', genre: 'Alternative', year: '1997'),
      MusicTrack(uri: 'content://music/b', title: 'Pista B',
          artist: 'Radiohead', album: 'OK Computer',
          albumArtist: 'Radiohead', genre: 'Alternative', year: '1997'),
    ]);

    final db = await database.database;
    final artists = await db.rawQuery('SELECT COUNT(*) AS total FROM artists');
    final albums = await db.rawQuery('SELECT COUNT(*) AS total FROM albums');
    final genres = await db.rawQuery('SELECT COUNT(*) AS total FROM genres');
    final links = await db.rawQuery(
        'SELECT artist_id, album_id, genre_id FROM tracks ORDER BY uri');

    expect(artists.single['total'], 1);
    expect(albums.single['total'], 1);
    expect(genres.single['total'], 1);
    expect(links[0]['artist_id'], links[1]['artist_id']);
    expect(links[0]['album_id'], links[1]['album_id']);
    expect(links[0]['genre_id'], links[1]['genre_id']);
  });

  test('elimina entidades normalizadas que quedan sin canciones', () async {
    final database = LocalMusicDatabase.instance;
    await database.saveLibrary(const [
      MusicTrack(uri: 'content://music/only', title: 'Única',
          artist: 'Artista temporal', album: 'Álbum temporal',
          albumArtist: 'Artista temporal', genre: 'Género temporal'),
    ]);

    await database.saveLibrary(const []);

    final db = await database.database;
    for (final table in ['artists', 'albums', 'genres']) {
      final rows = await db.rawQuery('SELECT COUNT(*) AS total FROM $table');
      expect(rows.single['total'], 0, reason: 'La tabla $table debe quedar limpia');
    }
  });


  test('las colecciones se consultan desde relaciones normalizadas', () async {
    final database = LocalMusicDatabase.instance;
    await database.saveLibrary(const [
      MusicTrack(uri: 'content://music/one', title: 'Uno',
          artist: 'Voz A', album: 'Disco A',
          albumArtist: 'Artista del álbum', genre: 'Rock'),
      MusicTrack(uri: 'content://music/two', title: 'Dos',
          artist: 'Voz B', album: 'Disco A',
          albumArtist: 'Artista del álbum', genre: 'Rock'),
      MusicTrack(uri: 'content://music/three', title: 'Tres',
          artist: 'Voz C', album: 'Disco B',
          albumArtist: 'Otro artista', genre: 'Jazz'),
    ]);

    final albums = await database.loadCollections('Álbumes');
    final artists = await database.loadCollections('Artistas');
    final genres = await database.loadCollections('Géneros');

    expect(albums.map((item) => item.title).toSet(), {'Disco A', 'Disco B'});
    expect(albums.singleWhere((item) => item.title == 'Disco A').tracks, hasLength(2));
    expect(albums.singleWhere((item) => item.title == 'Disco A').artist, 'Artista del álbum');
    expect(artists.map((item) => item.title).toSet(), {'Artista del álbum', 'Otro artista'});
    expect(artists.singleWhere((item) => item.title == 'Artista del álbum').tracks, hasLength(2));
    expect(genres.map((item) => item.title).toSet(), {'Rock', 'Jazz'});
    expect(genres.singleWhere((item) => item.title == 'Rock').tracks, hasLength(2));
  });


  test('persiste ISRC, letras y etiquetas extendidas en SQLite', () async {
    final database = LocalMusicDatabase.instance;
    await database.saveLibrary(const [
      MusicTrack(
        uri: 'content://music/metadata.flac',
        title: 'Pista etiquetada',
        artist: 'Artista',
        album: 'Álbum',
        isrc: 'USRC17607839',
        composer: 'Compositor',
        lyricist: 'Letrista',
        lyrics: '[00:01.00]Primera línea',
        publisher: 'Sello local',
        bpm: '124',
        catalogNumber: 'CAT-001',
        barcode: '1234567890123',
        tags: {'ISRC': 'USRC17607839', 'CUSTOM_TAG': 'Valor'},
      ),
    ]);

    final saved = (await database.loadLibrary()).single;
    expect(saved.isrc, 'USRC17607839');
    expect(saved.composer, 'Compositor');
    expect(saved.lyricist, 'Letrista');
    expect(saved.lyrics, '[00:01.00]Primera línea');
    expect(saved.publisher, 'Sello local');
    expect(saved.bpm, '124');
    expect(saved.catalogNumber, 'CAT-001');
    expect(saved.barcode, '1234567890123');
    expect(saved.tags['CUSTOM_TAG'], 'Valor');
  });

  test('busca canciones localmente por metadatos', () async {
    final database = LocalMusicDatabase.instance;
    await database.saveLibrary(const [
      MusicTrack(uri: 'content://music/a', title: 'Everything In Its Right Place',
          artist: 'Radiohead', album: 'Kid A', genre: 'Electronic',
          format: 'FLAC', year: '2000'),
      MusicTrack(uri: 'content://music/b', title: 'Teardrop',
          artist: 'Massive Attack', album: 'Mezzanine', genre: 'Trip Hop',
          format: 'FLAC', year: '1998'),
    ]);

    expect((await database.searchTracks('radiohead')).single.uri,
        'content://music/a');
    expect((await database.searchTracks('KID A')).single.title,
        'Everything In Its Right Place');
    expect((await database.searchTracks('trip hop')).single.uri,
        'content://music/b');
    expect((await database.searchTracks('flac')), hasLength(2));
    expect(await database.searchTracks('no existe'), isEmpty);
    expect(await database.searchTracks('   '), isEmpty);
  });


}
