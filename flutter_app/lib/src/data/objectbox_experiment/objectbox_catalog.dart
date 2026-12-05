import 'package:objectbox/objectbox.dart';

import 'objectbox_entities.dart';
import '../../../objectbox.g.dart';

/// A deliberately small catalog adapter used only by the ObjectBox
/// experiment. It is not wired into the app's production repository.
class ObjectBoxCatalog {
  ObjectBoxCatalog._(this.store);

  final Store store;

  late final Box<ObjectBoxTrack> _tracks = store.box<ObjectBoxTrack>();
  late final Box<ObjectBoxArtist> _artists = store.box<ObjectBoxArtist>();
  late final Box<ObjectBoxAlbum> _albums = store.box<ObjectBoxAlbum>();

  static ObjectBoxCatalog open({required String directory}) {
    return ObjectBoxCatalog._(
      Store(getObjectBoxModel(), directory: directory),
    );
  }

  void putTrack({
    required String uri,
    required String title,
    required String artist,
    required String album,
    String format = 'flac',
    String lyrics = '',
    bool favorite = false,
  }) {
    final artistRecord = _findOrCreateArtist(artist);
    final albumRecord = _findOrCreateAlbum(album);
    final track = ObjectBoxTrack(
      uri: uri,
      title: title,
      artistName: artist,
      albumName: album,
      format: format,
      lyrics: lyrics,
      favorite: favorite,
    )
      ..artist.target = artistRecord
      ..album.target = albumRecord;
    _tracks.put(track);
  }

  ObjectBoxArtist _findOrCreateArtist(String name) {
    final query = _artists.query(ObjectBoxArtist_.name.equals(name)).build();
    try {
      final existing = query.findFirst();
      if (existing != null) return existing;
      final artist = ObjectBoxArtist(name: name);
      _artists.put(artist);
      return artist;
    } finally {
      query.close();
    }
  }

  ObjectBoxAlbum _findOrCreateAlbum(String name) {
    final query = _albums.query(ObjectBoxAlbum_.name.equals(name)).build();
    try {
      final existing = query.findFirst();
      if (existing != null) return existing;
      final album = ObjectBoxAlbum(name: name);
      _albums.put(album);
      return album;
    } finally {
      query.close();
    }
  }

  List<ObjectBoxTrack> search(String text) {
    final term = text.trim();
    if (term.isEmpty) return const [];
    final condition =
        ObjectBoxTrack_.title.contains(term, caseSensitive: false) |
        ObjectBoxTrack_.artistName.contains(term, caseSensitive: false) |
        ObjectBoxTrack_.albumName.contains(term, caseSensitive: false);
    final query = _tracks.query(condition).build();
    try {
      return query.find();
    } finally {
      query.close();
    }
  }

  List<ObjectBoxTrack> favorites() {
    final query = _tracks.query(ObjectBoxTrack_.favorite.equals(true)).build();
    try {
      return query.find();
    } finally {
      query.close();
    }
  }

  List<ObjectBoxTrack> tracksForAlbum(String album) {
    final query =
        _tracks.query(ObjectBoxTrack_.albumName.equals(album)).build();
    try {
      return query.find();
    } finally {
      query.close();
    }
  }

  int get trackCount => _tracks.count();

  void close() => store.close();
}
