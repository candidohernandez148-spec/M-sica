import 'library_database.dart';

/// Compatibility facade: all callers share the advanced SQLite connection.
export 'library_database.dart' show LibraryDatabase, LibraryCollection;

class LocalMusicDatabase {
  LocalMusicDatabase._();
  static LibraryDatabase get instance => LibraryDatabase.instance;
}
