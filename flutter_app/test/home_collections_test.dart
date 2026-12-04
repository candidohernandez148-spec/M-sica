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


  testWidgets('Inicio abre directamente el detalle del álbum seleccionado',
      (tester) async {
    const track = MusicTrack(uri: 'content://music/home-album',
      title: 'Canción del álbum', artist: 'Artista local',
      albumArtist: 'Artista local', album: 'Álbum desde Inicio');
    await LocalMusicDatabase.instance.saveLibrary(const [track]);
    LibraryCollection? openedCollection;
    var openedAsArtist = true;
    await tester.pumpWidget(MaterialApp(home: HomeScreen(
      tracks: const [track], recentTracks: const [], onPlay: (_) {},
      onLibrary: () {}, onShortcut: (_) {},
      onOpenCollection: (collection, isArtist) {
        openedCollection = collection;
        openedAsArtist = isArtist;
      },
      onLoadArtwork: (_) async => null,
    )));
    await pumpUntilFound(tester, find.text('Álbum desde Inicio'));
    await tester.ensureVisible(find.text('Álbum desde Inicio'));
    await tester.tap(find.text('Álbum desde Inicio'));
    expect(openedCollection?.title, 'Álbum desde Inicio');
    expect(openedAsArtist, isFalse);
  });

  testWidgets('Inicio abre directamente el detalle del artista seleccionado',
      (tester) async {
    const track = MusicTrack(uri: 'content://music/home-artist',
      title: 'Canción del artista', artist: 'Artista directo',
      albumArtist: 'Artista directo', album: 'Disco del artista');
    await LocalMusicDatabase.instance.saveLibrary(const [track]);
    LibraryCollection? openedCollection;
    var openedAsArtist = false;
    await tester.pumpWidget(MaterialApp(home: HomeScreen(
      tracks: const [track], recentTracks: const [], onPlay: (_) {},
      onLibrary: () {}, onShortcut: (_) {},
      onOpenCollection: (collection, isArtist) {
        openedCollection = collection;
        openedAsArtist = isArtist;
      },
      onLoadArtwork: (_) async => null,
    )));
    await pumpUntilFound(tester, find.text('Artista directo'));
    await tester.ensureVisible(find.text('Artista directo'));
    await tester.tap(find.text('Artista directo'));
    expect(openedCollection?.title, 'Artista directo');
    expect(openedAsArtist, isTrue);
  });
}
