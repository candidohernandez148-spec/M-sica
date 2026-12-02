import 'dart:typed_data';

int? _asInt(Object? v) {
  if (v is int) return v;
  if (v is num) return v.toInt();
  if (v is String) {
    // Handles "3/12" style track/disc values.
    return int.tryParse(v.split('/').first.trim());
  }
  return null;
}

String? _asString(Object? v) {
  final s = v?.toString().trim();
  return (s == null || s.isEmpty) ? null : s;
}

DateTime? _asDate(Object? v) {
  if (v == null) return null;
  if (v is int) return DateTime.fromMillisecondsSinceEpoch(v, isUtc: true);
  final s = v.toString().trim();
  if (s.isEmpty) return null;
  final full = DateTime.tryParse(s);
  if (full != null) return full;
  final year = int.tryParse(s.length >= 4 ? s.substring(0, 4) : s);
  return year == null ? null : DateTime.utc(year);
}

/// Embedded cover art at a requested size (square, in pixels).
class ArtworkVariant {
  const ArtworkVariant({required this.size, required this.bytes});

  final int size;
  final Uint8List bytes;
}

class Song {
  const Song({
    required this.id,
    required this.path,
    required this.title,
    required this.artist,
    this.displayArtist,
    this.albumArtists = const [],
    this.composer,
    this.album,
    this.year,
    this.trackNumber,
    this.discNumber,
    this.genre,
    this.originalReleaseDate,
    this.duration = Duration.zero,
    this.sizeBytes = 0,
    this.modifiedAt,
    this.mimeType,
    this.hasEmbeddedArtwork = false,
  });

  final String id;
  final String path;
  final String title;
  final String artist;

  /// Artist string as it should be shown (e.g. "A feat. B").
  final String? displayArtist;

  /// Album artists, used to group albums (e.g. "Various Artists").
  final List<String> albumArtists;
  final String? composer;
  final String? album;
  final int? year;
  final int? trackNumber;
  final int? discNumber;
  final String? genre;
  final DateTime? originalReleaseDate;
  final Duration duration;
  final int sizeBytes;
  final DateTime? modifiedAt;
  final String? mimeType;
  final bool hasEmbeddedArtwork;

  String get shownArtist => displayArtist ?? artist;

  String get displayAlbumArtist =>
      albumArtists.isNotEmpty ? albumArtists.join(', ') : shownArtist;

  String get folder {
    final i = path.lastIndexOf('/');
    return i <= 0 ? '/' : path.substring(0, i);
  }

  factory Song.fromMap(Map<Object?, Object?> m) {
    final path = _asString(m['path']) ?? '';
    final fileName = path.split('/').last;
    final dot = fileName.lastIndexOf('.');
    final fallbackTitle = dot > 0 ? fileName.substring(0, dot) : fileName;
    final rawAlbumArtists = m['albumArtists'] ?? m['albumArtist'];
    final albumArtists = rawAlbumArtists is Iterable
        ? rawAlbumArtists.map(_asString).whereType<String>().toList()
        : [if (_asString(rawAlbumArtists) != null) _asString(rawAlbumArtists)!];
    final artist = _asString(m['artist']) ?? 'Artista desconocido';
    final releaseDate = _asDate(m['originalReleaseDate']);
    return Song(
      id: _asString(m['id']) ?? path,
      path: path,
      title: _asString(m['title']) ?? fallbackTitle,
      artist: artist,
      displayArtist: _asString(m['displayArtist']),
      albumArtists: albumArtists,
      composer: _asString(m['composer']),
      album: _asString(m['album']),
      year: _asInt(m['year']) ?? releaseDate?.year,
      trackNumber: _asInt(m['track']),
      discNumber: _asInt(m['disc']),
      genre: _asString(m['genre']),
      originalReleaseDate: releaseDate,
      duration: Duration(milliseconds: _asInt(m['durationMs']) ?? 0),
      sizeBytes: _asInt(m['size']) ?? 0,
      modifiedAt: _asInt(m['modifiedMs']) == null
          ? null
          : DateTime.fromMillisecondsSinceEpoch(_asInt(m['modifiedMs'])!),
      mimeType: _asString(m['mimeType']),
      hasEmbeddedArtwork: m['hasArtwork'] == true,
    );
  }

