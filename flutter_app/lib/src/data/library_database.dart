import 'dart:io';
import 'package:sqflite/sqflite.dart';
import 'package:path/path.dart' as p;
import 'dart:convert';
import '../models/track.dart';

/// SQLite persistence owned by Flutter. Android SAF URIs remain the stable
/// identifiers; audio files themselves are never copied into the database.
class LibraryDatabase {
  LibraryDatabase._();
  static final LibraryDatabase instance = LibraryDatabase._();
  Database? _database;
  Future<Database>? _openingDatabase;

  Future<Database> get database {
    final current = _database;
    if (current != null) return Future<Database>.value(current);
    final pending = _openingDatabase;
    if (pending != null) return pending;
    final opening = _openDatabase();
    _openingDatabase = opening;
    return opening;
  }

  Future<Database> _openDatabase() async {
    try {
      final root = await getDatabasesPath();
      final db = await openDatabase(
      p.join(root, 'library.db'),
      version: 5,
      onConfigure: (db) async {
        await db.rawQuery('PRAGMA journal_mode = WAL');
        await db.execute('PRAGMA foreign_keys = ON');
        await db.execute('PRAGMA recursive_triggers = ON');
      },
      onCreate: (db, version) async {
        await _createNormalizedTables(db);
        await db.execute('''
          CREATE TABLE tracks (
            uri TEXT PRIMARY KEY, title TEXT NOT NULL, artist TEXT NOT NULL,
            album TEXT NOT NULL, duration_ms INTEGER NOT NULL DEFAULT 0,
            format TEXT NOT NULL DEFAULT '', year TEXT NOT NULL DEFAULT '',
            genre TEXT NOT NULL DEFAULT '', album_artist TEXT NOT NULL DEFAULT '',
            track_number INTEGER NOT NULL DEFAULT 0, artwork_path TEXT,
            isrc TEXT NOT NULL DEFAULT '', composer TEXT NOT NULL DEFAULT '',
            lyricist TEXT NOT NULL DEFAULT '', lyrics TEXT NOT NULL DEFAULT '',
            comment TEXT NOT NULL DEFAULT '', publisher TEXT NOT NULL DEFAULT '',
            copyright TEXT NOT NULL DEFAULT '', track_total TEXT NOT NULL DEFAULT '',
            disc_number TEXT NOT NULL DEFAULT '', disc_total TEXT NOT NULL DEFAULT '',
            bpm TEXT NOT NULL DEFAULT '', label TEXT NOT NULL DEFAULT '',
            catalog_number TEXT NOT NULL DEFAULT '', barcode TEXT NOT NULL DEFAULT '',
            tags_json TEXT NOT NULL DEFAULT '{}',
            size INTEGER NOT NULL DEFAULT 0,
            last_modified INTEGER NOT NULL DEFAULT 0,
            has_lyrics INTEGER NOT NULL DEFAULT 0,
            needs_rust INTEGER NOT NULL DEFAULT 0,
            track_no INTEGER,
            disc_no INTEGER,
            scan_gen INTEGER NOT NULL DEFAULT 0,
            updated_at INTEGER NOT NULL, artist_id INTEGER, album_id INTEGER,
            genre_id INTEGER
          )
        ''');
        await _createLibraryIndexes(db);
        await _createTracksFts(db, rebuild: false);
        await db.execute('CREATE TABLE favorites (uri TEXT PRIMARY KEY)');
        await db.execute('CREATE TABLE recent_tracks (uri TEXT PRIMARY KEY, played_at INTEGER NOT NULL)');
        await db.execute('''
          CREATE TABLE playlists (
            id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL UNIQUE,
            created_at INTEGER NOT NULL
          )
        ''');
        await db.execute('''
          CREATE TABLE playlist_tracks (
            playlist_id INTEGER NOT NULL, position INTEGER NOT NULL, uri TEXT NOT NULL,
            PRIMARY KEY (playlist_id, position),
            FOREIGN KEY (playlist_id) REFERENCES playlists(id) ON DELETE CASCADE
          )
        ''');
        await db.execute('CREATE INDEX idx_playlist_tracks_uri ON playlist_tracks(uri)');
        await db.execute('CREATE TABLE settings (key TEXT PRIMARY KEY, value TEXT NOT NULL)');
      },
      onUpgrade: (db, oldVersion, newVersion) async {
        if (oldVersion < 2) {
          await _createNormalizedTables(db);
          await db.execute('ALTER TABLE tracks ADD COLUMN artist_id INTEGER');
          await db.execute('ALTER TABLE tracks ADD COLUMN album_id INTEGER');
          await db.execute('ALTER TABLE tracks ADD COLUMN genre_id INTEGER');
          final rows = await db.query('tracks');
          for (final row in rows) {
            final artistName = row['artist'] as String? ?? '';
            final artistId = await _ensureArtist(db, artistName);
            final rawAlbumArtist = row['album_artist'] as String? ?? '';
            final albumArtistId = await _ensureArtist(
                db, rawAlbumArtist.trim().isEmpty ? artistName : rawAlbumArtist);
            final albumId = await _ensureAlbum(db, row['album'] as String? ?? '',
                albumArtistId, row['year'] as String? ?? '');
            final genreId = await _ensureGenre(db, row['genre'] as String? ?? '');
            await db.update('tracks', {
              'artist_id': artistId, 'album_id': albumId, 'genre_id': genreId,
            }, where: 'uri = ?', whereArgs: [row['uri']]);
          }
          await _createLibraryIndexes(db);
        }
        if (oldVersion < 3) {
          for (final column in <String>[
            "isrc", "composer", "lyricist", "lyrics", "comment", "publisher",
            "copyright", "track_total", "disc_number", "disc_total", "bpm",
            "label", "catalog_number", "barcode"
          ]) {
            await db.execute("ALTER TABLE tracks ADD COLUMN $column TEXT NOT NULL DEFAULT ''");
          }
          await db.execute("ALTER TABLE tracks ADD COLUMN tags_json TEXT NOT NULL DEFAULT '{}'");
        }
        if (oldVersion < 5) {
          await db.execute('DROP INDEX IF EXISTS idx_tracks_library');
          await _createLibraryIndexes(db);
        }
        if (oldVersion < 4) {
          await db.execute("ALTER TABLE tracks ADD COLUMN size INTEGER NOT NULL DEFAULT 0");
          await db.execute("ALTER TABLE tracks ADD COLUMN last_modified INTEGER NOT NULL DEFAULT 0");
          await db.execute("ALTER TABLE tracks ADD COLUMN has_lyrics INTEGER NOT NULL DEFAULT 0");
          await db.execute("ALTER TABLE tracks ADD COLUMN needs_rust INTEGER NOT NULL DEFAULT 0");
          await db.execute("ALTER TABLE tracks ADD COLUMN track_no INTEGER");
          await db.execute("ALTER TABLE tracks ADD COLUMN disc_no INTEGER");
          await db.execute("ALTER TABLE tracks ADD COLUMN scan_gen INTEGER NOT NULL DEFAULT 0");
          await db.execute("UPDATE tracks SET has_lyrics = CASE WHEN LENGTH(TRIM(lyrics)) > 0 THEN 1 ELSE 0 END");
          await db.execute("UPDATE tracks SET track_no = CAST(track_number AS INTEGER) WHERE track_number <> ''");
          await db.execute("UPDATE tracks SET disc_no = CAST(disc_number AS INTEGER) WHERE disc_number GLOB '[0-9]*'");
          await _createLibraryIndexes(db);
          await _createTracksFts(db, rebuild: true);
        }
      },
    );
      await _migrateLegacyCollections(db, p.join(root, 'musica_library.db'));
      _database = db;
      return db;
    } finally {
      _openingDatabase = null;
    }
  }


