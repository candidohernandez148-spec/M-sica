import 'dart:io';
import 'package:flutter/material.dart';
import '../models/track.dart';

class CollectionDetailScreen extends StatefulWidget {
  const CollectionDetailScreen({
    super.key,
    required this.title,
    required this.tracks,
    required this.isArtist,
    this.isGenre = false,
    required this.onPlay,
    required this.onPlayTrack,
    required this.onLoadArtwork,
  });

  final String title;
  final List<MusicTrack> tracks;
  final bool isArtist;
  final bool isGenre;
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

  int _discNumber(MusicTrack track) =>
      int.tryParse(track.discNumber.split('/').first.trim()) ?? 1;

  String _songCount(int count) =>
      count == 1 ? '1 canción' : '$count canciones';

  String _albumCountLabel(int count) =>
      count == 1 ? '1 álbum' : '$count álbumes';

  List<MusicTrack> _orderedTracks() {
    final result = [...widget.tracks];
    result.sort((a, b) {
      final discOrder = _discNumber(a).compareTo(_discNumber(b));
      if (discOrder != 0) return discOrder;
      if (a.trackNumber > 0 && b.trackNumber > 0) {
        final trackOrder = a.trackNumber.compareTo(b.trackNumber);
        if (trackOrder != 0) return trackOrder;
      } else if (a.trackNumber > 0) {
        return -1;
      } else if (b.trackNumber > 0) {
        return 1;
      }
      return a.title.toLowerCase().compareTo(b.title.toLowerCase());
    });
    return result;
  }

  @override
  Widget build(BuildContext context) {
    final artworkSize = (MediaQuery.sizeOf(context).width - 48)
        .clamp(0.0, 292.0).toDouble();
    final ordered = _orderedTracks();
    final artist = widget.isArtist
        ? widget.title
        : (ordered.isNotEmpty
            ? (ordered.first.albumArtist.isNotEmpty
                ? ordered.first.albumArtist
                : ordered.first.artist)
            : '');
    final albumGroups = <String, List<MusicTrack>>{};
    for (final track in ordered) {
      final name = track.album.trim().isEmpty ||
              track.album == 'Álbum desconocido'
          ? 'Sin álbum'
          : track.album.trim();
      final key = '${name.toLowerCase()}::${track.year.trim()}';
      albumGroups.putIfAbsent(key, () => <MusicTrack>[]).add(track);
    }
    final albums = albumGroups.values.toList()
      ..sort((a, b) {
        final titleOrder = a.first.album.toLowerCase()
            .compareTo(b.first.album.toLowerCase());
        if (titleOrder != 0) return titleOrder;
        return a.first.year.compareTo(b.first.year);
      });
    final albumCount = albums.length;
    final detailKind = widget.isArtist
        ? 'Artista'
        : widget.isGenre
            ? 'Género'
            : 'Álbum';

    return GestureDetector(
      key: const ValueKey('collection-detail-swipe-back'),
      behavior: HitTestBehavior.translucent,
      onHorizontalDragEnd: (details) {
        final velocity = details.primaryVelocity ?? 0;
        // A right swipe returns to the previous collection or main tab.
        if (velocity > 350 && Navigator.of(context).canPop()) {
          Navigator.of(context).maybePop();
        }
      },
      child: Scaffold(
      appBar: AppBar(title: Text(detailKind)),
      body: CustomScrollView(slivers: [
        SliverToBoxAdapter(child: Padding(
          padding: const EdgeInsets.fromLTRB(18, 18, 18, 18),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Center(child: FutureBuilder<String?>(
              future: artworkFuture,
              builder: (context, snapshot) {
                final path = snapshot.data;
                final fallbackIcon = widget.isArtist
                    ? Icons.person_rounded
                    : widget.isGenre
                        ? Icons.graphic_eq_rounded
                        : Icons.album_rounded;
                final shape = BoxDecoration(
                  color: const Color(0xFF292631),
                  borderRadius: BorderRadius.circular(
                      widget.isArtist ? artworkSize / 2 : 12),
                );
                if (path == null || path.isEmpty) {
                  return Container(width: artworkSize, height: artworkSize,
                    decoration: shape,
                    child: Icon(fallbackIcon, size: artworkSize * .49,
                      color: const Color(0xFFD6C8F4)));
                }
                return ClipRRect(
                  borderRadius: BorderRadius.circular(
                      widget.isArtist ? artworkSize / 2 : 12),
                  child: Image.file(File(path), width: artworkSize,
                    height: artworkSize, fit: BoxFit.cover,
                    cacheWidth: 352, cacheHeight: 352,
                    errorBuilder: (_, __, ___) => Container(
                      width: artworkSize, height: artworkSize,
                      decoration: shape,
                      child: Icon(fallbackIcon, size: artworkSize * .49,
                        color: const Color(0xFFD6C8F4))),
                  ),
                );
              },
            )),
            const SizedBox(height: 24),
            Text(widget.title, style: Theme.of(context).textTheme.headlineMedium
                ?.copyWith(fontWeight: FontWeight.w800)),
            if (!widget.isArtist && !widget.isGenre && artist.isNotEmpty)
              Padding(
                padding: const EdgeInsets.only(top: 5),
                child: Text(artist,
                    style: TextStyle(color: Colors.white.withValues(alpha: .68))),
              ),
            if (widget.isArtist)
              Padding(
                padding: const EdgeInsets.only(top: 5),
                child: Text('${_albumCountLabel(albumCount)} · ${_songCount(ordered.length)}',
                    style: TextStyle(color: Colors.white.withValues(alpha: .68))),
              ),
            if (widget.isGenre)
              Padding(
                padding: const EdgeInsets.only(top: 5),
                child: Text('${_songCount(ordered.length)} · Género local',
                    style: TextStyle(color: Colors.white.withValues(alpha: .68))),
              ),
            if (!widget.isArtist && !widget.isGenre)
              Padding(
                padding: const EdgeInsets.only(top: 5),
                child: Text('${ordered.length} canciones · Biblioteca local' +
                    (ordered.isNotEmpty && ordered.first.year.isNotEmpty
                        ? ' · ${ordered.first.year}' : ''),
                    style: TextStyle(color: Colors.white.withValues(alpha: .58))),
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
                onPressed: ordered.isEmpty
                    ? null : () => widget.onPlay([...ordered]..shuffle()),
                icon: const Icon(Icons.shuffle_rounded),
                label: const Text('Aleatorio'),
              ),
            ]),
          ]),
        )),
        if (widget.isArtist && albums.isNotEmpty) ...[
          const SliverToBoxAdapter(
            child: Padding(
              padding: EdgeInsets.fromLTRB(18, 4, 18, 10),
              child: Text('Álbumes', style: TextStyle(
                fontSize: 19, fontWeight: FontWeight.w800)),
            ),
          ),
          SliverList(delegate: SliverChildBuilderDelegate(
            (context, index) {
              final albumTracks = albums[index];
              final album = albumTracks.first;
              final albumTitle = album.album.trim().isEmpty ||
                      album.album == 'Álbum desconocido'
                  ? 'Sin álbum'
                  : album.album;
              return ListTile(
                contentPadding: const EdgeInsets.symmetric(
                    horizontal: 18, vertical: 3),
                leading: _AlbumArtwork(
                  uri: album.uri,
                  onLoadArtwork: widget.onLoadArtwork,
                ),
                title: Text(albumTitle, maxLines: 1,
                    overflow: TextOverflow.ellipsis),
                subtitle: Text('${_songCount(albumTracks.length)}' +
                    (album.year.isNotEmpty ? ' · ${album.year}' : '')),
                trailing: const Icon(Icons.chevron_right_rounded),
                onTap: () => Navigator.of(context).push(
                  MaterialPageRoute<void>(builder: (_) =>
                    CollectionDetailScreen(
                      title: albumTitle,
                      tracks: albumTracks,
                      isArtist: false,
                      onPlay: widget.onPlay,
                      onPlayTrack: widget.onPlayTrack,
                      onLoadArtwork: widget.onLoadArtwork,
                    )),
                ),
              );
            },
            childCount: albums.length,
          )),
          const SliverToBoxAdapter(
            child: Padding(
              padding: EdgeInsets.fromLTRB(18, 16, 18, 8),
              child: Text('Canciones', style: TextStyle(
                fontSize: 19, fontWeight: FontWeight.w800)),
            ),
          ),
        ],
        SliverList(delegate: SliverChildBuilderDelegate(
          (context, index) {
            final track = ordered[index];
            return ListTile(
              leading: Text(track.trackNumber > 0
                  ? track.trackNumber.toString()
                  : (index + 1).toString(),
                  style: const TextStyle(color: Colors.white54)),
              title: Text(track.title, maxLines: 1,
                  overflow: TextOverflow.ellipsis),
              subtitle: Text(widget.isArtist
                  ? (track.album.trim().isEmpty
                      ? track.artist
                      : '${track.album} · ${track.artist}')
                  : track.artist,
                  maxLines: 1, overflow: TextOverflow.ellipsis),
              onTap: () => widget.onPlayTrack(track),
            );
          },
          childCount: ordered.length,
        )),
      ]),
      ),
    );
  }
}

