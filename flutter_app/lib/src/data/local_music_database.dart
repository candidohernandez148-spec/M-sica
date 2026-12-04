import 'package:sqflite/sqflite.dart';
import 'package:path/path.dart' as p;
import '../models/track.dart';

/// SQLite persistence owned by Flutter. Android SAF URIs remain the stable
/// identifiers; audio files themselves are never copied into the database.
class LocalMusicDatabase {
  LocalMusicDatabase._();
  static final LocalMusicDatabase instance = LocalMusicDatabase._();
  Database? _database;

  Future<Database> get database async {
    final current = _database;
    if (current != null) return current;
    final root = await getDatabasesPath();
    final db = await openDatabase(
      p.join(root, 'musica_library.db'),
      version: 1,
      onConfigure: (db) async => db.execute('PRAGMA foreign_keys = ON'),
      onCreate: (db, version) async {
        await db.execute('''
          CREATE TABLE tracks (
            uri TEXT PRIMARY KEY, title TEXT NOT NULL, artist TEXT NOT NULL,
            album TEXT NOT NULL, duration_ms INTEGER NOT NULL DEFAULT 0,
            format TEXT NOT NULL DEFAULT '', year TEXT NOT NULL DEFAULT '',
            genre TEXT NOT NULL DEFAULT '', album_artist TEXT NOT NULL DEFAULT '',
            track_number INTEGER NOT NULL DEFAULT 0, artwork_path TEXT,
            updated_at INTEGER NOT NULL
          )
        ''');
        await db.execute('CREATE INDEX idx_tracks_artist ON tracks(artist)');
        await db.execute('CREATE INDEX idx_tracks_album ON tracks(album)');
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
    );
    _database = db;
    return db;
  }

  /// Closes the connection. Also allows tests to isolate database state.
  Future<void> close() async {
    final current = _database;
    _database = null;
    if (current != null) await current.close();
  }

  /// Reconciles SQLite with one complete SAF snapshot. Removed files disappear
  /// from the library while favorites, recents and playlist definitions remain
  /// intact; their URI references can be restored if a file is added again.
  Future<void> saveLibrary(List<MusicTrack> tracks) async {
    final db = await database;
    final now = DateTime.now().millisecondsSinceEpoch;
    await db.transaction((txn) async {
      await txn.execute('''
        CREATE TEMP TABLE IF NOT EXISTS scanned_track_uris (
          uri TEXT PRIMARY KEY
        )
      ''');
      await txn.delete('scanned_track_uris');
      final batch = txn.batch();
      for (final track in tracks) {
        if (track.uri.isEmpty) continue;
        batch.insert('scanned_track_uris', {'uri': track.uri},
            conflictAlgorithm: ConflictAlgorithm.ignore);
        batch.insert('tracks', {
          'uri': track.uri, 'title': track.title, 'artist': track.artist,
          'album': track.album, 'duration_ms': track.durationMs,
          'format': track.format, 'year': track.year, 'genre': track.genre,
          'album_artist': track.albumArtist, 'track_number': track.trackNumber,
          'artwork_path': track.artworkPath, 'updated_at': now,
        }, conflictAlgorithm: ConflictAlgorithm.replace);
      }
      await batch.commit(noResult: true);
      await txn.execute('''
        DELETE FROM tracks
        WHERE uri NOT IN (SELECT uri FROM scanned_track_uris)
      ''');
    });
  }

  Future<List<MusicTrack>> loadLibrary() async {
    final db = await database;
    final rows = await db.query('tracks', orderBy: 'title COLLATE NOCASE');
    return rows.map((row) => MusicTrack.fromMap(row)).toList();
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
