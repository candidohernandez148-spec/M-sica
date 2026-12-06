import 'dart:io';
import 'dart:ui' as ui;
import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import '../models/track.dart';

class NowPlayingScreen extends StatelessWidget {
  const NowPlayingScreen({
    super.key,
    required this.track,
    required this.queue,
    this.currentQueueIndex = 0,
    required this.positionMs,
    this.positionListenable,
    required this.isPaused,
    required this.onToggle,
    required this.onPrevious,
    required this.onNext,
    required this.onSeek,
    required this.onLyrics,
    required this.onFavorite,
    required this.isFavorite,
    required this.shuffleEnabled,
    required this.repeatMode,
    required this.onShuffle,
    required this.onRepeat,
    required this.onPlayQueueItem,
    this.onRemoveQueueItem,
    this.onMoveQueueItem,
    this.onLoadArtwork,
  });

  static const _accent = Color(0xFFB6A0E8);

  final MusicTrack track;
  final List<MusicTrack> queue;
  final int currentQueueIndex;
  final int positionMs;
  final ValueListenable<int>? positionListenable;
  final bool isPaused;
  final VoidCallback onToggle, onPrevious, onNext, onLyrics, onFavorite;
  final ValueChanged<int> onSeek;
  final bool isFavorite;
  final bool shuffleEnabled;
  final int repeatMode;
  final VoidCallback onShuffle;
  final ValueChanged<int> onRepeat;
  final ValueChanged<int> onPlayQueueItem;
  final ValueChanged<int>? onRemoveQueueItem;
  final void Function(int from, int to)? onMoveQueueItem;
  final Future<String?> Function(String uri)? onLoadArtwork;

  String _time(int ms) {
    final seconds = (ms ~/ 1000).clamp(0, 1 << 30);
    final minutes = seconds ~/ 60;
    return minutes.toString() + ':' + (seconds % 60).toString().padLeft(2, '0');
  }

  Widget _topAction({
    required IconData icon,
    required String tooltip,
    required VoidCallback onPressed,
  }) {
    return IconButton(
      tooltip: tooltip,
      onPressed: onPressed,
      style: IconButton.styleFrom(
        foregroundColor: Colors.white,
        backgroundColor: Colors.white.withValues(alpha: .075),
        shape: const CircleBorder(),
        minimumSize: const Size(42, 42),
      ),
      icon: Icon(icon, size: 23),
    );
  }

