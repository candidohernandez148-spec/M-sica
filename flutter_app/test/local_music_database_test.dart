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
    await deleteDatabase(p.join(root, 'library.db'));
    await deleteDatabase(p.join(root, 'musica_library.db'));
  });

  tearDown(() => LocalMusicDatabase.instance.close());


  test('migra favoritos, recientes y listas una sola vez desde la base anterior', () async {
    final root = await getDatabasesPath();
    final legacy = await openDatabase(
      p.join(root, 'musica_library.db'),
      version: 1,
      onCreate: (db, _) async {
        await db.execute('CREATE TABLE tracks(uri TEXT PRIMARY KEY, title TEXT NOT NULL, artist TEXT NOT NULL DEFAULT \'\', album TEXT NOT NULL DEFAULT \'\', format TEXT NOT NULL, size INTEGER NOT NULL DEFAULT 0, last_modified INTEGER NOT NULL DEFAULT 0, updated_at INTEGER NOT NULL, scan_gen INTEGER NOT NULL DEFAULT 0)');
        await db.execute('CREATE TABLE favorites(uri TEXT PRIMARY KEY)');
        await db.execute('CREATE TABLE recent_tracks(uri TEXT PRIMARY KEY, played_at INTEGER NOT NULL)');
        await db.execute('CREATE TABLE playlists(id INTEGER PRIMARY KEY, name TEXT NOT NULL, created_at INTEGER NOT NULL)');
        await db.execute('CREATE TABLE playlist_tracks(playlist_id INTEGER NOT NULL, position INTEGER NOT NULL, uri TEXT NOT NULL, PRIMARY KEY(playlist_id, position))');
      },
    );
    await legacy.insert('tracks', {
      'uri': 'content://music/cached-track',
      'title': 'Cached track',
      'artist': 'Artist',
      'album': 'Album',
      'format': 'flac',
      'size': 9876,
      'last_modified': 123,
      'updated_at': 456,
      'scan_gen': 1,
    });
    await legacy.insert('favorites', {'uri': 'content://music/favorite'});
    await legacy.insert('recent_tracks', {'uri': 'content://music/recent', 'played_at': 1234});
    await legacy.insert('playlists', {'id': 7, 'name': 'Mi lista', 'created_at': 1200});
    await legacy.insert('playlist_tracks', {
      'playlist_id': 7, 'position': 0, 'uri': 'content://music/queued',
    });
    await legacy.close();

    final database = LocalMusicDatabase.instance;
    final migratedTracks = await database.loadLibrary();
    expect(migratedTracks.single.title, 'Cached track');
    expect(migratedTracks.single.needsRust, isTrue);
    expect(await database.loadFavorites(), {'content://music/favorite'});
    expect(await database.loadRecents(), ['content://music/recent']);
    expect(await database.loadPlaylists(), {
      'Mi lista': ['content://music/queued'],
    });

    await database.saveFavorites({'content://music/new-favorite'});
    await database.close();

    expect(await database.loadFavorites(), {'content://music/new-favorite'});
    expect(await database.loadPlaylists(), {
      'Mi lista': ['content://music/queued'],
    });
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


  test('la carga de pantalla omite letras y etiquetas y permite leerlas por canción', () async {
    final database = LocalMusicDatabase.instance;
    const track = MusicTrack(
      uri: 'content://music/lazy-metadata.flac',
      title: 'Metadatos bajo demanda',
      artist: 'Artista',
      album: 'Álbum',
      lyrics: 'Letra incrustada completa',
      tags: {'CUSTOM': 'Valor extendido'},
      composer: 'Compositor',
    );
    await database.saveLibrary(const [track]);

    final displayRows = await database.loadLibraryForDisplay();
    expect(displayRows.single.title, track.title);
    expect(displayRows.single.lyrics, isEmpty);
    expect(displayRows.single.tags, isEmpty);

    final completeTrack = await database.loadTrackByUri(track.uri);
    expect(completeTrack?.lyrics, track.lyrics);
    expect(completeTrack?.tags['CUSTOM'], 'Valor extendido');
    expect(completeTrack?.composer, 'Compositor');
  });

  test('pagina la biblioteca y conserva el orden solicitado para una cola', () async {
    final database = LocalMusicDatabase.instance;
    await database.saveLibrary(const [
      MusicTrack(uri: 'content://music/b', title: 'Dos', artist: 'Banda B', album: 'Disco'),
      MusicTrack(uri: 'content://music/a', title: 'Uno', artist: 'Banda A', album: 'Disco'),
      MusicTrack(uri: 'content://music/c', title: 'Tres', artist: 'Banda C', album: 'Disco'),
    ]);

    final firstPage = await database.getTracksPage(offset: 0, limit: 2);
    final secondPage = await database.getTracksPage(offset: 2, limit: 2);
    expect(firstPage, hasLength(2));
    expect(secondPage, hasLength(1));

    final queue = await database.getTracksForUris([
      'content://music/c',
      'content://music/a',
    ]);
    expect(queue.map((track) => track.uri).toList(), [
      'content://music/c',
      'content://music/a',
    ]);
    expect(queue.first.title, 'Tres');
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


  test('Home carga vistas previas ligeras y recupera el álbum completo al abrirlo', () async {
    final database = LocalMusicDatabase.instance;
    await database.saveLibrary(const [
      MusicTrack(uri: 'content://music/a1', title: 'Pista A1',
          artist: 'Voz A', album: 'Disco A', albumArtist: 'Artista A',
          lyrics: 'Letra extensa de la primera pista'),
      MusicTrack(uri: 'content://music/a2', title: 'Pista A2',
          artist: 'Voz A', album: 'Disco A', albumArtist: 'Artista A',
          lyrics: 'Letra extensa de la segunda pista'),
      MusicTrack(uri: 'content://music/b1', title: 'Pista B1',
          artist: 'Voz B', album: 'Disco B', albumArtist: 'Artista B'),
    ]);

    final previews = await database.loadCollectionPreviews('Álbumes');
    expect(previews, hasLength(2));
    expect(previews.first.tracks, hasLength(1));
    expect(previews.first.tracks.single.lyrics, isEmpty);

    final albumId = previews.first.id;
    final fullAlbum = await database.loadCollectionTracks('Álbumes', albumId);
    expect(fullAlbum, hasLength(2));
    expect(fullAlbum.map((track) => track.lyrics), contains('Letra extensa de la primera pista'));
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

  test('el índice de búsqueda se mantiene sincronizado al insertar, actualizar y eliminar', () async {
    final database = LocalMusicDatabase.instance;
    await database.saveLibrary(const [
      MusicTrack(uri: 'content://music/fts', title: 'Northern Lights',
          artist: 'Aurora', album: 'The Gods We Can Touch'),
    ]);
    expect((await database.searchTracks('Aurora')).map((track) => track.uri),
        ['content://music/fts']);

    await database.saveLibrary(const [
      MusicTrack(uri: 'content://music/fts', title: 'Southern Skies',
          artist: 'Aurora', album: 'The Gods We Can Touch'),
    ]);
    expect(await database.searchTracks('Northern'), isEmpty);
    expect((await database.searchTracks('Southern')).single.title,
        'Southern Skies');

    await database.saveLibrary(const []);
    expect(await database.searchTracks('Southern'), isEmpty);
  });

  test('guarda tamaño, modificación, letra y generación de escaneo', () async {
    final database = LocalMusicDatabase.instance;
    const track = MusicTrack(
      uri: 'content://music/state.flac',
      title: 'Estado',
      lyrics: 'Letra embebida',
      format: 'flac',
      sizeBytes: 123456,
      lastModifiedMs: 1700000000000,
      needsRust: true,
    );
    await database.saveLibrary(const [track]);
    final db = await database.database;
    final row = (await db.query('tracks', where: 'uri = ?', whereArgs: [track.uri])).single;
    expect(row['size'], 123456);
    expect(row['last_modified'], 1700000000000);
    expect(row['has_lyrics'], 1);
    expect(row['needs_rust'], 1);
    expect(row['scan_gen'], 1);
    await database.saveLibrary(const [track]);
    final rescanned = (await db.query('tracks', where: 'uri = ?', whereArgs: [track.uri])).single;
    expect(rescanned['scan_gen'], 2);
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
