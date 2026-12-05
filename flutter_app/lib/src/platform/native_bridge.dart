import 'dart:async';
import 'dart:collection';
import 'dart:convert';
import 'dart:typed_data';
import 'package:flutter/services.dart';
import 'package:shared_preferences/shared_preferences.dart';
import '../data/local_music_database.dart';
import '../models/track.dart';
import 'diagnostics_service.dart';
import 'rust_engine.dart';

class NativeBridge {
  static const _channel = MethodChannel('com.musicaplayer/native');
  static const _playbackEventsChannel =
      EventChannel('com.musicaplayer/playback_events');

  static Stream<Map<Object?, Object?>> playbackEvents() {
    return _playbackEventsChannel.receiveBroadcastStream().map((event) {
      if (event is! Map) {
        throw const FormatException('Evento de reproducción inválido');
      }
      return Map<Object?, Object?>.from(event);
    });
  }
  static const Set<String> _supportedAudioFormats = {
    'flac', 'mp3', 'wav', 'ogg', 'opus', 'm4a', 'aac', 'aif', 'aiff',
  };

  static bool _isSupportedAudioTrack(MusicTrack track) =>
      _supportedAudioFormats.contains(track.format.trim().toLowerCase());

  // Cached rows must reach the UI before Dart's normalized catalog is written.
  // Serialize the background cache write with full scans so an older snapshot
  // can never finish after, and overwrite, a newer scan result.
  static Future<void> _libraryWriteQueue = Future<void>.value();

  static Future<void> _persistLibrarySnapshot(List<MusicTrack> tracks) {
    final pending = _libraryWriteQueue.then(
      (_) => LocalMusicDatabase.instance.saveLibrary(tracks),
    );
    _libraryWriteQueue = pending.catchError((Object error, StackTrace stack) {
      DiagnosticsService.instance.captureError(
        error, stack, source: 'persist_library_snapshot',
      );
    });
    return _libraryWriteQueue;
  }
  static Future<bool> chooseFolder() => DiagnosticsService.instance.measure(
    'chooseFolder', () async => await _channel.invokeMethod<bool>('chooseFolder') ?? false);
  static Future<bool> hasFolder() => DiagnosticsService.instance.measure(
    'hasFolder', () async => await _channel.invokeMethod<bool>('hasFolder') ?? false);
  static Future<Map<Object?, Object?>?> folderInfo() =>
      _channel.invokeMapMethod<Object?, Object?>('folderInfo');
  static Future<Map<Object?, Object?>?> playbackSnapshot() => DiagnosticsService.instance.measure(
    'playbackSnapshot', () => _channel.invokeMapMethod<Object?, Object?>('playbackSnapshot'));
  static Future<Map<Object?, Object?>?> diagnosticsSnapshot() =>
      _channel.invokeMapMethod<Object?, Object?>('diagnosticsSnapshot');
  static Future<void> clearDiagnostics() =>
      _channel.invokeMethod<void>('clearDiagnostics');

  static Future<List<MusicTrack>> cachedLibrary() => DiagnosticsService.instance.measure(
    'cachedLibrary', () async {
      try {
        final rows = await _channel.invokeMethod<List<Object?>>('cachedLibrary');
        final tracks = (rows ?? const []).whereType<Map<Object?, Object?>>()
            .map(MusicTrack.fromMap)
            .where((track) => track.uri.isNotEmpty && _isSupportedAudioTrack(track))
            .toList();
        // Android's SAF cache is already durable. Rewriting the complete
        // SQLite catalog on every launch duplicates the next scan's work and
        // delays incremental reconciliation on large SD-card libraries.
        // scan() persists the authoritative snapshot after the SAF pass.
        return tracks;
      } catch (_) {
        final tracks = await LocalMusicDatabase.instance.loadLibrary();
        return tracks.where(_isSupportedAudioTrack).toList();
      }
    });