  /// Imports user-owned collections from the previous database exactly once.
  /// Cached track rows and user-owned collections are copied so the first
  /// frame can render from SQLite before the next incremental SAF scan.
  Future<void> _migrateLegacyCollections(
    Database target,
    String legacyPath,
  ) async {
    final marker = await target.query(
      'settings',
      columns: ['value'],
      where: 'key = ?',
      whereArgs: ['legacy_collections_imported_v1'],
      limit: 1,
    );
    if (marker.isNotEmpty) return;

    final exists = await databaseExists(legacyPath);
    Database? legacy;
    try {
      if (exists) {
        legacy = await openDatabase(
          legacyPath,
          readOnly: true,
          singleInstance: false,
        );
      }

      final artists = legacy == null ? <Map<String, Object?>>[] : await _readLegacyTable(legacy, 'artists');
      final albums = legacy == null ? <Map<String, Object?>>[] : await _readLegacyTable(legacy, 'albums');
      final genres = legacy == null ? <Map<String, Object?>>[] : await _readLegacyTable(legacy, 'genres');
      final tracks = legacy == null ? <Map<String, Object?>>[] : await _readLegacyTable(legacy, 'tracks');
      final favorites = legacy == null
          ? <Map<String, Object?>>[]
          : await _readLegacyTable(legacy, 'favorites');
      final recents = legacy == null
          ? <Map<String, Object?>>[]
          : await _readLegacyTable(legacy, 'recent_tracks');
      final playlists = legacy == null
          ? <Map<String, Object?>>[]
          : await _readLegacyTable(legacy, 'playlists');
      final playlistTracks = legacy == null
          ? <Map<String, Object?>>[]
          : await _readLegacyTable(legacy, 'playlist_tracks');

      await target.transaction((txn) async {
        // Copy normalized parents before tracks so their stable IDs remain valid.
        final catalogBatch = txn.batch();
        for (final row in artists) {
          catalogBatch.insert('artists', row, conflictAlgorithm: ConflictAlgorithm.ignore);
        }
        for (final row in albums) {
          catalogBatch.insert('albums', row, conflictAlgorithm: ConflictAlgorithm.ignore);
        }
        for (final row in genres) {
          catalogBatch.insert('genres', row, conflictAlgorithm: ConflictAlgorithm.ignore);
        }
        for (final row in tracks) {
          catalogBatch.insert('tracks', row, conflictAlgorithm: ConflictAlgorithm.ignore);
        }
        if (artists.isNotEmpty || albums.isNotEmpty || genres.isNotEmpty || tracks.isNotEmpty) {
          await catalogBatch.commit(noResult: true);
        }
        // Queue the migrated local formats once so Rust can populate the new
        // embedded Vorbis-comment fields after the first frame is visible.
        await txn.execute("""
          UPDATE tracks SET needs_rust = 1
          WHERE LOWER(format) IN ('flac', 'ogg', 'opus', 'wav')
        """);
        await txn.execute("""
          UPDATE tracks SET track_no = track_number
          WHERE track_no IS NULL AND track_number > 0
        """);
        await txn.execute("""
          UPDATE tracks SET disc_no = CAST(disc_number AS INTEGER)
          WHERE disc_no IS NULL AND TRIM(disc_number) <> ''
        """);

        final batch = txn.batch();
        for (final row in favorites) {
          final uri = row['uri'];
          if (uri is String && uri.isNotEmpty) {
            batch.insert('favorites', {'uri': uri},
                conflictAlgorithm: ConflictAlgorithm.ignore);
          }
        }
        for (final row in recents) {
          final uri = row['uri'];
          final playedAt = row['played_at'];
          if (uri is String && uri.isNotEmpty && playedAt is num) {
            batch.insert('recent_tracks', {
              'uri': uri,
              'played_at': playedAt.toInt(),
            }, conflictAlgorithm: ConflictAlgorithm.ignore);
          }
        }
        for (final row in playlists) {
          final id = row['id'];
          final name = row['name'];
          final createdAt = row['created_at'];
          if (id is num && name is String && name.trim().isNotEmpty) {
            batch.insert('playlists', {
              'id': id.toInt(),
              'name': name,
              'created_at': createdAt is num
                  ? createdAt.toInt()
                  : DateTime.now().millisecondsSinceEpoch,
            }, conflictAlgorithm: ConflictAlgorithm.ignore);
          }
        }
        if (favorites.isNotEmpty || recents.isNotEmpty || playlists.isNotEmpty) {
          await batch.commit(noResult: true);
        }

        final playlistIds = (await txn.query(
          'playlists',
          columns: ['id'],
        )).map((row) => row['id'] as int).toSet();
        final trackBatch = txn.batch();
        for (final row in playlistTracks) {
          final playlistId = row['playlist_id'];
          final position = row['position'];
          final uri = row['uri'];
          if (playlistId is num &&
              position is num &&
              uri is String &&
              uri.isNotEmpty &&
              playlistIds.contains(playlistId.toInt())) {
            trackBatch.insert('playlist_tracks', {
              'playlist_id': playlistId.toInt(),
              'position': position.toInt(),
              'uri': uri,
            }, conflictAlgorithm: ConflictAlgorithm.ignore);
          }
        }
        if (playlistTracks.isNotEmpty) {
          await trackBatch.commit(noResult: true);
        }
        await txn.insert('settings', {
          'key': 'legacy_collections_imported_v1',
          'value': '1',
        }, conflictAlgorithm: ConflictAlgorithm.replace);
      });
    } finally {
      if (legacy != null && legacy.isOpen) await legacy.close();
    }
  }

