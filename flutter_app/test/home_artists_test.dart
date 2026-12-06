import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:musica/src/data/local_music_database.dart';
import 'package:musica/src/models/track.dart';
import 'package:musica/src/screens/home_screen.dart';

void main() {
  group('Artistas desde Inicio', () {
  testWidgets('Inicio abre directamente el detalle del artista seleccionado',
      (tester) async {
    tester.view.physicalSize = const Size(800, 1200);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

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

    await tester.pumpAndSettle();
    expect(find.text('Artista directo'), findsOneWidget);
    await tester.ensureVisible(find.text('Artista directo'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Artista directo'));

    expect(openedCollection?.title, 'Artista directo');
    expect(openedAsArtist, isTrue);
  });
  });
}