  Map<String, Object?> toMap() => {
        'id': id,
        'path': path,
        'title': title,
        'artist': artist,
        'displayArtist': displayArtist,
        'albumArtists': albumArtists,
        'composer': composer,
        'album': album,
        'year': year,
        'track': trackNumber,
        'disc': discNumber,
        'genre': genre,
        'originalReleaseDate': originalReleaseDate?.toIso8601String(),
        'durationMs': duration.inMilliseconds,
        'size': sizeBytes,
        'modifiedMs': modifiedAt?.millisecondsSinceEpoch,
        'mimeType': mimeType,
        'hasArtwork': hasEmbeddedArtwork,
      };
}

class Album {
  const Album({
    required this.id,
    required this.title,
    required this.artist,
    required this.songs,
    this.year,
  });

  final String id;
  final String title;
  final String artist;
  final int? year;

  /// Sorted by disc then track.
  final List<Song> songs;

  Duration get duration =>
      songs.fold(Duration.zero, (sum, s) => sum + s.duration);
  int get discCount =>
      songs.map((s) => s.discNumber ?? 1).toSet().length;
}

class Artist {
  const Artist({
    required this.id,
    required this.name,
    required this.songs,
    required this.albums,
  });

  final String id;
  final String name;
  final List<Song> songs;
  final List<Album> albums;
}

class Genre {
  const Genre({required this.name, required this.songs});

  final String name;
  final List<Song> songs;
}

/// Composer grouping, mainly for classical music.
class Composer {
  const Composer({required this.name, required this.songs});

  final String name;
  final List<Song> songs;
}

class Audiobook {
  const Audiobook({
    required this.id,
    required this.path,
    required this.title,
    this.author,
    this.narrator,
    this.duration = Duration.zero,
    this.sizeBytes = 0,
    this.speed = 1.0,
    this.pitch = 1.0,
    this.resumePosition = Duration.zero,
    this.lastPlayedAt,
    this.finished = false,
  });

  final String id;
  final String path;
  final String title;
  final String? author;
  final String? narrator;
  final Duration duration;
  final int sizeBytes;

  /// Playback speed (0.5..3.0).
  final double speed;

  /// Pitch multiplier (0.5..2.0).
  final double pitch;

  /// Last saved position, used to resume playback.
  final Duration resumePosition;
  final DateTime? lastPlayedAt;
  final bool finished;

  double get progress => duration.inMilliseconds == 0
      ? 0
      : (resumePosition.inMilliseconds / duration.inMilliseconds)
          .clamp(0.0, 1.0)
          .toDouble();

  Audiobook copyWith({
    double? speed,
    double? pitch,
    Duration? resumePosition,
    DateTime? lastPlayedAt,
    bool? finished,
  }) =>
      Audiobook(
        id: id,
        path: path,
        title: title,
        author: author,
        narrator: narrator,
        duration: duration,
        sizeBytes: sizeBytes,
        speed: (speed ?? this.speed).clamp(0.5, 3.0).toDouble(),
        pitch: (pitch ?? this.pitch).clamp(0.5, 2.0).toDouble(),
        resumePosition: resumePosition ?? this.resumePosition,
        lastPlayedAt: lastPlayedAt ?? this.lastPlayedAt,
        finished: finished ?? this.finished,
      );

  factory Audiobook.fromSong(Song s) => Audiobook(
        id: s.id,
        path: s.path,
        title: s.album ?? s.title,
        author: s.albumArtists.isNotEmpty ? s.albumArtists.first : s.artist,
        narrator: s.composer,
        duration: s.duration,
        sizeBytes: s.sizeBytes,
      );
}

/// Entry shown in file mode (folder navigation).
class FileEntry {
  const FileEntry({required this.path, required this.name, this.song});

  final String path;
  final String name;

  /// Null for directories.
  final Song? song;

  bool get isDirectory => song == null;
}

enum LibraryScanPhase { idle, discovering, reading, done, failed }

class LibraryScanProgress {
  const LibraryScanProgress(this.phase, {this.processed = 0, this.total = 0});

  final LibraryScanPhase phase;
  final int processed;
  final int total;
}

/// Immutable snapshot of the grouped library.
class LibrarySnapshot {
  const LibrarySnapshot({
    this.songs = const [],
    this.albums = const [],
    this.artists = const [],
    this.genres = const [],
    this.composers = const [],
    this.audiobooks = const [],
  });

  final List<Song> songs;
  final List<Album> albums;
  final List<Artist> artists;
  final List<Genre> genres;
  final List<Composer> composers;
  final List<Audiobook> audiobooks;
}