  Future<List<Map<String, Object?>>> _readLegacyTable(
    Database database,
    String table,
  ) async {
    final found = await database.query(
      'sqlite_master',
      columns: ['name'],
      where: 'type = ? AND name = ?',
      whereArgs: ['table', table],
      limit: 1,
    );
    if (found.isEmpty) return <Map<String, Object?>>[];
    // If a table exists but cannot be read, abort migration without setting
    // the completion marker so the user's data is never silently skipped.
    return database.query(table);
  }

  /// Closes the connection after any in-flight open has settled.
  ///
  /// Waiting for the open is important for test isolation and app shutdown:
  /// otherwise a connection can finish opening after close() returns and stay
  /// cached, allowing later async work to query a connection another test closed.
  Future<void> close() async {
    final pendingOpen = _openingDatabase;
    if (pendingOpen != null) {
      try {
        final opened = await pendingOpen;
        if (identical(_database, opened)) _database = null;
        if (opened.isOpen) await opened.close();
      } catch (_) {
        // Preserve the original open error; there is no live connection to close.
      }
    }

    final current = _database;
    _database = null;
    if (current != null && current.isOpen) await current.close();
  }

  /// Reconciles SQLite with one complete SAF snapshot. Removed files disappear
  /// from the library while favorites, recents and playlist definitions remain
  /// intact; their URI references can be restored if a file is added again.
  Future<void> saveLibrary(List<MusicTrack> tracks) async {
    final db = await database;
    final now = DateTime.now().millisecondsSinceEpoch;
    await db.transaction((txn) async {
      final generationRows = await txn.rawQuery(
        'SELECT COALESCE(MAX(scan_gen), 0) + 1 AS next_generation FROM tracks',
      );
      final scanGeneration = generationRows.single['next_generation'] as int;
      // Each complete scan gets a generation number. Rows seen in this pass
      // are stamped with it; the indexed cleanup below removes stale entries.
      // Load the current metadata once. Repeated app launches still traverse
      // the SAF tree to discover additions/removals, but unchanged files no
      // longer trigger per-track artist/album/genre queries and row rewrites.
      final existingRows = await txn.query('tracks', columns: [
        'uri', 'title', 'artist', 'album', 'duration_ms', 'format', 'year',
        'genre', 'album_artist', 'track_number', 'artwork_path', 'isrc',
        'composer', 'lyricist', 'lyrics', 'comment', 'publisher', 'copyright',
        'track_total', 'disc_number', 'disc_total', 'bpm', 'label',
        'catalog_number', 'barcode', 'tags_json', 'size', 'last_modified',
        'has_lyrics', 'needs_rust', 'track_no', 'disc_no', 'scan_gen',
      ]);
      final existingByUri = <String, Map<String, Object?>>{
        for (final row in existingRows)
          if (row['uri'] is String) row['uri'] as String: row,
      };
      for (final track in tracks) {
        if (track.uri.isEmpty) continue;
        final tagsJson = jsonEncode(track.tags);
        final previous = existingByUri[track.uri];
        final unchanged = previous != null &&
            previous['title'] == track.title &&
            previous['artist'] == track.artist &&
            previous['album'] == track.album &&
            previous['duration_ms'] == track.durationMs &&
            previous['format'] == track.format &&
            previous['year'] == track.year &&
            previous['genre'] == track.genre &&
            previous['album_artist'] == track.albumArtist &&
            previous['track_number'] == track.trackNumber &&
            previous['artwork_path'] == track.artworkPath &&
            previous['isrc'] == track.isrc &&
            previous['composer'] == track.composer &&
            previous['lyricist'] == track.lyricist &&
            previous['lyrics'] == track.lyrics &&
            previous['comment'] == track.comment &&
            previous['publisher'] == track.publisher &&
            previous['copyright'] == track.copyright &&
            previous['track_total'] == track.trackTotal &&
            previous['disc_number'] == track.discNumber &&
            previous['disc_total'] == track.discTotal &&
            previous['bpm'] == track.bpm &&
            previous['label'] == track.label &&
            previous['catalog_number'] == track.catalogNumber &&
            previous['barcode'] == track.barcode &&
            previous['tags_json'] == tagsJson &&
            previous['size'] == track.sizeBytes &&
            previous['last_modified'] == track.lastModifiedMs &&
            previous['has_lyrics'] == (track.lyrics.trim().isNotEmpty ? 1 : 0) &&
            previous['needs_rust'] == (track.needsRust ? 1 : 0) &&
            previous['track_no'] == (track.trackNumber > 0 ? track.trackNumber : null) &&
            previous['disc_no'] == _leadingNumber(track.discNumber);
        if (unchanged) {
          await txn.update('tracks', {'scan_gen': scanGeneration},
              where: 'uri = ?', whereArgs: [track.uri]);
          continue;
        }

        final artistId = await _ensureArtist(txn, track.artist);
        final albumArtistId = await _ensureArtist(txn,
            track.albumArtist.trim().isEmpty ? track.artist : track.albumArtist);
        final albumId = await _ensureAlbum(txn, track.album, albumArtistId, track.year);
        final genreId = await _ensureGenre(txn, track.genre);
        final trackValues = {
          'uri': track.uri, 'title': track.title, 'artist': track.artist,
          'album': track.album, 'duration_ms': track.durationMs,
          'format': track.format, 'year': track.year, 'genre': track.genre,
          'album_artist': track.albumArtist, 'track_number': track.trackNumber,
          'artwork_path': track.artworkPath, 'updated_at': now,
          'isrc': track.isrc, 'composer': track.composer, 'lyricist': track.lyricist,
          'lyrics': track.lyrics, 'comment': track.comment, 'publisher': track.publisher,
          'copyright': track.copyright, 'track_total': track.trackTotal,
          'disc_number': track.discNumber, 'disc_total': track.discTotal, 'bpm': track.bpm,
          'label': track.label, 'catalog_number': track.catalogNumber, 'barcode': track.barcode,
          'tags_json': tagsJson,
          'size': track.sizeBytes,
          'last_modified': track.lastModifiedMs,
          'has_lyrics': track.lyrics.trim().isNotEmpty ? 1 : 0,
          'needs_rust': track.needsRust ? 1 : 0,
          'track_no': track.trackNumber > 0 ? track.trackNumber : null,
          'disc_no': _leadingNumber(track.discNumber),
          'scan_gen': scanGeneration,
          'artist_id': artistId, 'album_id': albumId, 'genre_id': genreId,
        };
        if (previous == null) {
          await txn.insert('tracks', trackValues);
        } else {
          await txn.update('tracks', trackValues,
              where: 'uri = ?', whereArgs: [track.uri]);
        }
      }
      await txn.delete(
        'tracks',
        where: 'scan_gen <> ?',
        whereArgs: [scanGeneration],
      );
      // Keep the normalized catalog in sync with the reconciled track set.
      await txn.execute('''
        DELETE FROM albums
        WHERE NOT EXISTS (
          SELECT 1 FROM tracks WHERE tracks.album_id = albums.id
        )
      ''');
      await txn.execute('''
        DELETE FROM artists
        WHERE NOT EXISTS (
          SELECT 1 FROM tracks WHERE tracks.artist_id = artists.id
        ) AND NOT EXISTS (
          SELECT 1 FROM albums WHERE albums.album_artist_id = artists.id
        )
      ''');
      await txn.execute('''
        DELETE FROM genres
        WHERE NOT EXISTS (
          SELECT 1 FROM tracks WHERE tracks.genre_id = genres.id
        )
      ''');
    });
  }

