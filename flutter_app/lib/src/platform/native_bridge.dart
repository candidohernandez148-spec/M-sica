import 'dart:convert';
import 'dart:typed_data';
import 'package:flutter/services.dart';
import 'package:shared_preferences/shared_preferences.dart';
import '../data/local_music_database.dart';
import '../models/track.dart';

class NativeBridge {
  static const _channel = MethodChannel('com.musicaplayer/native');
  static Future<bool> chooseFolder() async => await _channel.invokeMethod<bool>('chooseFolder') ?? false;
  static Future<bool> hasFolder() async => await _channel.invokeMethod<bool>('hasFolder') ?? false;
  static Future<bool> requestMediaPermission() async =>
      await _channel.invokeMethod<bool>('requestMediaPermission') ?? false;
  static Future<Map<Object?, Object?>?> playbackSnapshot() => _channel.invokeMapMethod<Object?, Object?>('playbackSnapshot');

  static Future<List<MusicTrack>> cachedLibrary() async {
    try {
      final rows = await _channel.invokeMethod<List<Object?>>('cachedLibrary');
      final tracks = (rows ?? const []).whereType<Map<Object?, Object?>>()
          .map(MusicTrack.fromMap).where((t) => t.uri.isNotEmpty).toList();
      // An empty native snapshot is meaningful: the selected SAF folder may
      // have been cleared or may need its first scan. Do not replace it with a
      // potentially stale SQLite snapshot, which would make refresh() believe
      // the folder is already indexed and skip that first scan.
      if (tracks.isNotEmpty) {
        await LocalMusicDatabase.instance.saveLibrary(tracks);
      }
      return tracks;
    } catch (_) {
      // SQLite remains a recovery fallback only when the native channel is
      // temporarily unavailable, not when Android reports a valid empty cache.
      return LocalMusicDatabase.instance.loadLibrary();
    }
  }

  static Future<List<MusicTrack>> scan() async {
    final rows = await _channel.invokeMethod<List<Object?>>('scanLibrary');
    final tracks = (rows ?? const []).whereType<Map<Object?, Object?>>()
        .map(MusicTrack.fromMap).where((t) => t.uri.isNotEmpty).toList();
    await LocalMusicDatabase.instance.saveLibrary(tracks);
    return tracks;
  }

  static Future<void> playQueue(List<MusicTrack> tracks, int startIndex) =>
      _channel.invokeMethod<void>('playQueue', {
        'uris': tracks.map((t) => t.uri).toList(),
        'titles': tracks.map((t) => t.title).toList(),
        'artists': tracks.map((t) => t.artist).toList(),
        'index': startIndex,
      });
  static Future<String?> loadArtwork(String uri) =>
      _channel.invokeMethod<String>('loadArtwork', {'uri': uri});
  static Future<Uint8List?> readFlacMetadata(String uri) =>
      _channel.invokeMethod<Uint8List>('readFlacMetadata', {'uri': uri});
  static Future<void> pause() => _channel.invokeMethod<void>('pause');
  static Future<void> resume() => _channel.invokeMethod<void>('resume');
  static Future<void> seekTo(int positionMs) =>
      _channel.invokeMethod<void>('seekTo', {'positionMs': positionMs});

  static Future<Set<String>> loadFavorites() async {
    final saved = await LocalMusicDatabase.instance.loadFavorites();
    if (saved.isNotEmpty) return saved;
    try {
      final prefs = await SharedPreferences.getInstance();
      final legacy = (prefs.getStringList('favorite_uris') ?? <String>[]).toSet();
      if (legacy.isNotEmpty) await LocalMusicDatabase.instance.saveFavorites(legacy);
      return legacy;
    } catch (_) { return <String>{}; }
  }

  static Future<void> saveFavorites(Set<String> favorites) async {
    await LocalMusicDatabase.instance.saveFavorites(favorites);
    try {
      final prefs = await SharedPreferences.getInstance();
      await prefs.setStringList('favorite_uris', favorites.toList());
    } catch (_) {}
  }

  static Future<List<String>> loadRecentUris() async {
    final saved = await LocalMusicDatabase.instance.loadRecents();
    if (saved.isNotEmpty) return saved;
    try {
      final prefs = await SharedPreferences.getInstance();
      final legacy = prefs.getStringList('recent_uris') ?? <String>[];
      if (legacy.isNotEmpty) await LocalMusicDatabase.instance.saveRecents(legacy);
      return legacy;
    } catch (_) { return <String>[]; }
  }

  static Future<void> saveRecentUris(List<String> uris) async {
    await LocalMusicDatabase.instance.saveRecents(uris);
    try {
      final prefs = await SharedPreferences.getInstance();
      await prefs.setStringList('recent_uris', uris);
    } catch (_) {}
  }

  static Future<Map<String, List<String>>> loadPlaylists() async {
    final saved = await LocalMusicDatabase.instance.loadPlaylists();
    if (saved.isNotEmpty) return saved;
    try {
      final prefs = await SharedPreferences.getInstance();
      final raw = prefs.getString('local_playlists');
      if (raw == null) return <String, List<String>>{};
      final decoded = jsonDecode(raw) as Map<String, dynamic>;
      final legacy = decoded.map((key, value) =>
          MapEntry(key, List<String>.from(value as List)));
      if (legacy.isNotEmpty) await LocalMusicDatabase.instance.savePlaylists(legacy);
      return legacy;
    } catch (_) { return <String, List<String>>{}; }
  }

  static Future<void> savePlaylists(Map<String, List<String>> playlists) async {
    await LocalMusicDatabase.instance.savePlaylists(playlists);
    try {
      final prefs = await SharedPreferences.getInstance();
      await prefs.setString('local_playlists', jsonEncode(playlists));
    } catch (_) {}
  }
}
