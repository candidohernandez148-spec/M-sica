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
    final secondRow = find.byKey(const ValueKey('queue-track-content://track/2'));
    await tester.ensureVisible(secondRow);
    await tester.pumpAndSettle();
    await tester.tap(secondRow);
    expect(selectedIndex, 1);
  });

  testWidgets('la cola permite mover y quitar canciones sin tocar la pista activa', (tester) async {
    const first = MusicTrack(uri: 'content://track/a', title: 'Activa', artist: 'Artista');
    const second = MusicTrack(uri: 'content://track/b', title: 'Segunda', artist: 'Artista');
    const third = MusicTrack(uri: 'content://track/c', title: 'Tercera', artist: 'Artista');
    int? moveFrom;
    int? moveTo;
    int? removed;
    await tester.pumpWidget(MaterialApp(home: NowPlayingScreen(
      track: first,
      queue: const [first, second, third],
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
      onPlayQueueItem: (_) {},
      onMoveQueueItem: (from, to) { moveFrom = from; moveTo = to; },
      onRemoveQueueItem: (index) => removed = index,
    )));

    final secondRow = find.byKey(const ValueKey('queue-track-content://track/b'));
    await tester.ensureVisible(secondRow);
    await tester.pumpAndSettle();
    await tester.tap(find.descendant(of: secondRow, matching: find.byTooltip('Opciones de cola')));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Mover abajo'));
    expect(moveFrom, 1);
    expect(moveTo, 2);

    await tester.ensureVisible(secondRow);
    await tester.pumpAndSettle();
    await tester.tap(find.descendant(of: secondRow, matching: find.byTooltip('Opciones de cola')));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Quitar de la cola'));
    expect(removed, 1);
  });
}
