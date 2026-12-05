import 'dart:async';
import 'dart:io';
import 'dart:ui' show ImageFilter;
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'models/track.dart';
import 'data/library_database.dart';
import 'screens/collection_detail_screen.dart';
import 'platform/native_bridge.dart';
import 'platform/diagnostics_service.dart';
import 'platform/artwork_load_coordinator.dart';
import 'platform/rust_engine.dart';
import 'screens/home_screen.dart';
import 'screens/library_screen.dart';
import 'screens/search_screen.dart';
import 'screens/settings_screen.dart';
import 'screens/now_playing_screen.dart';

const int maxPlaybackQueueTracks = 1000;

({List<MusicTrack> items, int index}) limitPlaybackQueue(
  List<MusicTrack> items,
  int requestedIndex,
) {
  if (items.isEmpty) {
    return (items: const <MusicTrack>[], index: 0);
  }
  if (items.length <= maxPlaybackQueueTracks) {
    return (
      items: List<MusicTrack>.unmodifiable(items),
      index: requestedIndex.clamp(0, items.length - 1).toInt(),
    );
  }
  final selectedIndex = requestedIndex.clamp(0, items.length - 1).toInt();
  // Keep a full 1,000-track window around the selected item whenever the
  // library is large enough, so both previous and upcoming tracks remain usable.
  final maxStart = items.length - maxPlaybackQueueTracks;
  final start = (selectedIndex - maxPlaybackQueueTracks ~/ 2)
      .clamp(0, maxStart).toInt();
  final end = start + maxPlaybackQueueTracks;
  return (
    items: List<MusicTrack>.unmodifiable(items.sublist(start, end)),
    index: selectedIndex - start,
  );
}

int playbackQueueIndexOf(List<MusicTrack> queue, MusicTrack track) =>
    queue.indexWhere((queued) => queued.uri == track.uri);

({List<MusicTrack> items, int index}) deduplicatePlaybackQueue(
  List<MusicTrack> items,
  int requestedIndex,
) {
  if (items.isEmpty) {
    return (items: const <MusicTrack>[], index: 0);
  }
  final selectedIndex = requestedIndex.clamp(0, items.length - 1).toInt();
  var selectedUri = '';
  for (var index = selectedIndex; index < items.length; index++) {
    if (items[index].uri.isNotEmpty) {
      selectedUri = items[index].uri;
      break;
    }
  }
  if (selectedUri.isEmpty) {
    for (var index = selectedIndex - 1; index >= 0; index--) {
      if (items[index].uri.isNotEmpty) {
        selectedUri = items[index].uri;
        break;
      }
    }
  }
  final seen = <String>{};
  final unique = <MusicTrack>[];
  var uniqueSelectedIndex = 0;
  for (final item in items) {
    if (item.uri.isEmpty || !seen.add(item.uri)) continue;
    if (item.uri == selectedUri) uniqueSelectedIndex = unique.length;
    unique.add(item);
  }
  return (items: List<MusicTrack>.unmodifiable(unique), index: uniqueSelectedIndex);
}

List<MusicTrack> restoreQueueWithLibrary(
  List<MusicTrack> savedQueue,
  List<MusicTrack> library,
) {
  final libraryByUri = <String, MusicTrack>{
    for (final track in library) track.uri: track,
  };
  return savedQueue
      .map((saved) => libraryByUri[saved.uri] ?? saved)
      .toList(growable: false);
}

({List<MusicTrack> items, int index}) buildQueueForTrack(
  List<MusicTrack> library,
  MusicTrack selected,
) {
  final start = library.indexWhere((item) => item.uri == selected.uri);
  if (start < 0) {
    final items = <MusicTrack>[
      selected,
      ...library.where((item) => item.uri != selected.uri),
    ];
    return (items: items, index: 0);
  }
  return (items: List<MusicTrack>.unmodifiable(library), index: start);
}

