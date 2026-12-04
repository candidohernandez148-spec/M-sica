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
}
