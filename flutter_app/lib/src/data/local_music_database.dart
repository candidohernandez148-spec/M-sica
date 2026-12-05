import 'library_database.dart';

/// Backwards-compatible facade for callers not yet migrated to the
/// LibraryDatabase name. Both names resolve to the same SQLite connection.
export 'library_database.dart' show LibraryDatabase, LibraryCollection;

class LocalMusicDatabase {
  LocalMusicDatabase._();

  static LibraryDatabase get instance => LibraryDatabase.instance;
}
