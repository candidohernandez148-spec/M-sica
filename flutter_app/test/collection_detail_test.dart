import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:musica/src/models/track.dart';
import 'package:musica/src/screens/collection_detail_screen.dart';

void main() {
  testWidgets('La ficha de artista agrupa la discografía y abre el álbum',
      (tester) async {
    const second = MusicTrack(
      uri: 'content://artist/album/2',
      title: 'Segunda canción',
      artist: 'Artista local',
      albumArtist: 'Artista local',
      album: 'Disco local',
      year: '2024',
      trackNumber: 2,
    );
    const first = MusicTrack(
      uri: 'content://artist/album/1',
      title: 'Primera canción',
      artist: 'Artista local',
      albumArtist: 'Artista local',
      album: 'Disco local',
      year: '2024',
      trackNumber: 1,
    );

    await tester.view.setPhysicalSize(const Size(900, 1400));
    await tester.view.setDevicePixelRatio(1);
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    await tester.pumpWidget(MaterialApp(home: CollectionDetailScreen(
      title: 'Artista local',
      tracks: const [second, first],
      isArtist: true,
      onPlay: (_) {},
      onPlayTrack: (_) {},
      onLoadArtwork: (_) async => null,
    )));
    await tester.pumpAndSettle();

    expect(find.text('Artista'), findsOneWidget);
    expect(find.text('Álbumes'), findsOneWidget);
    expect(find.text('Disco local'), findsOneWidget);
    expect(find.text('2 canciones · 2024'), findsOneWidget);

    await tester.tap(find.text('Disco local').first);
    await tester.pumpAndSettle();
    expect(find.text('Álbum'), findsOneWidget);
    expect(find.text('Primera canción'), findsOneWidget);
    expect(find.text('Segunda canción'), findsOneWidget);
  });

  testWidgets('La ficha de género se identifica como género, no como álbum',
      (tester) async {
    const track = MusicTrack(
      uri: 'content://genre/track',
      title: 'Pista ambiental',
      artist: 'Artista local',
      album: 'Disco ambiental',
      genre: 'Ambient',
    );

    await tester.pumpWidget(MaterialApp(home: CollectionDetailScreen(
      title: 'Ambient',
      tracks: const [track],
      isArtist: false,
      isGenre: true,
      onPlay: (_) {},
      onPlayTrack: (_) {},
      onLoadArtwork: (_) async => null,
    )));
    await tester.pumpAndSettle();

    expect(find.text('Género'), findsOneWidget);
    expect(find.text('Ambient'), findsOneWidget);
    expect(find.text('1 canciones · Género local'), findsOneWidget);
    expect(find.text('Álbum'), findsNothing);
  });
}