class _AlbumArtwork extends StatefulWidget {
  const _AlbumArtwork({required this.uri, required this.onLoadArtwork});

  final String uri;
  final Future<String?> Function(String uri) onLoadArtwork;

  @override
  State<_AlbumArtwork> createState() => _AlbumArtworkState();
}

class _AlbumArtworkState extends State<_AlbumArtwork> {
  late Future<String?> artwork;

  @override
  void initState() {
    super.initState();
    artwork = widget.onLoadArtwork(widget.uri);
  }

  @override
  void didUpdateWidget(covariant _AlbumArtwork oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.uri != widget.uri) {
      artwork = widget.onLoadArtwork(widget.uri);
    }
  }

  @override
  Widget build(BuildContext context) => FutureBuilder<String?>(
    future: artwork,
    builder: (context, snapshot) {
      final path = snapshot.data;
      if (path == null || path.isEmpty) {
        return const SizedBox(
          width: 58, height: 58,
          child: ColoredBox(color: Color(0xFF292631),
            child: Icon(Icons.album_rounded, color: Color(0xFFD6C8F4))),
        );
      }
      return ClipRRect(
        borderRadius: BorderRadius.circular(9),
        child: Image.file(File(path), width: 58, height: 58,
          fit: BoxFit.cover, cacheWidth: 128, cacheHeight: 128,
          errorBuilder: (_, __, ___) => const SizedBox(
            width: 58, height: 58,
            child: ColoredBox(color: Color(0xFF292631),
              child: Icon(Icons.album_rounded, color: Color(0xFFD6C8F4))),
          )),
      );
    },
  );
}
