import 'dart:convert';

Map<String, String> _readTags(Object? value) {
  try {
    final decoded = value is String ? jsonDecode(value) : value;
    if (decoded is Map) return decoded.map((key, item) => MapEntry(key.toString(), item.toString()));
  } catch (_) {}
  return const <String, String>{};
}

int _readInt(Object? value) {
  if (value is int) return value;
  if (value is num) return value.toInt();
  if (value is String) return int.tryParse(value.trim()) ?? 0;
  return 0;
}

class MusicTrack {
  const MusicTrack({required this.uri, required this.title, this.artist = 'Artista desconocido',
    this.album = 'Álbum desconocido', this.durationMs = 0, this.format = '',
    this.year = '', this.genre = '', this.albumArtist = '', this.trackNumber = 0, this.artworkPath,
    this.isrc = '', this.composer = '', this.lyricist = '', this.lyrics = '', this.comment = '',
    this.publisher = '', this.copyright = '', this.trackTotal = '', this.discNumber = '',
    this.discTotal = '', this.bpm = '', this.label = '', this.catalogNumber = '', this.barcode = '',
    this.tags = const <String, String>{}, this.sizeBytes = 0,
    this.lastModifiedMs = 0, this.needsRust = false});
  final String uri, title, artist, album, format, year, genre, albumArtist;
  final String isrc, composer, lyricist, lyrics, comment, publisher, copyright;
  final String trackTotal, discNumber, discTotal, bpm, label, catalogNumber, barcode;
  final Map<String, String> tags;
  final int durationMs, trackNumber, sizeBytes, lastModifiedMs;
  final bool needsRust;
  final String? artworkPath;
  MusicTrack copyWithArtwork(String? path) => MusicTrack(uri: uri, title: title, artist: artist,
    album: album, durationMs: durationMs, format: format, year: year, genre: genre,
    albumArtist: albumArtist, trackNumber: trackNumber, artworkPath: path,
    isrc: isrc, composer: composer, lyricist: lyricist, lyrics: lyrics, comment: comment,
    publisher: publisher, copyright: copyright, trackTotal: trackTotal, discNumber: discNumber,
    discTotal: discTotal, bpm: bpm, label: label, catalogNumber: catalogNumber, barcode: barcode, tags: tags,
    sizeBytes: sizeBytes, lastModifiedMs: lastModifiedMs, needsRust: needsRust);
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
    isrc: m['isrc'] as String? ?? '', composer: m['composer'] as String? ?? '',
    lyricist: m['lyricist'] as String? ?? '', lyrics: m['lyrics'] as String? ?? '',
    comment: m['comment'] as String? ?? '', publisher: m['publisher'] as String? ?? '',
    copyright: m['copyright'] as String? ?? '', trackTotal: (m['trackTotal'] ?? m['track_total']) as String? ?? '',
    discNumber: (m['discNumber'] ?? m['disc_number']) as String? ?? '', discTotal: (m['discTotal'] ?? m['disc_total']) as String? ?? '',
    bpm: m['bpm'] as String? ?? '', label: m['label'] as String? ?? '',
    catalogNumber: (m['catalogNumber'] ?? m['catalog_number']) as String? ?? '', barcode: m['barcode'] as String? ?? '',
    tags: _readTags(m['tags'] ?? m['tags_json']),
    sizeBytes: _readInt(m['sizeBytes'] ?? m['size'] ?? m['sourceSizeBytes']),
    lastModifiedMs: _readInt(m['lastModifiedMs'] ?? m['last_modified'] ?? m['lastModified'] ?? m['sourceModifiedAt']),
    needsRust: m['needsRust'] == true || m['needs_rust'] == 1 ||
        m['metadataNeedsRust'] == true,
  );
}
