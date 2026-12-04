import 'dart:io';
import 'package:flutter/material.dart';
import '../data/local_music_database.dart';
import '../models/track.dart';

class SearchScreen extends StatefulWidget {
  const SearchScreen({
    super.key,
    required this.tracks,
    required this.onPlay,
    required this.onLoadArtwork,
    this.onSearchTracks,
  });

  final List<MusicTrack> tracks;
  final ValueChanged<MusicTrack> onPlay;
  final Future<String?> Function(String uri) onLoadArtwork;

  /// Optional search source for deterministic widget tests or alternate
  /// local catalog providers. Production defaults to the SQLite library.
  final Future<List<MusicTrack>> Function(String query)? onSearchTracks;

  @override
  State<SearchScreen> createState() => _SearchScreenState();
}

class _SearchScreenState extends State<SearchScreen> {
  String query = '';
  Future<List<MusicTrack>>? searchFuture;

  void _search(String value) {
    query = value;
    final clean = value.trim();
    if (clean.isEmpty) {
      searchFuture = null;
      return;
    }
    final searchTracks =
        widget.onSearchTracks ?? LocalMusicDatabase.instance.searchTracks;
    searchFuture = searchTracks(clean);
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
          onChanged: (value) => setState(() => _search(value)),
          decoration: InputDecoration(
            hintText: '¿Qué quieres escuchar?',
            prefixIcon: const Icon(Icons.search),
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
            ? const Center(child: Text('Explora tu colección local'))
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
                      return ListTile(
                        leading: _SearchArtwork(
                          uri: track.uri,
                          onLoadArtwork: widget.onLoadArtwork,
                        ),
                        title: Text(track.title,
                            maxLines: 1, overflow: TextOverflow.ellipsis),
                        subtitle: Text(track.artist,
                            maxLines: 1, overflow: TextOverflow.ellipsis),
                        onTap: () => widget.onPlay(track),
                      );
                    },
                  );
                },
              ),
      ),
    ]);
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
