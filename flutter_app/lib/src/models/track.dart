int _readInt(Object? value) {
  if (value is int) return value;
  if (value is num) return value.toInt();
  if (value is String) return int.tryParse(value.trim()) ?? 0;
  return 0;
}

class MusicTrack {
  const MusicTrack({required this.uri, required this.title, this.artist = 'Artista desconocido',
    this.album = 'Álbum desconocido', this.durationMs = 0, this.format = '',
    this.year = '', this.genre = '', this.albumArtist = '', this.trackNumber = 0, this.artworkPath});
  final String uri, title, artist, album, format, year, genre, albumArtist;
  final int durationMs, trackNumber;
  final String? artworkPath;
  MusicTrack copyWithArtwork(String? path) => MusicTrack(uri: uri, title: title, artist: artist,
    album: album, durationMs: durationMs, format: format, year: year, genre: genre,
    albumArtist: albumArtist, trackNumber: trackNumber, artworkPath: path);
  factory MusicTrack.fromMap(Map<Object?, Object?> m) => MusicTrack(
    uri: m['uri'] as String? ?? '', title: m['title'] as String? ?? 'Sin título',
    artist: m['artist'] as String? ?? 'Artista desconocido',
    album: m['album'] as String? ?? 'Álbum desconocido',
    durationMs: _readInt(m['durationMs'] ?? m['duration_ms']),
    format: m['format'] as String? ?? '', year: m['year'] as String? ?? '',
    genre: m['genre'] as String? ?? '',
    albumArtist: (m['albumArtist'] ?? m['album_artist']) as String? ?? '',
    trackNumber: _readInt(m['trackNumber'] ?? m['track_number']),
    artworkPath: (m['artworkPath'] ?? m['artwork_path']) as String?,
  );
}