  /// Reads collection membership from normalized SQLite relations rather
  /// than rebuilding album/artist/genre groups from display strings.
  Future<List<LibraryCollection>> loadCollections(String kind) async {
    final db = await database;
    final String sql;
    switch (kind) {
      case 'Álbumes':
        sql = '''
          SELECT tracks.*, albums.id AS collection_id,
            albums.title AS collection_title,
            artists.name AS collection_artist
          FROM tracks
          INNER JOIN albums ON albums.id = tracks.album_id
          LEFT JOIN artists ON artists.id = albums.album_artist_id
          ORDER BY albums.title COLLATE NOCASE, tracks.track_number, tracks.title COLLATE NOCASE
        ''';
      case 'Artistas':
        sql = '''
          SELECT tracks.*, artists.id AS collection_id,
            artists.name AS collection_title, '' AS collection_artist
          FROM tracks
          INNER JOIN albums ON albums.id = tracks.album_id
          INNER JOIN artists ON artists.id = albums.album_artist_id
          ORDER BY artists.name COLLATE NOCASE, tracks.album COLLATE NOCASE, tracks.track_number
        ''';
      case 'Géneros':
        sql = '''
          SELECT tracks.*, genres.id AS collection_id,
            genres.name AS collection_title, '' AS collection_artist
          FROM tracks
          INNER JOIN genres ON genres.id = tracks.genre_id
          ORDER BY genres.name COLLATE NOCASE, tracks.title COLLATE NOCASE
        ''';
      default:
        throw ArgumentError.value(kind, 'kind', 'Colección no compatible');
    }
    final rows = await db.rawQuery(sql);
    final grouped = <int, LibraryCollection>{};
    for (final row in rows) {
      final id = row['collection_id'] as int;
      final collection = grouped.putIfAbsent(id, () => LibraryCollection(
        id: id,
        title: row['collection_title'] as String? ?? '',
        artist: row['collection_artist'] as String? ?? '',
        tracks: <MusicTrack>[],
      ));
      collection.tracks.add(MusicTrack.fromMap(row));
    }
    return grouped.values.toList(growable: false);
  }

