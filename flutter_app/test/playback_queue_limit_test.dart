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

  test('a track already in the queue is detected by its file URI', () {
    final queued = track(12);
    final queue = <MusicTrack>[track(1), queued, track(3)];

    expect(playbackQueueIndexOf(queue, queued), 1);
    expect(playbackQueueIndexOf(queue, track(12)), 1);
    expect(playbackQueueIndexOf(queue, track(99)), -1);
  });

  test('different files with identical metadata remain distinct tracks', () {
    final first = track(1);
    final second = MusicTrack(
      uri: 'content://sdcard/another-copy.flac',
      title: first.title,
      artist: first.artist,
      album: first.album,
    );

    expect(playbackQueueIndexOf(<MusicTrack>[first], second), -1);
  });

  test('empty playback queue remains empty', () {
    final result = limitPlaybackQueue(const <MusicTrack>[], 0);
    expect(result.items, isEmpty);
    expect(result.index, 0);
  });
}
