import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:musica/src/models/track.dart';
import 'package:musica/src/screens/library_screen.dart';

Widget _library({
  required List<MusicTrack> tracks,
  required String filter,
  Set<String> favorites = const <String>{},
  List<String> recentUris = const <String>[],
  ValueChanged<MusicTrack>? onPlay,
  ValueChanged<MusicTrack>? onFavorite,
}) {
  return MaterialApp(
    home: Scaffold(
      body: LibraryScreen(
        tracks: tracks,
        favorites: favorites,
        initialFilter: filter,
        playlists: const <String, List<String>>{},
        recentUris: recentUris,
        onPlay: onPlay ?? (_) {},
        onChooseFolder: () {},
        onFavorite: onFavorite ?? (_) {},
        onCreatePlaylist: (_) {},
        onAddToPlaylist: (_, __) {},
        onPlayPlaylist: (_) {},
        onLoadArtwork: (_) async => null,
      ),
    ),
  );
}

void main() {
  group('Favoritos', () {
    testWidgets('muestra únicamente canciones marcadas como favoritas', (tester) async {
      const favorite = MusicTrack(uri: 'content://favorites/one', title: 'Favorita');
      const regular = MusicTrack(uri: 'content://favorites/two', title: 'Normal');
      await tester.pumpWidget(_library(
        tracks: const [favorite, regular],
        filter: 'Favoritos',
        favorites: const {'content://favorites/one'},
      ));
      expect(find.text('1 favoritos'), findsOneWidget);
      expect(find.text('Favorita'), findsOneWidget);
      expect(find.text('Normal'), findsNothing);
    });

    testWidgets('envía la canción correcta al quitarla de favoritos', (tester) async {
      const favorite = MusicTrack(uri: 'content://favorites/one', title: 'Favorita');
      MusicTrack? selected;
      await tester.pumpWidget(_library(
        tracks: const [favorite],
        filter: 'Favoritos',
        favorites: const {'content://favorites/one'},
        onFavorite: (track) => selected = track,
      ));
      await tester.tap(find.byTooltip('Quitar de favoritos'));
      expect(selected?.uri, favorite.uri);
    });
  });
}
