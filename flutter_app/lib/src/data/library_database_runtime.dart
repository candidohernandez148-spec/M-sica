import 'package:sqflite/sqflite.dart';

/// Applies the same predictable runtime settings to every Música library
/// connection. Keep this separate from the catalog schema so storage policy
/// can be tested and changed without touching library queries or migrations.
Future<void> configureLibraryDatabase(
  Database db, {
  required bool inMemory,
}) async {
  // Wait briefly for another connection/process to release a writer lock
  // instead of failing immediately during startup or a library refresh.
  await db.rawQuery('PRAGMA busy_timeout = 5000');
  await db.execute('PRAGMA foreign_keys = ON');
  await db.execute('PRAGMA recursive_triggers = ON');

  // WAL is not applicable to the isolated in-memory database used in tests.
  if (!inMemory) {
    await db.rawQuery('PRAGMA journal_mode = WAL');
  }
  await db.execute('PRAGMA synchronous = NORMAL');
  await db.execute('PRAGMA temp_store = MEMORY');
}
