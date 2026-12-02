import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:flutter/services.dart';

import 'library_models.dart';

/// Local library scanning, grouping, file mode and audiobooks.
///
/// Native contract (Android, channel `musica/media_library`):
/// - `storageRoots` -> `List<String>` internal storage + SD/USB volumes.
/// - `readMetadata({paths})` -> `List<Map?>` aligned with `paths`, using the
///   keys understood by [Song.fromMap].
/// - `readArtwork({path, sizes})` -> `Map<int, Uint8List>?` scaled covers.
/// - Event channel `musica/media_library/changes` emits whenever MediaStore /
///   the file system reports a change (ContentObserver / FileObserver).
class MediaLibraryService {
  MediaLibraryService({
    required this.storeFile,
    MethodChannel? channel,
    EventChannel? changes,
    this.extraRoots = const [],
    this.audiobookFolderHints = const ['audiobooks', 'audiolibros'],
    this.autoScanDebounce = const Duration(seconds: 5),
    this.metadataBatchSize = 50,
  })  : _channel = channel ?? const MethodChannel('musica/media_library'),
        _changes =
            changes ?? const EventChannel('musica/media_library/changes');

  static const audioExtensions = {
    'mp3', 'flac', 'ogg', 'oga', 'opus', 'm4a', 'aac', 'wav', 'wma', 'aiff',
    'aif', 'alac', 'ape', 'wv', 'dsf', 'dff', 'mka', 'mp2', 'amr', '3gp',
  };
  static const audiobookExtensions = {'m4b', 'aax', 'aa'};
  static const audiobookGenres = {
    'audiobook', 'audiobooks', 'audiolibro', 'audiolibros', 'spoken',
    'spoken word', 'speech',
  };
  static const artworkSizes = [96, 256, 512, 1024];

  /// JSON file holding the scan cache and audiobook state.
  final File storeFile;
  final List<String> extraRoots;
  final List<String> audiobookFolderHints;
  final Duration autoScanDebounce;
  final int metadataBatchSize;

  final MethodChannel _channel;
  final EventChannel _changes;

  final _snapshotController = StreamController<LibrarySnapshot>.broadcast();
  final _progressController =
      StreamController<LibraryScanProgress>.broadcast();
  final Map<String, Song> _songsByPath = {};
  final Map<String, Audiobook> _audiobooksByPath = {};
  final Map<String, Map<int, Uint8List>> _artworkCache = {};

  LibrarySnapshot _snapshot = const LibrarySnapshot();
  StreamSubscription<Object?>? _changeSub;
  Timer? _debounce;
  Future<void>? _scanning;
  bool _rescanQueued = false;
  bool _loaded = false;

  LibrarySnapshot get snapshot => _snapshot;
  Stream<LibrarySnapshot> get snapshots => _snapshotController.stream;
  Stream<LibraryScanProgress> get progress => _progressController.stream;
  bool get isScanning => _scanning != null;

  // ---------------------------------------------------------------- lifecycle

  /// Loads the cached library (fast startup) and starts watching for changes.
  Future<void> initialize({bool autoScan = true}) async {
    await _loadStore();
    _publish();
    if (autoScan) startAutoScan();
  }

  /// Rescans automatically (debounced) when the platform reports changes.
  void startAutoScan() {
    _changeSub ??= _changes.receiveBroadcastStream().listen((_) {
      _debounce?.cancel();
      _debounce = Timer(autoScanDebounce, () => unawaited(updateLibrary()));
    }, onError: (Object _) {});
  }

  Future<void> stopAutoScan() async {
    _debounce?.cancel();
    await _changeSub?.cancel();
    _changeSub = null;
  }

  Future<void> dispose() async {
    await stopAutoScan();
    await _snapshotController.close();
    await _progressController.close();
  }

  // ------------------------------------------------------------------ scanning