  Widget _positionControls(int rawPosition, int duration) {
    final safeDuration = duration > 0 ? duration : 1;
    final position = rawPosition.clamp(0, safeDuration).toInt();
    return Column(
      children: [
        SliderTheme(
          data: SliderThemeData(
            trackHeight: 3,
            activeTrackColor: _accent,
            inactiveTrackColor: Colors.white.withValues(alpha: .18),
            thumbColor: Colors.white,
            overlayColor: _accent.withValues(alpha: .16),
            thumbShape: const RoundSliderThumbShape(enabledThumbRadius: 6),
          ),
          child: Slider(
            value: position.toDouble(),
            max: safeDuration.toDouble(),
            onChanged: duration > 0 ? (value) => onSeek(value.round()) : null,
          ),
        ),
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 3),
          child: Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              Text(_time(position), style: const TextStyle(fontSize: 11, color: Colors.white60)),
              Text(_time(duration), style: const TextStyle(fontSize: 11, color: Colors.white60)),
            ],
          ),
        ),
      ],
    );
  }

  Widget _queueRow(int index, MusicTrack item) {
    final active = index == currentQueueIndex;
    final artwork = item.artworkPath;
    return Dismissible(
      key: ValueKey('queue-dismiss-' + index.toString() + '-' + item.uri),
      direction: active || onRemoveQueueItem == null
          ? DismissDirection.none
          : DismissDirection.endToStart,
      confirmDismiss: (_) async => true,
      onDismissed: (_) => onRemoveQueueItem?.call(index),
      background: Container(
        margin: const EdgeInsets.only(bottom: 7),
        padding: const EdgeInsets.symmetric(horizontal: 22),
        alignment: Alignment.centerRight,
        decoration: BoxDecoration(
          color: const Color(0xFF9B526B).withValues(alpha: .28),
          borderRadius: BorderRadius.circular(14),
        ),
        child: const Row(
          mainAxisAlignment: MainAxisAlignment.end,
          children: [
            Icon(Icons.playlist_remove_rounded, color: Color(0xFFFFA9BD)),
            SizedBox(width: 8),
            Text('Quitar', style: TextStyle(color: Color(0xFFFFA9BD), fontWeight: FontWeight.w700)),
          ],
        ),
      ),
      child: Container(
      key: ValueKey('queue-track-' + index.toString() + '-' + item.uri),
      margin: const EdgeInsets.only(bottom: 7),
      decoration: BoxDecoration(
        color: active ? _accent.withValues(alpha: .12) : Colors.white.withValues(alpha: .035),
        borderRadius: BorderRadius.circular(14),
        border: active ? Border.all(color: _accent.withValues(alpha: .24)) : null,
      ),
      child: Material(
        color: Colors.transparent,
        borderRadius: BorderRadius.circular(14),
        clipBehavior: Clip.antiAlias,
        child: ListTile(
        dense: true,
        contentPadding: const EdgeInsets.symmetric(horizontal: 10, vertical: 2),
        leading: SizedBox(
          width: 44,
          height: 44,
          child: _QueueArtwork(
            uri: item.uri,
            artworkPath: artwork,
            onLoadArtwork: onLoadArtwork,
          ),
        ),
        title: Text(
          item.title,
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
          style: TextStyle(
            fontSize: 13,
            fontWeight: active ? FontWeight.w700 : FontWeight.w500,
            color: active ? _accent : Colors.white,
          ),
        ),
        subtitle: Text(
          item.artist,
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
          style: const TextStyle(fontSize: 11, color: Colors.white60),
        ),
        trailing: active
            ? const Icon(Icons.graphic_eq_rounded, color: _accent, size: 20)
            : Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  Text(_time(item.durationMs), style: const TextStyle(fontSize: 11, color: Colors.white54)),
                  PopupMenuButton<String>(
                    tooltip: 'Opciones de cola',
                    icon: const Icon(Icons.more_vert_rounded, size: 19, color: Colors.white70),
                    onSelected: (action) {
                      if (action == 'remove') onRemoveQueueItem?.call(index);
                      if (action == 'up' && index > 0) onMoveQueueItem?.call(index, index - 1);
                      if (action == 'down' && index < queue.length - 1) onMoveQueueItem?.call(index, index + 1);
                    },
                    itemBuilder: (_) => [
                      PopupMenuItem(value: 'up', enabled: index > 0, child: const Text('Mover arriba')),
                      PopupMenuItem(value: 'down', enabled: index < queue.length - 1, child: const Text('Mover abajo')),
                      const PopupMenuDivider(),
                      const PopupMenuItem(value: 'remove', child: Text('Quitar de la cola')),
                    ],
                  ),
                ],
              ),
        onTap: () => onPlayQueueItem(index),
        ),
      ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: const Color(0xFF090A0D),
      body: GestureDetector(
        key: const ValueKey('player-swipe-area'),
        onHorizontalDragEnd: (details) {
          final velocity = details.primaryVelocity ?? 0;
          if (velocity.abs() < 350) return;
          if (velocity < 0) {
            onNext();
          } else {
            onPrevious();
          }
        },
        child: Stack(
          fit: StackFit.expand,
          children: [
            const DecoratedBox(
              decoration: BoxDecoration(
                gradient: LinearGradient(
                  begin: Alignment.topCenter,
                  end: Alignment.bottomCenter,
                  colors: [Color(0xFF292435), Color(0xFF15151D), Color(0xFF090A0D)],
                  stops: [0, .46, 1],
                ),
              ),
            ),
            Positioned.fill(
              child: _NowPlayingBackgroundArtwork(
                uri: track.uri,
                artworkPath: track.artworkPath,
                onLoadArtwork: onLoadArtwork,
              ),
            ),
            Positioned.fill(
              child: IgnorePointer(
                child: DecoratedBox(
                  decoration: BoxDecoration(
                    color: const Color(0xD9090A0D),
                    gradient: LinearGradient(
                      begin: Alignment.topCenter,
                      end: Alignment.bottomCenter,
                      colors: [
                        Colors.black.withValues(alpha: .48),
                        const Color(0xB8090A0D),
                        const Color(0xF2090A0D),
                      ],
                      stops: const [0, .48, 1],
                    ),
                  ),
                ),
              ),
            ),
            SafeArea(
          child: LayoutBuilder(
            builder: (context, constraints) {
              // The A34 5G offers a tall 19.5:9-class FHD+ display. Size
              // the artwork from the actual safe viewport so the complete
              // player (track info, seek bar and transport controls) fits
              // without forcing the user to scroll on a normal portrait view.
              final availableHeight = constraints.maxHeight;
              final compact = constraints.maxWidth < 380 || availableHeight < 720;
              final horizontalPadding = constraints.maxWidth < 360 ? 16.0 : 20.0;
              final verticalGap = compact ? 12.0 : 17.0;
              // Keep the cover close to the reference proportions: about 68%
              // of the usable screen width, while respecting short viewports.
              final artworkSize = [
                constraints.maxWidth * .68,
                availableHeight * (compact ? .31 : .34),
                300.0,
              ].reduce((a, b) => a < b ? a : b).clamp(0.0, 300.0).toDouble();
              return SingleChildScrollView(
                physics: const ClampingScrollPhysics(),
                padding: EdgeInsets.fromLTRB(horizontalPadding, 4, horizontalPadding, 8),
                child: ConstrainedBox(
                  constraints: BoxConstraints(minHeight: (availableHeight - 12).clamp(0.0, double.infinity)),
                  child: IntrinsicHeight(
                    child: Column(
                      mainAxisAlignment: MainAxisAlignment.spaceBetween,
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                    Row(
                      children: [
                        _topAction(
                          icon: Icons.keyboard_arrow_down_rounded,
                          tooltip: 'Cerrar reproductor',
                          onPressed: () => Navigator.pop(context),
                        ),
                        const Expanded(
                          child: Column(
                            children: [
                              Text(
                                'REPRODUCIENDO DESDE',
                                style: TextStyle(fontSize: 9, letterSpacing: 1.5, fontWeight: FontWeight.w800, color: Colors.white60),
                              ),
                              SizedBox(height: 3),
                              Text('Tu biblioteca', style: TextStyle(fontSize: 13, fontWeight: FontWeight.w700)),
                            ],
                          ),
                        ),

                      ],
                    ),
                    Center(
                      child: Hero(
                        tag: ValueKey<String>('player-artwork:${track.uri}'),
                        child: Container(
                          key: const ValueKey('player-artwork-frame'),
                          width: artworkSize,
                        height: artworkSize,
                        decoration: BoxDecoration(
                          borderRadius: BorderRadius.circular(22),
                          boxShadow: [
                            BoxShadow(color: Colors.black.withValues(alpha: .42), blurRadius: 30, offset: const Offset(0, 16)),
                            BoxShadow(color: _accent.withValues(alpha: .08), blurRadius: 28, spreadRadius: 1),
                          ],
                        ),
                        child: ClipRRect(
                          borderRadius: BorderRadius.circular(22),
                          child: _NowPlayingArtwork(
                            uri: track.uri,
                            artworkPath: track.artworkPath,
                            onLoadArtwork: onLoadArtwork,
                          ),
                          ),
                        ),
                      ),
                    ),
                    Row(
                      children: [
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                track.title,
                                maxLines: 2,
                                overflow: TextOverflow.ellipsis,
                                style: TextStyle(fontSize: compact ? 20 : 23, height: 1.15, fontWeight: FontWeight.w800, letterSpacing: -.35),
                              ),
                              const SizedBox(height: 5),
                              Text(
                                track.artist,
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style: TextStyle(fontSize: 15, color: Colors.white.withValues(alpha: .76)),
                              ),
                              if (track.album.isNotEmpty) ...[
                                const SizedBox(height: 3),
                                Text(
                                  track.album,
                                  maxLines: 1,
                                  overflow: TextOverflow.ellipsis,
                                  style: TextStyle(fontSize: 12, color: Colors.white.withValues(alpha: .48)),
                                ),
                              ],
                            ],
                          ),
                        ),
                        IconButton(
                          tooltip: isFavorite ? 'Quitar de favoritos' : 'Añadir a favoritos',
                          onPressed: onFavorite,
                          style: IconButton.styleFrom(
                            foregroundColor: isFavorite ? const Color(0xFFE58DA8) : Colors.white,
                            minimumSize: const Size(48, 48),
                          ),
                          icon: Icon(isFavorite ? Icons.favorite_rounded : Icons.favorite_border_rounded, size: 28),
                        ),
                      ],
                    ),
                    Align(
                      alignment: Alignment.centerRight,
                      child: Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Tooltip(
                            message: 'Letras incrustadas',
                            child: TextButton.icon(
                            onPressed: onLyrics,
                            style: TextButton.styleFrom(
                              foregroundColor: Colors.white70,
                              visualDensity: VisualDensity.compact,
                            ),
                            icon: const Icon(Icons.lyrics_outlined, size: 18),
                            label: const Text('Letras', style: TextStyle(fontSize: 12)),
                          ),
                          ),
                          Tooltip(
                            message: 'A continuación',
                            child: TextButton.icon(
                            onPressed: () {
                              Navigator.of(context).push(MaterialPageRoute<void>(
                                builder: (_) => _NowPlayingQueuePage(
                                  track: track,
                                  queue: queue,
                                  currentQueueIndex: currentQueueIndex,
                                  onPlayQueueItem: onPlayQueueItem,
                                  onRemoveQueueItem: onRemoveQueueItem,
                                  onMoveQueueItem: onMoveQueueItem,
                                  onLoadArtwork: onLoadArtwork,
                                ),
                              ));
                            },
                            style: TextButton.styleFrom(
                              foregroundColor: Colors.white70,
                              visualDensity: VisualDensity.compact,
                            ),
                            icon: const Icon(Icons.queue_music_rounded, size: 18),
                            label: const Text('A continuación', style: TextStyle(fontSize: 12)),
                          ),
                          ),
                        ],
                      ),
                    ),
                    SizedBox(height: compact ? 8 : 11),
                    if (positionListenable == null)
                      _positionControls(positionMs, track.durationMs)
                    else
                      ValueListenableBuilder<int>(
                        valueListenable: positionListenable!,
                        builder: (context, livePosition, child) => _positionControls(livePosition, track.durationMs),
                      ),
                    SizedBox(height: compact ? 7 : 10),
                    Row(
                      mainAxisAlignment: MainAxisAlignment.spaceBetween,
                      children: [
                        IconButton(
                          tooltip: shuffleEnabled ? 'Desactivar aleatorio' : 'Activar aleatorio',
                          onPressed: onShuffle,
                          color: shuffleEnabled ? _accent : Colors.white70,
                          icon: const Icon(Icons.shuffle_rounded, size: 22),
                        ),
                        IconButton(
                          tooltip: 'Anterior',
                          onPressed: onPrevious,
                          iconSize: 34,
                          icon: const Icon(Icons.skip_previous_rounded),
                        ),
                        FilledButton(
                          onPressed: onToggle,
                          style: FilledButton.styleFrom(
                            shape: const CircleBorder(),
                            padding: EdgeInsets.all(compact ? 15 : 18),
                            backgroundColor: _accent,
                            foregroundColor: const Color(0xFF17141D),
                            elevation: 4,
                          ),
                          child: Icon(isPaused ? Icons.play_arrow_rounded : Icons.pause_rounded, size: compact ? 34 : 38),
                        ),
                        IconButton(
                          tooltip: 'Siguiente',
                          onPressed: onNext,
                          iconSize: 34,
                          icon: const Icon(Icons.skip_next_rounded),
                        ),
                        IconButton(
                          tooltip: repeatMode == 0 ? 'Activar repetición' : repeatMode == 1 ? 'Repetir canción' : 'Repetir cola',
                          onPressed: () => onRepeat((repeatMode + 1) % 3),
                          color: repeatMode == 0 ? Colors.white70 : _accent,
                          icon: Icon(repeatMode == 1 ? Icons.repeat_one_rounded : Icons.repeat_rounded, size: 22),
                        ),
                      ],
                    ),

                      ],
                    ),
                  ),
                ),
              );
            },
          ),
        ),
          ],
        ),
      ),
    );
  }
}


