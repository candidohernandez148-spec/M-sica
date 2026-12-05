import 'package:sqflite/sqflite.dart';

/// SQLite connection settings adapted from Mornye's database helper.
///
/// Keep the existing Música schema and data model; this isolates the
/// connection-level performance and locking settings for an A/B test.
/// The PRAGMA values mirror Mornye's `openAppDatabase` defaults.
abstract final class SqliteDatabaseConfiguration {
  static Future<void> configure(
    Database database, {
    bool foreignKeys = true,
    bool incrementalAutoVacuum = true,
  }) async {
    // Wait briefly for transient writer contention during startup.
    await database.rawQuery('PRAGMA busy_timeout = 5000');

    if (foreignKeys) {
      await database.execute('PRAGMA foreign_keys = ON');
    }

    // Required for correct delete-trigger behavior with INSERT OR REPLACE.
    await database.execute('PRAGMA recursive_triggers = ON');

    // SQLite only allows switching auto_vacuum before application tables exist.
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