  /// "Actualizar biblioteca" button. Concurrent calls share one scan; a call
  /// made during a scan queues exactly one follow-up scan.
  Future<void> updateLibrary() {
    final running = _scanning;
    if (running != null) {
      _rescanQueued = true;
      return running;
    }
    final run = _scan().whenComplete(() {
      _scanning = null;
      if (_rescanQueued) {
        _rescanQueued = false;
        unawaited(updateLibrary());
      }
    });
    return _scanning = run;
  }

  Future<List<String>> storageRoots() async {
    final roots = <String>{...extraRoots};
    try {
      final native = await _channel.invokeListMethod<String>('storageRoots');
      roots.addAll(native ?? const []);
    } on MissingPluginException {
      // Fall through to well-known paths.
    } on PlatformException {
      // Fall through to well-known paths.
    }
    if (roots.isEmpty) {
      roots.add('/storage/emulated/0');
      final storage = Directory('/storage');
      if (await storage.exists()) {
        await for (final e in storage.list(followLinks: false)) {
          final name = e.path.split('/').last;
          if (e is Directory && name != 'emulated' && name != 'self') {
            roots.add(e.path);
          }
        }
      }
    }
    return roots.toList();
  }

  Future<void> _scan() async {
    await _loadStore();
    _progressController.add(const LibraryScanProgress(LibraryScanPhase.discovering));
    try {
      _rootsCache = await storageRoots();
      final files = await _discoverFiles(_rootsCache);
      final stale = <String>[];
      final fresh = <String, FileStat>{};
      for (final entry in files.entries) {
        final cached = _songsByPath[entry.key] ?? _bookAsSong(entry.key);
        final stat = entry.value;
        if (cached == null ||
            cached.sizeBytes != stat.size ||
            cached.modifiedAt?.millisecondsSinceEpoch !=
                stat.modified.millisecondsSinceEpoch) {
          stale.add(entry.key);
          fresh[entry.key] = stat;
        }
      }

      // Drop files that disappeared.
      _songsByPath.removeWhere((p, _) => !files.containsKey(p));
      _audiobooksByPath.removeWhere((p, _) => !files.containsKey(p));

      var done = 0;
      for (var i = 0; i < stale.length; i += metadataBatchSize) {
        final batch = stale.sublist(
            i, (i + metadataBatchSize).clamp(0, stale.length).toInt());
        final metas = await _readMetadata(batch);
        for (var j = 0; j < batch.length; j++) {
          final path = batch[j];
          final stat = fresh[path]!;
          final raw = <Object?, Object?>{
            ...?metas[j],
            'path': path,
            'size': stat.size,
            'modifiedMs': stat.modified.millisecondsSinceEpoch,
          };
          _artworkCache.remove(path);
          _ingest(Song.fromMap(raw));
          _bookModified[path] = stat.modified;
        }
        done += batch.length;
        _progressController.add(LibraryScanProgress(LibraryScanPhase.reading,
            processed: done, total: stale.length));
      }

      await _saveStore();
      _publish();
      _progressController.add(LibraryScanProgress(LibraryScanPhase.done,
          processed: done, total: stale.length));
    } catch (_) {
      _progressController.add(const LibraryScanProgress(LibraryScanPhase.failed));
      rethrow;
    }
  }

  Future<Map<String, FileStat>> _discoverFiles(List<String> roots) async {
    final found = <String, FileStat>{};
    final seen = <String>{};
    for (final root in roots) {
      final dir = Directory(root);
      if (!await dir.exists()) continue;
      try {
        await for (final e
            in dir.list(recursive: true, followLinks: false)) {
          if (e is! File) continue;
          final name = e.path.split('/').last;
          // Skip hidden files and folders containing a .nomedia marker below.
          if (name.startsWith('.') || e.path.contains('/.')) continue;
          if (!_isAudio(name) || !seen.add(e.path)) continue;
          found[e.path] = await e.stat();
        }
      } on FileSystemException {
        // Unreadable subtree (permissions); keep what was found.
      }
    }
    return _withoutNoMedia(found);
  }