class _QueueArtwork extends StatefulWidget {
  const _QueueArtwork({
    required this.uri,
    required this.artworkPath,
    required this.onLoadArtwork,
  });

  final String uri;
  final String? artworkPath;
  final Future<String?> Function(String uri)? onLoadArtwork;

  @override
  State<_QueueArtwork> createState() => _QueueArtworkState();
}

class _QueueArtworkState extends State<_QueueArtwork> {
  Future<String?>? _artworkFuture;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void didUpdateWidget(covariant _QueueArtwork oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.uri != widget.uri ||
        oldWidget.artworkPath != widget.artworkPath) {
      _load();
    }
  }

  void _load() {
    _artworkFuture = widget.artworkPath == null
        ? widget.onLoadArtwork?.call(widget.uri)
        : null;
  }

  @override
  Widget build(BuildContext context) {
    Widget imageFor(String? path) {
      if (path == null || path.isEmpty) {
        return const ColoredBox(
          color: Color(0xFF292631),
          child: Icon(Icons.music_note_rounded, color: Color(0xFFB6A0E8)),
        );
      }
      return Image.file(
        File(path),
        fit: BoxFit.cover,
        cacheWidth: 112,
        cacheHeight: 112,
        errorBuilder: (_, __, ___) => const ColoredBox(
          color: Color(0xFF292631),
          child: Icon(Icons.music_note_rounded, color: Color(0xFFB6A0E8)),
        ),
      );
    }

    if (widget.artworkPath != null) return imageFor(widget.artworkPath);
    if (_artworkFuture == null) return imageFor(null);
    return FutureBuilder<String?>(
      future: _artworkFuture,
      builder: (context, snapshot) => imageFor(snapshot.data),
    );
  }
}