class MusicaApp extends StatelessWidget {
  const MusicaApp({super.key, this.initializeLocalState = true});
  /// Allows navigation-only widget tests to render without opening SQLite or
  /// restoring SAF/playback state. Production keeps this enabled by default.
  final bool initializeLocalState;
  @override Widget build(BuildContext context) {
    const background = Color(0xFF090A0C);
    const surface = Color(0xFF15171B);
    const elevated = Color(0xFF202329);
    const accent = Color(0xFFB9A5E8);
    final scheme = const ColorScheme.dark(
      primary: accent,
      onPrimary: Color(0xFF17131F),
      secondary: Color(0xFFD7D0E7),
      onSecondary: Color(0xFF17151B),
      surface: surface,
      onSurface: Color(0xFFF5F4F7),
      surfaceContainer: surface,
      surfaceContainerHigh: elevated,
      onSurfaceVariant: Color(0xFFA6A4AD),
      outline: Color(0xFF34363D),
      error: Color(0xFFFF8D9A),
    );
    return MaterialApp(
      title: 'música',
      debugShowCheckedModeBanner: false,
      theme: ThemeData(
        useMaterial3: true,
        brightness: Brightness.dark,
        colorScheme: scheme,
        scaffoldBackgroundColor: background,
        canvasColor: background,
        appBarTheme: const AppBarTheme(
          backgroundColor: background,
          surfaceTintColor: Colors.transparent,
          elevation: 0,
          centerTitle: false,
          titleTextStyle: TextStyle(fontSize: 22, fontWeight: FontWeight.w800, letterSpacing: -.5, color: Color(0xFFF5F4F7)),
        ),
        cardTheme: CardThemeData(
          color: surface,
          surfaceTintColor: Colors.transparent,
          elevation: 0,
          margin: EdgeInsets.zero,
          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
        ),
        navigationBarTheme: const NavigationBarThemeData(
          height: 66,
          backgroundColor: Colors.transparent,
          surfaceTintColor: Colors.transparent,
          indicatorColor: Color(0xFF302A3D),
          labelTextStyle: WidgetStatePropertyAll(TextStyle(fontSize: 11, fontWeight: FontWeight.w600)),
        ),
        chipTheme: ChipThemeData(
          backgroundColor: surface,
          selectedColor: const Color(0xFF302A3D),
          side: BorderSide.none,
          shape: const StadiumBorder(),
          labelStyle: const TextStyle(fontSize: 12, fontWeight: FontWeight.w600),
        ),
        inputDecorationTheme: InputDecorationTheme(
          filled: true,
          fillColor: surface,
          hintStyle: const TextStyle(color: Color(0xFF85838D)),
          contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 14),
          border: OutlineInputBorder(borderRadius: BorderRadius.circular(10), borderSide: BorderSide.none),
          enabledBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(10), borderSide: BorderSide.none),
          focusedBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(10), borderSide: const BorderSide(color: accent, width: 1)),
        ),
        sliderTheme: const SliderThemeData(trackHeight: 3, overlayShape: RoundSliderOverlayShape(overlayRadius: 16)),
        dividerTheme: const DividerThemeData(color: Color(0xFF292B31), thickness: .7, space: 1),
      ),
      home: _Shell(initializeLocalState: initializeLocalState),
    );
  }
}
class _Shell extends StatefulWidget {
  const _Shell({this.initializeLocalState = true});
  final bool initializeLocalState;
  @override State<_Shell> createState() => _ShellState();
}
class _ShellState extends State<_Shell> with WidgetsBindingObserver {
  int tab = 0;
  final Set<int> _builtTabs = <int>{0};
  bool loading = true, hasFolder = false;
  String folderName = 'Sin carpeta seleccionada';
  String libraryFilter = 'Todo';
  List<MusicTrack> tracks = []; MusicTrack? playing; bool paused = false;
  Set<String> favorites = <String>{};
  Map<String, List<String>> playlists = <String, List<String>>{};
  List<String> recentUris = <String>[];
  List<MusicTrack> currentQueue = <MusicTrack>[];
  int currentQueueIndex = 0;
  bool playingPlaylist = false;
  bool _isStarting = false;
  Timer? playbackSyncTimer;
  StreamSubscription<Map<Object?, Object?>>? playbackEventsSubscription;
  Timer? positionTimer;
  int positionMs = 0;
  int playRequestGeneration = 0;
  final ValueNotifier<int> playbackRevision = ValueNotifier<int>(0);
  final ValueNotifier<int> positionNotifier = ValueNotifier<int>(0);
  late final ArtworkLoadCoordinator artworkLoads =
      ArtworkLoadCoordinator(NativeBridge.loadArtwork, maxConcurrent: 2);
  bool syncingPlayback = false;
  bool scanningLibrary = false;
  bool scanRequestedAgain = false;
  bool shuffleEnabled = false;
  int repeatMode = 0;
  int _refreshGeneration = 0;
  bool _firstLibraryContentRecorded = false;
  bool startupStorageReady = false;
  final Stopwatch _appStartupWatch = Stopwatch()..start();
  @override void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    NativeBridge.scanState.addListener(_onLibraryScanStateChanged);
    if (widget.initializeLocalState) {
      // Platform event streams and playback polling are part of production
      // startup. Navigation-only widget tests deliberately omit them: the
      // Android EventChannel has no native producer in a Flutter test process.
      playbackEventsSubscription = NativeBridge.playbackEvents().listen(
        (event) {
          if (!mounted) return;
          if (event['type'] == 'position') {
            final rawPosition = event['positionMs'];
            if (rawPosition is num) {
              final duration = playing?.durationMs ?? 0;
              positionMs = rawPosition.toInt().clamp(
                0,
                duration > 0 ? duration : 1 << 30,
              ).toInt();
              positionNotifier.value = positionMs;
            }
            return;
          }
          // Media3 remains the source of truth. State/track events trigger an
          // immediate snapshot refresh instead of waiting for the 3-second poll.
          unawaited(syncPlaybackSnapshot());
        },
        onError: (Object error, StackTrace stack) {
          DiagnosticsService.instance.captureError(
            error, stack, source: 'playback_event_channel',
          );
        },
      );
      unawaited(initializeStartup());
      playbackSyncTimer = Timer.periodic(
        const Duration(seconds: 3), (_) => syncPlaybackSnapshot(),
      );
      positionTimer = Timer.periodic(const Duration(seconds: 1), (_) {
        final current = playing;
        if (!mounted || paused || current == null || current.durationMs <= 0) return;
        // Keep the clock in memory and notify only playback-specific widgets.
        // Calling setState here would rebuild every tab (including off-screen
        // lists and artwork) once per second.
        positionMs = (positionMs + 1000).clamp(0, current.durationMs).toInt();
        positionNotifier.value = positionMs;
      });
    } else {
      // Navigation-only tests intentionally avoid SQLite, SAF, playback
      // EventChannels, and periodic background work.
      loading = false;
    }
  }
  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      // Notification/headset controls may change playback while this screen
      // is backgrounded. Refresh immediately instead of waiting for polling.
      unawaited(syncPlaybackSnapshot());
    }
  }

  @override void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    NativeBridge.scanState.removeListener(_onLibraryScanStateChanged);
    playbackSyncTimer?.cancel();
    unawaited(playbackEventsSubscription?.cancel());
    positionTimer?.cancel();
    playbackRevision.dispose();
    positionNotifier.dispose();
    artworkLoads.clearCache();
    // A navigation-only widget test never initializes diagnostics or
    // schedules diagnostic persistence. Avoid starting SharedPreferences I/O
    // from dispose in that isolated test mode.
    if (widget.initializeLocalState) {
      unawaited(DiagnosticsService.instance.flush());
    }
    super.dispose();
  }
  void _onLibraryScanStateChanged() {
    if (!mounted) return;
    final phase = NativeBridge.scanState.value.phase;
    final active = phase != LibraryScanPhase.idle &&
        phase != LibraryScanPhase.completed &&
        phase != LibraryScanPhase.failed;
    if (scanningLibrary != active) {
      setState(() => scanningLibrary = active);
    }
    if (phase == LibraryScanPhase.completed) {
      unawaited(_reloadLibraryAfterEnrichment());
    }
  }

  Future<void> _reloadLibraryAfterEnrichment() async {
    try {
      final latest = await LibraryDatabase.instance.loadLibraryForDisplay();
      if (!mounted) return;
      setState(() => tracks = latest);
    } catch (error, stack) {
      DiagnosticsService.instance.captureError(
        error, stack, source: 'reload_library_after_rust',
      );
    }
  }

  Future<String?> loadArtwork(String uri) => artworkLoads.load(uri);

  Future<void> loadFavorites() async {
    final saved = await NativeBridge.loadFavorites();
    if (mounted) setState(() => favorites = saved);
  }
  Future<void> loadRecent() async {
    final saved = await NativeBridge.loadRecentUris();
    if (mounted) setState(() => recentUris = saved);
  }
  Future<void> loadPlaylists() async {
    final saved = await NativeBridge.loadPlaylists();
    if (mounted) setState(() => playlists = saved);
  }
  Future<void> createPlaylist(String name) async {
    final clean = name.trim();
    if (clean.isEmpty || playlists.containsKey(clean)) return;
    final next = Map<String, List<String>>.from(playlists)..[clean] = <String>[];
    setState(() => playlists = next);
    await NativeBridge.savePlaylists(next);
  }
  Future<void> addToPlaylist(String name, MusicTrack track) async {
    final next = Map<String, List<String>>.from(playlists);
    final items = List<String>.from(next[name] ?? <String>[]);
    if (!items.contains(track.uri)) items.add(track.uri);
    next[name] = items;
    setState(() => playlists = next);
    await NativeBridge.savePlaylists(next);
  }
  Future<void> renamePlaylist(String oldName, String newName) async {
    final clean = newName.trim();
    if (clean.isEmpty || (clean != oldName && playlists.containsKey(clean))) return;
    final next = <String, List<String>>{};
    for (final entry in playlists.entries) {
      next[entry.key == oldName ? clean : entry.key] = List<String>.from(entry.value);
    }
    setState(() => playlists = next);
    await NativeBridge.savePlaylists(next);
  }
  Future<void> moveTrackInPlaylist(String name, MusicTrack track, int offset) async {
    final next = Map<String, List<String>>.from(playlists);
    final items = List<String>.from(next[name] ?? <String>[]);
    final current = items.indexOf(track.uri);
    final target = current + offset;
    if (current < 0 || target < 0 || target >= items.length) return;
    items.removeAt(current);
    items.insert(target, track.uri);
    next[name] = items;
    setState(() => playlists = next);
    await NativeBridge.savePlaylists(next);
  }
  Future<void> removeFromPlaylist(String name, MusicTrack track) async {
    final next = Map<String, List<String>>.from(playlists);
    final items = List<String>.from(next[name] ?? <String>[]);
    items.remove(track.uri);
    next[name] = items;
    setState(() => playlists = next);
    await NativeBridge.savePlaylists(next);
  }
  Future<void> deletePlaylist(String name) async {
    final next = Map<String, List<String>>.from(playlists)..remove(name);
    setState(() => playlists = next);
    await NativeBridge.savePlaylists(next);
  }
  Future<void> toggleFavorite(MusicTrack track) async {
    final next = Set<String>.from(favorites);
    if (!next.add(track.uri)) next.remove(track.uri);
    setState(() => favorites = next);
    playbackRevision.value++;
    await NativeBridge.saveFavorites(next);
  }
  Future<void> initializeStartup() async {
    // Resolve the SAF folder while reading the durable catalog. The first
    // database read is kept ahead of the remaining preferences so scanning
    // can begin promptly as soon as the cached tracks are available.
    final folderFuture = _resolveSelectedFolder();
    try {
      final cached = await LibraryDatabase.instance.loadLibraryForDisplay();
      if (!mounted) return;
      setState(() {
        tracks = cached;
        loading = false;
      });
      if (!_firstLibraryContentRecorded && cached.isNotEmpty) {
        _firstLibraryContentRecorded = true;
        if (_appStartupWatch.isRunning) _appStartupWatch.stop();
        DiagnosticsService.instance.record(
          'completed',
          operation: 'firstLibraryContentVisible',
          durationMs: _appStartupWatch.elapsedMilliseconds,
          details: <String, Object?>{'source': 'sqlite', 'trackCount': cached.length},
        );
      }

      // Start playback restoration without awaiting it. A delayed MediaSession
      // snapshot must never prevent the SAF scan from starting.
      unawaited(syncPlaybackSnapshot());
      final hasSelectedFolder = await folderFuture;
      if (!mounted) return;
      if (hasSelectedFolder) {
        await scanLibraryIncrementally();
      }

      // Load secondary local state sequentially after the catalog/scan work.
      // This avoids competing startup queries against SQLite's single connection.
      final savedFavorites = await NativeBridge.loadFavorites();
      if (!mounted) return;
      setState(() => favorites = savedFavorites);

      final savedPlaylists = await NativeBridge.loadPlaylists();
      if (!mounted) return;
      setState(() => playlists = savedPlaylists);

      final savedRecent = await NativeBridge.loadRecentUris();
      if (!mounted) return;
      setState(() {
        recentUris = savedRecent;
        startupStorageReady = true;
      });
    } catch (error, stack) {
      if (mounted) {
        DiagnosticsService.instance.captureError(
          error, stack, source: 'initialize_startup',
        );
        setState(() {
          loading = false;
          startupStorageReady = true;
        });
      }
    }
  }

  Future<bool> _resolveSelectedFolder() async {
    try {
      final folder = await NativeBridge.hasFolder();
      if (!mounted) return false;
      if (!folder) {
        setState(() {
          hasFolder = false;
          folderName = 'Sin carpeta seleccionada';
          scanningLibrary = false;
        });
        return false;
      }
      final folderDetails = await NativeBridge.folderInfo();
      if (!mounted) return false;
      setState(() {
        hasFolder = true;
        folderName = folderDetails?['name'] as String? ?? 'Carpeta seleccionada';
      });
      return true;
    } catch (error, stack) {
      if (mounted) {
        DiagnosticsService.instance.captureError(
          error, stack, source: 'resolve_selected_folder',
        );
      }
      return false;
    }
  }

  Future<void> refresh({bool forceScan = false}) async {
    final generation = ++_refreshGeneration;
    final diagnosticsWatch = Stopwatch()..start();
    DiagnosticsService.instance.record(
      'started',
      operation: 'libraryRefreshAttempt',
      details: <String, Object?>{'generation': generation, 'forceScan': forceScan},
    );
    try {
      // Start folder validation immediately and independently of SQLite and
      // playback restoration. SAF listing can therefore begin while the
      // cached catalog is still being read.
      unawaited(_refreshSelectedFolder(generation));

      final cached = await LibraryDatabase.instance.loadLibraryForDisplay();
      if (!mounted || generation != _refreshGeneration) return;
      setState(() {
        tracks = cached;
        loading = false;
      });
      if (!_firstLibraryContentRecorded && cached.isNotEmpty) {
        _firstLibraryContentRecorded = true;
        if (_appStartupWatch.isRunning) _appStartupWatch.stop();
        DiagnosticsService.instance.record(
          'completed',
          operation: 'firstLibraryContentVisible',
          durationMs: _appStartupWatch.elapsedMilliseconds,
          details: <String, Object?>{'source': 'sqlite', 'trackCount': cached.length},
        );
      }
      // Playback restoration is deliberately detached from folder discovery
      // and the incremental scan. A slow MediaSession snapshot must not gate
      // the local library or the first visible screen.
      unawaited(syncPlaybackSnapshot());
    } catch (error, stack) {
      if (generation == _refreshGeneration) {
        DiagnosticsService.instance.captureError(error, stack, source: 'refresh_library');
        if (mounted) setState(() => loading = false);
      }
    } finally {
      diagnosticsWatch.stop();
      DiagnosticsService.instance.record(
        'completed',
        operation: 'refreshLibrary',
        durationMs: diagnosticsWatch.elapsedMilliseconds,
        details: <String, Object?>{
          'generation': generation,
          'current': generation == _refreshGeneration,
        },
      );
    }
  }

  Future<void> _refreshSelectedFolder(int generation) async {
    try {
      final folder = await NativeBridge.hasFolder();
      if (!mounted || generation != _refreshGeneration) return;
      if (!folder) {
        setState(() {
          hasFolder = false;
          folderName = 'Sin carpeta seleccionada';
          scanningLibrary = false;
        });
        return;
      }

      final folderDetails = await NativeBridge.folderInfo();
      if (!mounted || generation != _refreshGeneration) return;
      setState(() {
        hasFolder = true;
        folderName = folderDetails?['name'] as String? ?? 'Carpeta seleccionada';
      });
      unawaited(scanLibraryIncrementally());
    } catch (error, stack) {
      if (mounted && generation == _refreshGeneration) {
        DiagnosticsService.instance.captureError(
          error, stack, source: 'refresh_selected_folder',
        );
      }
    }
  }

  Future<void> scanLibraryIncrementally() async {
    if (scanningLibrary) {
      // A folder can be changed while a background scan is still running.
      // Queue one more pass so the new SAF tree is never silently skipped.
      scanRequestedAgain = true;
      return;
    }
    scanningLibrary = true;
    if (mounted) setState(() {});
    try {
      do {
        scanRequestedAgain = false;
        try {
          final latest = await NativeBridge.scan();
          if (mounted) {
            setState(() {
              tracks = latest;
              hasFolder = true;
              loading = false;
            });
            if (!_firstLibraryContentRecorded && latest.isNotEmpty) {
              _firstLibraryContentRecorded = true;
              if (_appStartupWatch.isRunning) _appStartupWatch.stop();
              DiagnosticsService.instance.record(
                'completed', operation: 'firstLibraryContentVisible',
                durationMs: _appStartupWatch.elapsedMilliseconds,
                details: <String, Object?>{'source': 'scan', 'trackCount': latest.length},
              );
            }
            DiagnosticsService.instance.record(
              'completed', operation: 'libraryScanResultsVisible',
              details: <String, Object?>{'trackCount': latest.length},
            );
          }
        } catch (error, stack) {
          DiagnosticsService.instance.captureError(
            error, stack, source: 'incremental_library_scan',
          );
          // A failed SAF reconciliation must not block already-persisted Rust
          // work from a previous launch. No current scan transaction is active.
          unawaited(NativeBridge.resumeRustEnrichment());
          // Keep the last complete SQLite/SAF snapshot visible on scan failures.
        }
      } while (scanRequestedAgain && mounted);
    } finally {
      scanningLibrary = false;
      if (mounted) setState(() {});
    }
  }

  Future<void> syncPlaybackSnapshot() async {
    if (syncingPlayback) return;
    final diagnosticsWatch = Stopwatch()..start();
    final miniRestoreWatch = Stopwatch()..start();
    syncingPlayback = true;
    try {
      final snapshot = await NativeBridge.playbackSnapshot();
      if (!mounted || snapshot == null) return;
      final rawQueue = snapshot['queue'];
      if (rawQueue is! List) return;
      final savedQueue = rawQueue
          .whereType<Map<Object?, Object?>>()
          .map(MusicTrack.fromMap)
          .where((track) => track.uri.isNotEmpty)
          .toList();
      final rawIndex = snapshot['index'];
      final requestedIndex = rawIndex is num ? rawIndex.toInt() : 0;
      final uniqueSnapshotQueue = deduplicatePlaybackQueue(savedQueue, requestedIndex);
      final boundedSnapshotQueue = limitPlaybackQueue(
        uniqueSnapshotQueue.items,
        uniqueSnapshotQueue.index,
      );
      if (uniqueSnapshotQueue.items.length != savedQueue.length ||
          boundedSnapshotQueue.items.length != uniqueSnapshotQueue.items.length) {
        unawaited(NativeBridge.updateQueue(
          boundedSnapshotQueue.items,
          boundedSnapshotQueue.index,
          (snapshot['positionMs'] as num?)?.toInt() ?? 0,
          playWhenReady: snapshot['playWhenReady'] as bool? ?? false,
          shuffleEnabled: snapshot['shuffleEnabled'] as bool? ?? shuffleEnabled,
          repeatMode: (snapshot['repeatMode'] as num?)?.toInt() ?? repeatMode,
        ).catchError((Object error, StackTrace stack) {
          DiagnosticsService.instance.captureError(
            error, stack, source: 'normalize_playback_queue',
          );
        }));
      }
      final queueSnapshot = boundedSnapshotQueue.items;
      final nextShuffle = snapshot['shuffleEnabled'] as bool? ?? shuffleEnabled;
      final nextRepeat = (snapshot['repeatMode'] as num?)?.toInt() ?? repeatMode;
      if (queueSnapshot.isEmpty) {
        final needsUpdate = shuffleEnabled != nextShuffle || repeatMode != nextRepeat ||
            currentQueue.isNotEmpty || playing != null;
        if (needsUpdate && mounted) {
          setState(() {
            shuffleEnabled = nextShuffle;
            repeatMode = nextRepeat;
            currentQueue = [];
            currentQueueIndex = 0;
            playing = null;
            paused = true;
            positionMs = 0;
            playingPlaylist = false;
          });
          positionNotifier.value = 0;
          playbackRevision.value++;
        }
        return;
      }

      final index = boundedSnapshotQueue.index;
      // Resolve queue metadata in one pass. A nested queue × library scan
      // becomes expensive when a large SD-card library is polled every 2 s.
      final queue = restoreQueueWithLibrary(queueSnapshot, tracks);
      final selected = queue[index];
      final sameTrack = playing?.uri == selected.uri;
      final nextPlaying = sameTrack ? playing! : selected;
      final nextPaused = !(snapshot['playWhenReady'] as bool? ?? false);
      final rawPosition = snapshot['positionMs'];
      final snapshotPosition = rawPosition is num
          ? rawPosition.toInt().clamp(
              0, selected.durationMs > 0 ? selected.durationMs : 1 << 30).toInt()
          : null;
      final positionDrifted = snapshotPosition != null &&
          (nextPaused
              ? snapshotPosition != positionMs
              : (snapshotPosition - positionMs).abs() >= 3500);
      final queueChanged = currentQueue.length != queue.length ||
          currentQueue.asMap().entries.any((entry) =>
              entry.key >= queue.length || entry.value.uri != queue[entry.key].uri);
      final queueIndexChanged = currentQueueIndex != index;
      if (!sameTrack || paused != nextPaused || queueChanged || queueIndexChanged || positionDrifted || shuffleEnabled != nextShuffle || repeatMode != nextRepeat) {
        final nextRecentUris = !sameTrack
            ? <String>[
                selected.uri,
                ...recentUris.where((uri) => uri != selected.uri),
              ].take(30).toList()
            : recentUris;
        setState(() {
          playing = nextPlaying;
          paused = nextPaused;
          currentQueue = queue;
          currentQueueIndex = index;
          playingPlaylist = false;
          shuffleEnabled = nextShuffle;
          repeatMode = nextRepeat;
          if (!sameTrack || nextPaused || positionDrifted) {
            positionMs = snapshotPosition ?? 0;
          }
          if (!sameTrack) recentUris = nextRecentUris;
        });
        positionNotifier.value = positionMs;
        if (!sameTrack) {
          WidgetsBinding.instance.addPostFrameCallback((_) {
            miniRestoreWatch.stop();
            DiagnosticsService.instance.record(
              'completed', operation: 'miniPlayerRestored',
              durationMs: miniRestoreWatch.elapsedMilliseconds,
              details: <String, Object?>{'queueSize': queue.length},
            );
          });
          // Persist recents off the playback-poll path. A slow SD-card/SQLite
          // write must not hold the snapshot lock or delay the next poll.
          unawaited(NativeBridge.saveRecentUris(nextRecentUris).catchError(
            (Object error, StackTrace stack) {
              DiagnosticsService.instance.captureError(
                error, stack, source: 'sync_recent_tracks',
              );
            },
          ));
        }
        playbackRevision.value++;
      }
      if (!sameTrack && nextPlaying.artworkPath == null) {
        // Artwork decoding runs independently. Never make playback state
        // synchronization wait for MediaMetadataRetriever or bitmap I/O.
        unawaited(() async {
          try {
            final artwork = await DiagnosticsService.instance.measure(
        'miniPlayerArtwork', () => loadArtwork(selected.uri),
      );
            if (mounted &&
                playing?.uri == selected.uri &&
                playing?.artworkPath == null &&
                artwork != null) {
              setState(() => playing = selected.copyWithArtwork(artwork));
            }
          } catch (error, stack) {
            DiagnosticsService.instance.captureError(
              error, stack, source: 'sync_playback_artwork',
            );
          }
        }());
      }
    } catch (_) {
      // A temporary native-channel failure must not interrupt the interface.
    } finally {
      syncingPlayback = false;
      diagnosticsWatch.stop();
      DiagnosticsService.instance.record('completed', operation: 'syncPlaybackSnapshot', durationMs: diagnosticsWatch.elapsedMilliseconds);
    }
  }
  Future<void> chooseFolder() async {
    final watch = Stopwatch()..start();
    final selected = await NativeBridge.chooseFolder();
    DiagnosticsService.instance.record(
      selected ? 'completed' : 'cancelled', operation: 'firstFolderSelection',
      durationMs: watch.elapsedMilliseconds,
    );
    if (selected) await refresh(forceScan: true);
  }
  void openHomeCollection(LibraryCollection collection, bool isArtist) {
    final kind = isArtist ? 'Artistas' : 'Álbumes';
    Navigator.of(context).push(MaterialPageRoute<void>(
      builder: (_) => FutureBuilder<List<MusicTrack>>(
        future: LibraryDatabase.instance.loadCollectionTracks(kind, collection.id),
        builder: (context, snapshot) {
          if (snapshot.hasError) {
            return Scaffold(
              appBar: AppBar(title: Text(collection.title)),
              body: const Center(child: Text('No se pudo cargar esta colección')),
            );
          }
          if (!snapshot.hasData) {
            return Scaffold(
              appBar: AppBar(title: Text(collection.title)),
              body: const Center(child: CircularProgressIndicator()),
            );
          }
          return CollectionDetailScreen(
            title: collection.title.isEmpty ? 'Sin clasificar' : collection.title,
            tracks: snapshot.data!,
            isArtist: isArtist,
            onPlay: playPlaylist,
            onPlayTrack: play,
            onLoadArtwork: loadArtwork,
          );
        },
      ),
    ));
  }
  void openLibraryShortcut(String shortcut) {
    final filter = switch (shortcut) {
      'Favoritos' => 'Favoritos', 'Recientes' => 'Recientes', 'Mixes locales' => 'Listas', 'Listas' => 'Listas',
      'Álbumes' => 'Álbumes', 'Artistas' => 'Artistas', 'Géneros' => 'Géneros',
      'FLAC Lossless' => 'FLAC', 'MP3' => 'MP3', _ => 'Todo',
    };
    setState(() { libraryFilter = filter; tab = 2; _builtTabs.add(2); });
  }
  Future<void> play(MusicTrack t) async {
    // A context-free single-track action must not expand to the whole library.
    await playItems(<MusicTrack>[t], 0);
  }
  Future<void> playPlaylist(List<MusicTrack> selection) async => playItems(selection, 0, playlist: true);
  Future<void> playItems(List<MusicTrack> queue, int index, {bool playlist = false}) async {
    if (queue.isEmpty) return;
    final diagnosticsWatch = Stopwatch()..start();
    final uniqueQueue = deduplicatePlaybackQueue(queue, index);
    final boundedQueue = limitPlaybackQueue(uniqueQueue.items, uniqueQueue.index);
    final playbackQueue = boundedQueue.items;
    if (playbackQueue.isEmpty) return;
    final startIndex = boundedQueue.index;
    final selected = playbackQueue[startIndex];
    final requestId = ++playRequestGeneration;

    // Save the last confirmed state in case Android rejects this request.
    final previousPlaying = playing;
    final previousQueue = currentQueue;
    final previousQueueIndex = currentQueueIndex;
    final previousPaused = paused;
    final previousPosition = positionMs;
    final previousPlaylist = playingPlaylist;
    final previousRecentUris = recentUris;
    final nextRecentUris = <String>[
      selected.uri,
      ...recentUris.where((uri) => uri != selected.uri),
    ].take(30).toList();

    // Update Flutter first so the mini player is visible immediately. Media3
    // prepares the selected local file asynchronously after this visual update.
    final miniPlayerWatch = Stopwatch()..start();
    if (mounted) {
      setState(() {
        playing = selected;
        _isStarting = true;
        paused = false;
        positionMs = 0;
        currentQueue = playbackQueue;
        currentQueueIndex = startIndex;
        playingPlaylist = playlist;
        recentUris = nextRecentUris;
      });
    }
    WidgetsBinding.instance.addPostFrameCallback((_) {
      miniPlayerWatch.stop();
      DiagnosticsService.instance.record(
        'completed', operation: 'miniPlayerVisible',
        durationMs: miniPlayerWatch.elapsedMilliseconds,
        details: <String, Object?>{'queueSize': playbackQueue.length},
      );
    });
    positionNotifier.value = 0;
    playbackRevision.value++;

    // Do not make the UI action wait for Media3. The optimistic state is
    // already visible; native startup, rollback, persistence and artwork run
    // independently so awaiting playItems cannot deadlock a pending test.
    unawaited(() async {
      try {
        try {
          await NativeBridge.playQueue(playbackQueue, startIndex);
        } catch (error, stack) {
          DiagnosticsService.instance.captureError(
            error, stack, source: 'start_playback',
          );
          if (mounted && requestId == playRequestGeneration) {
            setState(() {
              playing = previousPlaying;
              _isStarting = false;
              paused = previousPaused;
              positionMs = previousPosition;
              currentQueue = previousQueue;
              currentQueueIndex = previousQueueIndex;
              playingPlaylist = previousPlaylist;
              recentUris = previousRecentUris;
            });
            positionNotifier.value = previousPosition;
            playbackRevision.value++;
            final detail = error.toString();
            ScaffoldMessenger.of(context).showSnackBar(
              SnackBar(
                content: Text(
                  detail.length > 220
                      ? 'No se pudo reproducir la canción. Revisa el diagnóstico de la aplicación.'
                      : 'No se pudo reproducir la canción: $detail',
                ),
              ),
            );
          }
          return;
        }

        if (!mounted || requestId != playRequestGeneration) return;
        setState(() => _isStarting = false);

        try {
          await NativeBridge.saveRecentUris(nextRecentUris);
        } catch (error, stack) {
          DiagnosticsService.instance.captureError(
            error, stack, source: 'save_recent_tracks',
          );
        }

        final artwork = await DiagnosticsService.instance.measure(
          'miniPlayerArtwork', () => loadArtwork(selected.uri),
        );
        if (mounted &&
            requestId == playRequestGeneration &&
            playing?.uri == selected.uri &&
            artwork != null) {
          setState(() => playing = selected.copyWithArtwork(artwork));
        }
      } finally {
        diagnosticsWatch.stop();
        DiagnosticsService.instance.record(
          'completed',
          operation: 'playItems',
          durationMs: diagnosticsWatch.elapsedMilliseconds,
          details: <String, Object?>{'queueSize': playbackQueue.length},
        );
      }
    }());
  }
  Future<void> addToQueue(MusicTrack track) async {
    if (track.uri.isEmpty) return;
    if (currentQueue.isEmpty || playing == null) {
      await play(track);
      return;
    }
    if (playbackQueueIndexOf(currentQueue, track) >= 0) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Esta canción ya está en A continuación.')),
      );
      return;
    }
    if (currentQueue.length >= maxPlaybackQueueTracks) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('La cola admite un máximo de 1,000 canciones.')),
      );
      return;
    }
    await NativeBridge.addToQueue(track);
    if (!mounted) return;
    setState(() => currentQueue = [...currentQueue, track]);
    playbackRevision.value++;
  }

  Future<void> removeQueueItem(int index) async {
    if (index < 0 || index >= currentQueue.length || currentQueue.length <= 1) return;
    final currentIndex = currentQueueIndex;
    if (index == currentIndex || currentIndex < 0 || currentIndex >= currentQueue.length) return;
    final nextQueue = List<MusicTrack>.from(currentQueue)..removeAt(index);
    final nextIndex = currentIndex > index ? currentIndex - 1 : currentIndex;
    await NativeBridge.updateQueue(nextQueue, nextIndex, positionMs,
      playWhenReady: !paused, shuffleEnabled: shuffleEnabled, repeatMode: repeatMode);
    if (!mounted) return;
    setState(() {
      currentQueue = nextQueue;
      currentQueueIndex = nextIndex;
      playing = nextQueue[nextIndex];
    });
    playbackRevision.value++;
  }

  Future<void> moveQueueItem(int from, int to) async {
    if (from < 0 || from >= currentQueue.length || to < 0 || to >= currentQueue.length || from == to) return;
    final nextQueue = List<MusicTrack>.from(currentQueue);
    final moved = nextQueue.removeAt(from);
    nextQueue.insert(to, moved);
    final currentIndex = currentQueueIndex;
    if (currentIndex < 0 || currentIndex >= currentQueue.length) return;
    final nextCurrentIndex = currentIndex == from
        ? to
        : from < currentIndex && to >= currentIndex
            ? currentIndex - 1
            : from > currentIndex && to <= currentIndex
                ? currentIndex + 1
                : currentIndex;
    await NativeBridge.updateQueue(nextQueue, nextCurrentIndex, positionMs,
      playWhenReady: !paused, shuffleEnabled: shuffleEnabled, repeatMode: repeatMode);
    if (!mounted) return;
    setState(() {
      currentQueue = nextQueue;
      currentQueueIndex = nextCurrentIndex;
      playing = nextQueue[nextCurrentIndex];
    });
    playbackRevision.value++;
  }

  Future<void> skipTrack(int offset) => DiagnosticsService.instance.measure(
    'skipTrack', () async {
    if (tracks.isEmpty || playing == null) return;
    if (currentQueue.isNotEmpty) {
      if (offset < 0) {
        await NativeBridge.skipPrevious();
      } else {
        await NativeBridge.skipNext();
      }
      await syncPlaybackSnapshot();
    } else {
      final current = tracks.indexWhere((t) => t.uri == playing!.uri);
      final next = current < 0 ? 0 : (current + offset + tracks.length) % tracks.length;
      await play(tracks[next]);
    }
  });
  Future<void> showLyrics() async {
    final track = playing;
    if (track == null) return;
    // The library snapshot intentionally omits large embedded fields. Read
    // the selected track's stored lyrics only when the lyrics sheet is opened.
    final storedLyrics = track.lyrics;
    String? lyrics = storedLyrics == null || storedLyrics.trim().isEmpty
        ? (await LibraryDatabase.instance.loadTrackByUri(track.uri))?.lyrics
        : storedLyrics;
    if (track.format.toLowerCase() == 'flac' && RustEngine.instance.available) {
      final metadata = await NativeBridge.readFlacMetadata(track.uri);
      if (metadata != null) {
        final embedded = RustEngine.instance.extractFlacLyrics(metadata);
        if (embedded != null && embedded.trim().isNotEmpty) lyrics = embedded;
      }
    }
    if (!mounted) return;
    final text = (lyrics ?? '').trim();
    final lyricsScrollController = ScrollController();
    var lastAutoScrollIndex = -1;
    await showModalBottomSheet<void>(context: context, isScrollControlled: true,
      builder: (context) => SafeArea(child: FractionallySizedBox(heightFactor: 0.78,
        child: Padding(padding: const EdgeInsets.fromLTRB(22, 20, 22, 24), child: Column(children: [
          Row(children: [const Expanded(child: Text('Letras incrustadas', style: TextStyle(fontSize: 20, fontWeight: FontWeight.bold)),),
            IconButton(onPressed: () => Navigator.pop(context), icon: const Icon(Icons.close))]),
          Text(track.title + ' · ' + track.artist, maxLines: 1, overflow: TextOverflow.ellipsis),
          const SizedBox(height: 16),
          Expanded(child: text.isEmpty
            ? const Center(child: Text('Este archivo no contiene letras incrustadas compatibles. Música no busca letras externas.'))
            : ValueListenableBuilder<int>(
                valueListenable: positionNotifier,
                builder: (context, currentPosition, child) {
                  final timestamp = RegExp(r'\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?\]');
                  final rows = <({int? timeMs, String text})>[];
                  for (final rawLine in text.split(RegExp(r'\r?\n'))) {
                    final matches = timestamp.allMatches(rawLine).toList();
                    if (matches.isEmpty) {
                      if (rawLine.trim().isNotEmpty) rows.add((timeMs: null, text: rawLine.trim()));
                      continue;
                    }
                    for (final match in matches) {
                      final minute = int.tryParse(match.group(1) ?? '') ?? 0;
                      final second = int.tryParse(match.group(2) ?? '') ?? 0;
                      final fraction = match.group(3) ?? '0';
                      final millis = int.tryParse(fraction.padRight(3, '0').substring(0, 3)) ?? 0;
                      final lyricText = rawLine.substring(match.end).trim();
                      if (lyricText.isNotEmpty) {
                        rows.add((timeMs: minute * 60000 + second * 1000 + millis, text: lyricText));
                      }
                    }
                  }
                  if (rows.every((row) => row.timeMs == null)) {
                    return SingleChildScrollView(child: SelectableText(text,
                      textAlign: TextAlign.center, style: const TextStyle(height: 1.7, fontSize: 16)));
                  }
                  var active = -1;
                  for (var index = 0; index < rows.length; index++) {
                    final time = rows[index].timeMs;
                    if (time != null && time <= currentPosition) active = index;
                  }
                  if (active >= 0 && active != lastAutoScrollIndex) {
                    lastAutoScrollIndex = active;
                    WidgetsBinding.instance.addPostFrameCallback((_) {
                      if (!lyricsScrollController.hasClients) return;
                      final target = (active * 96.0 -
                          lyricsScrollController.position.viewportDimension / 2 + 29)
                          .clamp(0.0, lyricsScrollController.position.maxScrollExtent);
                      lyricsScrollController.animateTo(target,
                        duration: const Duration(milliseconds: 260), curve: Curves.easeOutCubic);
                    });
                  }
                  const lyricRowExtent = 96.0;
                  return ListView.builder(
                    controller: lyricsScrollController,
                    itemExtent: lyricRowExtent,
                    padding: const EdgeInsets.symmetric(vertical: 8),
                    itemCount: rows.length,
                    itemBuilder: (context, index) => Padding(
                      padding: const EdgeInsets.symmetric(vertical: 8, horizontal: 8),
                      child: Center(child: Text(rows[index].text, maxLines: 3,
                        overflow: TextOverflow.ellipsis, textAlign: TextAlign.center,
                        style: TextStyle(fontSize: index == active ? 19 : 16,
                          height: 1.35, fontWeight: index == active ? FontWeight.w800 : FontWeight.w500,
                          color: index == active ? const Color(0xFFB6A0E8) : Colors.white.withValues(alpha: .62)))),
                    ),
                  );
                },
              )),
        ])))),
    );
    lyricsScrollController.dispose();
  }
  Future<void> togglePlayback() => DiagnosticsService.instance.measure(
    'togglePlayback', () async {
      if (paused) { await NativeBridge.resume(); } else { await NativeBridge.pause(); }
      if (mounted) setState(() => paused = !paused);
      playbackRevision.value++;
    },
  );
  Future<void> seekTo(int value) async {
    final duration = playing?.durationMs ?? 0;
    final target = value.clamp(0, duration > 0 ? duration : 0).toInt();
    if (mounted) setState(() => positionMs = target);
    positionNotifier.value = target;
    playbackRevision.value++;
    await NativeBridge.seekTo(target);
  }
  void openNowPlaying() {
    final track = playing;
    if (track == null) return;
    final playerOpenWatch = Stopwatch()..start();
    var playerFrameRecorded = false;
    Navigator.of(context).push(PageRouteBuilder<void>(
      transitionDuration: const Duration(milliseconds: 360),
      reverseTransitionDuration: const Duration(milliseconds: 260),
      pageBuilder: (_, __, ___) => ValueListenableBuilder<int>(
        valueListenable: playbackRevision,
        builder: (context, _, child) {
          if (!playerFrameRecorded) {
            playerFrameRecorded = true;
            WidgetsBinding.instance.addPostFrameCallback((_) {
              playerOpenWatch.stop();
              DiagnosticsService.instance.record(
                'completed', operation: 'openFullPlayer',
                durationMs: playerOpenWatch.elapsedMilliseconds,
                details: <String, Object?>{'queueSize': currentQueue.length},
              );
            });
          }
          final current = playing ?? track;
          return NowPlayingScreen(
            track: current, queue: currentQueue, currentQueueIndex: currentQueueIndex,
            positionMs: positionMs, positionListenable: positionNotifier, isPaused: paused,
            onToggle: () => DiagnosticsService.instance.measure('fullPlayerToggle', togglePlayback),
            onPrevious: () => DiagnosticsService.instance.measure('fullPlayerPrevious', () => skipTrack(-1)),
            onNext: () => DiagnosticsService.instance.measure('fullPlayerNext', () => skipTrack(1)),
            onSeek: (value) => DiagnosticsService.instance.measure('fullPlayerSeek', () => seekTo(value)),
            onLyrics: showLyrics, isFavorite: favorites.contains(current.uri),
            onFavorite: () => toggleFavorite(current),
            shuffleEnabled: shuffleEnabled,
            repeatMode: repeatMode,
            onShuffle: () async {
              final enabled = !shuffleEnabled;
              await NativeBridge.setShuffle(enabled);
              if (mounted) setState(() => shuffleEnabled = enabled);
              playbackRevision.value++;
            },
            onRepeat: (mode) async {
              await NativeBridge.setRepeatMode(mode);
              if (mounted) setState(() => repeatMode = mode);
              playbackRevision.value++;
            },
            onPlayQueueItem: (index) => playItems(
              currentQueue, index, playlist: playingPlaylist,
            ),
            onLoadArtwork: (uri) => DiagnosticsService.instance.measure(
              'fullPlayerArtwork', () => loadArtwork(uri),
            ),
            onRemoveQueueItem: removeQueueItem,
            onMoveQueueItem: moveQueueItem,
          );
        },
      ),
      transitionsBuilder: (_, animation, __, child) {
        final curved = CurvedAnimation(
          parent: animation,
          curve: Curves.easeOutCubic,
          reverseCurve: Curves.easeInCubic,
        );
        return FadeTransition(
          opacity: curved,
          child: SlideTransition(
            position: Tween<Offset>(
              begin: const Offset(0, .035),
              end: Offset.zero,
            ).animate(curved),
            child: child,
          ),
        );
      },
    ));
  }
  @override Widget build(BuildContext context) {
    final tracksByUri = <String, MusicTrack>{for (final track in tracks) track.uri: track};
    final recentTracks = recentUris.map((uri) => tracksByUri[uri]).whereType<MusicTrack>().toList();
    final pages = <Widget>[
      HomeScreen(tracks: tracks, recentTracks: recentTracks, scanningLibrary: scanningLibrary, collectionsReady: startupStorageReady, onPlay: play, onPlayQueue: (queue, index) => unawaited(playItems(queue, index)), onLibrary: () => setState(() { tab = 2; _builtTabs.add(2); }), onShortcut: openLibraryShortcut, onOpenCollection: openHomeCollection, onLoadArtwork: loadArtwork),
      SearchScreen(
        tracks: tracks, favoritesCount: favorites.length, onPlay: play,
        onPlayQueue: (queue, index) => unawaited(playItems(queue, index)),
        onAddToQueue: addToQueue,
        onLoadArtwork: loadArtwork, onExplore: openLibraryShortcut,
      ),
      LibraryScreen(tracks: tracks, scanningLibrary: scanningLibrary, favorites: favorites, initialFilter: libraryFilter, playlists: playlists, recentUris: recentUris, onPlay: play, onPlayQueue: (queue, index) => unawaited(playItems(queue, index)), onChooseFolder: chooseFolder, onFilterChanged: (value) { if (libraryFilter != value) setState(() => libraryFilter = value); }, onFavorite: toggleFavorite, onCreatePlaylist: createPlaylist, onAddToPlaylist: addToPlaylist, onPlayPlaylist: playPlaylist, onLoadArtwork: loadArtwork, onRenamePlaylist: renamePlaylist, onDeletePlaylist: deletePlaylist, onRemoveFromPlaylist: removeFromPlaylist, onMoveInPlaylist: moveTrackInPlaylist, onAddToQueue: addToQueue),
      SettingsScreen(
        hasFolder: hasFolder,
        folderLabel: folderName,
        onChooseFolder: chooseFolder,
        shuffleEnabled: shuffleEnabled,
        repeatMode: repeatMode,
        onShuffleChanged: (enabled) async {
          await NativeBridge.setShuffle(enabled);
          if (mounted) setState(() => shuffleEnabled = enabled);
          playbackRevision.value++;
        },
        onRepeatChanged: (mode) async {
          await NativeBridge.setRepeatMode(mode);
          if (mounted) setState(() => repeatMode = mode);
          playbackRevision.value++;
        },
        onRescan: () => refresh(forceScan: true),
        onCopyDiagnostics: () async {
          final native = await NativeBridge.diagnosticsSnapshot();
          final report = await DiagnosticsService.instance.buildReport(nativeDiagnostics: native);
          await Clipboard.setData(ClipboardData(text: report));
        },
        onClearDiagnostics: () {
          DiagnosticsService.instance.clear();
          NativeBridge.clearDiagnostics();
        },
      ),
    ];
    return Scaffold(
      appBar: null,
      body: SafeArea(
        // Keep the navigation and Home screen interactive while SQLite and
        // SAF initialization run. A blocking full-screen spinner hid the
        // first useful frame on slower devices and made startup look stalled.
        child: Column(children: [
                if (loading || scanningLibrary)
                  const LinearProgressIndicator(
                    minHeight: 2,
                    backgroundColor: Color(0xFF292B31),
                    valueColor: AlwaysStoppedAnimation<Color>(Color(0xFFB6A0E8)),
                  ),
                Expanded(
                  child: GestureDetector(
                    behavior: HitTestBehavior.translucent,
                    onHorizontalDragEnd: (details) {
                      final velocity = details.primaryVelocity ?? 0;
                      if (velocity.abs() < 350) return;
                      setState(() {
                        if (velocity < 0 && tab < pages.length - 1) {
                          tab++;
                          _builtTabs.add(tab);
                        } else if (velocity > 0 && tab > 0) {
                          tab--;
                          _builtTabs.add(tab);
                        }
                      });
                    },
                    child: IndexedStack(
                      index: tab,
                      // Build only the requested tab, not every tab before it.
                      // Previously opening Settings also constructed Search and
                      // Library, delaying navigation on slower devices.
                      children: List<Widget>.generate(
                        pages.length,
                        (index) => _builtTabs.contains(index)
                            ? pages[index]
                            : const SizedBox.shrink(),
                      ),
                    ),
                  ),
                ),
              ]),
      ),
      bottomNavigationBar: Column(mainAxisSize: MainAxisSize.min, children: [
        AnimatedSize(
          duration: const Duration(milliseconds: 180),
          curve: Curves.easeOutCubic,
          child: playing != null ? Padding(
          padding: const EdgeInsets.fromLTRB(10, 0, 10, 7),
          child: ClipRRect(
            borderRadius: BorderRadius.circular(13),
            child: BackdropFilter(
              filter: ImageFilter.blur(sigmaX: 18, sigmaY: 18),
              child: Container(
                decoration: BoxDecoration(
                  borderRadius: BorderRadius.circular(13),
                  gradient: const LinearGradient(
                    begin: Alignment.topLeft,
                    end: Alignment.bottomRight,
                    colors: [Color(0xE52A2833), Color(0xE516181E)],
                  ),
                  border: Border.all(color: Colors.white.withValues(alpha: .10)),
                ),
                child: Column(mainAxisSize: MainAxisSize.min, children: [
              ValueListenableBuilder<int>(
                valueListenable: positionNotifier,
                builder: (context, currentPosition, child) {
                  final current = playing;
                  return LinearProgressIndicator(
                    value: current != null && current.durationMs > 0
                        ? (currentPosition / current.durationMs).clamp(0.0, 1.0)
                        : null,
                    minHeight: 2,
                    backgroundColor: Colors.white12,
                    valueColor: const AlwaysStoppedAnimation<Color>(Color(0xFFB6A0E8)),
                  );
                },
              ),
              InkWell(
                onTap: openNowPlaying,
                child: Padding(
                  padding: const EdgeInsets.fromLTRB(8, 6, 5, 6),
                  child: Row(children: [
                    AnimatedSwitcher(
                      duration: const Duration(milliseconds: 220),
                      switchInCurve: Curves.easeOutCubic,
                      switchOutCurve: Curves.easeInCubic,
                      child: Hero(
                        key: ValueKey('mini-cover-' + playing!.uri),
                        tag: ValueKey<String>('player-artwork:${playing!.uri}'),
                        child: ClipRRect(
                          borderRadius: BorderRadius.circular(9),
                          child: playing!.artworkPath == null
                            ? Container(
                                width: 44,
                                height: 44,
                                color: const Color(0xFF292631),
                                child: const Icon(Icons.album_rounded, color: Color(0xFFB6A0E8)),
                              )
                            : Image.file(
                                File(playing!.artworkPath!),
                                width: 44,
                                height: 44,
                                fit: BoxFit.cover,
                                cacheWidth: 128,
                                cacheHeight: 128,
                                errorBuilder: (_, __, ___) => const SizedBox(
                                  width: 44,
                                  height: 44,
                                  child: Icon(Icons.album_rounded, color: Color(0xFFB6A0E8)),
                                ),
                              ),
                        ),
                      ),
                    ),
                    const SizedBox(width: 9),
                    Expanded(
                      child: AnimatedSwitcher(
                        duration: const Duration(milliseconds: 180),
                        switchInCurve: Curves.easeOutCubic,
                        transitionBuilder: (child, animation) => FadeTransition(
                          opacity: animation,
                          child: SlideTransition(
                            position: Tween<Offset>(
                              begin: const Offset(0, .08),
                              end: Offset.zero,
                            ).animate(animation),
                            child: child,
                          ),
                        ),
                        child: Column(
                          key: ValueKey('mini-track-' + playing!.uri),
                          mainAxisSize: MainAxisSize.min,
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(playing!.title, maxLines: 1, overflow: TextOverflow.ellipsis,
                                style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 13)),
                            const SizedBox(height: 2),
                            Text(playing!.artist, maxLines: 1, overflow: TextOverflow.ellipsis,
                                style: TextStyle(color: Colors.white.withValues(alpha: .66), fontSize: 11)),
                          ],
                        ),
                      ),
                    ),
                    IconButton(
                      constraints: const BoxConstraints.tightFor(width: 36, height: 40),
                      padding: EdgeInsets.zero,
                      tooltip: 'Anterior',
                      onPressed: () => DiagnosticsService.instance.measure('miniPlayerPrevious', () => skipTrack(-1)),
                      icon: const Icon(Icons.skip_previous_rounded, size: 22),
                    ),
                    IconButton(
                      constraints: const BoxConstraints.tightFor(width: 40, height: 40),
                      padding: EdgeInsets.zero,
                      tooltip: _isStarting ? 'Iniciando' : paused ? 'Reanudar' : 'Pausar',
                      onPressed: _isStarting ? null : () => DiagnosticsService.instance.measure('miniPlayerToggle', togglePlayback),
                      icon: _isStarting
                          ? const SizedBox(
                              width: 18,
                              height: 18,
                              child: CircularProgressIndicator(strokeWidth: 2),
                            )
                          : Icon(paused ? Icons.play_arrow_rounded : Icons.pause_rounded, size: 25),
                    ),
                    IconButton(
                      constraints: const BoxConstraints.tightFor(width: 36, height: 40),
                      padding: EdgeInsets.zero,
                      tooltip: 'Siguiente',
                      onPressed: () => DiagnosticsService.instance.measure('miniPlayerNext', () => skipTrack(1)),
                      icon: const Icon(Icons.skip_next_rounded, size: 22),
                    ),
                  ]),
                ),
              ),
                ]),
              ),
            ),
          ),
          ) : const SizedBox.shrink(),
        ),
        ClipRRect(
          borderRadius: const BorderRadius.vertical(top: Radius.circular(16)),
          child: BackdropFilter(
            filter: ImageFilter.blur(sigmaX: 20, sigmaY: 20),
            child: Container(
              decoration: BoxDecoration(
                color: const Color(0xD9101116),
                border: Border(
                  top: BorderSide(color: Colors.white.withValues(alpha: .09)),
                ),
              ),
              child: NavigationBar(
                height: 66,
                selectedIndex: tab,
                onDestinationSelected: (v) => setState(() { tab = v; _builtTabs.add(v); }),
                destinations: const [
                  NavigationDestination(icon: Icon(Icons.home_outlined), selectedIcon: Icon(Icons.home), label: 'Inicio'),
                  NavigationDestination(icon: Icon(Icons.search), label: 'Buscar'),
                  NavigationDestination(icon: Icon(Icons.library_music_outlined), selectedIcon: Icon(Icons.library_music), label: 'Biblioteca'),
                  NavigationDestination(icon: Icon(Icons.settings_outlined), selectedIcon: Icon(Icons.settings), label: 'Ajustes'),
                ],
              ),
            ),
          ),
        ),
      ]),
    );
  }
}