  /// Loads only one representative row per album/artist for Home.
  /// This avoids materializing every track (including embedded lyrics and
  /// extended tags) just to paint the two horizontal preview shelves.
  Future<List<LibraryCollection>> loadCollectionPreviews(
    String kind, {int limit = 12}
  ) async {
    final db = await database;
    final boundedLimit = limit.clamp(1, 50);
    final String sql;
    switch (kind) {
      case 'Álbumes':
        sql = '''
          SELECT tracks.uri, tracks.title, tracks.artist, tracks.album,
            tracks.duration_ms, tracks.format, tracks.year, tracks.artwork_path,
            tracks.track_number, albums.id AS collection_id,
            albums.title AS collection_title,
            artists.name AS collection_artist
          FROM albums
          INNER JOIN tracks ON tracks.album_id = albums.id
          LEFT JOIN artists ON artists.id = albums.album_artist_id
          WHERE tracks.rowid = (
            SELECT MIN(first_track.rowid) FROM tracks AS first_track
            WHERE first_track.album_id = albums.id
          )
          ORDER BY albums.title COLLATE NOCASE
          LIMIT ?
        ''';
      case 'Artistas':
        sql = '''
          SELECT tracks.uri, tracks.title, tracks.artist, tracks.album,
            tracks.duration_ms, tracks.format, tracks.year, tracks.artwork_path,
            tracks.track_number, artists.id AS collection_id,
            artists.name AS collection_title, '' AS collection_artist
          FROM artists
          INNER JOIN albums ON albums.album_artist_id = artists.id
          INNER JOIN tracks ON tracks.album_id = albums.id
          WHERE tracks.rowid = (
            SELECT MIN(first_track.rowid)
            FROM albums AS first_album
            INNER JOIN tracks AS first_track ON first_track.album_id = first_album.id
            WHERE first_album.album_artist_id = artists.id
          )
          ORDER BY artists.name COLLATE NOCASE
          LIMIT ?
        ''';
      default:
        throw ArgumentError.value(kind, 'kind', 'Vista previa no compatible');
    }
    final rows = await db.rawQuery(sql, [boundedLimit]);
    return rows.map((row) => LibraryCollection(
      id: row['collection_id'] as int,
      title: row['collection_title'] as String? ?? '',
      artist: row['collection_artist'] as String? ?? '',
      tracks: <MusicTrack>[MusicTrack.fromMap(row)],
    )).toList(growable: false);
  }

  /// Fetches a complete collection only after the user opens its preview.
  Future<List<MusicTrack>> loadCollectionTracks(String kind, int id) async {
    final db = await database;
    final String sql;
    switch (kind) {
      case 'Álbumes':
        sql = '''
          SELECT tracks.* FROM tracks
          INNER JOIN albums ON albums.id = tracks.album_id
          WHERE albums.id = ?
          ORDER BY tracks.disc_no, tracks.track_no, tracks.title COLLATE NOCASE
        ''';
      case 'Artistas':
        sql = '''
          SELECT tracks.* FROM tracks
          INNER JOIN albums ON albums.id = tracks.album_id
          WHERE albums.album_artist_id = ?
          ORDER BY tracks.album COLLATE NOCASE, tracks.disc_no,
            tracks.track_no, tracks.title COLLATE NOCASE
        ''';
      default:
        throw ArgumentError.value(kind, 'kind', 'Detalle no compatible');
    }
    final rows = await db.rawQuery(sql, [id]);
    return rows.map(MusicTrack.fromMap).toList(growable: false);
  }

  /// Searches the local catalog with SQLite so results remain fast for
  /// large SD-card libraries and do not depend on widget-side filtering.
  Future<List<MusicTrack>> searchTracks(String rawQuery, {int limit = 100}) async {
    final query = rawQuery.trim().toLowerCase();
    if (query.isEmpty) return const <MusicTrack>[];
    final db = await database;
    final boundedLimit = limit.clamp(1, 1000);
    final terms = query
        .split(RegExp(r'\s+'))
        .where((term) => term.isNotEmpty)
        .map((term) => '"' + term.replaceAll('"', '""').replaceAll('*', '') + '"*')
        .toList(growable: false);
    if (terms.isEmpty) return const <MusicTrack>[];
    final ftsQuery = terms.join(' ');
    try {
      final ftsRows = await db.rawQuery('''
        SELECT tracks.* FROM tracks
        INNER JOIN tracks_fts ON tracks_fts.docid = tracks.rowid
        WHERE tracks_fts MATCH ?
        ORDER BY tracks.title COLLATE NOCASE
        LIMIT ?
      ''', [ftsQuery, boundedLimit]);
      if (ftsRows.isNotEmpty) {
        return ftsRows.map(MusicTrack.fromMap).toList(growable: false);
      }
    } catch (_) {
      // Keep substring search available if the FTS query is malformed.
    }
    final pattern = '%$query%';
    final rows = await db.rawQuery('''
      SELECT tracks.* FROM tracks
      LEFT JOIN artists ON artists.id = tracks.artist_id
      LEFT JOIN albums ON albums.id = tracks.album_id
      LEFT JOIN genres ON genres.id = tracks.genre_id
      WHERE LOWER(tracks.title) LIKE ?
         OR LOWER(tracks.artist) LIKE ?
         OR LOWER(tracks.album) LIKE ?
         OR LOWER(tracks.format) LIKE ?
         OR LOWER(tracks.year) LIKE ?
         OR LOWER(tracks.genre) LIKE ?
         OR LOWER(COALESCE(artists.name, '')) LIKE ?
         OR LOWER(COALESCE(albums.title, '')) LIKE ?
         OR LOWER(COALESCE(genres.name, '')) LIKE ?
      ORDER BY tracks.title COLLATE NOCASE
      LIMIT ?
    ''', [pattern, pattern, pattern, pattern, pattern, pattern,
      pattern, pattern, pattern, boundedLimit]);
    return rows.map(MusicTrack.fromMap).toList(growable: false);
  }