class _NowPlayingBackgroundArtwork extends StatefulWidget {
  const _NowPlayingBackgroundArtwork({
    required this.uri,
    required this.artworkPath,
    required this.onLoadArtwork,
  });

  final String uri;
  final String? artworkPath;
  final Future<String?> Function(String uri)? onLoadArtwork;

  @override
  State<_NowPlayingBackgroundArtwork> createState() =>
      _NowPlayingBackgroundArtworkState();
}

class _NowPlayingBackgroundArtworkState
    extends State<_NowPlayingBackgroundArtwork> {
  Future<String?>? _artworkFuture;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void didUpdateWidget(covariant _NowPlayingBackgroundArtwork oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.uri != widget.uri ||
        oldWidget.artworkPath != widget.artworkPath) {
      _load();
    }
  }

  void _load() {
    _artworkFuture = widget.artworkPath == null
        ? widget.onLoadArtwork?.call(widget.uri)
        : null;
  }

  @override
  Widget build(BuildContext context) {
    Widget image(String? path) {
      if (path == null || path.isEmpty) return const SizedBox.shrink();
      return ImageFiltered(
        imageFilter: ui.ImageFilter.blur(sigmaX: 28, sigmaY: 28),
        child: Image.file(
          File(path),
          key: const ValueKey('player-background-artwork'),
          fit: BoxFit.cover,
          cacheWidth: 360,
          errorBuilder: (_, __, ___) => const SizedBox.shrink(),
        ),
      );
    }

    if (widget.artworkPath != null) return image(widget.artworkPath);
    if (_artworkFuture == null) return const SizedBox.shrink();
    return FutureBuilder<String?>(
      future: _artworkFuture,
      builder: (context, snapshot) => image(snapshot.data),
    );
  }
}

