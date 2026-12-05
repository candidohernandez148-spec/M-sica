import 'package:sqflite/sqflite.dart';

/// SQLite connection policy adapted from the architecture used by Mornye.
///
/// Keep schema and data ownership in LibraryDatabase; this class only applies
/// connection-level pragmas consistently before schema creation or migration.
abstract final class SqliteDatabaseConfiguration {
  static Future<void> configure(
    Database database, {
    bool foreignKeys = true,
    bool incrementalAutoVacuum = true,
  }) async {
    // Set the lock wait first, before any other connection operation.
    await database.rawQuery('PRAGMA busy_timeout = 5000');

    if (foreignKeys) {
      await database.execute('PRAGMA foreign_keys = ON');
    }

    // REPLACE performs an implicit delete; recursive triggers keep FTS indexes
    // and other delete-trigger-maintained data consistent.
    await database.execute('PRAGMA recursive_triggers = ON');

    // This can only be enabled before application tables are created.
    if (incrementalAutoVacuum) {
      final tables = await database.rawQuery('''
        SELECT 1
        FROM sqlite_master
        WHERE type = 'table'
          AND name NOT LIKE 'sqlite_%'
          AND name != 'android_metadata'
        LIMIT 1
      ''');
      if (tables.isEmpty) {
        await database.execute('PRAGMA auto_vacuum = INCREMENTAL');
      }
    }

    await database.rawQuery('PRAGMA journal_mode = WAL');
    await database.execute('PRAGMA synchronous = NORMAL');
    await database.execute('PRAGMA temp_store = MEMORY');
  }
}