  static Future<List<MusicTrack>> scan() => DiagnosticsService.instance.measure(
    'scanLibrary', () async {
      final rows = await _channel.invokeMethod<List<Object?>>('scanLibrary');
      final rawRows = (rows ?? const []).whereType<Map<Object?, Object?>>()
          .map((row) => Map<Object?, Object?>.from(row))
          .where((row) => _supportedAudioFormats.contains(
              row['format']?.toString().trim().toLowerCase()))
          .toList();

      // SAF/Kotlin opens the selected documents; Rust parses the embedded
      // Vorbis Comment fields. Small batches bound concurrent reads and memory.
      // Keep Android's metadata whenever Rust is unavailable or a file is invalid.
      {
        final rustRows = rawRows.where((row) =>
            const {'flac', 'ogg', 'opus', 'wav'}.contains(row['format']?.toString().toLowerCase()) &&
            row['metadataNeedsRust'] == true &&
            row['uri']?.toString().isNotEmpty == true).toList();
        for (var start = 0; start < rustRows.length; start += 3) {
          final batch = rustRows.skip(start).take(3).toList(growable: false);
          final readResults = await Future.wait(batch.map((row) async {
            try {
              return await readRustMetadata(
                row['uri'].toString(),
                row['format'].toString(),
              );
            } catch (error, stack) {
              DiagnosticsService.instance.captureError(
                error, stack, source: 'read_rust_metadata',
              );
              return null;
            }
          }));
          final validIndexes = <int>[];
          final metadataBlocks = <Uint8List>[];
          for (var index = 0; index < readResults.length; index++) {
            final bytes = readResults[index];
            if (bytes == null || bytes.isEmpty) continue;
            validIndexes.add(index);
            metadataBlocks.add(bytes);
          }
          if (metadataBlocks.isEmpty) continue;

          // Parse a small batch in one worker isolate. This avoids creating
          // hundreds of short-lived isolates for a large SD-card library.
          final parsedTags = await extractFlacTagsBatchInBackground(metadataBlocks);
          for (var parsedIndex = 0; parsedIndex < parsedTags.length; parsedIndex++) {
            final tags = parsedTags[parsedIndex];
            if (tags.isEmpty) continue;
            final row = batch[validIndexes[parsedIndex]];
            try {
              final merged = <String, String>{};
              final existing = row['tags'];
              if (existing is Map) {
                for (final entry in existing.entries) {
                  merged[entry.key.toString()] = entry.value.toString();
                }
              }
              merged.addAll(tags);
              row['tags'] = merged;
              // Keep the native SAF cache aligned with the Rust-enriched Dart/SQLite snapshot.
              await _channel.invokeMethod<bool>('updateCachedMetadata', {
                'uri': row['uri'].toString(),
                'tags': tags,
              });
              for (final entry in tags.entries) {
                if (entry.key == 'trackNumber') {
                  row[entry.key] = int.tryParse(entry.value.split('/').first.trim()) ?? row[entry.key];
                } else {
                  row[entry.key] = entry.value;
                }
              }
            } catch (error, stack) {
              DiagnosticsService.instance.captureError(
                error, stack, source: 'rust_embedded_metadata',
              );
            }
          }
        }
      }

      final tracks = rawRows.map(MusicTrack.fromMap)
          .where((track) => track.uri.isNotEmpty).toList();
      // Android's SAF snapshot is already durable. Publish the completed
      // scan to the UI immediately; serialize the normalized SQLite write in
      // the background so a large first scan cannot hold the library screen.
      unawaited(_persistLibrarySnapshot(tracks));
      return tracks;
    });

  static Future<void> playQueue(List<MusicTrack> tracks, int startIndex) =>
      DiagnosticsService.instance.measure(
        'playQueue',
        () => _channel.invokeMethod<void>('playQueue', {
          'uris': tracks.map((t) => t.uri).toList(),
          'titles': tracks.map((t) => t.title).toList(),
          'artists': tracks.map((t) => t.artist).toList(),
          'albums': tracks.map((t) => t.album).toList(),
          'index': startIndex,
        }),
        persistStart: true,
        startDetails: <String, Object?>{
          'trackCount': tracks.length,
          'selectedIndex': startIndex,
          'format': tracks.isNotEmpty && startIndex >= 0 && startIndex < tracks.length
              ? tracks[startIndex].format
              : 'unknown',
        },
      );

