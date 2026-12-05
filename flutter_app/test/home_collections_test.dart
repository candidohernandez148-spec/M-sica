import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:musica/src/data/local_music_database.dart';
import 'package:musica/src/models/track.dart';
import 'package:musica/src/screens/home_screen.dart';

void main() {
  testWidgets('Inicio ofrece acceso Ver todo para abrir la biblioteca filtrada',
      (tester) async {
    String? selectedShortcut;
    const track = MusicTrack(
      uri: 'content://music/home-view-all',
      title: 'Pista local',
      artist: 'Artista local',
      albumArtist: 'Artista local',
      album: 'Álbum local',
    );
    final album = LibraryCollection(
      id: 3, title: 'Álbum local', artist: 'Artista local', tracks: [track],
    );
    final artist = LibraryCollection(
      id: 4, title: 'Artista local', artist: '', tracks: [track],
    );
    await tester.pumpWidget(MaterialApp(
      home: Scaffold(body: Material(child: HomeScreen(
        tracks: const [track],
        recentTracks: const [],
        onPlay: (_) {},
        onLibrary: () {},
        onShortcut: (shortcut) => selectedShortcut = shortcut,
        onOpenCollection: (_, __) {},
        onLoadArtwork: (_) async => null,
        loadCollections: (kind) async =>
            kind == 'Álbumes' ? [album] : kind == 'Artistas' ? [artist] : const [],
      ))),
    ));

    await tester.pumpAndSettle();
    // Find the outer vertical Home list explicitly. The horizontal album and
    // artist carousels contain their own Scrollables and must not be scrolled.
    final homeScroll = find.byWidgetPredicate(
      (widget) => widget is Scrollable &&
          widget.axisDirection == AxisDirection.down,
    ).first;

    final albumsButton = find.byKey(const ValueKey('home-view-all-albums'));
    await tester.scrollUntilVisible(albumsButton, 240, scrollable: homeScroll);
    await tester.tap(albumsButton);
    expect(selectedShortcut, 'Álbumes');

    final artistsButton = find.byKey(const ValueKey('home-view-all-artists'));
    await tester.scrollUntilVisible(artistsButton, 240, scrollable: homeScroll);
    await tester.tap(artistsButton);
    expect(selectedShortcut, 'Artistas');
  });

}
