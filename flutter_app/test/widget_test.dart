import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:musica/src/music_app.dart';
import 'package:musica/src/models/track.dart';
import 'package:musica/src/screens/library_screen.dart';

void main() {
  setUp(() => SharedPreferences.setMockInitialValues({}));

  testWidgets('Música muestra navegación principal', (tester) async {
    await tester.pumpWidget(const MusicaApp());
    await tester.pump(const Duration(milliseconds: 100));
    expect(find.text('MÚSICA'), findsOneWidget);
    expect(find.text('Inicio'), findsOneWidget);
    expect(find.text('Biblioteca'), findsOneWidget);
  });

  testWidgets('Reproducir lista envía todas sus canciones a la cola', (tester) async {
    final tracks = [
      const MusicTrack(uri: 'content://track/1', title: 'Primera'),
      const MusicTrack(uri: 'content://track/2', title: 'Segunda'),
    ];
    List<MusicTrack>? receivedQueue;

    await tester.pumpWidget(MaterialApp(
      home: Scaffold(
        body: LibraryScreen(
          tracks: tracks,
          favorites: <String>{},
          initialFilter: 'Listas',
          playlists: const {'Mi lista': ['content://track/1', 'content://track/2']},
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

    await tester.tap(find.byTooltip('Reproducir lista'));
    expect(receivedQueue, hasLength(2));
    expect(receivedQueue!.map((track) => track.title), ['Primera', 'Segunda']);
  });
}
