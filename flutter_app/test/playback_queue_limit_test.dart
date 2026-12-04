import 'package:flutter_test/flutter_test.dart';
import 'package:musica/src/models/track.dart';
import 'package:musica/src/music_app.dart';

void main() {
  MusicTrack track(int index) => MusicTrack(
        uri: 'content://music/$index.flac',
        title: 'Track $index',
        artist: 'Artist',
        album: 'Album',
      );

  test('playback queue accepts exactly 1000 tracks', () {
    final tracks = List.generate(1000, track);
    final result = limitPlaybackQueue(tracks, 999);

    expect(result.items, hasLength(1000));
    expect(result.index, 999);
    expect(result.items.last.uri, 'content://music/999.flac');
  });

  test('playback queue caps larger libraries at 1000 and keeps selection', () {
    final tracks = List.generate(1300, track);

    final firstWindow = limitPlaybackQueue(tracks, 42);
    expect(firstWindow.items, hasLength(1000));
    expect(firstWindow.index, 42);
    expect(firstWindow.items.first.uri, 'content://music/0.flac');

    final laterSelection = limitPlaybackQueue(tracks, 1200);
    expect(laterSelection.items, hasLength(1000));
    expect(laterSelection.index, 900);
    expect(laterSelection.items.first.uri, 'content://music/300.flac');
    expect(laterSelection.items[900].uri, 'content://music/1200.flac');
    expect(laterSelection.items.last.uri, 'content://music/1299.flac');
  });

  test('empty playback queue remains empty', () {
    final result = limitPlaybackQueue(const <MusicTrack>[], 0);
    expect(result.items, isEmpty);
    expect(result.index, 0);
  });
}
