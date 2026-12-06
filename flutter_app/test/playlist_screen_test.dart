import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:musica/src/models/track.dart';
import 'package:musica/src/screens/library_screen.dart';

void main() {
  group('Listas de reproducción', () {
  testWidgets('Reproducir lista envía todas sus canciones a la cola', (tester) async {
    // The library order is deliberately reversed; the playlist order
    // below remains the order selected by the user.
    final tracks = [
      const MusicTrack(uri: 'content://track/2', title: 'Segunda'),
      const MusicTrack(uri: 'content://track/1', title: 'Primera'),
    ];
    List<MusicTrack>? receivedQueue;
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: LibraryScreen(
      tracks: tracks, favorites: <String>{}, initialFilter: 'Listas',
      playlists: const {'Mi lista': ['content://track/1', 'content://track/2']},
      onPlay: (_) {}, onChooseFolder: () {}, onFavorite: (_) {},
      onCreatePlaylist: (_) {}, onAddToPlaylist: (_, __) {},
      onPlayPlaylist: (queue) => receivedQueue = queue,
      onLoadArtwork: (_) async => null,
    ))));
    await tester.tap(find.byTooltip('Reproducir lista'));
    expect(receivedQueue, hasLength(2));
    expect(receivedQueue!.map((track) => track.title), ['Primera', 'Segunda']);
  });
  testWidgets('Mover una canción cambia su posición en la lista local', (tester) async {
    const first = MusicTrack(uri: 'content://track/first', title: 'Primera');
    const second = MusicTrack(uri: 'content://track/second', title: 'Segunda');
    var playlistUris = <String>['content://track/first', 'content://track/second'];
    String? movedUri;
    int? offset;
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: StatefulBuilder(
      builder: (context, setState) => LibraryScreen(
        tracks: const [first, second],
        favorites: <String>{},
        initialFilter: 'Listas',
        playlists: {'Mi lista': playlistUris},
        onPlay: (_) {},
        onChooseFolder: () {},
        onFavorite: (_) {},
        onCreatePlaylist: (_) {},
        onAddToPlaylist: (_, __) {},
        onPlayPlaylist: (_) {},
        onLoadArtwork: (_) async => null,
        onMoveInPlaylist: (_, track, direction) {
          movedUri = track.uri;
          offset = direction;
          final current = playlistUris.indexOf(track.uri);
          final target = current + direction;
          if (current < 0 || target < 0 || target >= playlistUris.length) return;
          final next = List<String>.from(playlistUris);
          next.removeAt(current);
          next.insert(target, track.uri);
          setState(() => playlistUris = next);
        },
      ),
    ))));
    await tester.tap(find.text('Mi lista'));
    await tester.pumpAndSettle();
    final firstTrackMenu = find.byKey(const ValueKey('playlist-track-menu-content://track/first'));
    await tester.ensureVisible(firstTrackMenu);
    await tester.tap(firstTrackMenu);
    await tester.pumpAndSettle();
    await tester.tap(find.text('Mover abajo'));
    await tester.pumpAndSettle();

    expect(movedUri, 'content://track/first');
    expect(offset, 1);
    expect(playlistUris, ['content://track/second', 'content://track/first']);
    expect(
      tester.getTopLeft(find.text('Segunda')).dy,
      lessThan(tester.getTopLeft(find.text('Primera')).dy),
      reason: 'La canción debe cambiar realmente de posición en la lista visible',
    );
  });
  testWidgets('Quitar una canción de una lista no afecta la biblioteca', (tester) async {
    const track = MusicTrack(uri: 'content://track/remove', title: 'Conservar canción');
    String? removedUri;
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: LibraryScreen(
      tracks: const [track], favorites: <String>{}, initialFilter: 'Listas',
      playlists: const {'Mi lista': ['content://track/remove']},
      onPlay: (_) {}, onChooseFolder: () {}, onFavorite: (_) {},
      onCreatePlaylist: (_) {}, onAddToPlaylist: (_, __) {},
      onPlayPlaylist: (_) {}, onLoadArtwork: (_) async => null,
      onRemoveFromPlaylist: (_, item) => removedUri = item.uri,
    ))));
    await tester.tap(find.text('Mi lista'));
    await tester.pumpAndSettle();
    final trackMenu = find.byKey(const ValueKey('playlist-track-menu-content://track/remove'));
    await tester.ensureVisible(trackMenu);
    await tester.tap(trackMenu);
    await tester.pumpAndSettle();
    await tester.tap(find.text('Quitar de esta lista'));
    await tester.pumpAndSettle();
    expect(removedUri, 'content://track/remove');
    expect(find.text('Conservar canción'), findsOneWidget);
  });
  });
}
