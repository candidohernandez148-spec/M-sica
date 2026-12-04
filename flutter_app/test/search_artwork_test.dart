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


  testWidgets('Explorar muestra tarjetas FLAC Lossless y MP3 con filtros locales', (tester) async {
    const flac = MusicTrack(uri: 'content://music/flac', title: 'Sin pérdida',
      artist: 'Artista', format: 'flac');
    const mp3 = MusicTrack(uri: 'content://music/mp3', title: 'Comprimida',
      artist: 'Artista', format: 'mp3');
    String? selected;
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: SearchScreen(
      tracks: const [flac, mp3],
      onPlay: (_) {},
      onExplore: (value) => selected = value,
      onLoadArtwork: (_) async => null,
    ))));

    expect(find.text('FLAC Lossless'), findsOneWidget);
    expect(find.text('MP3'), findsOneWidget);
    final flacCard = find.byKey(const ValueKey('explore-category-FLAC Lossless'));
    await tester.ensureVisible(flacCard);
    await tester.pumpAndSettle();
    await tester.tap(flacCard);
    expect(selected, 'FLAC Lossless');
  });

  testWidgets('los resultados de búsqueda pueden añadirse a la cola', (tester) async {
    const track = MusicTrack(uri: 'content://music/queue', title: 'Pista para cola',
      artist: 'Artista local');
    MusicTrack? queued;
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: SearchScreen(
      tracks: const [],
      onPlay: (_) {},
      onAddToQueue: (value) => queued = value,
      onSearchTracks: (_) async => [track],
      onLoadArtwork: (_) async => null,
    ))));
    await tester.enterText(find.byType(TextField), 'Pista');
    await pumpUntilFound(tester, find.text('Pista para cola'));
    await tester.tap(find.byTooltip('Añadir a la cola'));
    expect(queued?.uri, track.uri);
  });

  testWidgets('deslizar un resultado a la derecha lo añade a la cola', (tester) async {
    const track = MusicTrack(
      uri: 'content://music/swipe-queue',
      title: 'Deslizar a la cola',
      artist: 'Artista local',
    );
    MusicTrack? queued;
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: SearchScreen(
      tracks: const [],
      onPlay: (_) {},
      onAddToQueue: (value) => queued = value,
      onSearchTracks: (_) async => [track],
      onLoadArtwork: (_) async => null,
    ))));
    await tester.enterText(find.byType(TextField), 'Deslizar');
    await pumpUntilFound(tester, find.text(track.title));
    await tester.drag(find.text(track.title), const Offset(420, 0));
    await tester.pumpAndSettle();

    expect(queued?.uri, track.uri);
    expect(find.text(track.title), findsOneWidget);
  });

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
