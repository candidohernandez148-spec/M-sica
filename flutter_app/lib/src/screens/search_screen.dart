import 'package:flutter/material.dart';
import '../data/local_music_database.dart';
import '../models/track.dart';

class SearchScreen extends StatefulWidget {
  const SearchScreen({super.key, required this.tracks, required this.onPlay});
  final List<MusicTrack> tracks;
  final ValueChanged<MusicTrack> onPlay;

  @override
  State<SearchScreen> createState() => _SearchScreenState();
}

class _SearchScreenState extends State<SearchScreen> {
  String query = '';
  Future<List<MusicTrack>>? searchFuture;

  void _search(String value) {
    query = value;
    final clean = value.trim();
    searchFuture = clean.isEmpty
        ? null
        : LocalMusicDatabase.instance.searchTracks(clean);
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
    final hasQuery = query.trim().isNotEmpty;
    return Column(children: [
      Padding(
        padding: const EdgeInsets.all(16),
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
                    return const Center(child: Text('No se pudo buscar en la biblioteca'));
                  }
                  final found = snapshot.data ?? const <MusicTrack>[];
                  if (found.isEmpty) {
                    return const Center(child: Text('No encontramos resultados'));
                  }
                  return ListView.builder(
                    itemCount: found.length,
                    itemBuilder: (context, index) {
                      final track = found[index];
                      return ListTile(
                        leading: const Icon(Icons.music_note),
                        title: Text(track.title, maxLines: 1, overflow: TextOverflow.ellipsis),
                        subtitle: Text(track.artist, maxLines: 1, overflow: TextOverflow.ellipsis),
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