  /// Reads only fields needed to paint the library and navigation.
  /// Large embedded lyrics and extended tags are loaded on demand for a
  /// selected track instead of being decoded for every row at startup.
  Future<List<MusicTrack>> loadLibraryForDisplay() async {
    final db = await database;
    final rows = await db.query(
      'tracks',
      columns: <String>[
        'uri', 'title', 'artist', 'album', 'duration_ms', 'format', 'year',
        'genre', 'album_artist', 'track_number', 'artwork_path', 'size',
        'last_modified', 'has_lyrics', 'needs_rust', 'track_no', 'disc_no',
        'scan_gen',
      ],
      orderBy: 'title COLLATE NOCASE',
    );
    return rows.map(MusicTrack.fromMap).toList(growable: false);
  }

  /// Retrieves complete embedded metadata only for the track that needs it.
  Future<MusicTrack?> loadTrackByUri(String uri) async {
    final db = await database;
    final rows = await db.query('tracks', where: 'uri = ?', whereArgs: [uri], limit: 1);
    return rows.isEmpty ? null : MusicTrack.fromMap(rows.single);
  }

  Future<List<MusicTrack>> loadLibrary() async {
    final db = await database;
    final rows = await db.query('tracks', orderBy: 'title COLLATE NOCASE');
    return rows.map((row) => MusicTrack.fromMap(row)).toList();
  }



  /// Applies Rust tags only if the SAF file still matches the scanned version.
  Future<bool> applyRustMetadata({
    required String uri,
    required int size,
    required int lastModified,
    required Map<String, String> tags,
  }) async {
    final db = await database;
    return db.transaction((txn) async {
      final rows = await txn.query(
        'tracks',
        where: 'uri = ? AND size = ? AND last_modified = ? AND needs_rust = 1',
        whereArgs: [uri, size, lastModified],
        limit: 1,
      );
      if (rows.isEmpty) return false;
      final current = rows.single;
      final artist = (tags['artist'] ?? '').trim();
      final albumArtist = (tags['albumArtist'] ?? '').trim();
      final album = (tags['album'] ?? '').trim();
      final genre = (tags['genre'] ?? '').trim();
      final resolvedArtist = artist.isEmpty
          ? (current['artist'] as String? ?? '')
          : artist;
      final oldAlbumArtist = (current['album_artist'] as String? ?? '').trim();
      final resolvedAlbumArtist = albumArtist.isNotEmpty
          ? albumArtist
          : oldAlbumArtist.isNotEmpty ? oldAlbumArtist : resolvedArtist;
      final artistId = await _ensureArtist(txn, resolvedArtist);
      final albumArtistId = await _ensureArtist(txn, resolvedAlbumArtist);
      final albumId = await _ensureAlbum(
        txn,
        album.isEmpty ? (current['album'] as String? ?? '') : album,
        albumArtistId,
        tags['year'] ?? (current['year'] as String? ?? ''),
      );
      final genreId = await _ensureGenre(
        txn, genre.isEmpty ? (current['genre'] as String? ?? '') : genre,
      );
      final mergedTags = <String, String>{};
      try {
        final decoded = jsonDecode(current['tags_json'] as String? ?? '{}');
        if (decoded is Map) {
          for (final entry in decoded.entries) {
            mergedTags[entry.key.toString()] = entry.value.toString();
          }
        }
      } catch (_) { }
      mergedTags.addAll(tags);
      final values = <String, Object?>{
        'needs_rust': 0,
        'artist_id': artistId,
        'album_id': albumId,
        'genre_id': genreId,
        'tags_json': jsonEncode(mergedTags),
        'updated_at': DateTime.now().millisecondsSinceEpoch,
      };
      void setText(String key, String column) {
        final value = tags[key]?.trim();
        if (value != null && value.isNotEmpty) values[column] = value;
      }
      setText('title', 'title');
      setText('artist', 'artist');
      setText('album', 'album');
      setText('albumArtist', 'album_artist');
      setText('year', 'year');
      setText('genre', 'genre');
      setText('lyrics', 'lyrics');
      setText('composer', 'composer');
      setText('lyricist', 'lyricist');
      setText('comment', 'comment');
      setText('publisher', 'publisher');
      setText('copyright', 'copyright');
      setText('trackTotal', 'track_total');
      setText('discNumber', 'disc_number');
      setText('discTotal', 'disc_total');
      setText('bpm', 'bpm');
      setText('label', 'label');
      setText('catalogNumber', 'catalog_number');
      setText('barcode', 'barcode');
      setText('isrc', 'isrc');
      final trackNumber = int.tryParse(
        (tags['trackNumber'] ?? '').split('/').first.trim(),
      );
      if (trackNumber != null) {
        values['track_number'] = trackNumber;
        values['track_no'] = trackNumber;
      }
      final discNumber = tags['discNumber'];
      if (discNumber != null) {
        values['disc_no'] = _leadingNumber(discNumber);
      }
      final lyrics = tags['lyrics']?.trim();
      if (lyrics != null) values['has_lyrics'] = lyrics.isNotEmpty ? 1 : 0;
      await txn.update(
        'tracks',
        values,
        where: 'uri = ? AND size = ? AND last_modified = ? AND needs_rust = 1',
        whereArgs: [uri, size, lastModified],
      );
      return true;
    });
  }

