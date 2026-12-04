import 'dart:io';
import 'package:flutter/material.dart';
import '../models/track.dart';

class CollectionDetailScreen extends StatelessWidget {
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
  Widget build(BuildContext context) {
    final ordered = [...tracks]..sort((a, b) {
      if (a.trackNumber > 0 && b.trackNumber > 0) return a.trackNumber.compareTo(b.trackNumber);
      return a.title.toLowerCase().compareTo(b.title.toLowerCase());
    });
    final album = !isArtist && ordered.isNotEmpty ? ordered.first.album : '';
    final artist = isArtist ? title : (ordered.isNotEmpty ? (ordered.first.albumArtist.isNotEmpty ? ordered.first.albumArtist : ordered.first.artist) : '');
    final albumCount = ordered.map((track) => track.album.trim()).where((name) => name.isNotEmpty).toSet().length;
    return Scaffold(
      appBar: AppBar(title: Text(isArtist ? 'Artista' : 'Álbum')),
      body: CustomScrollView(slivers: [
        SliverToBoxAdapter(child: Padding(
          padding: const EdgeInsets.fromLTRB(22, 22, 22, 18),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Center(child: FutureBuilder<String?>(
              future: ordered.isEmpty ? Future<String?>.value(null) : onLoadArtwork(ordered.first.uri),
              builder: (context, snapshot) {
                final path = snapshot.data;
                final shape = BoxDecoration(
                  color: const Color(0xFF292631),
                  borderRadius: BorderRadius.circular(isArtist ? 88 : 18),
                );
                if (path == null || path.isEmpty) {
                  return Container(width: 176, height: 176, decoration: shape,
                    child: Icon(isArtist ? Icons.person_rounded : Icons.album_rounded,
                      size: 86, color: const Color(0xFFD6C8F4)));
                }
                return ClipRRect(
                  borderRadius: BorderRadius.circular(isArtist ? 88 : 18),
                  child: Image.file(File(path), width: 176, height: 176, fit: BoxFit.cover,
                    errorBuilder: (_, __, ___) => Container(width: 176, height: 176, decoration: shape,
                      child: Icon(isArtist ? Icons.person_rounded : Icons.album_rounded,
                        size: 86, color: const Color(0xFFD6C8F4)))),
                );
              },
            )),
            const SizedBox(height: 22),
            Text(title, style: Theme.of(context).textTheme.headlineMedium?.copyWith(fontWeight: FontWeight.w800)),
            if (!isArtist && artist.isNotEmpty) Padding(
              padding: const EdgeInsets.only(top: 5),
              child: Text(artist, style: TextStyle(color: Colors.white.withValues(alpha: .68))),
            ),
            if (isArtist && album.isNotEmpty) Padding(
              padding: const EdgeInsets.only(top: 5),
              child: Text('$albumCount álbumes · ${ordered.length} canciones', style: TextStyle(color: Colors.white.withValues(alpha: .68))),
            ),
            if (!isArtist) Padding(
              padding: const EdgeInsets.only(top: 5),
              child: Text(ordered.length.toString() + ' canciones · Biblioteca local', style: TextStyle(color: Colors.white.withValues(alpha: .58))),
            ),
            const SizedBox(height: 16),
            Row(children: [
              FilledButton.icon(
                onPressed: ordered.isEmpty ? null : () => onPlay(ordered),
                icon: const Icon(Icons.play_arrow_rounded),
                label: const Text('Reproducir'),
              ),
              const SizedBox(width: 10),
              TextButton.icon(
                onPressed: ordered.isEmpty ? null : () => onPlay([...ordered]..shuffle()),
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
              onTap: () => onPlayTrack(track),
            );
          },
          childCount: ordered.length,
        )),
      ]),
    );
  }
}
