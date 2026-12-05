import 'dart:async';
import 'dart:collection';
import 'dart:convert';
import 'dart:typed_data';
import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:shared_preferences/shared_preferences.dart';
import '../data/library_database.dart';
import '../models/track.dart';
import 'diagnostics_service.dart';
import 'rust_engine.dart';

enum LibraryScanPhase {
  idle,
  listing,
  comparing,
  readingMetadata,
  saving,
  enrichingRust,
  completed,
  failed,
}

class LibraryScanState {
  const LibraryScanState({
    this.phase = LibraryScanPhase.idle,
    this.processed = 0,
    this.total = 0,
    this.error,
  });

  final LibraryScanPhase phase;
  final int processed;
  final int total;
  final String? error;
}

class NativeBridge {
  static const _channel = MethodChannel('com.musicaplayer/native');
  static final ValueNotifier<LibraryScanState> scanState =
      ValueNotifier<LibraryScanState>(const LibraryScanState());
  static Future<void>? _rustEnrichmentFuture;
  static bool _rustEnrichmentRequestedAgain = false;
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
      (_) => LibraryDatabase.instance.saveLibrary(tracks),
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
        final tracks = await LibraryDatabase.instance.loadLibrary();
        return tracks.where(_isSupportedAudioTrack).toList();
      }
    });

  static Future<List<MusicTrack>> scan() => DiagnosticsService.instance.measure(
    'scanLibrary', () async {
      // Serialize catalog reconciliation against Rust tag writes so a scan
      // cannot overwrite metadata produced from a stale in-memory snapshot.
      final activeRustWork = _rustEnrichmentFuture;
      if (activeRustWork != null) await activeRustWork;
      scanState.value = const LibraryScanState(phase: LibraryScanPhase.listing);

      // SQLite is the startup source of truth; SAF only reports what changed.
      final knownTracks = await LibraryDatabase.instance.loadLibrary();
      final knownByUri = <String, MusicTrack>{
        for (final track in knownTracks) track.uri: track,
      };

      final listing = await _channel.invokeMapMethod<Object?, Object?>('listAudioFiles');
      if (listing == null || listing['complete'] != true) {
        throw StateError('El recorrido SAF no terminó correctamente; se conserva la biblioteca.');
      }
      final rawFiles = listing['files'];
      if (rawFiles is! List) {
        throw StateError('Kotlin devolvió un listado SAF inválido.');
      }
      final files = rawFiles
          .whereType<Map>()
          .map((row) => Map<String, Object?>.from(row))
          .where((row) => _supportedAudioFormats.contains(
              row['format']?.toString().trim().toLowerCase()))
          .where((row) => row['uri'] is String && (row['uri'] as String).isNotEmpty)
          .toList(growable: false);

      // A provider failure must never be interpreted as mass deletion.
      if (files.isEmpty && knownByUri.isNotEmpty) {
        throw StateError(
          'Escaneo cancelado: SAF devolvió cero archivos, pero SQLite conserva '
          '${knownByUri.length} canciones.',
        );
      }

      scanState.value = LibraryScanState(
        phase: LibraryScanPhase.comparing,
        total: files.length,
      );
      final completeTracks = <String, MusicTrack>{};
      final changed = <Map<String, Object?>>[];
      for (final file in files) {
        final uri = file['uri']! as String;
        final previous = knownByUri[uri];
        final size = _asInt(file['size'], fallback: -1);
        final modified = _asInt(file['lastModified'], fallback: 0);
        final signatureIsReliable = size >= 0 && modified > 0;
        if (previous != null &&
            signatureIsReliable &&
            previous.sizeBytes == size &&
            previous.lastModifiedMs == modified) {
          completeTracks[uri] = previous;
        } else {
          changed.add(file);
        }
      }

      var processed = 0;
      for (var offset = 0; offset < changed.length; offset += 50) {
        final batchFiles = changed.skip(offset).take(50).toList(growable: false);
        scanState.value = LibraryScanState(
          phase: LibraryScanPhase.readingMetadata,
          processed: processed,
          total: changed.length,
        );
        final metadataRows = await _channel.invokeListMethod<Map>(
          'readMetadataBatch',
          {'uris': batchFiles.map((file) => file['uri']).toList(growable: false)},
        );
        if (metadataRows == null && batchFiles.isNotEmpty) {
          throw StateError('Kotlin no devolvió los metadatos del lote solicitado.');
        }
        final metadataByUri = <String, Map<Object?, Object?>>{
          for (final row in metadataRows ?? const <Map>[])
            if (row['uri'] is String)
              row['uri'] as String: Map<Object?, Object?>.from(row),
        };

        for (final file in batchFiles) {
          final uri = file['uri']! as String;
          final previous = knownByUri[uri];
          final metadata = metadataByUri[uri];
          final format = file['format']?.toString().toLowerCase() ?? '';
          final usesRust = const {'flac', 'ogg', 'opus', 'wav'}.contains(format);
          final metadataFailed = metadata == null || metadata.containsKey('metadataError');
          final fileSize = _asInt(file['size'], fallback: -1);
          final fileModified = _asInt(file['lastModified'], fallback: 0);
          final reliableSignature = fileSize >= 0 && fileModified > 0;
          final signatureChanged = previous == null ||
              (reliableSignature &&
                  (previous.sizeBytes != fileSize ||
                      previous.lastModifiedMs != fileModified));
          final needsRust = usesRust &&
              (previous == null || previous.needsRust || signatureChanged);
          final title = _nonEmpty(metadata?['title']) ??
              previous?.title ??
              (file['name']?.toString().replaceFirst(RegExp(r'\.[^.]+$'), '') ?? 'Sin título');
              previous?.title ??
              (file['name']?.toString().replaceFirst(RegExp(r'\.[^.]+, '') ?? 'Sin título');
          final artist = _nonEmpty(metadata?['artist']) ?? previous?.artist ?? 'Artista desconocido';
          final album = _nonEmpty(metadata?['album']) ?? previous?.album ?? 'Álbum desconocido';
          final trackNumber = _asInt(metadata?['trackNo'], fallback: previous?.trackNumber ?? 0);
          final duration = _asInt(metadata?['durationMs'], fallback: previous?.durationMs ?? 0);
          // Do not advance the stat signature when metadata reading failed:
          // the next launch/scan must retry this document instead of treating
          // an incomplete row as successfully indexed.
          final storedSize = metadataFailed && !usesRust
              ? (previous?.sizeBytes ?? -1)
              : fileSize;
          final storedModified = metadataFailed && !usesRust
              ? (previous?.lastModifiedMs ?? 0)
              : fileModified;
          final row = <Object?, Object?>{
            'uri': uri,
            'title': metadataFailed && previous != null ? previous.title : title,
            'artist': metadataFailed && previous != null ? previous.artist : artist,
            'album': metadataFailed && previous != null ? previous.album : album,
            'albumArtist': _nonEmpty(metadata?['albumArtist']) ?? previous?.albumArtist ?? '',
            'durationMs': duration,
            'trackNumber': trackNumber,
            'year': _nonEmpty(metadata?['year']) ?? previous?.year ?? '',
            'genre': _nonEmpty(metadata?['genre']) ?? previous?.genre ?? '',
            'format': format,
            'sizeBytes': storedSize,
            'lastModifiedMs': storedModified,
            'needsRust': needsRust,
            'tags': previous?.tags ?? const <String, String>{},
            'artworkPath': previous?.artworkPath,
            'lyrics': previous?.lyrics ?? '',
            'isrc': previous?.isrc ?? '',
            'composer': previous?.composer ?? '',
            'lyricist': previous?.lyricist ?? '',
            'comment': previous?.comment ?? '',
            'publisher': previous?.publisher ?? '',
            'copyright': previous?.copyright ?? '',
            'trackTotal': previous?.trackTotal ?? '',
            'discNumber': previous?.discNumber ?? '',
            'discTotal': previous?.discTotal ?? '',
            'bpm': previous?.bpm ?? '',
            'label': previous?.label ?? '',
            'catalogNumber': previous?.catalogNumber ?? '',
            'barcode': previous?.barcode ?? '',
          };
          completeTracks[uri] = MusicTrack.fromMap(row);
          processed++;
        }
      }

      final tracks = completeTracks.values.toList(growable: false);
      scanState.value = LibraryScanState(
        phase: LibraryScanPhase.saving,
        processed: tracks.length,
        total: tracks.length,
      );
      // saveLibrary reconciles only after the complete SAF traversal and all
      // metadata batches succeeded; its transaction keeps the old snapshot
      // intact if a write fails.
      await LibraryDatabase.instance.saveLibrary(tracks);

      scanState.value = LibraryScanState(
        phase: LibraryScanPhase.enrichingRust,
        processed: 0,
        total: tracks.where((track) => track.needsRust).length,
      );
      unawaited(resumeRustEnrichment().whenComplete(() {
        if (scanState.value.phase == LibraryScanPhase.enrichingRust) {
          scanState.value = LibraryScanState(
            phase: LibraryScanPhase.completed,
            processed: tracks.length,
            total: tracks.length,
          );
        }
      }));
      return tracks;
    }).catchError((Object error, StackTrace stack) {
      scanState.value = LibraryScanState(
        phase: LibraryScanPhase.failed,
        error: error.toString(),
      );
      DiagnosticsService.instance.captureError(
        error, stack, source: 'incremental_scan',
      );
      Error.throwWithStackTrace(error, stack);
    });

  static int _asInt(Object? value, {int fallback = 0}) {
    if (value is int) return value;
    if (value is num) return value.toInt();
    if (value is String) return int.tryParse(value) ?? fallback;
    return fallback;
  }

  static String? _nonEmpty(Object? value) {
    final text = value?.toString().trim();
    return text == null || text.isEmpty ? null : text;
  }

  static Future<void> resumeRustEnrichment() {
    final active = _rustEnrichmentFuture;
    if (active != null) {
      // A scan may add new needs_rust rows while an earlier startup batch is
      // running. Drain one more pass after the current pass completes.
      _rustEnrichmentRequestedAgain = true;
      return active;
    }
    final task = _enrichWithRust().catchError((Object error, StackTrace stack) {
      DiagnosticsService.instance.captureError(
        error, stack, source: 'rust_enrichment_queue',
      );
    }).then((_) async {
      _rustEnrichmentFuture = null;
      if (_rustEnrichmentRequestedAgain) {
        _rustEnrichmentRequestedAgain = false;
        await resumeRustEnrichment();
      }
    });
    _rustEnrichmentFuture = task;
    return task;
  }

  /// Persistent Rust work queue: completed rows are cleared in SQLite;
  /// interrupted or failed rows remain pending for the next app launch.
  static Future<void> _enrichWithRust() async {
    if (!RustEngine.instance.available) return;
    final db = await LibraryDatabase.instance.database;
    final pending = await db.query(
      'tracks',
      columns: ['uri', 'format', 'size', 'last_modified'],
      where: 'needs_rust = 1',
      orderBy: 'artist COLLATE NOCASE, album COLLATE NOCASE, track_no',
    );

    for (var offset = 0; offset < pending.length; offset += 3) {
      final rows = pending.skip(offset).take(3).toList(growable: false);
      final reads = await Future.wait(rows.map((row) async {
        try {
          return (
            succeeded: true,
            bytes: await readRustMetadata(
              row['uri']! as String,
              row['format']! as String,
            ),
          );
        } catch (error, stack) {
          DiagnosticsService.instance.captureError(
            error, stack, source: 'rust_metadata_read',
          );
          return (succeeded: false, bytes: null);
        }
      }));

      final parseRows = <Map<String, Object?>>[];
      final blocks = <Uint8List>[];
      for (var index = 0; index < rows.length; index++) {
        final read = reads[index];
        if (!read.succeeded) continue; // transient SAF failure: keep pending
        final bytes = read.bytes;
        if (bytes == null || bytes.isEmpty) {
          await LibraryDatabase.instance.markRustMetadataComplete(
            uri: rows[index]['uri']! as String,
            size: _asInt(rows[index]['size']),
            lastModified: _asInt(rows[index]['last_modified']),
          );
          continue;
        }
        parseRows.add(rows[index]);
        blocks.add(bytes);
      }
      if (blocks.isEmpty) continue;

      try {
        final parsed = await extractFlacTagsBatchInBackground(blocks);
        for (var index = 0; index < parsed.length; index++) {
          await LibraryDatabase.instance.applyRustMetadata(
            uri: parseRows[index]['uri']! as String,
            size: _asInt(parseRows[index]['size']),
            lastModified: _asInt(parseRows[index]['last_modified']),
            tags: parsed[index],
          );
        }
      } catch (error, stack) {
        // Leave all affected rows pending; the next startup retries them.
        DiagnosticsService.instance.captureError(
          error, stack, source: 'rust_metadata_parse',
        );
      }
    }
  }

  static Future<void> playQueue(List<MusicTrack> tracks, int startIndex) =>
      DiagnosticsService.instance.measure(
        'playQueue',
        () async {
          // Resolve only the selected/visible/album URIs and the four fields
          // required by Media3. Never serialize the entire SQLite library.
          final rows = await LibraryDatabase.instance.getTracksForUris(
            tracks.map((track) => track.uri).toList(growable: false),
          );
          final byUri = <String, MusicTrack>{
            for (final row in rows) row.uri: row,
          };
          final titles = tracks.map((track) => byUri[track.uri]?.title ?? track.title).toList();
          final artists = tracks.map((track) => byUri[track.uri]?.artist ?? track.artist).toList();
          final albums = tracks.map((track) => byUri[track.uri]?.album ?? track.album).toList();
          await _channel.invokeMethod<void>('playQueue', {
            'uris': tracks.map((track) => track.uri).toList(growable: false),
            'titles': titles,
            'artists': artists,
            'albums': albums,
            'index': startIndex,
          });
        },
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
    final saved = await LibraryDatabase.instance.loadFavorites();
    if (saved.isNotEmpty) return saved;
    try {
      final prefs = await SharedPreferences.getInstance();
      final legacy = (prefs.getStringList('favorite_uris') ?? <String>[]).toSet();
      if (legacy.isNotEmpty) await LibraryDatabase.instance.saveFavorites(legacy);
      return legacy;
    } catch (_) { return <String>{}; }
  }

  static Future<void> saveFavorites(Set<String> favorites) async {
    await LibraryDatabase.instance.saveFavorites(favorites);
    try {
      final prefs = await SharedPreferences.getInstance();
      await prefs.setStringList('favorite_uris', favorites.toList());
    } catch (_) {}
  }

  static Future<List<String>> loadRecentUris() async {
    final saved = await LibraryDatabase.instance.loadRecents();
    if (saved.isNotEmpty) return saved;
    try {
      final prefs = await SharedPreferences.getInstance();
      final legacy = prefs.getStringList('recent_uris') ?? <String>[];
      if (legacy.isNotEmpty) await LibraryDatabase.instance.saveRecents(legacy);
      return legacy;
    } catch (_) { return <String>[]; }
  }

  static Future<void> saveRecentUris(List<String> uris) async {
    await LibraryDatabase.instance.saveRecents(uris);
    try {
      final prefs = await SharedPreferences.getInstance();
      await prefs.setStringList('recent_uris', uris);
    } catch (_) {}
  }

  static Future<Map<String, List<String>>> loadPlaylists() async {
    final saved = await LibraryDatabase.instance.loadPlaylists();
    if (saved.isNotEmpty) return saved;
    try {
      final prefs = await SharedPreferences.getInstance();
      final raw = prefs.getString('local_playlists');
      if (raw == null) return <String, List<String>>{};
      final decoded = jsonDecode(raw) as Map<String, dynamic>;
      final legacy = decoded.map((key, value) =>
          MapEntry(key, List<String>.from(value as List)));
      if (legacy.isNotEmpty) await LibraryDatabase.instance.savePlaylists(legacy);
      return legacy;
    } catch (_) { return <String, List<String>>{}; }
  }

  static Future<void> savePlaylists(Map<String, List<String>> playlists) async {
    await LibraryDatabase.instance.savePlaylists(playlists);
    try {
      final prefs = await SharedPreferences.getInstance();
      await prefs.setString('local_playlists', jsonEncode(playlists));
    } catch (_) {}
  }
}
), '') ?? 'Sin título');
          final artist = _nonEmpty(metadata?['artist']) ?? previous?.artist ?? 'Artista desconocido';
          final album = _nonEmpty(metadata?['album']) ?? previous?.album ?? 'Álbum desconocido';
          final trackNumber = _asInt(metadata?['trackNo'], fallback: previous?.trackNumber ?? 0);
          final duration = _asInt(metadata?['durationMs'], fallback: previous?.durationMs ?? 0);
          // Do not advance the stat signature when metadata reading failed:
          // the next launch/scan must retry this document instead of treating
          // an incomplete row as successfully indexed.
          final storedSize = metadataFailed && !usesRust
              ? (previous?.sizeBytes ?? -1)
              : fileSize;
          final storedModified = metadataFailed && !usesRust
              ? (previous?.lastModifiedMs ?? 0)
              : fileModified;
          final row = <Object?, Object?>{
            'uri': uri,
            'title': metadataFailed && previous != null ? previous.title : title,
            'artist': metadataFailed && previous != null ? previous.artist : artist,
            'album': metadataFailed && previous != null ? previous.album : album,
            'albumArtist': _nonEmpty(metadata?['albumArtist']) ?? previous?.albumArtist ?? '',
            'durationMs': duration,
            'trackNumber': trackNumber,
            'year': _nonEmpty(metadata?['year']) ?? previous?.year ?? '',
            'genre': _nonEmpty(metadata?['genre']) ?? previous?.genre ?? '',
            'format': format,
            'sizeBytes': storedSize,
            'lastModifiedMs': storedModified,
            'needsRust': needsRust,
            'tags': previous?.tags ?? const <String, String>{},
            'artworkPath': previous?.artworkPath,
            'lyrics': previous?.lyrics ?? '',
            'isrc': previous?.isrc ?? '',
            'composer': previous?.composer ?? '',
            'lyricist': previous?.lyricist ?? '',
            'comment': previous?.comment ?? '',
            'publisher': previous?.publisher ?? '',
            'copyright': previous?.copyright ?? '',
            'trackTotal': previous?.trackTotal ?? '',
            'discNumber': previous?.discNumber ?? '',
            'discTotal': previous?.discTotal ?? '',
            'bpm': previous?.bpm ?? '',
            'label': previous?.label ?? '',
            'catalogNumber': previous?.catalogNumber ?? '',
            'barcode': previous?.barcode ?? '',
          };
          completeTracks[uri] = MusicTrack.fromMap(row);
          processed++;
        }
      }

      final tracks = completeTracks.values.toList(growable: false);
      scanState.value = LibraryScanState(
        phase: LibraryScanPhase.saving,
        processed: tracks.length,
        total: tracks.length,
      );
      // saveLibrary reconciles only after the complete SAF traversal and all
      // metadata batches succeeded; its transaction keeps the old snapshot
      // intact if a write fails.
      await LibraryDatabase.instance.saveLibrary(tracks);

      scanState.value = LibraryScanState(
        phase: LibraryScanPhase.enrichingRust,
        processed: 0,
        total: tracks.where((track) => track.needsRust).length,
      );
      unawaited(resumeRustEnrichment().whenComplete(() {
        if (scanState.value.phase == LibraryScanPhase.enrichingRust) {
          scanState.value = LibraryScanState(
            phase: LibraryScanPhase.completed,
            processed: tracks.length,
            total: tracks.length,
          );
        }
      }));
      return tracks;
    }).catchError((Object error, StackTrace stack) {
      scanState.value = LibraryScanState(
        phase: LibraryScanPhase.failed,
        error: error.toString(),
      );
      DiagnosticsService.instance.captureError(
        error, stack, source: 'incremental_scan',
      );
      Error.throwWithStackTrace(error, stack);
    });

  static int _asInt(Object? value, {int fallback = 0}) {
    if (value is int) return value;
    if (value is num) return value.toInt();
    if (value is String) return int.tryParse(value) ?? fallback;
    return fallback;
  }

  static String? _nonEmpty(Object? value) {
    final text = value?.toString().trim();
    return text == null || text.isEmpty ? null : text;
  }

  static Future<void> resumeRustEnrichment() {
    final active = _rustEnrichmentFuture;
    if (active != null) {
      // A scan may add new needs_rust rows while an earlier startup batch is
      // running. Drain one more pass after the current pass completes.
      _rustEnrichmentRequestedAgain = true;
      return active;
    }
    final task = _enrichWithRust().catchError((Object error, StackTrace stack) {
      DiagnosticsService.instance.captureError(
        error, stack, source: 'rust_enrichment_queue',
      );
    }).then((_) async {
      _rustEnrichmentFuture = null;
      if (_rustEnrichmentRequestedAgain) {
        _rustEnrichmentRequestedAgain = false;
        await resumeRustEnrichment();
      }
    });
    _rustEnrichmentFuture = task;
    return task;
  }

  /// Persistent Rust work queue: completed rows are cleared in SQLite;
  /// interrupted or failed rows remain pending for the next app launch.
  static Future<void> _enrichWithRust() async {
    if (!RustEngine.instance.available) return;
    final db = await LibraryDatabase.instance.database;
    final pending = await db.query(
      'tracks',
      columns: ['uri', 'format', 'size', 'last_modified'],
      where: 'needs_rust = 1',
      orderBy: 'artist COLLATE NOCASE, album COLLATE NOCASE, track_no',
    );

    for (var offset = 0; offset < pending.length; offset += 3) {
      final rows = pending.skip(offset).take(3).toList(growable: false);
      final reads = await Future.wait(rows.map((row) async {
        try {
          return (
            succeeded: true,
            bytes: await readRustMetadata(
              row['uri']! as String,
              row['format']! as String,
            ),
          );
        } catch (error, stack) {
          DiagnosticsService.instance.captureError(
            error, stack, source: 'rust_metadata_read',
          );
          return (succeeded: false, bytes: null);
        }
      }));

      final parseRows = <Map<String, Object?>>[];
      final blocks = <Uint8List>[];
      for (var index = 0; index < rows.length; index++) {
        final read = reads[index];
        if (!read.succeeded) continue; // transient SAF failure: keep pending
        final bytes = read.bytes;
        if (bytes == null || bytes.isEmpty) {
          await LibraryDatabase.instance.markRustMetadataComplete(
            uri: rows[index]['uri']! as String,
            size: _asInt(rows[index]['size']),
            lastModified: _asInt(rows[index]['last_modified']),
          );
          continue;
        }
        parseRows.add(rows[index]);
        blocks.add(bytes);
      }
      if (blocks.isEmpty) continue;

      try {
        final parsed = await extractFlacTagsBatchInBackground(blocks);
        for (var index = 0; index < parsed.length; index++) {
          await LibraryDatabase.instance.applyRustMetadata(
            uri: parseRows[index]['uri']! as String,
            size: _asInt(parseRows[index]['size']),
            lastModified: _asInt(parseRows[index]['last_modified']),
            tags: parsed[index],
          );
        }
      } catch (error, stack) {
        // Leave all affected rows pending; the next startup retries them.
        DiagnosticsService.instance.captureError(
          error, stack, source: 'rust_metadata_parse',
        );
      }
    }
  }

  static Future<void> playQueue(List<MusicTrack> tracks, int startIndex) =>
      DiagnosticsService.instance.measure(
        'playQueue',
        () async {
          // Resolve only the selected/visible/album URIs and the four fields
          // required by Media3. Never serialize the entire SQLite library.
          final rows = await LibraryDatabase.instance.getTracksForUris(
            tracks.map((track) => track.uri).toList(growable: false),
          );
          final byUri = <String, MusicTrack>{
            for (final row in rows) row.uri: row,
          };
          final titles = tracks.map((track) => byUri[track.uri]?.title ?? track.title).toList();
          final artists = tracks.map((track) => byUri[track.uri]?.artist ?? track.artist).toList();
          final albums = tracks.map((track) => byUri[track.uri]?.album ?? track.album).toList();
          await _channel.invokeMethod<void>('playQueue', {
            'uris': tracks.map((track) => track.uri).toList(growable: false),
            'titles': titles,
            'artists': artists,
            'albums': albums,
            'index': startIndex,
          });
        },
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
    final saved = await LibraryDatabase.instance.loadFavorites();
    if (saved.isNotEmpty) return saved;
    try {
      final prefs = await SharedPreferences.getInstance();
      final legacy = (prefs.getStringList('favorite_uris') ?? <String>[]).toSet();
      if (legacy.isNotEmpty) await LibraryDatabase.instance.saveFavorites(legacy);
      return legacy;
    } catch (_) { return <String>{}; }
  }

  static Future<void> saveFavorites(Set<String> favorites) async {
    await LibraryDatabase.instance.saveFavorites(favorites);
    try {
      final prefs = await SharedPreferences.getInstance();
      await prefs.setStringList('favorite_uris', favorites.toList());
    } catch (_) {}
  }

  static Future<List<String>> loadRecentUris() async {
    final saved = await LibraryDatabase.instance.loadRecents();
    if (saved.isNotEmpty) return saved;
    try {
      final prefs = await SharedPreferences.getInstance();
      final legacy = prefs.getStringList('recent_uris') ?? <String>[];
      if (legacy.isNotEmpty) await LibraryDatabase.instance.saveRecents(legacy);
      return legacy;
    } catch (_) { return <String>[]; }
  }

  static Future<void> saveRecentUris(List<String> uris) async {
    await LibraryDatabase.instance.saveRecents(uris);
    try {
      final prefs = await SharedPreferences.getInstance();
      await prefs.setStringList('recent_uris', uris);
    } catch (_) {}
  }

  static Future<Map<String, List<String>>> loadPlaylists() async {
    final saved = await LibraryDatabase.instance.loadPlaylists();
    if (saved.isNotEmpty) return saved;
    try {
      final prefs = await SharedPreferences.getInstance();
      final raw = prefs.getString('local_playlists');
      if (raw == null) return <String, List<String>>{};
      final decoded = jsonDecode(raw) as Map<String, dynamic>;
      final legacy = decoded.map((key, value) =>
          MapEntry(key, List<String>.from(value as List)));
      if (legacy.isNotEmpty) await LibraryDatabase.instance.savePlaylists(legacy);
      return legacy;
    } catch (_) { return <String, List<String>>{}; }
  }

  static Future<void> savePlaylists(Map<String, List<String>> playlists) async {
    await LibraryDatabase.instance.savePlaylists(playlists);
    try {
      final prefs = await SharedPreferences.getInstance();
      await prefs.setString('local_playlists', jsonEncode(playlists));
    } catch (_) {}
  }
}
