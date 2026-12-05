import 'library_database.dart';

/// Backwards-compatible exports for callers not yet migrated to the
/// LibraryDatabase name. The single SQLite owner is LibraryDatabase.
export 'library_database.dart' show LibraryDatabase, LibraryCollection;
typedef LocalMusicDatabase = LibraryDatabase;
