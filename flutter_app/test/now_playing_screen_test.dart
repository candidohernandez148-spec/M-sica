import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:musica/src/models/track.dart';
import 'package:musica/src/screens/now_playing_screen.dart';

void main() {
  testWidgets('la cola muestra las pistas y permite seleccionar otra', (tester) async {
    const first = MusicTrack(uri: 'content://track/1', title: 'Primera', artist: 'Artista');
    const second = MusicTrack(uri: 'content://track/2', title: 'Segunda', artist: 'Artista');
    int? selectedIndex;
    await tester.pumpWidget(MaterialApp(home: NowPlayingScreen(
      track: first,
      queue: const [first, second],
      positionMs: 0,
      isPaused: false,
      onToggle: () {},
      onPrevious: () {},
      onNext: () {},
      onSeek: (_) {},
      onLyrics: () {},
      onFavorite: () {},
      isFavorite: false,
      shuffleEnabled: false,
      repeatMode: 0,
      onShuffle: () {},
      onRepeat: (_) {},
      onPlayQueueItem: (index) => selectedIndex = index,
    )));
    await tester.scrollUntilVisible(find.text('Segunda'), 300);
    await tester.tap(find.text('Segunda'));
    expect(selectedIndex, 1);
  });
}