  Future<void> markRustMetadataComplete({
    required String uri,
    required int size,
    required int lastModified,
  }) async {
    final db = await database;
    await db.update(
      'tracks',
      {'needs_rust': 0},
      where: 'uri = ? AND size = ? AND last_modified = ? AND needs_rust = 1',
      whereArgs: [uri, size, lastModified],
    );
  }

  /// Returns a stable, bounded page for the library list.
  Future<List<MusicTrack>> getTracksPage({
    int offset = 0,
    int limit = 200,
    String? format,
  }) async {
    final db = await database;
    final normalizedFormat = format?.trim().toLowerCase();
    final rows = await db.rawQuery('''
      SELECT * FROM tracks
      ${normalizedFormat == null || normalizedFormat.isEmpty ? '' : 'WHERE LOWER(format) = ?'}
      ORDER BY artist COLLATE NOCASE, album COLLATE NOCASE,
        disc_no, track_no, title COLLATE NOCASE, uri
      LIMIT ? OFFSET ?
    ''', [
      if (normalizedFormat != null && normalizedFormat.isNotEmpty) normalizedFormat,
      limit.clamp(1, 500),
      offset < 0 ? 0 : offset,
    ]);
    return rows.map((row) => MusicTrack.fromMap(row)).toList(growable: false);
  }

  /// Resolves a playback queue without loading the whole library.
  /// The returned list preserves the caller's visible/album ordering.
  Future<List<MusicTrack>> getTracksForUris(List<String> uris) async {
    if (uris.isEmpty) return const <MusicTrack>[];
    final db = await database;
    final result = <MusicTrack>[];
    for (var start = 0; start < uris.length; start += 400) {
      final chunk = uris.skip(start).take(400).toList(growable: false);
      final placeholders = List.filled(chunk.length, '?').join(',');
      final rows = await db.rawQuery('''
        SELECT uri, title, artist, album
        FROM tracks WHERE uri IN ($placeholders)
      ''', chunk);
      final byUri = <String, MusicTrack>{
        for (final row in rows)
          if (row['uri'] is String)
            row['uri'] as String: MusicTrack.fromMap(row),
      };
      for (final uri in chunk) {
        final track = byUri[uri];
        if (track != null) result.add(track);
      }
    }
    return result;
  }

  Future<Set<String>> loadFavorites() async {
    final db = await database;
    final rows = await db.query('favorites', columns: ['uri']);
    return rows.map((row) => row['uri']! as String).toSet();
  }

  Future<void> saveFavorites(Set<String> uris) async {
    final db = await database;
    await db.transaction((txn) async {
      await txn.delete('favorites');
      final batch = txn.batch();
      for (final uri in uris) { batch.insert('favorites', {'uri': uri}); }
      await batch.commit(noResult: true);
    });
  }

  Future<List<String>> loadRecents() async {
    final db = await database;
    final rows = await db.query('recent_tracks', columns: ['uri'],
      orderBy: 'played_at DESC', limit: 30);
    return rows.map((row) => row['uri']! as String).toList();
  }

  Future<void> saveRecents(List<String> uris) async {
    final db = await database;
    await db.transaction((txn) async {
      await txn.delete('recent_tracks');
      final batch = txn.batch();
      final now = DateTime.now().millisecondsSinceEpoch;
      for (var i = 0; i < uris.length && i < 30; i++) {
        batch.insert('recent_tracks', {'uri': uris[i], 'played_at': now - i},
          conflictAlgorithm: ConflictAlgorithm.replace);
      }
      await batch.commit(noResult: true);
    });
  }

  Future<Map<String, List<String>>> loadPlaylists() async {
    final db = await database;
    final lists = await db.query('playlists', orderBy: 'name COLLATE NOCASE');
    final result = <String, List<String>>{};
    for (final list in lists) {
      final id = list['id']! as int;
      final tracks = await db.query('playlist_tracks', columns: ['uri'],
        where: 'playlist_id = ?', whereArgs: [id], orderBy: 'position');
      result[list['name']! as String] =
          tracks.map((row) => row['uri']! as String).toList();
    }
    return result;
  }

  Future<void> savePlaylists(Map<String, List<String>> playlists) async {
    final db = await database;
    await db.transaction((txn) async {
      for (final entry in playlists.entries) {
        await txn.insert('playlists', {
          'name': entry.key, 'created_at': DateTime.now().millisecondsSinceEpoch,
        }, conflictAlgorithm: ConflictAlgorithm.ignore);
        final row = (await txn.query('playlists', columns: ['id'],
          where: 'name = ?', whereArgs: [entry.key], limit: 1)).first;
        final id = row['id']! as int;
        await txn.delete('playlist_tracks', where: 'playlist_id = ?', whereArgs: [id]);
        for (var i = 0; i < entry.value.length; i++) {
          await txn.insert('playlist_tracks', {
            'playlist_id': id, 'position': i, 'uri': entry.value[i],
          });
        }
      }
      final names = playlists.keys.toList();
      if (names.isEmpty) {
        await txn.delete('playlists');
      } else {
        final placeholders = List.filled(names.length, '?').join(',');
        await txn.delete('playlists', where: 'name NOT IN ($placeholders)', whereArgs: names);
      }
    });
  }
}


Future<int> _ensureArtist(DatabaseExecutor db, String rawName) async {
  final name = rawName.trim().isEmpty ? 'Artista desconocido' : rawName.trim();
  final key = name.toLowerCase();
  await db.insert('artists', {'name': name, 'normalized_name': key},
      conflictAlgorithm: ConflictAlgorithm.ignore);
  final row = (await db.query('artists', columns: ['id'],
      where: 'normalized_name = ?', whereArgs: [key], limit: 1)).first;
  return row['id']! as int;
}

