import 'package:flutter_test/flutter_test.dart';
import 'package:path/path.dart' as p;
import 'package:sqflite/sqflite.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';
import 'package:musica/src/data/local_music_database.dart';
import 'package:musica/src/models/track.dart';

void main() {
  setUpAll(() {
    sqfliteFfiInit();
    databaseFactory = databaseFactoryFfi;
  });

  setUp(() async {
    await LocalMusicDatabase.instance.close();
    final root = await getDatabasesPath();
    await deleteDatabase(p.join(root, 'musica_library.db'));
  });

  tearDown(() => LocalMusicDatabase.instance.close());

  test('un escaneo reemplaza canciones eliminadas sin borrar favoritos', () async {
    final database = LocalMusicDatabase.instance;
    await database.saveLibrary(const [
      MusicTrack(uri: 'content://music/one', title: 'Uno'),
      MusicTrack(uri: 'content://music/two', title: 'Dos'),
    ]);
    await database.saveFavorites({'content://music/one'});

    await database.saveLibrary(const [
      MusicTrack(uri: 'content://music/two', title: 'Dos actualizado'),
      MusicTrack(uri: 'content://music/three', title: 'Tres'),
    ]);

    final library = await database.loadLibrary();
    expect(library.map((track) => track.uri).toSet(),
        {'content://music/two', 'content://music/three'});
    expect(library.singleWhere((track) => track.uri == 'content://music/two').title,
        'Dos actualizado');
    expect(await database.loadFavorites(), {'content://music/one'});
  });

  test('un escaneo vacío limpia la biblioteca', () async {
    final database = LocalMusicDatabase.instance;
    await database.saveLibrary(const [
      MusicTrack(uri: 'content://music/one', title: 'Uno'),
    ]);

    await database.saveLibrary(const []);

    expect(await database.loadLibrary(), isEmpty);
  });
}
