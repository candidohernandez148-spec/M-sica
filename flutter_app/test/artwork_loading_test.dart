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

  // Search results are asynchronous. Avoid pumpAndSettle because the loading
  // indicator animates continuously while a query is pending.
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
        reason: 'La búsqueda no mostró el resultado dentro del límite de espera.');
  }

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
        );

    await tester.pumpWidget(MaterialApp(
      home: Scaffold(body: buildScreen()),
    ));
    await tester.pump(const Duration(milliseconds: 100));
    expect(artworkLoads, 1);

    await tester.pumpWidget(MaterialApp(
      home: Scaffold(body: buildScreen()),
    ));
    await tester.pump(const Duration(milliseconds: 100));
    expect(artworkLoads, 1);
  });

  testWidgets('Búsqueda reutiliza la carátula y la actualiza al cambiar de pista',
      (tester) async {
    const alpha = MusicTrack(
      uri: 'content://music/alpha',
      title: 'Alpha Song',
      artist: 'Alpha Artist',
      album: 'Alpha Album',
    );
    const beta = MusicTrack(
      uri: 'content://music/beta',
      title: 'Beta Song',
      artist: 'Beta Artist',
      album: 'Beta Album',
    );

    var artworkLoads = 0;
    SearchScreen buildScreen() => SearchScreen(
          tracks: const [],
          onPlay: (_) {},
          onSearchTracks: (query) async =>
              query.toLowerCase() == 'alpha' ? [alpha] : [beta],
          onLoadArtwork: (_) async {
            artworkLoads++;
            return null;
          },
        );

    await tester.pumpWidget(MaterialApp(
      home: Scaffold(body: buildScreen()),
    ));
    await tester.enterText(find.byType(TextField), 'Alpha');
    await pumpUntilFound(tester, find.text('Alpha Song'));
    await tester.pump(const Duration(milliseconds: 50));
    expect(artworkLoads, 1);

    await tester.pumpWidget(MaterialApp(
      home: Scaffold(body: buildScreen()),
    ));
    await tester.pump(const Duration(milliseconds: 50));
    expect(artworkLoads, 1);

    await tester.enterText(find.byType(TextField), 'Beta');
    await pumpUntilFound(tester, find.text('Beta Song'));
    await tester.pump(const Duration(milliseconds: 50));
    expect(artworkLoads, 2);
  });

  testWidgets('Inicio abre directamente el detalle del álbum seleccionado',
      (tester) async {
    const track = MusicTrack(
      uri: 'content://music/home-album',
      title: 'Canción del álbum',
      artist: 'Artista local',
      albumArtist: 'Artista local',
      album: 'Álbum desde Inicio',
    );
    await LocalMusicDatabase.instance.saveLibrary(const [track]);
    LibraryCollection? openedCollection;
    var openedAsArtist = true;
    await tester.pumpWidget(MaterialApp(
      home: HomeScreen(
        tracks: const [track],
        recentTracks: const [],
        onPlay: (_) {},
        onLibrary: () {},
        onShortcut: (_) {},
        onOpenCollection: (collection, isArtist) {
          openedCollection = collection;
          openedAsArtist = isArtist;
        },
        onLoadArtwork: (_) async => null,
      ),
    ));
    await pumpUntilFound(tester, find.text('Álbum desde Inicio'));
    await tester.pump();

    await tester.tap(find.text('Álbum desde Inicio'));
    expect(openedCollection?.title, 'Álbum desde Inicio');
    expect(openedAsArtist, isFalse);
  });

  testWidgets('Inicio abre directamente el detalle del artista seleccionado',
      (tester) async {
    const track = MusicTrack(
      uri: 'content://music/home-artist',
      title: 'Canción del artista',
      artist: 'Artista directo',
      albumArtist: 'Artista directo',
      album: 'Disco del artista',
    );
    await LocalMusicDatabase.instance.saveLibrary(const [track]);
    LibraryCollection? openedCollection;
    var openedAsArtist = false;
    await tester.pumpWidget(MaterialApp(
      home: HomeScreen(
        tracks: const [track],
        recentTracks: const [],
        onPlay: (_) {},
        onLibrary: () {},
        onShortcut: (_) {},
        onOpenCollection: (collection, isArtist) {
          openedCollection = collection;
          openedAsArtist = isArtist;
        },
        onLoadArtwork: (_) async => null,
      ),
    ));
    await pumpUntilFound(tester, find.text('Artista directo'));
    await tester.pump();

    await tester.tap(find.text('Artista directo'));
    expect(openedCollection?.title, 'Artista directo');
    expect(openedAsArtist, isTrue);
  });
}
