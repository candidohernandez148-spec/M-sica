import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:musica/src/data/local_music_database.dart';
import 'package:musica/src/models/track.dart';
import 'package:musica/src/screens/home_screen.dart';

void main() {
  group('Álbumes desde Inicio', () {
  testWidgets('Inicio abre directamente el detalle del álbum seleccionado',
      (tester) async {
    tester.view.physicalSize = const Size(800, 1200);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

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

    await tester.pumpAndSettle();
    expect(find.text('Álbum desde Inicio'), findsOneWidget);
    await tester.ensureVisible(find.text('Álbum desde Inicio'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Álbum desde Inicio'));

    expect(openedCollection?.title, 'Álbum desde Inicio');
    expect(openedAsArtist, isFalse);
  });
  });
}