  Map<String, FileStat> _withoutNoMedia(Map<String, FileStat> files) {
    final blocked = <String>{};
    final checked = <String, bool>{};
    bool hasNoMedia(String dir) => checked.putIfAbsent(
        dir, () => File('$dir/.nomedia').existsSync());
    for (final path in files.keys) {
      var dir = path.substring(0, path.lastIndexOf('/'));
      while (dir.length > 1) {
        if (hasNoMedia(dir)) {
          blocked.add(path);
          break;
        }
        final i = dir.lastIndexOf('/');
        if (i <= 0) break;
        dir = dir.substring(0, i);
      }
    }
    return Map.fromEntries(
        files.entries.where((e) => !blocked.contains(e.key)));
  }

  bool _isAudio(String fileName) {
    final dot = fileName.lastIndexOf('.');
    if (dot < 0) return false;
    final ext = fileName.substring(dot + 1).toLowerCase();
    return audioExtensions.contains(ext) || audiobookExtensions.contains(ext);
  }

  Future<List<Map<Object?, Object?>?>> _readMetadata(
      List<String> paths) async {
    try {
      final result = await _channel
          .invokeListMethod<Object?>('readMetadata', {'paths': paths});
      if (result != null && result.length == paths.length) {
        return result
            .map((e) => e is Map ? Map<Object?, Object?>.from(e) : null)
            .toList();
      }
    } on MissingPluginException {
      // Metadata falls back to file names.
    } on PlatformException {
      // A failing batch must not abort the whole scan.
    }
    return List.filled(paths.length, null);
  }

  void _ingest(Song song) {
    if (_isAudiobook(song)) {
      final previous = _audiobooksByPath[song.path];
      final book = Audiobook.fromSong(song);
      _audiobooksByPath[song.path] = previous == null
          ? book
          : book.copyWith(
              speed: previous.speed,
              pitch: previous.pitch,
              resumePosition: previous.resumePosition,
              lastPlayedAt: previous.lastPlayedAt,
              finished: previous.finished,
            );
      _songsByPath.remove(song.path);
    } else {
      _songsByPath[song.path] = song;
      _audiobooksByPath.remove(song.path);
    }
  }

  bool _isAudiobook(Song s) {
    final ext = s.path.split('.').last.toLowerCase();
    if (audiobookExtensions.contains(ext)) return true;
    if (audiobookGenres.contains(s.genre?.toLowerCase())) return true;
    final lower = s.path.toLowerCase();
    return audiobookFolderHints.any((h) => lower.contains('/$h/'));
  }

  // Audiobooks keep no Song entry; rebuild just enough for change detection.
  Song? _bookAsSong(String path) {
    final book = _audiobooksByPath[path];
    if (book == null) return null;
    return Song(
      id: book.id,
      path: path,
      title: book.title,
      artist: book.author ?? '',
      sizeBytes: book.sizeBytes,
      modifiedAt: _bookModified[path],
    );
  }

  final Map<String, DateTime?> _bookModified = {};

  // ------------------------------------------------------------------ artwork

  /// Embedded cover at several sizes (see [artworkSizes]); cached in memory.
  Future<List<ArtworkVariant>> artworkFor(String path,
      {List<int> sizes = artworkSizes}) async {
    var cached = _artworkCache[path];
    if (cached == null || !sizes.every(cached.containsKey)) {
      try {
        final raw = await _channel.invokeMapMethod<int, Uint8List>(
            'readArtwork', {'path': path, 'sizes': sizes});
        cached = {...?cached, ...?raw};
        _artworkCache[path] = cached;
      } on MissingPluginException {
        return const [];
      } on PlatformException {
        return const [];
      }
    }
    return [
      for (final s in sizes)
        if (cached[s] != null) ArtworkVariant(size: s, bytes: cached[s]!),
    ];
  }

  // ---------------------------------------------------------------- file mode

