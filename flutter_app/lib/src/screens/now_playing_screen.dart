import 'dart:io';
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
  });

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

  String _time(int ms) {
    final seconds = (ms ~/ 1000).clamp(0, 1 << 30);
    final minutes = seconds ~/ 60;
    return '$minutes:${(seconds % 60).toString().padLeft(2, '0')}';
  }

  Widget _positionControls(int rawPosition, int duration) {
    final position = rawPosition.clamp(0, duration > 0 ? duration : 1).toInt();
    return Column(children: [
      Slider(
        value: position.toDouble(),
        max: (duration > 0 ? duration : 1).toDouble(),
        onChanged: duration > 0 ? (value) => onSeek(value.round()) : null,
      ),
      Row(mainAxisAlignment: MainAxisAlignment.spaceBetween, children: [
        Text(_time(position), style: const TextStyle(fontSize: 12)),
        Text(_time(duration), style: const TextStyle(fontSize: 12)),
      ]),
    ]);
  }

  @override
  Widget build(BuildContext context) {
    final duration = track.durationMs > 0 ? track.durationMs : 1;
    return Scaffold(
      appBar: AppBar(
        leading: IconButton(icon: const Icon(Icons.keyboard_arrow_down_rounded), onPressed: () => Navigator.pop(context)),
        title: const Column(children: [
          Text('REPRODUCIENDO DESDE', style: TextStyle(fontSize: 10, letterSpacing: 1.4, fontWeight: FontWeight.w700)),
          Text('Tu biblioteca', style: TextStyle(fontSize: 13, fontWeight: FontWeight.w600)),
        ]),
        centerTitle: true,
        actions: [IconButton(tooltip: 'Letras incrustadas', onPressed: onLyrics, icon: const Icon(Icons.lyrics_outlined))],
      ),
      body: DecoratedBox(
        decoration: const BoxDecoration(gradient: LinearGradient(begin: Alignment.topCenter, end: Alignment.bottomCenter, colors: [Color(0xFF25212F), Color(0xFF121318), Color(0xFF090A0C)])),
        child: SafeArea(
          child: LayoutBuilder(
          builder: (context, constraints) {
            final horizontalPadding = constraints.maxWidth < 360 ? 16.0 : 24.0;
            final artworkSize = (constraints.maxWidth - horizontalPadding * 2)
                .clamp(0.0, constraints.maxHeight * 0.39)
                .clamp(0.0, 340.0)
                .toDouble();
            return SingleChildScrollView(
              padding: EdgeInsets.fromLTRB(horizontalPadding, 12, horizontalPadding, 18),
              child: ConstrainedBox(
                constraints: BoxConstraints(minHeight: (constraints.maxHeight - 30).clamp(0.0, constraints.maxHeight).toDouble()),
                child: Column(
                  children: [
                    Center(
                      child: SizedBox(
                        width: artworkSize,
                        height: artworkSize,
                        child: ClipRRect(
                          borderRadius: BorderRadius.circular(22),
                          child: track.artworkPath == null
                            ? Container(color: const Color(0xFF292631), child: const Icon(Icons.album_rounded, size: 110, color: Color(0xFFB6A0E8)))
                            : Image.file(File(track.artworkPath!), fit: BoxFit.cover, cacheWidth: 680, cacheHeight: 680,
                                errorBuilder: (_, __, ___) => Container(
                                  color: const Color(0xFF292631), child: const Icon(Icons.album_rounded, size: 110, color: Color(0xFFB6A0E8)))),
                        ),
                      ),
                    ),
                    SizedBox(height: constraints.maxHeight < 650 ? 16 : 24),
              Row(children: [
                Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(track.title, maxLines: 1, overflow: TextOverflow.ellipsis,
                    style: const TextStyle(fontSize: 22, fontWeight: FontWeight.w800)),
                  const SizedBox(height: 5),
                  Text(track.artist, maxLines: 1, overflow: TextOverflow.ellipsis,
                    style: TextStyle(fontSize: 16, color: Colors.white.withValues(alpha: .68))),
                  if (track.album.isNotEmpty) Text(track.album, maxLines: 1, overflow: TextOverflow.ellipsis,
                    style: TextStyle(fontSize: 12, color: Colors.white.withValues(alpha: .45))),
                ])),
                IconButton(onPressed: onFavorite, tooltip: isFavorite ? 'Quitar de favoritos' : 'Añadir a favoritos',
                  icon: Icon(isFavorite ? Icons.favorite : Icons.favorite_border,
                    color: isFavorite ? const Color(0xFFE58DA8) : Colors.white, size: 28)),
              ]),
              const SizedBox(height: 20),
              if (positionListenable == null)
                _positionControls(positionMs, track.durationMs)
              else
                ValueListenableBuilder<int>(
                  valueListenable: positionListenable!,
                  builder: (context, livePosition, child) =>
                      _positionControls(livePosition, track.durationMs),
                ),
              const SizedBox(height: 10),
              Row(mainAxisAlignment: MainAxisAlignment.spaceBetween, children: [
                IconButton(
                  tooltip: shuffleEnabled ? 'Desactivar aleatorio' : 'Activar aleatorio',
                  onPressed: onShuffle,
                  color: shuffleEnabled ? const Color(0xFFB6A0E8) : Colors.white70,
                  icon: const Icon(Icons.shuffle_rounded),
                ),
                IconButton(
                  tooltip: repeatMode == 0 ? 'Activar repetición' : repeatMode == 1 ? 'Repetir canción' : 'Repetir cola',
                  onPressed: () => onRepeat((repeatMode + 1) % 3),
                  color: repeatMode == 0 ? Colors.white70 : const Color(0xFFB6A0E8),
                  icon: Icon(repeatMode == 1 ? Icons.repeat_one_rounded : Icons.repeat_rounded),
                ),
              ]),
              const SizedBox(height: 4),
              Row(mainAxisAlignment: MainAxisAlignment.spaceEvenly, children: [
                IconButton(onPressed: onPrevious, iconSize: 34, icon: const Icon(Icons.skip_previous_rounded)),
                FilledButton(
                  onPressed: onToggle,
                  style: FilledButton.styleFrom(shape: const CircleBorder(), padding: const EdgeInsets.all(18),
                    backgroundColor: const Color(0xFFB6A0E8), foregroundColor: const Color(0xFF17141D)),
                  child: Icon(isPaused ? Icons.play_arrow_rounded : Icons.pause_rounded, size: 38),
                ),
                IconButton(onPressed: onNext, iconSize: 34, icon: const Icon(Icons.skip_next_rounded)),
              ]),
              const SizedBox(height: 18),
              Row(children: [
                const Icon(Icons.queue_music, size: 18, color: Color(0xFFB6A0E8)),
                const SizedBox(width: 8),
                Text('A continuación · ${queue.length} canciones', style: TextStyle(color: Colors.white.withValues(alpha: .65))),
                  ]),
                  const SizedBox(height: 10),
                  if (queue.isEmpty)
                    const Padding(padding: EdgeInsets.all(16), child: Text('La cola está vacía'))
                  else
                    ...queue.asMap().entries.map((entry) {
                      final index = entry.key;
                      final item = entry.value;
                      final active = index == currentQueueIndex;
                      return ListTile(
                        key: ValueKey('queue-track-$index-${item.uri}'),
                        dense: true,
                        contentPadding: EdgeInsets.zero,
                        leading: SizedBox(
                          width: 42,
                          height: 42,
                          child: item.artworkPath == null
                              ? const ColoredBox(color: Color(0xFF292631), child: Icon(Icons.music_note_rounded, color: Color(0xFFB6A0E8)))
                              : ClipRRect(borderRadius: BorderRadius.circular(6), child: Image.file(
                                  File(item.artworkPath!), fit: BoxFit.cover, cacheWidth: 100, cacheHeight: 100,
                                  errorBuilder: (_, __, ___) => const ColoredBox(color: Color(0xFF292631), child: Icon(Icons.music_note_rounded)))),
                        ),
                        title: Text(item.title, maxLines: 1, overflow: TextOverflow.ellipsis,
                            style: TextStyle(fontSize: 13, fontWeight: active ? FontWeight.w700 : FontWeight.w500,
                              color: active ? const Color(0xFFB6A0E8) : null)),
                        subtitle: Text(item.artist, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 11)),
                        trailing: active
                            ? const Icon(Icons.graphic_eq_rounded, color: Color(0xFFB6A0E8), size: 18)
                            : Row(mainAxisSize: MainAxisSize.min, children: [
                                Text(_time(item.durationMs), style: const TextStyle(fontSize: 11)),
                                PopupMenuButton<String>(
                                  tooltip: 'Opciones de cola',
                                  icon: const Icon(Icons.more_vert_rounded, size: 19),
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
                              ]),
                        onTap: () => onPlayQueueItem(index),
                      );
                    }),
                ],
              ),
            ),
            );
          },
          ),
        ),
      ),
    );
  }
}
