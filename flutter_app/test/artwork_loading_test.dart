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
          onOpenCollection: (_, __) {},
          onLoadArtwork: (_) async {
            artworkLoads++;
            return null;
          },
        );

    // HomeScreen contains InkWell controls, so the test must provide the
    // same Material ancestor that the app shell supplies at runtime.
    await tester.pumpWidget(MaterialApp(
      home: Scaffold(body: buildScreen()),
    ));
    // Only the artwork Future needs to complete here. HomeScreen also loads
    // collections asynchronously and may show indeterminate progress
    // indicators, so pump a bounded frame instead of waiting for global settle.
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

  testWidgets('Inicio abre directamente el detalle del álbum seleccionado',
      (tester) async {
    final database = LocalMusicDatabase.instance;
    await database.saveLibrary(const [
      MusicTrack(
        uri: 'content://music/home-album',
        title: 'Canción del álbum',
        artist: 'Artista local',
        albumArtist: 'Artista local',
        album: 'Álbum desde Inicio',
      ),
    ]);

    LibraryCollection? openedCollection;
    var openedAsArtist = true;
    await tester.pumpWidget(MaterialApp(
      home: HomeScreen(
        tracks: const [
          MusicTrack(
            uri: 'content://music/home-album',
            title: 'Canción del álbum',
            artist: 'Artista local',
            albumArtist: 'Artista local',
            album: 'Álbum desde Inicio',
          ),
        ],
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
    await tester.pumpAndSettle();

    await tester.tap(find.text('Álbum desde Inicio'));
    expect(openedCollection?.title, 'Álbum desde Inicio');
    expect(openedAsArtist, isFalse);
  });

  testWidgets('Inicio abre directamente el detalle del artista seleccionado',
      (tester) async {
    final database = LocalMusicDatabase.instance;
    await database.saveLibrary(const [
      MusicTrack(
        uri: 'content://music/home-artist',
        title: 'Canción del artista',
        artist: 'Artista directo',
        albumArtist: 'Artista directo',
        album: 'Disco del artista',
      ),
    ]);

    LibraryCollection? openedCollection;
    var openedAsArtist = false;
    await tester.pumpWidget(MaterialApp(
      home: HomeScreen(
        tracks: const [
          MusicTrack(
            uri: 'content://music/home-artist',
            title: 'Canción del artista',
            artist: 'Artista directo',
            albumArtist: 'Artista directo',
            album: 'Disco del artista',
          ),
        ],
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
    await tester.pumpAndSettle();

    await tester.tap(find.text('Artista directo'));
    expect(openedCollection?.title, 'Artista directo');
    expect(openedAsArtist, isTrue);
  });

}
