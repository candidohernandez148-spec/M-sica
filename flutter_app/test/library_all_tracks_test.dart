import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:musica/src/models/track.dart';
import 'package:musica/src/screens/library_screen.dart';

void main() {
  group('Biblioteca completa', () {
    testWidgets('muestra las canciones de la biblioteca local', (tester) async {
      const first = MusicTrack(uri: 'content://library/one', title: 'Primera canción');
      const second = MusicTrack(uri: 'content://library/two', title: 'Segunda canción');
      List<MusicTrack>? receivedQueue;
      await tester.pumpWidget(MaterialApp(
        home: Scaffold(
          body: LibraryScreen(
            tracks: const [first, second],
            favorites: const <String>{},
            initialFilter: 'Todo',
            playlists: const <String, List<String>>{},
            onPlay: (_) {},
            onChooseFolder: () {},
            onFavorite: (_) {},
            onCreatePlaylist: (_) {},
            onAddToPlaylist: (_, __) {},
            onPlayPlaylist: (queue) => receivedQueue = queue,
            onLoadArtwork: (_) async => null,
          ),
        ),
      ));

      expect(find.text('2 canciones · Local'), findsOneWidget);
      expect(find.text('Primera canción'), findsOneWidget);
      expect(find.text('Segunda canción'), findsOneWidget);
      await tester.tap(find.byTooltip('Reproducir canciones visibles'));
      expect(receivedQueue?.map((track) => track.uri), [first.uri, second.uri]);
    });
  });
}
