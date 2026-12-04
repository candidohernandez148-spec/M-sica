import 'package:flutter/material.dart';
import '../models/track.dart';
class HomeScreen extends StatelessWidget {
  const HomeScreen({super.key, required this.tracks, required this.onPlay, required this.onLibrary});
  final List<MusicTrack> tracks; final ValueChanged<MusicTrack> onPlay; final VoidCallback onLibrary;
  String get greeting { final h = DateTime.now().hour; return h < 12 ? 'Buenos días' : h < 19 ? 'Buenas tardes' : 'Buenas noches'; }
  @override Widget build(BuildContext context) => ListView(padding: const EdgeInsets.all(18), children: [
    Text(greeting, style: Theme.of(context).textTheme.headlineMedium?.copyWith(fontWeight: FontWeight.bold)),
    const Text('Tu música, en un solo lugar'), const SizedBox(height: 20),
    Wrap(spacing: 8, runSpacing: 8, children: ['Favoritos', 'Álbumes', 'Artistas', 'Canciones'].map((s) => ActionChip(label: Text(s), onPressed: onLibrary)).toList()),
    const SizedBox(height: 24),
    Row(children: [const Expanded(child: Text('Tu música', style: TextStyle(fontSize: 20, fontWeight: FontWeight.bold))), TextButton(onPressed: onLibrary, child: const Text('Ver todo'))]),
    if (tracks.isEmpty) Card(child: Padding(padding: const EdgeInsets.all(22), child: Column(children: [
      const Icon(Icons.library_music_outlined, size: 42), const SizedBox(height: 10),
      const Text('Tu biblioteca está lista para comenzar'),
      const Text('Selecciona una carpeta para explorar tu música local.', textAlign: TextAlign.center),
      TextButton(onPressed: onLibrary, child: const Text('Elegir carpeta')),
    ]))) else ...tracks.take(10).map((t) => ListTile(
      leading: const Icon(Icons.album, color: Color(0xFFB6A0E8)), title: Text(t.title),
      subtitle: Text(t.artist), trailing: IconButton(icon: const Icon(Icons.play_circle), onPressed: () => onPlay(t)), onTap: () => onPlay(t),
    )),
  ]);
}
