import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:musica/src/models/track.dart';
import 'package:musica/src/screens/collection_detail_screen.dart';

void main() {
  group('Detalle de género', () {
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
    expect(find.text('1 canción · Género local'), findsOneWidget);
    expect(find.text('Álbum'), findsNothing);
  });
  });
}
