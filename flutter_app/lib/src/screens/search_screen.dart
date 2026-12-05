import 'dart:async';
import 'dart:io';
import 'package:flutter/material.dart';
import '../data/library_database.dart';
import '../models/track.dart';

class SearchScreen extends StatefulWidget {
  const SearchScreen({
    super.key,
    required this.tracks,
    required this.onPlay,
    this.onAddToQueue,
    this.onPlayQueue,
    required this.onLoadArtwork,
    this.onSearchTracks,
    this.onExplore,
    this.favoritesCount = 0,
  });

  final List<MusicTrack> tracks;
  final ValueChanged<MusicTrack> onPlay;
  final ValueChanged<MusicTrack>? onAddToQueue;
  final void Function(List<MusicTrack>, int)? onPlayQueue;
  final Future<String?> Function(String uri) onLoadArtwork;

  /// Optional search source for deterministic widget tests or alternate
  /// local catalog providers. Production defaults to the SQLite library.
  final Future<List<MusicTrack>> Function(String query)? onSearchTracks;
  final ValueChanged<String>? onExplore;
  final int favoritesCount;

  @override
  State<SearchScreen> createState() => _SearchScreenState();
}

class _SearchScreenState extends State<SearchScreen> {
  String query = '';
  late final TextEditingController controller;
  Future<List<MusicTrack>>? searchFuture;
  Timer? searchDebounce;
  bool searchPending = false;

  @override
  void initState() {
    super.initState();
    controller = TextEditingController();
  }

  @override
  void dispose() {
    searchDebounce?.cancel();
    controller.dispose();
    super.dispose();
  }

  void _search(String value) {
    query = value;
    searchDebounce?.cancel();
    final clean = value.trim();
    if (clean.isEmpty) {
      searchFuture = null;
      searchPending = false;
      return;
    }

    // Show immediate feedback, but defer SQLite work until typing pauses.
    searchPending = true;
    searchDebounce = Timer(const Duration(milliseconds: 250), () {
      if (!mounted) return;
      final searchTracks =
          widget.onSearchTracks ?? LibraryDatabase.instance.searchTracks;
      setState(() {
        searchFuture = searchTracks(clean);
        searchPending = false;
      });
    });
  }

  @override
  void didUpdateWidget(covariant SearchScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (!identical(oldWidget.tracks, widget.tracks) && query.trim().isNotEmpty) {
      _search(query);
    }
  }

  @override
  Widget build(BuildContext context) {
    final compactWidth = MediaQuery.sizeOf(context).width < 380;
    final hasQuery = query.trim().isNotEmpty;
    return Column(children: [
      Padding(
        padding: EdgeInsets.all(compactWidth ? 14 : 16),
        child: TextField(
          controller: controller,
          onChanged: (value) => setState(() => _search(value)),
          decoration: InputDecoration(
            hintText: '¿Qué quieres escuchar?',
            prefixIcon: const Icon(Icons.search),
            suffixIcon: hasQuery ? IconButton(tooltip: 'Limpiar búsqueda', icon: const Icon(Icons.close_rounded), onPressed: () { controller.clear(); setState(() => _search('')); }) : null,
            filled: true,
            border: OutlineInputBorder(
              borderRadius: BorderRadius.circular(15),
              borderSide: BorderSide.none,
            ),
          ),
        ),
      ),
      Expanded(
        child: !hasQuery
            ? _ExploreGrid(tracks: widget.tracks, favoritesCount: widget.favoritesCount, onExplore: widget.onExplore)
            : searchPending
                ? const Center(child: CircularProgressIndicator())
                : FutureBuilder<List<MusicTrack>>(
                future: searchFuture,
                builder: (context, snapshot) {
                  if (snapshot.connectionState == ConnectionState.waiting) {
                    return const Center(child: CircularProgressIndicator());
                  }
                  if (snapshot.hasError) {
                    return const Center(
                        child: Text('No se pudo buscar en la biblioteca'));
                  }
                  final found = snapshot.data ?? const <MusicTrack>[];
                  if (found.isEmpty) {
                    return const Center(
                        child: Text('No encontramos resultados'));
                  }
                  return ListView.builder(
                    itemCount: found.length,
                    itemBuilder: (context, index) {
                      final track = found[index];
                      return Dismissible(
                        key: ValueKey('search-add-${track.uri}'),
                        direction: widget.onAddToQueue == null
                            ? DismissDirection.none
                            : DismissDirection.startToEnd,
                        confirmDismiss: (_) async {
                          widget.onAddToQueue?.call(track);
                          return false;
                        },
                        background: Container(
                          margin: const EdgeInsets.symmetric(horizontal: 8, vertical: 2),
                          padding: const EdgeInsets.symmetric(horizontal: 18),
                          alignment: Alignment.centerLeft,
                          decoration: BoxDecoration(
                            color: const Color(0xFFB6A0E8).withValues(alpha: .18),
                            borderRadius: BorderRadius.circular(12),
                          ),
                          child: const Row(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              Icon(Icons.queue_music_rounded, color: Color(0xFFB6A0E8)),
                              SizedBox(width: 8),
                              Text('Añadir a A continuación',
                                  style: TextStyle(color: Color(0xFFB6A0E8), fontWeight: FontWeight.w700)),
                            ],
                          ),
                        ),
                        child: ListTile(
                          leading: _SearchArtwork(
                            uri: track.uri,
                            onLoadArtwork: widget.onLoadArtwork,
                          ),
                          title: Text(track.title,
                              maxLines: 1, overflow: TextOverflow.ellipsis),
                          subtitle: Text([track.artist, if (track.album.isNotEmpty && track.album != 'Álbum desconocido') track.album].join(' · '),
                              maxLines: 1, overflow: TextOverflow.ellipsis),
                          trailing: widget.onAddToQueue == null ? null : IconButton(
                            tooltip: 'Añadir a la cola',
                            icon: const Icon(Icons.queue_music_rounded),
                            onPressed: () => widget.onAddToQueue?.call(track),
                          ),
                          onTap: () {
                            if (widget.onPlayQueue != null) {
                              widget.onPlayQueue!(found, index);
                            } else {
                              widget.onPlay(track);
                            }
                          },
                        ),
                      );
                    },
                  );
                },
              ),
      ),
    ]);
  }
}

