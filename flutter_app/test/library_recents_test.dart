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
  group('Reproducciones recientes', () {
    testWidgets('muestra las canciones en el orden reciente recibido', (tester) async {
      const older = MusicTrack(uri: 'content://recent/older', title: 'Anterior');
      const newer = MusicTrack(uri: 'content://recent/newer', title: 'Más reciente');
      await tester.pumpWidget(_library(
        tracks: const [older, newer],
        filter: 'Recientes',
        recentUris: const ['content://recent/newer', 'content://recent/older'],
      ));
      expect(find.text('2 recientes'), findsOneWidget);
      expect(tester.getTopLeft(find.text('Más reciente')).dy,
          lessThan(tester.getTopLeft(find.text('Anterior')).dy));
    });

    testWidgets('reproduce la canción seleccionada desde recientes', (tester) async {
      const recent = MusicTrack(uri: 'content://recent/one', title: 'Volver a escuchar');
      MusicTrack? selected;
      await tester.pumpWidget(_library(
        tracks: const [recent],
        filter: 'Recientes',
        recentUris: const ['content://recent/one'],
        onPlay: (track) => selected = track,
      ));
      await tester.tap(find.text('Volver a escuchar'));
      expect(selected?.uri, recent.uri);
    });
  });
}
