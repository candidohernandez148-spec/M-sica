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
      await tester.tap(find.byTooltip('Reproducir toda la biblioteca'));
      expect(receivedQueue?.map((track) => track.uri), [first.uri, second.uri]);
    });

    testWidgets('reproduce todos los FLAC aunque la lista solo muestre la primera página', (tester) async {
      final tracks = List<MusicTrack>.generate(
        205,
        (index) => MusicTrack(
          uri: 'content://library/$index',
          title: 'Canción $index',
          format: 'flac',
        ),
      );
      List<MusicTrack>? receivedQueue;
      await tester.pumpWidget(MaterialApp(
        home: Scaffold(
          body: LibraryScreen(
            tracks: tracks,
            favorites: const <String>{},
            initialFilter: 'FLAC',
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

      expect(find.text('205 canciones · FLAC'), findsOneWidget);
      await tester.tap(find.byTooltip('Reproducir todos los FLAC'));
      expect(receivedQueue, hasLength(205));
      expect(receivedQueue!.first.uri, 'content://library/0');
      expect(receivedQueue!.last.uri, 'content://library/204');
    });
  });
}