class _ExploreGrid extends StatelessWidget {
  const _ExploreGrid({required this.tracks, required this.favoritesCount, required this.onExplore});
  final List<MusicTrack> tracks;
  final int favoritesCount;
  final ValueChanged<String>? onExplore;

  @override
  Widget build(BuildContext context) {
    final albums = tracks.map((track) => track.album).where((value) => value.isNotEmpty && value != 'Álbum desconocido').toSet().length;
    final artists = tracks.map((track) => track.artist).where((value) => value.isNotEmpty && value != 'Artista desconocido').toSet().length;
    final genres = tracks.map((track) => track.genre).where((value) => value.trim().isNotEmpty).toSet().length;
    final flac = tracks.where((track) => track.format.toLowerCase() == 'flac').length;
    final mp3 = tracks.where((track) => track.format.toLowerCase() == 'mp3').length;
    final categories = <(String, String, IconData, Color)>[
      ('Favoritos', '$favoritesCount canciones', Icons.favorite_rounded, const Color(0xFF754D69)),
      ('Álbumes', '$albums colecciones', Icons.album_rounded, const Color(0xFF485C78)),
      ('Artistas', '$artists artistas', Icons.person_rounded, const Color(0xFF66558A)),
      ('Géneros', '$genres géneros locales', Icons.graphic_eq_rounded, const Color(0xFF80634C)),
      ('Listas', 'Tus listas personales', Icons.queue_music_rounded, const Color(0xFF51566B)),
      ('FLAC Lossless', '$flac pistas sin pérdida', Icons.graphic_eq_rounded, const Color(0xFF4B5D70)),
      ('MP3', '$mp3 pistas', Icons.audiotrack_rounded, const Color(0xFF725A49)),
      ('Todo', tracks.length.toString() + ' canciones', Icons.library_music_rounded, const Color(0xFF555B70)),
    ];
    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 4, 16, 20),
      children: [
        const Text('Explorar tu música', style: TextStyle(fontSize: 19, fontWeight: FontWeight.w700)),
        const SizedBox(height: 5),
        Text('Descubre lo que ya tienes guardado en tu dispositivo', style: TextStyle(color: Theme.of(context).colorScheme.onSurfaceVariant, fontSize: 13)),
        const SizedBox(height: 16),
        GridView.builder(
          shrinkWrap: true,
          physics: const NeverScrollableScrollPhysics(),
          itemCount: categories.length,
          gridDelegate: const SliverGridDelegateWithFixedCrossAxisCount(
            crossAxisCount: 2, crossAxisSpacing: 12, mainAxisSpacing: 12, childAspectRatio: 1.65,
          ),
          itemBuilder: (context, index) {
            final item = categories[index];
            return Material(
              color: item.$4,
              borderRadius: BorderRadius.circular(16),
              clipBehavior: Clip.antiAlias,
              child: InkWell(
                key: ValueKey('explore-category-${item.$1}'),
                onTap: onExplore == null ? null : () => onExplore!(item.$1),
                child: Padding(
                  padding: const EdgeInsets.all(14),
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisAlignment: MainAxisAlignment.spaceBetween, children: [
                    Icon(item.$3, color: Colors.white, size: 25),
                    Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Text(item.$1, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white, fontWeight: FontWeight.w700, fontSize: 16)),
                      Text(item.$2, maxLines: 1, overflow: TextOverflow.ellipsis, style: TextStyle(color: Colors.white.withValues(alpha: .78), fontSize: 11)),
                    ]),
                  ]),
                ),
              ),
            );
          },
        ),
      ],
    );
  }
}

class _SearchArtwork extends StatefulWidget {
  const _SearchArtwork({required this.uri, required this.onLoadArtwork});
  final String uri;
  final Future<String?> Function(String uri) onLoadArtwork;

  @override
  State<_SearchArtwork> createState() => _SearchArtworkState();
}

class _SearchArtworkState extends State<_SearchArtwork> {
  late Future<String?> artworkFuture;

  @override
  void initState() {
    super.initState();
    artworkFuture = widget.onLoadArtwork(widget.uri);
  }

  @override
  void didUpdateWidget(covariant _SearchArtwork oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.uri != widget.uri) {
      artworkFuture = widget.onLoadArtwork(widget.uri);
    }
  }

  @override
  Widget build(BuildContext context) => FutureBuilder<String?>(
        future: artworkFuture,
        builder: (context, snapshot) {
          final path = snapshot.data;
          if (path == null || path.isEmpty) {
            return const CircleAvatar(child: Icon(Icons.music_note));
          }
          return ClipRRect(
            borderRadius: BorderRadius.circular(8),
            child: Image.file(
              File(path),
              width: 48,
              height: 48,
              fit: BoxFit.cover,
              cacheWidth: 128,
              cacheHeight: 128,
              errorBuilder: (_, __, ___) =>
                  const CircleAvatar(child: Icon(Icons.music_note)),
            ),
          );
        },
      );
}