class _NowPlayingArtwork extends StatefulWidget {
  const _NowPlayingArtwork({
    required this.uri,
    required this.artworkPath,
    required this.onLoadArtwork,
  });

  final String uri;
  final String? artworkPath;
  final Future<String?> Function(String uri)? onLoadArtwork;

  @override
  State<_NowPlayingArtwork> createState() => _NowPlayingArtworkState();
}

class _NowPlayingArtworkState extends State<_NowPlayingArtwork> {
  Future<String?>? _artworkFuture;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void didUpdateWidget(covariant _NowPlayingArtwork oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.uri != widget.uri ||
        oldWidget.artworkPath != widget.artworkPath) {
      _load();
    }
  }

  void _load() {
    _artworkFuture = widget.artworkPath == null
        ? widget.onLoadArtwork?.call(widget.uri)
        : null;
  }

  @override
  Widget build(BuildContext context) {
    Widget imageFor(String? path) {
      if (path == null || path.isEmpty) {
        return const ColoredBox(
          color: Color(0xFF292631),
          child: Center(
            child: Icon(Icons.album_rounded, size: 110, color: Color(0xFFB6A0E8)),
          ),
        );
      }
      return Image.file(
        File(path),
        fit: BoxFit.cover,
        cacheWidth: 512,
        cacheHeight: 512,
        errorBuilder: (_, __, ___) => const ColoredBox(
          color: Color(0xFF292631),
          child: Center(
            child: Icon(Icons.album_rounded, size: 110, color: Color(0xFFB6A0E8)),
          ),
        ),
      );
    }

    if (widget.artworkPath != null) return imageFor(widget.artworkPath);
    if (_artworkFuture == null) return imageFor(null);
    return FutureBuilder<String?>(
      future: _artworkFuture,
      builder: (context, snapshot) => imageFor(snapshot.data),
    );
  }
}


