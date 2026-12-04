import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';
import 'package:sqflite/sqflite.dart' show databaseFactory;
import 'package:musica/src/data/local_music_database.dart';
import 'package:musica/src/models/track.dart';
import 'package:musica/src/screens/home_screen.dart';
import 'package:musica/src/screens/search_screen.dart';

void main() {
  setUpAll(() {
    sqfliteFfiInit();
    databaseFactory = databaseFactoryFfi;
  });

  tearDown(() async {
    await LocalMusicDatabase.instance.close();
  });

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
          onOpenCollection: (_, __) {},
          onLoadArtwork: (_) async {
            artworkLoads++;
            return null;
          },
          // This test covers artwork reuse, not SQLite collection loading.
          loadCollections: (_) async => <LibraryCollection>[],
        );
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: buildScreen())));
    // The artwork sits below the first-install card and shortcut grid. Keep
    // the test aligned with lazy list construction: scroll it into view before
    // asserting that one request is made and reused across rebuilds.
    await tester.scrollUntilVisible(find.text('Tema reciente'), 240);
    await tester.pump(const Duration(milliseconds: 100));
    expect(artworkLoads, 1);
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: buildScreen())));
    await tester.pump(const Duration(milliseconds: 100));
    expect(artworkLoads, 1);
  });
  testWidgets('Inicio no desborda los carruseles en una pantalla compacta',
      (tester) async {
    tester.view.physicalSize = const Size(360, 640);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    const recent = MusicTrack(
      uri: 'content://music/compact',
      title: 'Canción reciente',
      artist: 'Artista local',
    );
    await tester.pumpWidget(MaterialApp(
      home: Scaffold(
        body: HomeScreen(
          tracks: const [recent],
          recentTracks: const [recent],
          onPlay: (_) {},
          onLibrary: () {},
          onShortcut: (_) {},
          onOpenCollection: (_, __) {},
          onLoadArtwork: (_) async => null,
          loadCollections: (_) async => <LibraryCollection>[],
        ),
      ),
    ));
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
  });
}
