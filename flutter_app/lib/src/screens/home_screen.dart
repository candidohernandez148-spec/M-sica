import 'dart:io';
import 'package:flutter/material.dart';
import '../models/track.dart';
import '../data/library_database.dart';

class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key, required this.tracks, required this.recentTracks,
    this.scanningLibrary = false, this.collectionsReady = true, required this.onPlay, this.onPlayQueue, required this.onLibrary, required this.onShortcut, required this.onOpenCollection, required this.onLoadArtwork, this.loadCollections});
  final List<MusicTrack> tracks;
  final List<MusicTrack> recentTracks;
  final bool scanningLibrary;
  final bool collectionsReady;
  final ValueChanged<MusicTrack> onPlay;
  final void Function(List<MusicTrack>, int)? onPlayQueue;
  final VoidCallback onLibrary;
  final ValueChanged<String> onShortcut;
  final void Function(LibraryCollection collection, bool isArtist) onOpenCollection;
  final Future<String?> Function(String uri) onLoadArtwork;
  final Future<List<LibraryCollection>> Function(String kind)? loadCollections;

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  late Future<List<LibraryCollection>> albumsFuture;
  late Future<List<LibraryCollection>> artistsFuture;

  List<MusicTrack> get tracks => widget.tracks;
  List<MusicTrack> get recentTracks => widget.recentTracks;
  bool get scanningLibrary => widget.scanningLibrary;
  ValueChanged<MusicTrack> get onPlay => widget.onPlay;
  void Function(List<MusicTrack>, int)? get onPlayQueue => widget.onPlayQueue;
  VoidCallback get onLibrary => widget.onLibrary;
  ValueChanged<String> get onShortcut => widget.onShortcut;
  void Function(LibraryCollection collection, bool isArtist) get onOpenCollection => widget.onOpenCollection;
  Future<String?> Function(String uri) get onLoadArtwork => widget.onLoadArtwork;

  @override
  void initState() {
    super.initState();
    _loadCollections();
  }

  @override
  void didUpdateWidget(covariant HomeScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.collectionsReady != widget.collectionsReady ||
        (widget.collectionsReady && !identical(oldWidget.tracks, widget.tracks))) {
      _loadCollections();
    }
  }

  void _loadCollections() {
    if (!widget.collectionsReady) {
      albumsFuture = Future<List<LibraryCollection>>.value(const []);
      artistsFuture = Future<List<LibraryCollection>>.value(const []);
      return;
    }
    final customLoader = widget.loadCollections;
    // Home needs only a dozen album and artist cards. Fetch representative
    // rows instead of every track and its extended metadata; full contents
    // are queried only when a card is opened.
    Future<List<LibraryCollection>> load(String kind) => customLoader != null
        ? customLoader(kind)
        : LibraryDatabase.instance.loadCollectionPreviews(kind, limit: 12);
    albumsFuture = load('Álbumes');
    artistsFuture = load('Artistas');
  }

  String get greeting {
    final hour = DateTime.now().hour;
    return hour < 12 ? 'Buenos días' : hour < 19 ? 'Buenas tardes' : 'Buenas noches';
  }

  @override Widget build(BuildContext context) {
    final shortcuts = [
      ('Favoritos', Icons.favorite, const Color(0xFF382634)),
      ('Listas', Icons.queue_music_rounded, const Color(0xFF292B43)),
      ('Recientes', Icons.history, const Color(0xFF3B2D27)),
      ('Álbumes', Icons.album, const Color(0xFF263746)),
      ('Artistas', Icons.person, const Color(0xFF3B3345)),
      ('Canciones', Icons.music_note, const Color(0xFF34313B)),
    ];
    final compactWidth = MediaQuery.sizeOf(context).width < 380;
    return ListView(padding: EdgeInsets.fromLTRB(compactWidth ? 16 : 18, 16, compactWidth ? 16 : 18, 28), children: [
      Text(greeting, maxLines: 1, overflow: TextOverflow.ellipsis, style: Theme.of(context).textTheme.headlineMedium?.copyWith(fontSize: compactWidth ? 27 : 30, fontWeight: FontWeight.w800)),
      const SizedBox(height: 4),
      Text('Tu música, en un solo lugar', style: Theme.of(context).textTheme.bodyMedium?.copyWith(color: Colors.white70)),
      const SizedBox(height: 18),
      // Keep the first-install / empty-library state near the top of the
      // scroll view so it is visible while the initial SAF scan is running.
      if (tracks.isEmpty) Card(color: const Color(0xFF24232D), child: Padding(padding: const EdgeInsets.all(18), child: Column(children: [
        Icon(scanningLibrary ? Icons.sync_rounded : Icons.library_music_outlined, size: 40), const SizedBox(height: 10),
        Text(scanningLibrary ? 'Buscando tu música' : 'Tu biblioteca está lista para comenzar'),
        Text(scanningLibrary
          ? 'Estamos leyendo la carpeta seleccionada. Tus canciones aparecerán aquí al terminar.'
          : 'Selecciona una carpeta para explorar tu música local.', textAlign: TextAlign.center),
        if (scanningLibrary) const Padding(
          padding: EdgeInsets.only(top: 12),
          child: LinearProgressIndicator(minHeight: 2),
        ) else TextButton(onPressed: onLibrary, child: const Text('Elegir carpeta')),
      ]))),
      const SizedBox(height: 18),
      GridView.builder(shrinkWrap: true, physics: const NeverScrollableScrollPhysics(),
        itemCount: shortcuts.length, gridDelegate: SliverGridDelegateWithFixedCrossAxisCount(
          crossAxisCount: 2, mainAxisSpacing: 8, crossAxisSpacing: 8, childAspectRatio: compactWidth ? 2.3 : 2.55),
        itemBuilder: (context, index) {
          final item = shortcuts[index];
          return Material(color: item.$3, borderRadius: BorderRadius.circular(8),
            child: InkWell(borderRadius: BorderRadius.circular(12), onTap: () => onShortcut(item.$1),
              child: Padding(padding: const EdgeInsets.symmetric(horizontal: 12),
                child: Row(children: [
                  Icon(item.$2, color: const Color(0xFFD6C8F4), size: 22),
                  const SizedBox(width: 9),
                  Expanded(child: Text(item.$1, maxLines: 2, overflow: TextOverflow.ellipsis,
                    style: const TextStyle(fontWeight: FontWeight.w600))),
                ]))),
          );
        }),
      const SizedBox(height: 24),
      _sectionHeader(context, 'Escuchado recientemente', onViewAll: () => onShortcut('Recientes'), viewAllKey: 'home-view-all-recents'),
      if (recentTracks.isEmpty)
        const Padding(padding: EdgeInsets.symmetric(vertical: 18), child: Text('Las canciones que reproduzcas aparecerán aquí.', style: TextStyle(color: Colors.white60)))
      else SizedBox(height: 178, child: ListView.separated(scrollDirection: Axis.horizontal,
        itemCount: recentTracks.take(12).length, separatorBuilder: (_, __) => const SizedBox(width: 12),
        itemBuilder: (_, i) {
          final track = recentTracks[i];
          return SizedBox(width: 118, child: InkWell(onTap: () {
            final queue = recentTracks.take(12).toList(growable: false);
            if (onPlayQueue != null) {
              onPlayQueue!(queue, i);
            } else {
              onPlay(track);
            }
          }, child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            _HomeArtwork(uri: track.uri, size: 118, onLoadArtwork: onLoadArtwork, fallbackIcon: Icons.album),
            const SizedBox(height: 8), Text(track.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w600)),
            Text(track.artist, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white60, fontSize: 12)),
          ])));
        })),
      const SizedBox(height: 24),
      _sectionHeader(context, 'Tus álbumes', onViewAll: () => onShortcut('Álbumes'), viewAllKey: 'home-view-all-albums'),
      FutureBuilder<List<LibraryCollection>>(
        future: albumsFuture,
        builder: (context, snapshot) {
          final albums = snapshot.data ?? const <LibraryCollection>[];
          if (snapshot.connectionState == ConnectionState.waiting) {
            return const SizedBox(height: 100, child: Center(child: CircularProgressIndicator()));
          }
          if (albums.isEmpty) return const Text('Tus álbumes aparecerán aquí cuando la biblioteca tenga música etiquetada.');
          return SizedBox(height: 178, child: ListView.separated(scrollDirection: Axis.horizontal,
            itemCount: albums.length > 12 ? 12 : albums.length,
            separatorBuilder: (_, __) => const SizedBox(width: 12),
            itemBuilder: (_, i) {
              final album = albums[i];
              return SizedBox(width: 118, child: InkWell(onTap: () => onOpenCollection(album, false), child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                _HomeArtwork(uri: album.tracks.first.uri, size: 118, onLoadArtwork: onLoadArtwork, fallbackIcon: Icons.album),
                const SizedBox(height: 8), Text(album.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w600)),
                Text(album.artist, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white60, fontSize: 12)),
              ])));
            }));
        }),
      const SizedBox(height: 24),
      _sectionHeader(context, 'Artistas que escuchas', onViewAll: () => onShortcut('Artistas'), viewAllKey: 'home-view-all-artists'),
      FutureBuilder<List<LibraryCollection>>(
        future: artistsFuture,
        builder: (context, snapshot) {
          final artists = snapshot.data ?? const <LibraryCollection>[];
          if (snapshot.connectionState == ConnectionState.waiting) {
            return const SizedBox(height: 90, child: Center(child: CircularProgressIndicator()));
          }
          if (artists.isEmpty) return const Text('Los artistas de tu colección aparecerán aquí.');
          return SizedBox(height: 136, child: ListView.separated(scrollDirection: Axis.horizontal,
            itemCount: artists.length > 12 ? 12 : artists.length,
            separatorBuilder: (_, __) => const SizedBox(width: 14),
            itemBuilder: (_, i) {
              final artist = artists[i];
              return SizedBox(width: 104, child: InkWell(onTap: () => onOpenCollection(artist, true), child: Column(children: [
                _HomeArtwork(uri: artist.tracks.first.uri, size: 82, isCircle: true, onLoadArtwork: onLoadArtwork, fallbackIcon: Icons.person),
                const SizedBox(height: 8), Text(artist.title, maxLines: 1, overflow: TextOverflow.ellipsis, textAlign: TextAlign.center),
              ])));
            }));
        }),

    ]);
  }

  Widget _sectionHeader(
    BuildContext context,
    String title, {
    VoidCallback? onViewAll,
    String? viewAllKey,
  }) => Padding(
    padding: const EdgeInsets.only(bottom: 12),
    child: Row(
      children: [
        Expanded(
          child: Text(
            title,
            style: Theme.of(context).textTheme.titleLarge?.copyWith(
              fontWeight: FontWeight.bold,
            ),
          ),
        ),
        if (onViewAll != null)
          TextButton(
            key: viewAllKey == null ? null : ValueKey(viewAllKey),
            onPressed: onViewAll,
            style: TextButton.styleFrom(
              foregroundColor: Colors.white70,
              visualDensity: VisualDensity.compact,
              padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
              minimumSize: const Size(0, 32),
            ),
            child: const Text('Ver todo'),
          ),
      ],
    ),
  );
}