class _NowPlayingQueuePage extends StatelessWidget {
  const _NowPlayingQueuePage({
    required this.track,
    required this.queue,
    required this.currentQueueIndex,
    required this.onPlayQueueItem,
    required this.onRemoveQueueItem,
    required this.onMoveQueueItem,
    required this.onLoadArtwork,
  });

  final MusicTrack track;
  final List<MusicTrack> queue;
  final int currentQueueIndex;
  final ValueChanged<int> onPlayQueueItem;
  final ValueChanged<int>? onRemoveQueueItem;
  final void Function(int from, int to)? onMoveQueueItem;
  final Future<String?> Function(String uri)? onLoadArtwork;

  String _time(int ms) {
    final seconds = (ms ~/ 1000).clamp(0, 1 << 30);
    return '${seconds ~/ 60}:${(seconds % 60).toString().padLeft(2, '0')}';
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: const Color(0xFF090A0D),
      body: SafeArea(
        child: Column(
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(12, 8, 18, 14),
              child: Row(
                children: [
                  IconButton(
                    tooltip: 'Volver al reproductor',
                    onPressed: () => Navigator.pop(context),
                    icon: const Icon(Icons.keyboard_arrow_down_rounded, color: Colors.white, size: 30),
                  ),
                  const Expanded(
                    child: Text('A continuación', style: TextStyle(fontSize: 20, fontWeight: FontWeight.w800)),
                  ),
                  Text(
                    queue.isEmpty ? '0 canciones' : '${currentQueueIndex + 1} de ${queue.length}',
                    style: const TextStyle(color: Colors.white60, fontSize: 12),
                  ),
                ],
              ),
            ),
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 0, 20, 14),
              child: Row(
                children: [
                  Hero(
                    tag: ValueKey<String>('player-artwork:${track.uri}'),
                    child: ClipRRect(
                      borderRadius: BorderRadius.circular(12),
                      child: SizedBox(
                        width: 58,
                        height: 58,
                        child: _NowPlayingArtwork(
                          uri: track.uri,
                          artworkPath: track.artworkPath,
                          onLoadArtwork: onLoadArtwork,
                        ),
                      ),
                    ),
                  ),
                  const SizedBox(width: 13),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        const Text('REPRODUCIENDO AHORA', style: TextStyle(color: Colors.white54, fontSize: 10, letterSpacing: 1.1, fontWeight: FontWeight.w700)),
                        const SizedBox(height: 4),
                        Text(track.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 15)),
                        Text(track.artist, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white60, fontSize: 12)),
                      ],
                    ),
                  ),
                ],
              ),
            ),
            const Divider(height: 1, color: Color(0x22FFFFFF)),
            Expanded(
              child: queue.isEmpty
                  ? const Center(child: Text('La cola está vacía', style: TextStyle(color: Colors.white60)))
                  : ReorderableListView.builder(
                      padding: const EdgeInsets.fromLTRB(14, 12, 14, 24),
                      itemCount: queue.length,
                      onReorder: (oldIndex, newIndex) {
                        if (newIndex > oldIndex) newIndex--;
                        if (oldIndex != currentQueueIndex && newIndex != currentQueueIndex) {
                          onMoveQueueItem?.call(oldIndex, newIndex);
                        }
                      },
                      itemBuilder: (context, index) {
                        final item = queue[index];
                        final active = index == currentQueueIndex;
                        return Dismissible(
                          key: ValueKey('full-queue-$index-${item.uri}'),
                          direction: active || onRemoveQueueItem == null ? DismissDirection.none : DismissDirection.endToStart,
                          onDismissed: (_) => onRemoveQueueItem?.call(index),
                          background: Container(
                            alignment: Alignment.centerRight,
                            padding: const EdgeInsets.symmetric(horizontal: 20),
                            color: const Color(0xFF7A334B),
                            child: const Icon(Icons.playlist_remove_rounded, color: Colors.white),
                          ),
                          child: ListTile(
                            key: ValueKey('full-queue-row-$index-${item.uri}'),
                            contentPadding: const EdgeInsets.symmetric(horizontal: 8, vertical: 2),
                            leading: SizedBox(
                              width: 48,
                              height: 48,
                              child: _QueueArtwork(uri: item.uri, artworkPath: item.artworkPath, onLoadArtwork: onLoadArtwork),
                            ),
                            title: Text(item.title, maxLines: 1, overflow: TextOverflow.ellipsis,
                              style: TextStyle(color: active ? const Color(0xFFB6A0E8) : Colors.white, fontWeight: active ? FontWeight.w800 : FontWeight.w500)),
                            subtitle: Text(item.artist, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white60, fontSize: 12)),
                            trailing: active
                                ? const Icon(Icons.graphic_eq_rounded, color: Color(0xFFB6A0E8))
                                : Row(
                                    mainAxisSize: MainAxisSize.min,
                                    children: [
                                      Text(_time(item.durationMs), style: const TextStyle(color: Colors.white54, fontSize: 12)),
                                      PopupMenuButton<String>(
                                        tooltip: 'Opciones de cola',
                                        icon: const Icon(Icons.more_vert_rounded, size: 19, color: Colors.white70),
                                        onSelected: (action) {
                                          if (action == 'remove') onRemoveQueueItem?.call(index);
                                          if (action == 'up' && index > 0) onMoveQueueItem?.call(index, index - 1);
                                          if (action == 'down' && index < queue.length - 1) onMoveQueueItem?.call(index, index + 1);
                                        },
                                        itemBuilder: (_) => [
                                          PopupMenuItem(value: 'up', enabled: index > 0, child: const Text('Mover arriba')),
                                          PopupMenuItem(value: 'down', enabled: index < queue.length - 1, child: const Text('Mover abajo')),
                                          const PopupMenuDivider(),
                                          const PopupMenuItem(value: 'remove', child: Text('Quitar de la cola')),
                                        ],
                                      ),
                                    ],
                                  ),
                            onTap: () => onPlayQueueItem(index),
                          ),
                        );
                      },
                    ),
            ),
          ],
        ),
      ),
    );
  }
}
