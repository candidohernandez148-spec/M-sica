import 'package:flutter/material.dart';
import '../models/track.dart';

class LibraryScreen extends StatefulWidget {
  const LibraryScreen({super.key, required this.tracks, required this.favorites,
    required this.onPlay, required this.onChooseFolder, required this.onFavorite});
  final List<MusicTrack> tracks;
  final Set<String> favorites;
  final ValueChanged<MusicTrack> onPlay;
  final VoidCallback onChooseFolder;
  final ValueChanged<MusicTrack> onFavorite;
  @override State<LibraryScreen> createState() => _LibraryScreenState();
}

class _LibraryScreenState extends State<LibraryScreen> {
  String filter = 'Todo';
  final filters = const ['Todo', 'Favoritos', 'Álbumes', 'Artistas', 'Carpetas'];
  @override Widget build(BuildContext context) {
    final favoriteTracks = widget.tracks.where((t) => widget.favorites.contains(t.uri)).toList();
    final visible = filter == 'Favoritos' ? favoriteTracks : widget.tracks;
    final grouped = <String, List<MusicTrack>>{};
    if (filter == 'Álbumes') {
      for (final track in visible) { grouped.putIfAbsent(track.album, () => []).add(track); }
    } else if (filter == 'Artistas') {
      for (final track in visible) { grouped.putIfAbsent(track.artist, () => []).add(track); }
    } else if (filter == 'Géneros') {
      for (final track in visible) { grouped.putIfAbsent(track.genre.isEmpty ? 'Sin género' : track.genre, () => []).add(track); }
    }
    return Column(children: [
      Padding(padding: const EdgeInsets.fromLTRB(18, 18, 12, 8), child: Row(children: [
        const Expanded(child: Text('Tu biblioteca', style: TextStyle(fontSize: 23, fontWeight: FontWeight.bold))),
        IconButton(onPressed: widget.onChooseFolder, icon: const Icon(Icons.create_new_folder_outlined)),
      ])),
      SizedBox(height: 48, child: ListView.separated(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 16),
        itemCount: filters.length, separatorBuilder: (_, __) => const SizedBox(width: 8),
        itemBuilder: (_, i) => ChoiceChip(label: Text(filters[i]), selected: filter == filters[i],
          onSelected: (_) => setState(() => filter = filters[i])))),
      Align(alignment: Alignment.centerLeft, child: Padding(padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 8),
        child: Text(filter == 'Favoritos' ? '${visible.length} favoritos' : '${widget.tracks.length} canciones · Local',
          style: Theme.of(context).textTheme.labelLarge))),
      Expanded(child: widget.tracks.isEmpty ? Center(child: Column(mainAxisSize: MainAxisSize.min, children: [
        const Icon(Icons.folder_open, size: 44), const SizedBox(height: 12), const Text('No hay canciones todavía'),
        const Text('Elige la carpeta de música o tarjeta SD.', textAlign: TextAlign.center),
        FilledButton.icon(onPressed: widget.onChooseFolder, icon: const Icon(Icons.folder), label: const Text('Elegir carpeta')),
      ])) : filter == 'Álbumes' || filter == 'Artistas' || filter == 'Géneros'
        ? ListView(children: grouped.entries.map((entry) => ExpansionTile(
            leading: Icon(filter == 'Álbumes' ? Icons.album : filter == 'Artistas' ? Icons.person : Icons.library_music, color: const Color(0xFFB6A0E8)),
            title: Text(entry.key.isEmpty ? 'Sin clasificar' : entry.key),
            subtitle: Text('${entry.value.length} canciones'),
            children: entry.value.map((t) => _trackTile(t)).toList(),
          )).toList())
        : visible.isEmpty ? Center(child: Text(filter == 'Favoritos' ? 'Aún no tienes favoritos' : 'No hay canciones'))
        : ListView.builder(itemCount: visible.length, itemBuilder: (_, i) => _trackTile(visible[i]))),
    ]);
  }

  Widget _trackTile(MusicTrack track) => ListTile(
    leading: const Icon(Icons.music_note, color: Color(0xFFB6A0E8)),
    title: Text(track.title, maxLines: 1, overflow: TextOverflow.ellipsis),
    subtitle: Text([track.artist, track.album, if (track.year.isNotEmpty) track.year, if (track.genre.isNotEmpty) track.genre].join(' · '), maxLines: 1, overflow: TextOverflow.ellipsis),
    trailing: Row(mainAxisSize: MainAxisSize.min, children: [
      Text(track.format.toUpperCase()),
      IconButton(tooltip: widget.favorites.contains(track.uri) ? 'Quitar de favoritos' : 'Añadir a favoritos',
        onPressed: () => widget.onFavorite(track),
        icon: Icon(widget.favorites.contains(track.uri) ? Icons.favorite : Icons.favorite_border,
          color: widget.favorites.contains(track.uri) ? const Color(0xFFE58DA8) : null)),
    ]),
    onTap: () => widget.onPlay(track),
  );
}
