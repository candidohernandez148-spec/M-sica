import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:musica/src/data/local_music_database.dart';
import 'package:musica/src/models/track.dart';
import 'package:musica/src/screens/home_screen.dart';

void main() {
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
    const track = MusicTrack(
      uri: 'content://music/home-album',
      title: 'Canción del álbum',
      artist: 'Artista local',
      albumArtist: 'Artista local',
      album: 'Álbum desde Inicio',
    );
    final album = LibraryCollection(
      id: 1,
      title: 'Álbum desde Inicio',
      artist: 'Artista local',
      tracks: [track],
    );
    LibraryCollection? openedCollection;
    var openedAsArtist = true;

    await tester.pumpWidget(MaterialApp(
      home: Scaffold(body: Material(child: HomeScreen(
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
        loadCollections: (kind) async =>
            kind == 'Álbumes' ? [album] : const [],
      ))),
    ));

    await tester.scrollUntilVisible(
      find.text('Álbum desde Inicio'),
      250,
      scrollable: find.byType(Scrollable).first,
    );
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
    final artist = LibraryCollection(
      id: 2,
      title: 'Artista directo',
      artist: '',
      tracks: [track],
    );
    LibraryCollection? openedCollection;
    var openedAsArtist = false;

    await tester.pumpWidget(MaterialApp(
      home: Scaffold(body: Material(child: HomeScreen(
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
        loadCollections: (kind) async =>
            kind == 'Artistas' ? [artist] : const [],
      ))),
    ));

    await tester.scrollUntilVisible(
      find.text('Artista directo'),
      250,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.tap(find.text('Artista directo'));

    expect(openedCollection?.title, 'Artista directo');
    expect(openedAsArtist, isTrue);
  });
}