  static Future<void> addToQueue(MusicTrack track) =>
      _channel.invokeMethod<void>('addToQueue', {
        'uri': track.uri, 'title': track.title,
        'artist': track.artist, 'album': track.album,
      });

  static Future<void> updateQueue(
    List<MusicTrack> tracks, int startIndex, int positionMs, {
    required bool playWhenReady, required bool shuffleEnabled, required int repeatMode,
  }) => DiagnosticsService.instance.measure('updateQueue', () =>
    _channel.invokeMethod<void>('updateQueue', {
      'uris': tracks.map((t) => t.uri).toList(),
      'titles': tracks.map((t) => t.title).toList(),
      'artists': tracks.map((t) => t.artist).toList(),
      'albums': tracks.map((t) => t.album).toList(),
      'index': startIndex,
      'positionMs': positionMs,
      'playWhenReady': playWhenReady,
      'shuffleEnabled': shuffleEnabled,
      'repeatMode': repeatMode,
    }));
  // Keep a bounded per-process cache of resolved artwork paths (including
  // missing artwork). The Android side also keeps revision-keyed files on disk;
  // this layer prevents repeated MethodChannel/MediaMetadataRetriever work as
  // Home, Search and the player are rebuilt during one listening session.
  static const int _maxArtworkEntries = 256;
  static final LinkedHashMap<String, Future<String?>> _artworkLoads =
      LinkedHashMap<String, Future<String?>>();

  static Future<String?> loadArtwork(String uri) {
    final cached = _artworkLoads.remove(uri);
    if (cached != null) {
      _artworkLoads[uri] = cached;
      return cached;
    }

    final request = DiagnosticsService.instance.measure(
      'loadArtwork',
      () => _channel.invokeMethod<String>('loadArtwork', {'uri': uri}),
    );
    _artworkLoads[uri] = request;
    while (_artworkLoads.length > _maxArtworkEntries) {
      _artworkLoads.remove(_artworkLoads.keys.first);
    }
    request.then<void>(
      (_) {},
      onError: (Object error, StackTrace stack) {
        if (identical(_artworkLoads[uri], request)) {
          _artworkLoads.remove(uri);
        }
      },
    );
    return request;
  }
  static Future<Uint8List?> readRustMetadata(String uri, String format) =>
      DiagnosticsService.instance.measure('readRustMetadata', () =>
        _channel.invokeMethod<Uint8List>('readRustMetadata', {
          'uri': uri,
          'format': format.toLowerCase(),
        }));

  static Future<Uint8List?> readFlacMetadata(String uri) => readRustMetadata(uri, 'flac');
  static Future<void> setShuffle(bool enabled) =>
      _channel.invokeMethod<void>('setShuffle', {'enabled': enabled});
  static Future<void> setRepeatMode(int mode) =>
      _channel.invokeMethod<void>('setRepeatMode', {'mode': mode});

  static Future<void> skipNext() =>
      _channel.invokeMethod<void>('skipNext');
  static Future<void> skipPrevious() =>
      _channel.invokeMethod<void>('skipPrevious');

  static Future<void> pause() => DiagnosticsService.instance.measure('pausePlayback',
    () => _channel.invokeMethod<void>('pause'));
  static Future<void> resume() => DiagnosticsService.instance.measure('resumePlayback',
    () => _channel.invokeMethod<void>('resume'));
  static Future<void> seekTo(int positionMs) =>
      DiagnosticsService.instance.measure('seekTo', () =>
        _channel.invokeMethod<void>('seekTo', {'positionMs': positionMs}));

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
