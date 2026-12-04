import 'package:flutter_test/flutter_test.dart';
import 'package:musica/src/models/track.dart';

void main() {
  test('MusicTrack parses numeric metadata from Android cache', () {
    final track = MusicTrack.fromMap({
      'uri': 'content://music/track.flac',
      'title': 'Prueba',
      'durationMs': 245000,
      'trackNumber': 7,
    });

    expect(track.durationMs, 245000);
    expect(track.trackNumber, 7);
  });

  test('MusicTrack tolerates numeric metadata serialized as strings', () {
    final track = MusicTrack.fromMap({
      'uri': 'content://music/track.flac',
      'durationMs': '245000',
      'trackNumber': '7',
    });

    expect(track.durationMs, 245000);
    expect(track.trackNumber, 7);
  });
  test('MusicTrack preserves ISRC, synchronized lyrics and extended tags', () {
    final track = MusicTrack.fromMap({
      'uri': 'content://music/track.flac',
      'isrc': 'USRC17607839',
      'lyrics': '[00:01.00]Primera línea\\n[00:03.50]Segunda línea',
      'composer': 'Compositor',
      'lyricist': 'Letrista',
      'track_total': '12',
      'disc_number': '2',
      'disc_total': '3',
      'bpm': '124',
      'catalog_number': 'CAT-001',
      'barcode': '7501234567890',
      'tags_json': '{"ISRC":"USRC17607839","MOOD":"Calm","KEY":"Am"}',
    });

    expect(track.isrc, 'USRC17607839');
    expect(track.lyrics, contains('[00:03.50]'));
    expect(track.composer, 'Compositor');
    expect(track.lyricist, 'Letrista');
    expect(track.trackTotal, '12');
    expect(track.discNumber, '2');
    expect(track.discTotal, '3');
    expect(track.bpm, '124');
    expect(track.catalogNumber, 'CAT-001');
    expect(track.barcode, '7501234567890');
    expect(track.tags['MOOD'], 'Calm');
    expect(track.tags['KEY'], 'Am');
  });

  test('copyWithArtwork keeps embedded metadata intact', () {
    final track = MusicTrack.fromMap({
      'uri': 'content://music/track.flac',
      'isrc': 'USRC17607839',
      'lyrics': '[00:01.00]Línea sincronizada',
      'tags': {'ISRC': 'USRC17607839', 'BPM': '120'},
    }).copyWithArtwork('/cache/cover.jpg');

    expect(track.artworkPath, '/cache/cover.jpg');
    expect(track.isrc, 'USRC17607839');
    expect(track.lyrics, '[00:01.00]Línea sincronizada');
    expect(track.tags['BPM'], '120');
  });

}
