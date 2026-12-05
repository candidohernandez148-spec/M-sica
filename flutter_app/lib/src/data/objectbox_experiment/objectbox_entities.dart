import 'package:objectbox/objectbox.dart';

/// Experimental ObjectBox entities. These models are intentionally isolated
/// from the production SQLite schema until the comparison is complete.
@Entity()
class ObjectBoxTrack {
  @Id()
  int id = 0;

  @Unique()
  String uri;

  @Index()
  String title;

  @Index()
  String artistName;

  @Index()
  String albumName;

  String format;
  String lyrics;
  bool favorite;

  final artist = ToOne<ObjectBoxArtist>();
  final album = ToOne<ObjectBoxAlbum>();

  ObjectBoxTrack({
    required this.uri,
    required this.title,
    required this.artistName,
    required this.albumName,
    this.format = 'flac',
    this.lyrics = '',
    this.favorite = false,
  });
}

@Entity()
class ObjectBoxArtist {
  @Id()
  int id = 0;

  @Unique()
  String name;

  ObjectBoxArtist({required this.name});
}

@Entity()
class ObjectBoxAlbum {
  @Id()
  int id = 0;

  @Unique()
  String name;

  ObjectBoxAlbum({required this.name});
}
