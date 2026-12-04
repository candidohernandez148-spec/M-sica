import 'package:flutter/material.dart';
import '../models/track.dart';
class SearchScreen extends StatefulWidget {
  const SearchScreen({super.key, required this.tracks, required this.onPlay});
  final List<MusicTrack> tracks; final ValueChanged<MusicTrack> onPlay;
  @override State<SearchScreen> createState() => _SearchScreenState();
}
class _SearchScreenState extends State<SearchScreen> {
  String query = '';
  @override Widget build(BuildContext context) {
    final q = query.trim().toLowerCase();
    final found = q.isEmpty ? <MusicTrack>[] : widget.tracks.where((t) => (t.title + ' ' + t.artist + ' ' + t.album + ' ' + t.format + ' ' + t.genre + ' ' + t.year).toLowerCase().contains(q)).toList();
    return Column(children: [
      Padding(padding: const EdgeInsets.all(16), child: TextField(onChanged: (v) => setState(() => query = v),
        decoration: InputDecoration(hintText: '¿Qué quieres escuchar?', prefixIcon: const Icon(Icons.search),
          filled: true, border: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: BorderSide.none)))),
      Expanded(child: q.isEmpty ? const Center(child: Text('Explora tu colección local')) : found.isEmpty
        ? const Center(child: Text('No encontramos resultados'))
        : ListView(children: found.map((t) => ListTile(leading: const Icon(Icons.music_note), title: Text(t.title), subtitle: Text(t.artist), onTap: () => widget.onPlay(t))).toList())),
    ]);
  }
}
