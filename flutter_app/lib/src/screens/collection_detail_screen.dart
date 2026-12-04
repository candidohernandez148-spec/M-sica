import 'dart:io';
import 'package:flutter/material.dart';
import '../models/track.dart';

class CollectionDetailScreen extends StatefulWidget {
  const CollectionDetailScreen({
    super.key,
    required this.title,
    required this.tracks,
    required this.isArtist,
    required this.onPlay,
    required this.onPlayTrack,
    required this.onLoadArtwork,
  });

  final String title;
  final List<MusicTrack> tracks;
  final bool isArtist;
  final ValueChanged<List<MusicTrack>> onPlay;
  final ValueChanged<MusicTrack> onPlayTrack;
  final Future<String?> Function(String uri) onLoadArtwork;

  @override
  State<CollectionDetailScreen> createState() => _CollectionDetailScreenState();
}

class _CollectionDetailScreenState extends State<CollectionDetailScreen> {
  late Future<String?> artworkFuture;

  @override
  void initState() {
    super.initState();
    artworkFuture = widget.tracks.isEmpty
        ? Future<String?>.value(null)
        : widget.onLoadArtwork(widget.tracks.first.uri);
  }

  @override
  void didUpdateWidget(covariant CollectionDetailScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    final oldUri = oldWidget.tracks.isEmpty ? null : oldWidget.tracks.first.uri;
    final newUri = widget.tracks.isEmpty ? null : widget.tracks.first.uri;
    if (oldUri != newUri) {
      artworkFuture = newUri == null
          ? Future<String?>.value(null)
          : widget.onLoadArtwork(newUri);
    }
  }

  @override
  Widget build(BuildContext context) {
    final artworkSize = (MediaQuery.sizeOf(context).width - 48)
        .clamp(0.0, 292.0).toDouble();
    final ordered = [...widget.tracks]..sort((a, b) {
      if (a.trackNumber > 0 && b.trackNumber > 0) return a.trackNumber.compareTo(b.trackNumber);
      return a.title.toLowerCase().compareTo(b.title.toLowerCase());
    });
    final artist = widget.isArtist ? widget.title : (ordered.isNotEmpty ? (ordered.first.albumArtist.isNotEmpty ? ordered.first.albumArtist : ordered.first.artist) : '');
    final albumCount = ordered.map((track) => track.album.trim()).where((name) => name.isNotEmpty).toSet().length;
    return Scaffold(
      appBar: AppBar(title: Text(widget.isArtist ? 'Artista' : 'Álbum')),
      body: CustomScrollView(slivers: [
        SliverToBoxAdapter(child: Padding(
          padding: const EdgeInsets.fromLTRB(18, 18, 18, 18),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Center(child: FutureBuilder<String?>(
              future: artworkFuture,
              builder: (context, snapshot) {
                final path = snapshot.data;
                final shape = BoxDecoration(
                  color: const Color(0xFF292631),
                  borderRadius: BorderRadius.circular(widget.isArtist ? artworkSize / 2 : 12),
                );
                if (path == null || path.isEmpty) {
                  return Container(width: artworkSize, height: artworkSize, decoration: shape,
                    child: Icon(widget.isArtist ? Icons.person_rounded : Icons.album_rounded,
                      size: artworkSize * .49, color: const Color(0xFFD6C8F4)));
                }
                return ClipRRect(
                  borderRadius: BorderRadius.circular(widget.isArtist ? artworkSize / 2 : 18),
                  child: Image.file(File(path), width: artworkSize, height: artworkSize, fit: BoxFit.cover, cacheWidth: 352, cacheHeight: 352,
                    errorBuilder: (_, __, ___) => Container(width: artworkSize, height: artworkSize, decoration: shape,
                      child: Icon(widget.isArtist ? Icons.person_rounded : Icons.album_rounded,
                        size: artworkSize * .49, color: const Color(0xFFD6C8F4)))),
                );
              },
            )),
            const SizedBox(height: 24),
            Text(widget.title, style: Theme.of(context).textTheme.headlineMedium?.copyWith(fontWeight: FontWeight.w800)),
            if (!widget.isArtist && artist.isNotEmpty) Padding(
              padding: const EdgeInsets.only(top: 5),
              child: Text(artist, style: TextStyle(color: Colors.white.withValues(alpha: .68))),
            ),
            if (widget.isArtist && albumCount > 0) Padding(
              padding: const EdgeInsets.only(top: 5),
              child: Text('$albumCount álbumes · ${ordered.length} canciones', style: TextStyle(color: Colors.white.withValues(alpha: .68))),
            ),
            if (!widget.isArtist) Padding(
              padding: const EdgeInsets.only(top: 5),
              child: Text(ordered.length.toString() + ' canciones · Biblioteca local' + (ordered.isNotEmpty && ordered.first.year.isNotEmpty ? ' · ${ordered.first.year}' : ''), style: TextStyle(color: Colors.white.withValues(alpha: .58))),
            ),
            const SizedBox(height: 16),
            Row(children: [
              FilledButton.icon(
                onPressed: ordered.isEmpty ? null : () => widget.onPlay(ordered),
                icon: const Icon(Icons.play_arrow_rounded),
                label: const Text('Reproducir'),
              ),
              const SizedBox(width: 10),
              TextButton.icon(
                onPressed: ordered.isEmpty ? null : () => widget.onPlay([...ordered]..shuffle()),
                icon: const Icon(Icons.shuffle_rounded),
                label: const Text('Aleatorio'),
              ),
            ]),
          ]),
        )),
        SliverList(delegate: SliverChildBuilderDelegate(
          (context, index) {
            final track = ordered[index];
            return ListTile(
              leading: Text(track.trackNumber > 0 ? track.trackNumber.toString() : (index + 1).toString(),
                style: const TextStyle(color: Colors.white54)),
              title: Text(track.title, maxLines: 1, overflow: TextOverflow.ellipsis),
              subtitle: Text(track.artist, maxLines: 1, overflow: TextOverflow.ellipsis),
              onTap: () => widget.onPlayTrack(track),
            );
          },
          childCount: ordered.length,
        )),
      ]),
    );
  }
}
