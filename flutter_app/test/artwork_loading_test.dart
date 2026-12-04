import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:path/path.dart' as p;
import 'package:sqflite/sqflite.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';
import 'package:musica/src/data/local_music_database.dart';
import 'package:musica/src/models/track.dart';
import 'package:musica/src/screens/home_screen.dart';
import 'package:musica/src/screens/search_screen.dart';

void main() {
  setUpAll(() {
    sqfliteFfiInit();
    databaseFactory = databaseFactoryFfi;
  });

  setUp(() async {
    await LocalMusicDatabase.instance.close();
    final root = await getDatabasesPath();
    await deleteDatabase(p.join(root, 'musica_library.db'));
  });

  tearDown(() => LocalMusicDatabase.instance.close());

  testWidgets('Inicio no vuelve a solicitar la carátula al reconstruirse',
      (tester) async {
    var artworkLoads = 0;
    const track = MusicTrack(
      uri: 'content://music/recent',
      title: 'Tema reciente',
      artist: 'Artista',
    );

    HomeScreen buildScreen() => HomeScreen(
          tracks: const [],
          recentTracks: const [track],
          onPlay: (_) {},
          onLibrary: () {},
          onShortcut: (_) {},
          onLoadArtwork: (_) async {
            artworkLoads++;
            return null;
          },
        );

    await tester.pumpWidget(MaterialApp(home: buildScreen()));
    await tester.pumpAndSettle();
    expect(artworkLoads, 1);

    await tester.pumpWidget(MaterialApp(home: buildScreen()));
    await tester.pumpAndSettle();
    expect(artworkLoads, 1);
  });

  testWidgets('Búsqueda reutiliza la carátula y la actualiza al cambiar de pista',
      (tester) async {
    final database = LocalMusicDatabase.instance;
    await database.saveLibrary(const [
      MusicTrack(
        uri: 'content://music/alpha',
        title: 'Alpha Song',
        artist: 'Alpha Artist',
        album: 'Alpha Album',
      ),
      MusicTrack(
        uri: 'content://music/beta',
        title: 'Beta Song',
        artist: 'Beta Artist',
        album: 'Beta Album',
      ),
    ]);

    var artworkLoads = 0;
    SearchScreen buildScreen() => SearchScreen(
          tracks: const [],
          onPlay: (_) {},
          onLoadArtwork: (_) async {
            artworkLoads++;
            return null;
          },
        );

    await tester.pumpWidget(MaterialApp(home: buildScreen()));
    await tester.enterText(find.byType(TextField), 'Alpha');
    await tester.pumpAndSettle();
    expect(find.text('Alpha Song'), findsOneWidget);
    expect(artworkLoads, 1);

    await tester.pumpWidget(MaterialApp(home: buildScreen()));
    await tester.pumpAndSettle();
    expect(artworkLoads, 1);

    await tester.enterText(find.byType(TextField), 'Beta');
    await tester.pumpAndSettle();
    expect(find.text('Beta Song'), findsOneWidget);
    expect(artworkLoads, 2);
  });
}