class _HomeArtwork extends StatefulWidget {
  const _HomeArtwork({
    required this.uri,
    required this.size,
    required this.onLoadArtwork,
    required this.fallbackIcon,
    this.isCircle = false,
  });

  final String uri;
  final double size;
  final bool isCircle;
  final Future<String?> Function(String uri) onLoadArtwork;
  final IconData fallbackIcon;

  @override
  State<_HomeArtwork> createState() => _HomeArtworkState();
}

class _HomeArtworkState extends State<_HomeArtwork> {
  late Future<String?> artworkFuture;

  @override
  void initState() {
    super.initState();
    artworkFuture = widget.onLoadArtwork(widget.uri);
  }

  @override
  void didUpdateWidget(covariant _HomeArtwork oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.uri != widget.uri) {
      artworkFuture = widget.onLoadArtwork(widget.uri);
    }
  }

  @override
  Widget build(BuildContext context) {
    final radius = widget.isCircle
        ? BorderRadius.circular(widget.size / 2)
        : BorderRadius.circular(8);
    return FutureBuilder<String?>(
      future: artworkFuture,
      builder: (context, snapshot) {
        final path = snapshot.data;
        if (path != null && path.isNotEmpty) {
          return ClipRRect(
            borderRadius: radius,
            child: Image.file(
              File(path),
              width: widget.size,
              height: widget.size,
              fit: BoxFit.cover,
              cacheWidth: 256,
              cacheHeight: 256,
              errorBuilder: (_, __, ___) => _placeholder(radius),
            ),
          );
        }
        return _placeholder(radius);
      },
    );
  }

  Widget _placeholder(BorderRadius radius) => Container(
    width: widget.size,
    height: widget.size,
    decoration: BoxDecoration(
      color: const Color(0xFF292B34),
      borderRadius: radius,
    ),
    child: Icon(widget.fallbackIcon, size: widget.size * 0.4,
      color: const Color(0xFFB6A0E8)),
  );
}
