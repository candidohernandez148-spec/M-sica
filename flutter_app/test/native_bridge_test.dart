import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:path/path.dart' as p;
import 'package:sqflite/sqflite.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';
import 'package:musica/src/data/local_music_database.dart';
import 'package:musica/src/models/track.dart';
import 'package:musica/src/platform/native_bridge.dart';

const _channel = MethodChannel('com.musicaplayer/native');

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  setUpAll(() {
    sqfliteFfiInit();
    databaseFactory = databaseFactoryFfi;
  });

  setUp(() async {
    await LocalMusicDatabase.instance.close();
    final root = await getDatabasesPath();
    await deleteDatabase(p.join(root, 'musica_library.db'));
  });

  tearDown(() async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(_channel, null);
    await LocalMusicDatabase.instance.close();
  });

  test('un caché SAF vacío no se sustituye por canciones SQLite antiguas', () async {
    await LocalMusicDatabase.instance.saveLibrary(const [
      MusicTrack(uri: 'content://old-folder/track.flac', title: 'Canción antigua'),
    ]);

    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(_channel, (call) async {
      if (call.method == 'cachedLibrary') return <Object?>[];
      return null;
    });

    final cached = await NativeBridge.cachedLibrary();

    expect(cached, isEmpty);
    // SQLite can still hold the old snapshot, but it must not hide the need
    // for Android to perform the first scan of the currently selected folder.
    expect(await LocalMusicDatabase.instance.loadLibrary(), hasLength(1));
  });
}
