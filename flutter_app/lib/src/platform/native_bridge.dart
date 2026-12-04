import 'dart:convert';
import 'dart:typed_data';
import 'package:flutter/services.dart';
import 'package:shared_preferences/shared_preferences.dart';
import '../models/track.dart';
class NativeBridge {
  static const _channel = MethodChannel('com.musicaplayer/native');
  static Future<bool> chooseFolder() async => await _channel.invokeMethod<bool>('chooseFolder') ?? false;
  static Future<bool> hasFolder() async => await _channel.invokeMethod<bool>('hasFolder') ?? false;
  static Future<Map<Object?, Object?>?> playbackSnapshot() => _channel.invokeMapMethod<Object?, Object?>('playbackSnapshot');
  static Future<List<MusicTrack>> cachedLibrary() async {
    final rows = await _channel.invokeMethod<List<Object?>>('cachedLibrary');
    return (rows ?? const []).whereType<Map<Object?, Object?>>().map(MusicTrack.fromMap).where((t) => t.uri.isNotEmpty).toList();
  }
  static Future<List<MusicTrack>> scan() async {
    final rows = await _channel.invokeMethod<List<Object?>>('scanLibrary');
    return (rows ?? const []).whereType<Map<Object?, Object?>>().map(MusicTrack.fromMap).where((t) => t.uri.isNotEmpty).toList();
  }
  static Future<void> playQueue(List<MusicTrack> tracks, int startIndex) => _channel.invokeMethod<void>('playQueue', {
    'uris': tracks.map((t) => t.uri).toList(),
    'titles': tracks.map((t) => t.title).toList(),
    'artists': tracks.map((t) => t.artist).toList(),
    'index': startIndex,
  });
  static Future<String?> loadArtwork(String uri) => _channel.invokeMethod<String>('loadArtwork', {'uri': uri});
  static Future<Uint8List?> readFlacMetadata(String uri) => _channel.invokeMethod<Uint8List>('readFlacMetadata', {'uri': uri});
  static Future<void> pause() => _channel.invokeMethod<void>('pause');
  static Future<void> resume() => _channel.invokeMethod<void>('resume');
  static Future<void> seekTo(int positionMs) => _channel.invokeMethod<void>('seekTo', {'positionMs': positionMs});
  static Future<Set<String>> loadFavorites() async {
    try {
      final prefs = await SharedPreferences.getInstance();
      return (prefs.getStringList('favorite_uris') ?? <String>[]).toSet();
    } catch (_) { return <String>{}; }
  }
  static Future<List<String>> loadRecentUris() async {
    try { final prefs = await SharedPreferences.getInstance(); return prefs.getStringList('recent_uris') ?? <String>[]; }
    catch (_) { return <String>[]; }
  }
  static Future<void> saveRecentUris(List<String> uris) async {
    try { final prefs = await SharedPreferences.getInstance(); await prefs.setStringList('recent_uris', uris); } catch (_) { }
  }
  static Future<Map<String, List<String>>> loadPlaylists() async {
    try {
      final prefs = await SharedPreferences.getInstance();
      final raw = prefs.getString('local_playlists');
      if (raw == null) return <String, List<String>>{};
      final decoded = jsonDecode(raw) as Map<String, dynamic>;
      return decoded.map((key, value) => MapEntry(key, List<String>.from(value as List)));
    } catch (_) { return <String, List<String>>{}; }
  }
  static Future<void> savePlaylists(Map<String, List<String>> playlists) async {
    try {
      final prefs = await SharedPreferences.getInstance();
      await prefs.setString('local_playlists', jsonEncode(playlists));
    } catch (_) { }
  }
  static Future<void> saveFavorites(Set<String> favorites) async {
    try {
      final prefs = await SharedPreferences.getInstance();
      await prefs.setStringList('favorite_uris', favorites.toList());
    } catch (_) { }
  }
}
