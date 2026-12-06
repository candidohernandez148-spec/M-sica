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

  test('playback queue preserves every track beyond 1000', () {
    final tracks = List.generate(2500, track);
    final result = limitPlaybackQueue(tracks, 2100);

    expect(result.items, hasLength(2500));
    expect(result.index, 2100);
    expect(result.items.first.uri, 'content://music/0.flac');
    expect(result.items[2100].uri, 'content://music/2100.flac');
    expect(result.items.last.uri, 'content://music/2499.flac');
  });

  test('playback queue clamps an invalid selected index without truncating', () {
    final tracks = List.generate(1300, track);
    final result = limitPlaybackQueue(tracks, 5000);

    expect(result.items, hasLength(1300));
    expect(result.index, 1299);
  });

  test('duplicate queue entries are removed while preserving the selected track', () {
    final first = track(1);
    final second = track(2);
    final duplicate = track(1);
    final result = deduplicatePlaybackQueue(
      [first, second, duplicate, track(3)],
      2,
    );

    expect(result.items.map((item) => item.uri).toList(), [
      first.uri,
      second.uri,
      track(3).uri,
    ]);
    expect(result.index, 0);
  });

  test('empty and invalid-URI tracks do not enter the playback queue', () {
    final result = deduplicatePlaybackQueue(
      [track(1), const MusicTrack(uri: '', title: 'Invalid'), track(2)],
      1,
    );

    expect(result.items.map((item) => item.uri).toList(), [
      track(1).uri,
      track(2).uri,
    ]);
    expect(result.index, 1);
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
