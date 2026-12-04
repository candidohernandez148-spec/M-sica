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

  Future<void> pumpUntilFound(
    WidgetTester tester,
    Finder finder, {
    int maxFrames = 30,
  }) async {
    for (var frame = 0; frame < maxFrames; frame++) {
      if (finder.evaluate().isNotEmpty) return;
      await tester.pump(const Duration(milliseconds: 50));
    }
    expect(finder, findsOneWidget,
        reason: 'El resultado no apareció dentro del límite de espera.');
  }


  testWidgets('Búsqueda reutiliza la carátula y la actualiza al cambiar de pista',
      (tester) async {
    const alpha = MusicTrack(uri: 'content://music/alpha', title: 'Alpha Song',
      artist: 'Alpha Artist', album: 'Alpha Album');
    const beta = MusicTrack(uri: 'content://music/beta', title: 'Beta Song',
      artist: 'Beta Artist', album: 'Beta Album');
    var artworkLoads = 0;
    SearchScreen buildScreen() => SearchScreen(
      tracks: const [],
      onPlay: (_) {},
      onSearchTracks: (query) async =>
          query.toLowerCase() == 'alpha' ? [alpha] : [beta],
      onLoadArtwork: (_) async { artworkLoads++; return null; },
    );
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: buildScreen())));
    await tester.enterText(find.byType(TextField), 'Alpha');
    await pumpUntilFound(tester, find.text('Alpha Song'));
    await tester.pump(const Duration(milliseconds: 50));
    expect(artworkLoads, 1);
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: buildScreen())));
    await tester.pump(const Duration(milliseconds: 50));
    expect(artworkLoads, 1);
    await tester.enterText(find.byType(TextField), 'Beta');
    await pumpUntilFound(tester, find.text('Beta Song'));
    await tester.pump(const Duration(milliseconds: 50));
    expect(artworkLoads, 2);
  });
}
