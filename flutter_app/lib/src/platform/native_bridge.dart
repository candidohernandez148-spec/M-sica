import 'package:flutter/services.dart';
import 'package:shared_preferences/shared_preferences.dart';
import '../models/track.dart';
class NativeBridge {
  static const _channel = MethodChannel('com.musicaplayer/native');
  static Future<bool> chooseFolder() async => await _channel.invokeMethod<bool>('chooseFolder') ?? false;
  static Future<bool> hasFolder() async => await _channel.invokeMethod<bool>('hasFolder') ?? false;
  static Future<List<MusicTrack>> cachedLibrary() async {
    final rows = await _channel.invokeMethod<List<Object?>>('cachedLibrary');
    return (rows ?? const []).whereType<Map<Object?, Object?>>().map(MusicTrack.fromMap).where((t) => t.uri.isNotEmpty).toList();
  }
  static Future<List<MusicTrack>> scan() async {
    final rows = await _channel.invokeMethod<List<Object?>>('scanLibrary');
    return (rows ?? const []).whereType<Map<Object?, Object?>>().map(MusicTrack.fromMap).where((t) => t.uri.isNotEmpty).toList();
  }
  static Future<void> play(MusicTrack t) => _channel.invokeMethod<void>('play', {'uri': t.uri, 'title': t.title, 'artist': t.artist});
  static Future<void> pause() => _channel.invokeMethod<void>('pause');
  static Future<void> resume() => _channel.invokeMethod<void>('resume');
  static Future<Set<String>> loadFavorites() async {
    try {
      final prefs = await SharedPreferences.getInstance();
      return (prefs.getStringList('favorite_uris') ?? <String>[]).toSet();
    } catch (_) { return <String>{}; }
  }
  static Future<void> saveFavorites(Set<String> favorites) async {
    try {
      final prefs = await SharedPreferences.getInstance();
      await prefs.setStringList('favorite_uris', favorites.toList());
    } catch (_) { }
  }
}