Future<int> _ensureAlbum(DatabaseExecutor db, String rawTitle,
    int albumArtistId, String rawYear) async {
  final title = rawTitle.trim().isEmpty ? 'Álbum desconocido' : rawTitle.trim();
  final year = rawYear.trim();
  final key = title.toLowerCase();
  await db.insert('albums', {
    'title': title, 'normalized_title': key,
    'album_artist_id': albumArtistId, 'year': year,
  }, conflictAlgorithm: ConflictAlgorithm.ignore);
  final row = (await db.query('albums', columns: ['id'],
      where: 'normalized_title = ? AND album_artist_id = ? AND year = ?',
      whereArgs: [key, albumArtistId, year], limit: 1)).first;
  return row['id']! as int;
}

Future<int> _ensureGenre(DatabaseExecutor db, String rawName) async {
  final name = rawName.trim().isEmpty ? 'Sin género' : rawName.trim();
  final key = name.toLowerCase();
  await db.insert('genres', {'name': name, 'normalized_name': key},
      conflictAlgorithm: ConflictAlgorithm.ignore);
  final row = (await db.query('genres', columns: ['id'],
      where: 'normalized_name = ?', whereArgs: [key], limit: 1)).first;
  return row['id']! as int;
}

Future<void> _createNormalizedTables(DatabaseExecutor db) async {
  await db.execute('''
    CREATE TABLE artists (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      name TEXT NOT NULL, normalized_name TEXT NOT NULL UNIQUE
    )
  ''');
  await db.execute('''
    CREATE TABLE albums (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      title TEXT NOT NULL, normalized_title TEXT NOT NULL,
      album_artist_id INTEGER NOT NULL, year TEXT NOT NULL DEFAULT '',
      UNIQUE(normalized_title, album_artist_id, year),
      FOREIGN KEY(album_artist_id) REFERENCES artists(id)
    )
  ''');
  await db.execute('''
    CREATE TABLE genres (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      name TEXT NOT NULL, normalized_name TEXT NOT NULL UNIQUE
    )
  ''');
}

Future<void> _createLibraryIndexes(DatabaseExecutor db) async {
  await db.execute('CREATE INDEX IF NOT EXISTS idx_tracks_artist ON tracks(artist)');
  await db.execute('CREATE INDEX IF NOT EXISTS idx_tracks_album ON tracks(album)');
  final trackColumns = await db.rawQuery('PRAGMA table_info(tracks)');
  final columnNames = trackColumns.map((row) => row['name'] as String).toSet();
  if (columnNames.contains('disc_no') && columnNames.contains('track_no')) {
    await db.execute('CREATE INDEX IF NOT EXISTS idx_tracks_album_disc_track ON tracks(album, disc_no, track_no)');
  }
  if (columnNames.contains('disc_no') && columnNames.contains('track_no')) {
    await db.execute(
      'CREATE INDEX IF NOT EXISTS idx_tracks_library ON tracks(artist COLLATE NOCASE, album COLLATE NOCASE, disc_no, track_no, title COLLATE NOCASE)',
    );
  }
  await db.execute('CREATE INDEX IF NOT EXISTS idx_tracks_artist_id ON tracks(artist_id)');
  await db.execute('CREATE INDEX IF NOT EXISTS idx_tracks_album_id ON tracks(album_id)');
  await db.execute('CREATE INDEX IF NOT EXISTS idx_tracks_genre_id ON tracks(genre_id)');
  if (columnNames.contains('scan_gen')) {
    await db.execute('CREATE INDEX IF NOT EXISTS idx_tracks_scan_gen ON tracks(scan_gen)');
  }
}

int? _leadingNumber(String value) {
  final match = RegExp(r'^\s*(\d+)').firstMatch(value);
  return match == null ? null : int.tryParse(match.group(1)!);
}

Future<void> _createTracksFts(DatabaseExecutor db, {required bool rebuild}) async {
  // The desktop SQLite FFI used by Flutter tests is not guaranteed to include
  // FTS4. Avoid creating (or attempting to drop) a virtual table there:
  // SQLite cannot even DROP an existing FTS table when its module is absent.
  // searchTracks catches the missing FTS table and uses its LIKE fallback.
  if (!Platform.isAndroid && !Platform.isIOS) return;

  await db.execute('''
    CREATE VIRTUAL TABLE IF NOT EXISTS tracks_fts
    USING fts4(title, artist, album, content='tracks')
  ''');
  await db.execute('''
    CREATE TRIGGER IF NOT EXISTS tracks_fts_ai AFTER INSERT ON tracks BEGIN
      INSERT INTO tracks_fts(rowid, title, artist, album)
      VALUES (new.rowid, new.title, new.artist, new.album);
    END
  ''');
  await db.execute('''
    CREATE TRIGGER IF NOT EXISTS tracks_fts_ad AFTER DELETE ON tracks BEGIN
      INSERT INTO tracks_fts(tracks_fts, docid, title, artist, album)
      VALUES ('delete', old.rowid, old.title, old.artist, old.album);
    END
  ''');
  await db.execute('''
    CREATE TRIGGER IF NOT EXISTS tracks_fts_au AFTER UPDATE OF title, artist, album ON tracks BEGIN
      INSERT INTO tracks_fts(tracks_fts, docid, title, artist, album)
      VALUES ('delete', old.rowid, old.title, old.artist, old.album);
      INSERT INTO tracks_fts(rowid, title, artist, album)
      VALUES (new.rowid, new.title, new.artist, new.album);
    END
  ''');
  if (rebuild) {
    await db.execute("INSERT INTO tracks_fts(tracks_fts) VALUES ('rebuild')");
  }
}

/// A collection backed by a normalized SQLite entity row.
class LibraryCollection {
  LibraryCollection({required this.id, required this.title, required this.artist,
    required this.tracks});
  final int id;
  final String title;
  final String artist;
  final List<MusicTrack> tracks;
}
