import 'package:flutter/material.dart';
import '../models/track.dart';
class LibraryScreen extends StatelessWidget {
  const LibraryScreen({super.key, required this.tracks, required this.onPlay, required this.onChooseFolder});
  final List<MusicTrack> tracks; final ValueChanged<MusicTrack> onPlay; final VoidCallback onChooseFolder;
  @override Widget build(BuildContext context) => Column(children: [
    Padding(padding: const EdgeInsets.all(18), child: Row(children: [
      const Expanded(child: Text('Tu biblioteca', style: TextStyle(fontSize: 23, fontWeight: FontWeight.bold))),
      IconButton(onPressed: onChooseFolder, icon: const Icon(Icons.create_new_folder_outlined)),
    ])),
    Align(alignment: Alignment.centerLeft, child: Padding(padding: const EdgeInsets.symmetric(horizontal: 18), child: Chip(label: Text(tracks.length.toString() + ' canciones · Local')))),
    Expanded(child: tracks.isEmpty ? Center(child: Column(mainAxisSize: MainAxisSize.min, children: [
      const Icon(Icons.folder_open, size: 44), const SizedBox(height: 12), const Text('No hay canciones todavía'),
      const Text('Elige la carpeta de música o tarjeta SD.', textAlign: TextAlign.center),
      FilledButton.icon(onPressed: onChooseFolder, icon: const Icon(Icons.folder), label: const Text('Elegir carpeta')),
    ])) : ListView.builder(itemCount: tracks.length, itemBuilder: (context, i) {
      final t = tracks[i]; return ListTile(
        leading: const Icon(Icons.music_note, color: Color(0xFFB6A0E8)), title: Text(t.title),
        subtitle: Text(t.artist + ' · ' + t.album), trailing: Text(t.format.toUpperCase()), onTap: () => onPlay(t),
      );
    })),
  ]);
}