  /// Lists [directory] as the file system would: sub-folders (containing
  /// music) first, then songs. Pass null for the storage roots.
  List<FileEntry> browse([String? directory]) {
    if (directory == null) {
      return [
        for (final root in _rootsCache)
          FileEntry(path: root, name: _folderName(root)),
      ];
    }
    final base = directory.endsWith('/') ? directory : '$directory/';
    final folders = <String>{};
    final songs = <Song>[];
    for (final s in _snapshot.songs) {
      if (!s.path.startsWith(base)) continue;
      final rest = s.path.substring(base.length);
      final slash = rest.indexOf('/');
      if (slash < 0) {
        songs.add(s);
      } else {
        folders.add('$base${rest.substring(0, slash)}');
      }
    }
    final sortedFolders = folders.toList()
      ..sort((a, b) => a.toLowerCase().compareTo(b.toLowerCase()));
    songs.sort((a, b) =>
        a.path.toLowerCase().compareTo(b.path.toLowerCase()));
    return [
      for (final f in sortedFolders) FileEntry(path: f, name: _folderName(f)),
      for (final s in songs)
        FileEntry(path: s.path, name: s.path.split('/').last, song: s),
    ];
  }

  List<String> _rootsCache = const [];

  /// Resolves and remembers the storage roots for [browse].
  Future<List<FileEntry>> browseRoots() async {
    _rootsCache = await storageRoots();
    return browse();
  }

  String _folderName(String path) => path.split('/').where((p) => p.isNotEmpty).last;

  // -------------------------------------------------------------- audiobooks

  Audiobook? audiobook(String id) {
    for (final b in _audiobooksByPath.values) {
      if (b.id == id) return b;
    }
    return null;
  }

  Future<void> saveAudiobookState(
    String id, {
    double? speed,
    double? pitch,
    Duration? resumePosition,
    bool? finished,
  }) async {
    final book = audiobook(id);
    if (book == null) return;
    _audiobooksByPath[book.path] = book.copyWith(
      speed: speed,
      pitch: pitch,
      resumePosition: resumePosition,
      finished: finished,
      lastPlayedAt: DateTime.now(),
    );
    await _saveStore();
    _publish();
  }

  // --------------------------------------------------------------- grouping

  void _publish() {
    _snapshot = _group(
        _songsByPath.values.toList(), _audiobooksByPath.values.toList());
    if (!_snapshotController.isClosed) _snapshotController.add(_snapshot);
  }

  static int _byName(String a, String b) =>
      a.toLowerCase().compareTo(b.toLowerCase());

  static LibrarySnapshot _group(List<Song> songs, List<Audiobook> books) {
    songs.sort((a, b) => _byName(a.title, b.title));

    final albumMap = <String, List<Song>>{};
    for (final s in songs) {
      final title = s.album;
      if (title == null) continue;
      albumMap.putIfAbsent('${s.displayAlbumArtist}\u0000$title'.toLowerCase(),
          () => []).add(s);
    }
    final albums = <Album>[];
    albumMap.forEach((key, list) {
      list.sort((a, b) {
        final d = (a.discNumber ?? 1).compareTo(b.discNumber ?? 1);
        if (d != 0) return d;
        final t = (a.trackNumber ?? 1 << 30).compareTo(b.trackNumber ?? 1 << 30);
        return t != 0 ? t : _byName(a.title, b.title);
      });
      albums.add(Album(
        id: key,
        title: list.first.album!,
        artist: list.first.displayAlbumArtist,
        year: list.map((s) => s.year).whereType<int>().fold<int?>(
            null, (min, y) => min == null || y < min ? y : min),
        songs: list,
      ));
    });
    albums.sort((a, b) => _byName(a.title, b.title));

    final artistSongs = <String, List<Song>>{};
    for (final s in songs) {
      final names = {s.shownArtist, ...s.albumArtists};
      for (final n in names) {
        artistSongs.putIfAbsent(n, () => []).add(s);
      }
    }
    final artists = [
      for (final e in artistSongs.entries)
        Artist(
          id: e.key.toLowerCase(),
          name: e.key,
          songs: e.value,
          albums: albums
              .where((a) => a.songs.any((s) => e.value.contains(s)))
              .toList(),
        ),
    ]..sort((a, b) => _byName(a.name, b.name));

    final genreMap = <String, List<Song>>{};
    final composerMap = <String, List<Song>>{};
    for (final s in songs) {
      if (s.genre != null) genreMap.putIfAbsent(s.genre!, () => []).add(s);
      if (s.composer != null) {
        composerMap.putIfAbsent(s.composer!, () => []).add(s);
      }
    }
    final genres = [
      for (final e in genreMap.entries) Genre(name: e.key, songs: e.value),
    ]..sort((a, b) => _byName(a.name, b.name));
    final composers = [
      for (final e in composerMap.entries)
        Composer(name: e.key, songs: e.value),
    ]..sort((a, b) => _byName(a.name, b.name));

    books.sort((a, b) => _byName(a.title, b.title));
    return LibrarySnapshot(
      songs: List.unmodifiable(songs),
      albums: List.unmodifiable(albums),
      artists: List.unmodifiable(artists),
      genres: List.unmodifiable(genres),
      composers: List.unmodifiable(composers),
      audiobooks: List.unmodifiable(books),
    );
  }

