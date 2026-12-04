class MusicTrack {
  const MusicTrack({required this.uri, required this.title, this.artist = 'Artista desconocido', this.album = 'Álbum desconocido', this.durationMs = 0, this.format = '', this.artworkPath});
  final String uri, title, artist, album, format;
  final int durationMs;
  final String? artworkPath;
  MusicTrack copyWithArtwork(String? path) => MusicTrack(uri: uri, title: title, artist: artist, album: album, durationMs: durationMs, format: format, artworkPath: path);
  factory MusicTrack.fromMap(Map<Object?, Object?> m) => MusicTrack(
    uri: m['uri'] as String? ?? '', title: m['title'] as String? ?? 'Sin título',
    artist: m['artist'] as String? ?? 'Artista desconocido', album: m['album'] as String? ?? 'Álbum desconocido',
    durationMs: m['durationMs'] as int? ?? 0, format: m['format'] as String? ?? '',
  );
}
