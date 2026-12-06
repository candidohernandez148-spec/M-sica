import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:musica/src/models/track.dart';
import 'package:musica/src/screens/now_playing_screen.dart';

void main() {
  testWidgets('el progreso se actualiza sin reconstruir la pantalla completa', (tester) async {
    const track = MusicTrack(
      uri: 'content://track/progress', title: 'Progreso', artist: 'Artista',
      durationMs: 240000,
    );
    final position = ValueNotifier<int>(0);
    await tester.pumpWidget(MaterialApp(home: NowPlayingScreen(
      track: track,
      queue: const [track],
      positionMs: 0,
      positionListenable: position,
      isPaused: false,
      onToggle: () {},
      onPrevious: () {},
      onNext: () {},
      onSeek: (_) {},
      onLyrics: () {},
      onFavorite: () {},
      isFavorite: false,
      shuffleEnabled: false,
      repeatMode: 0,
      onShuffle: () {},
      onRepeat: (_) {},
      onPlayQueueItem: (_) {},
    )));

    expect(tester.widget<Slider>(find.byType(Slider)).value, 0);
    position.value = 65000;
    await tester.pump();
    expect(tester.widget<Slider>(find.byType(Slider)).value, 65000);
    expect(find.text('1:05'), findsOneWidget);
    await tester.pumpWidget(const SizedBox.shrink());
    position.dispose();
  });

  testWidgets('el fondo aplica desenfoque a la carátula desde que está disponible', (tester) async {
    const track = MusicTrack(
      uri: 'content://track/blur',
      title: 'Fondo',
      artist: 'Artista',
      artworkPath: '/tmp/musica-cover-test.jpg',
      durationMs: 120000,
    );
    await tester.pumpWidget(MaterialApp(home: NowPlayingScreen(
      track: track,
      queue: const [track],
      positionMs: 0,
      isPaused: false,
      onToggle: () {},
      onPrevious: () {},
      onNext: () {},
      onSeek: (_) {},
      onLyrics: () {},
      onFavorite: () {},
      isFavorite: false,
      shuffleEnabled: false,
      repeatMode: 0,
      onShuffle: () {},
      onRepeat: (_) {},
      onPlayQueueItem: (_) {},
    )));

    expect(find.byType(ImageFiltered), findsOneWidget);
    await tester.pumpWidget(const SizedBox.shrink());
  });

  testWidgets('la cola muestra las pistas y permite seleccionar otra', (tester) async {
    const first = MusicTrack(uri: 'content://track/1', title: 'Primera', artist: 'Artista');
    const second = MusicTrack(uri: 'content://track/2', title: 'Segunda', artist: 'Artista');
    int? selectedIndex;
    await tester.pumpWidget(MaterialApp(home: NowPlayingScreen(
      track: first,
      queue: const [first, second],
      positionMs: 0,
      isPaused: false,
      onToggle: () {},
      onPrevious: () {},
      onNext: () {},
      onSeek: (_) {},
      onLyrics: () {},
      onFavorite: () {},
      isFavorite: false,
      shuffleEnabled: false,
      repeatMode: 0,
      onShuffle: () {},
      onRepeat: (_) {},
      onPlayQueueItem: (index) => selectedIndex = index,
    )));
    await tester.tap(find.byTooltip('A continuación'));
    await tester.pumpAndSettle();
    final secondRow = find.byKey(const ValueKey('full-queue-row-1-content://track/2'));
    await tester.ensureVisible(secondRow);
    await tester.pumpAndSettle();
    await tester.tap(secondRow);
    expect(selectedIndex, 1);
  });

  testWidgets('solo resalta la ocurrencia activa cuando una pista está repetida en la cola', (tester) async {
    const repeated = MusicTrack(uri: 'content://track/repeated', title: 'Repetida', artist: 'Artista');
    const middle = MusicTrack(uri: 'content://track/middle', title: 'Intermedia', artist: 'Artista');
    await tester.pumpWidget(MaterialApp(home: NowPlayingScreen(
      track: repeated,
      queue: const [repeated, middle, repeated],
      currentQueueIndex: 2,
      positionMs: 0,
      isPaused: false,
      onToggle: () {},
      onPrevious: () {},
      onNext: () {},
      onSeek: (_) {},
      onLyrics: () {},
      onFavorite: () {},
      isFavorite: false,
      shuffleEnabled: false,
      repeatMode: 0,
      onShuffle: () {},
      onRepeat: (_) {},
      onPlayQueueItem: (_) {},
    )));

    await tester.tap(find.byTooltip('A continuación'));
    await tester.pumpAndSettle();

    expect(find.byIcon(Icons.graphic_eq_rounded), findsOneWidget);
    expect(find.byKey(const ValueKey('full-queue-row-0-content://track/repeated')), findsOneWidget);
    expect(find.byKey(const ValueKey('full-queue-row-2-content://track/repeated')), findsOneWidget);
  });

  testWidgets('la cola permite mover y quitar canciones sin tocar la pista activa', (tester) async {
    const first = MusicTrack(uri: 'content://track/a', title: 'Activa', artist: 'Artista');
    const second = MusicTrack(uri: 'content://track/b', title: 'Segunda', artist: 'Artista');
    const third = MusicTrack(uri: 'content://track/c', title: 'Tercera', artist: 'Artista');
    int? moveFrom;
    int? moveTo;
    int? removed;
    await tester.pumpWidget(MaterialApp(home: NowPlayingScreen(
      track: first,
      queue: const [first, second, third],
      positionMs: 0,
      isPaused: false,
      onToggle: () {},
      onPrevious: () {},
      onNext: () {},
      onSeek: (_) {},
      onLyrics: () {},
      onFavorite: () {},
      isFavorite: false,
      shuffleEnabled: false,
      repeatMode: 0,
      onShuffle: () {},
      onRepeat: (_) {},
      onPlayQueueItem: (_) {},
      onMoveQueueItem: (from, to) { moveFrom = from; moveTo = to; },
      onRemoveQueueItem: (index) => removed = index,
    )));

    await tester.tap(find.byTooltip('A continuación'));
    await tester.pumpAndSettle();
    final secondRow = find.byKey(const ValueKey('full-queue-row-1-content://track/b'));
    await tester.ensureVisible(secondRow);
    await tester.pumpAndSettle();
    await tester.tap(find.descendant(of: secondRow, matching: find.byTooltip('Opciones de cola')));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Mover abajo'));
    expect(moveFrom, 1);
    expect(moveTo, 2);

    await tester.ensureVisible(secondRow);
    await tester.pumpAndSettle();
    await tester.tap(find.descendant(of: secondRow, matching: find.byTooltip('Opciones de cola')));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Quitar de la cola'));
    expect(removed, 1);
  });

  testWidgets('deslizar el reproductor cambia de canción', (tester) async {
    const track = MusicTrack(uri: 'content://track/swipe', title: 'Swipe', artist: 'Artista');
    var previous = 0;
    var next = 0;
    await tester.pumpWidget(MaterialApp(home: NowPlayingScreen(
      track: track,
      queue: const [track],
      positionMs: 0,
      isPaused: false,
      onToggle: () {},
      onPrevious: () => previous++,
      onNext: () => next++,
      onSeek: (_) {},
      onLyrics: () {},
      onFavorite: () {},
      isFavorite: false,
      shuffleEnabled: false,
      repeatMode: 0,
      onShuffle: () {},
      onRepeat: (_) {},
      onPlayQueueItem: (_) {},
    )));

    await tester.fling(find.byKey(const ValueKey('player-swipe-area')), const Offset(-180, 0), 900);
    await tester.pump();
    expect(next, 1);
    await tester.fling(find.byKey(const ValueKey('player-swipe-area')), const Offset(180, 0), 900);
    await tester.pump();
    expect(previous, 1);
  });

  testWidgets('deslizar una canción no activa para quitarla de A continuación', (tester) async {
    const first = MusicTrack(uri: 'content://track/active-swipe', title: 'Activa', artist: 'Artista');
    const second = MusicTrack(uri: 'content://track/remove-swipe', title: 'Quitar', artist: 'Artista');
    int? removed;
    await tester.pumpWidget(MaterialApp(home: NowPlayingScreen(
      track: first,
      queue: const [first, second],
      positionMs: 0,
      isPaused: false,
      onToggle: () {},
      onPrevious: () {},
      onNext: () {},
      onSeek: (_) {},
      onLyrics: () {},
      onFavorite: () {},
      isFavorite: false,
      shuffleEnabled: false,
      repeatMode: 0,
      onShuffle: () {},
      onRepeat: (_) {},
      onPlayQueueItem: (_) {},
      onRemoveQueueItem: (index) => removed = index,
    )));

    await tester.tap(find.byTooltip('A continuación'));
    await tester.pumpAndSettle();
    final secondRow = find.byKey(const ValueKey('full-queue-row-1-content://track/remove-swipe'));
    await tester.ensureVisible(secondRow);
    await tester.pumpAndSettle();
    await tester.fling(secondRow, const Offset(-240, 0), 1200);
    await tester.pumpAndSettle();
    expect(removed, 1);
  });

  testWidgets('la cola carga las portadas de sus canciones visibles', (tester) async {
    const first = MusicTrack(
      uri: 'content://track/queue-art-1',
      title: 'Primera',
      artist: 'Artista',
    );
    const second = MusicTrack(
      uri: 'content://track/queue-art-2',
      title: 'Segunda',
      artist: 'Artista',
    );
    final requested = <String>[];

    await tester.pumpWidget(MaterialApp(home: NowPlayingScreen(
      track: first,
      queue: const [first, second],
      positionMs: 0,
      isPaused: false,
      onToggle: () {},
      onPrevious: () {},
      onNext: () {},
      onSeek: (_) {},
      onLyrics: () {},
      onFavorite: () {},
      isFavorite: false,
      shuffleEnabled: false,
      repeatMode: 0,
      onShuffle: () {},
      onRepeat: (_) {},
      onPlayQueueItem: (_) {},
      onLoadArtwork: (uri) async {
        requested.add(uri);
        return null;
      },
    )));
    await tester.pumpAndSettle();
    await tester.tap(find.byTooltip('A continuación'));
    await tester.pumpAndSettle();

    expect(requested, contains(first.uri));
    expect(requested, contains(second.uri));
    expect(tester.takeException(), isNull);
  });

  testWidgets('el reproductor se adapta a una pantalla compacta sin desbordarse', (tester) async {
    tester.view.physicalSize = const Size(360, 640);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    const track = MusicTrack(
      uri: 'content://track/compact',
      title: 'Una canción con un título suficientemente largo',
      artist: 'Artista local',
      album: 'Álbum local',
      durationMs: 210000,
    );
    await tester.pumpWidget(MaterialApp(home: NowPlayingScreen(
      track: track,
      queue: const [track],
      positionMs: 30000,
      isPaused: false,
      onToggle: () {},
      onPrevious: () {},
      onNext: () {},
      onSeek: (_) {},
      onLyrics: () {},
      onFavorite: () {},
      isFavorite: false,
      shuffleEnabled: false,
      repeatMode: 0,
      onShuffle: () {},
      onRepeat: (_) {},
      onPlayQueueItem: (_) {},
    )));
    await tester.pumpAndSettle();

    expect(find.byTooltip('A continuación'), findsOneWidget);
    expect(tester.takeException(), isNull);
    // The same title also appears in the queue; target the now-playing title.
    await tester.ensureVisible(
      find.text('Una canción con un título suficientemente largo').first,
    );
    await tester.pump();
    expect(tester.takeException(), isNull);
  });

  testWidgets('el reproductor aprovecha la pantalla completa del Galaxy A34 5G', (tester) async {
    // 1080 x 2340 physical pixels at approximately 2.75 device pixel ratio.
    tester.view.physicalSize = const Size(1080, 2340);
    tester.view.devicePixelRatio = 2.75;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    const track = MusicTrack(
      uri: 'content://track/galaxy-a34',
      title: 'Prueba de pantalla completa',
      artist: 'Artista local',
      album: 'Álbum local',
      durationMs: 240000,
    );
    await tester.pumpWidget(MaterialApp(home: NowPlayingScreen(
      track: track,
      queue: const [track],
      positionMs: 45000,
      isPaused: false,
      onToggle: () {},
      onPrevious: () {},
      onNext: () {},
      onSeek: (_) {},
      onLyrics: () {},
      onFavorite: () {},
      isFavorite: false,
      shuffleEnabled: false,
      repeatMode: 0,
      onShuffle: () {},
      onRepeat: (_) {},
      onPlayQueueItem: (_) {},
    )));
    await tester.pumpAndSettle();

    expect(find.byTooltip('A continuación'), findsOneWidget);
    expect(find.byTooltip('Letras incrustadas'), findsOneWidget);
    expect(find.byType(Slider), findsOneWidget);
    expect(find.byIcon(Icons.play_arrow_rounded), findsNothing);

    final artwork = tester.getSize(find.byKey(const ValueKey('player-artwork-frame')));
    final logicalWidth = tester.view.physicalSize.width / tester.view.devicePixelRatio;
    expect(artwork.width, closeTo(logicalWidth * .68, 1));
    expect(artwork.height, artwork.width);
    expect(tester.takeException(), isNull);
  });

  testWidgets('los controles del reproductor conservan sus acciones', (tester) async {
    const track = MusicTrack(
      uri: 'content://track/actions',
      title: 'Controles',
      artist: 'Artista',
      durationMs: 180000,
    );
    var toggles = 0;
    var previous = 0;
    var next = 0;
    var lyrics = 0;
    var favorites = 0;
    var shuffle = 0;
    int? repeat;
    await tester.pumpWidget(MaterialApp(home: NowPlayingScreen(
      track: track,
      queue: const [track],
      positionMs: 0,
      isPaused: false,
      onToggle: () => toggles++,
      onPrevious: () => previous++,
      onNext: () => next++,
      onSeek: (_) {},
      onLyrics: () => lyrics++,
      onFavorite: () => favorites++,
      isFavorite: false,
      shuffleEnabled: false,
      repeatMode: 0,
      onShuffle: () => shuffle++,
      onRepeat: (value) => repeat = value,
      onPlayQueueItem: (_) {},
    )));

    await tester.tap(find.byTooltip('Letras incrustadas'));
    await tester.tap(find.byTooltip('Añadir a favoritos'));
    await tester.tap(find.byTooltip('Activar aleatorio'));
    await tester.tap(find.byTooltip('Activar repetición'));
    await tester.tap(find.byTooltip('Anterior'));
    await tester.tap(find.byTooltip('Siguiente'));
    await tester.tap(find.byIcon(Icons.pause_rounded));

    expect(lyrics, 1);
    expect(favorites, 1);
    expect(shuffle, 1);
    expect(repeat, 1);
    expect(previous, 1);
    expect(next, 1);
    expect(toggles, 1);
  });

  testWidgets('la portada del reproductor carga la carátula si aún no está en caché',
      (tester) async {
    const track = MusicTrack(
      uri: 'content://track/artwork-late',
      title: 'Carátula pendiente',
      artist: 'Artista',
      durationMs: 180000,
    );
    var artworkRequests = 0;
    await tester.pumpWidget(MaterialApp(home: NowPlayingScreen(
      track: track,
      queue: const [track],
      positionMs: 0,
      isPaused: false,
      onToggle: () {},
      onPrevious: () {},
      onNext: () {},
      onSeek: (_) {},
      onLyrics: () {},
      onFavorite: () {},
      isFavorite: false,
      shuffleEnabled: false,
      repeatMode: 0,
      onShuffle: () {},
      onRepeat: (_) {},
      onPlayQueueItem: (_) {},
      onLoadArtwork: (uri) async {
        expect(uri, track.uri);
        artworkRequests++;
        return null;
      },
    )));
    await tester.pumpAndSettle();
    expect(artworkRequests, 2, reason: 'En la página del reproductor se solicitan el fondo y la portada principal; la cola carga sus miniaturas al abrirse.');
    expect(tester.takeException(), isNull);
  });


  testWidgets('usa la portada como fondo aunque llegue después de abrir el reproductor', (tester) async {
    const track = MusicTrack(
      uri: 'content://track/background-art',
      title: 'Fondo con portada',
      artist: 'Artista',
    );
    var requests = 0;

    await tester.pumpWidget(MaterialApp(home: NowPlayingScreen(
      track: track,
      queue: const [track],
      positionMs: 0,
      isPaused: false,
      onToggle: () {},
      onPrevious: () {},
      onNext: () {},
      onSeek: (_) {},
      onLyrics: () {},
      onFavorite: () {},
      isFavorite: false,
      shuffleEnabled: false,
      repeatMode: 0,
      onShuffle: () {},
      onRepeat: (_) {},
      onPlayQueueItem: (_) {},
      onLoadArtwork: (uri) async {
        expect(uri, track.uri);
        requests++;
        return '/tmp/musica-test-cover.jpg';
      },
    )));
    await tester.pumpAndSettle();

    expect(requests, 2); // backdrop y portada principal; la cola se monta en su propia página.
    expect(find.byKey(const ValueKey('player-background-artwork')), findsOneWidget);
    expect(tester.takeException(), isNull);
  });
}