  // ------------------------------------------------------------ persistence

  Future<void> _loadStore() async {
    if (_loaded) return;
    _loaded = true;
    try {
      if (!await storeFile.exists()) return;
      final json = jsonDecode(await storeFile.readAsString());
      if (json is! Map) return;
      for (final m in (json['songs'] as List? ?? const [])) {
        _ingestCached(Song.fromMap(Map<Object?, Object?>.from(m as Map)));
      }
      for (final m in (json['audiobooks'] as List? ?? const [])) {
        final map = Map<String, Object?>.from(m as Map);
        final path = map['path'] as String;
        _audiobooksByPath[path] = Audiobook(
          id: map['id'] as String,
          path: path,
          title: map['title'] as String,
          author: map['author'] as String?,
          narrator: map['narrator'] as String?,
          duration: Duration(milliseconds: map['durationMs'] as int? ?? 0),
          sizeBytes: map['size'] as int? ?? 0,
          speed: (map['speed'] as num? ?? 1).toDouble(),
          pitch: (map['pitch'] as num? ?? 1).toDouble(),
          resumePosition:
              Duration(milliseconds: map['resumeMs'] as int? ?? 0),
          lastPlayedAt: map['lastPlayedMs'] == null
              ? null
              : DateTime.fromMillisecondsSinceEpoch(map['lastPlayedMs'] as int),
          finished: map['finished'] == true,
        );
        _bookModified[path] = map['modifiedMs'] == null
            ? null
            : DateTime.fromMillisecondsSinceEpoch(map['modifiedMs'] as int);
      }
    } catch (_) {
      // Corrupt cache: rebuild it with the next scan.
      _songsByPath.clear();
      _audiobooksByPath.clear();
    }
  }

  void _ingestCached(Song s) => _songsByPath[s.path] = s;

  Future<void> _saveStore() async {
    final books = [
      for (final b in _audiobooksByPath.values)
        {
          'id': b.id,
          'path': b.path,
          'title': b.title,
          'author': b.author,
          'narrator': b.narrator,
          'durationMs': b.duration.inMilliseconds,
          'size': b.sizeBytes,
          'speed': b.speed,
          'pitch': b.pitch,
          'resumeMs': b.resumePosition.inMilliseconds,
          'lastPlayedMs': b.lastPlayedAt?.millisecondsSinceEpoch,
          'finished': b.finished,
          'modifiedMs': _bookModified[b.path]?.millisecondsSinceEpoch,
        },
    ];
    final data = jsonEncode({
      'songs': [for (final s in _songsByPath.values) s.toMap()],
      'audiobooks': books,
    });
    await storeFile.parent.create(recursive: true);
    final tmp = File('${storeFile.path}.tmp');
    await tmp.writeAsString(data, flush: true);
    await tmp.rename(storeFile.path);
  }
}
