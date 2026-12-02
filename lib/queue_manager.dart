import 'dart:async';
import 'dart:math' as math;

/// Shuffle strategies for a [PlaybackQueue].
enum ShuffleMode {
  off,
  on,
  stableRandom,
  randomAlbums,
  stableRandomAlbums;

  bool get isShuffled => this != ShuffleMode.off;
  bool get isStable =>
      this == ShuffleMode.stableRandom || this == ShuffleMode.stableRandomAlbums;
  bool get groupsByAlbum =>
      this == ShuffleMode.randomAlbums || this == ShuffleMode.stableRandomAlbums;
}

enum RepeatMode { off, all, one }

enum QueueKind { audiobook, playlist, album, custom }

enum SleepTimerOption {
  minutes15(Duration(minutes: 15)),
  minutes30(Duration(minutes: 30)),
  minutes60(Duration(minutes: 60)),
  endOfQueue(null);

  const SleepTimerOption(this.duration);
  final Duration? duration;
}

/// Media reference stored in a queue.
class QueueItem {
  const QueueItem({
    required this.id,
    this.title = '',
    this.albumId,
    this.duration = Duration.zero,
  });

  final String id;
  final String title;
  final String? albumId;
  final Duration duration;
}

/// A queue slot. [uid] keeps duplicates of the same [QueueItem] distinct.
class QueueEntry {
  const QueueEntry(this.uid, this.item);

  final int uid;
  final QueueItem item;

  @override
  bool operator ==(Object other) => other is QueueEntry && other.uid == uid;

  @override
  int get hashCode => uid;
}

/// One independent playback queue with its own position, shuffle, repeat,
/// speed and pitch. Switching queues never mutates these values.
class PlaybackQueue {
  PlaybackQueue({
    required this.id,
    required this.name,
    this.kind = QueueKind.custom,
    Iterable<QueueItem> items = const [],
    ShuffleMode shuffleMode = ShuffleMode.off,
    this.repeatMode = RepeatMode.off,
    double speed = 1.0,
    double pitch = 1.0,
    this.preservePlayNextOrder = true,
    int? seed,
  })  : assert(speed > 0 && speed <= 4, 'speed must be in (0, 4]'),
        assert(pitch > 0 && pitch <= 4, 'pitch must be in (0, 4]'),
        _speed = speed,
        _pitch = pitch,
        seed = seed ?? id.hashCode & 0x7fffffff {
    addAll(items);
    setShuffleMode(shuffleMode);
  }

  static const Duration restartThreshold = Duration(seconds: 3);

  final String id;
  String name;
  final QueueKind kind;

  /// Seed used by the stable shuffle modes so every play yields the same order.
  final int seed;

  /// When true, "Play Next" items play in the order they were added (Spotify
  /// style). When false, the latest added item plays first.
  bool preservePlayNextOrder;

  /// Playback position inside the current item; preserved while inactive.
  Duration position = Duration.zero;

  ShuffleMode _shuffleMode = ShuffleMode.off;
  RepeatMode repeatMode;
  double _speed;
  double _pitch;

  final math.Random _random = math.Random();
  final List<QueueEntry> _order = [];
  final List<QueueEntry> _originalOrder = [];
  final List<QueueEntry> _playNext = [];
  List<QueueEntry>? _wrapCache;
  int _nextUid = 0;
  int _cursor = -1;
  QueueEntry? _current;

  ShuffleMode get shuffleMode => _shuffleMode;
  set shuffleMode(ShuffleMode mode) => setShuffleMode(mode);

  double get speed => _speed;
  set speed(double value) {
    if (value <= 0 || value > 4) throw RangeError.range(value, 0, 4, 'speed');
    _speed = value;
  }

  double get pitch => _pitch;
  set pitch(double value) {
    if (value <= 0 || value > 4) throw RangeError.range(value, 0, 4, 'pitch');
    _pitch = value;
  }

  QueueEntry? get current => _current;
  List<QueueEntry> get playNextEntries => List.unmodifiable(_playNext);

  /// Entries in playback order (the order shown and reordered by the user).
  List<QueueEntry> get entries => List.unmodifiable(_order);
  int get length => _order.length;
  bool get isEmpty => _order.isEmpty && _playNext.isEmpty;

  /// Index of the current main entry in [entries], or -1.
  int get currentIndex => _cursor;

  /// Entries that will play after the current one: play-next first.
  List<QueueEntry> get upcoming => [
        ..._playNext,
        if (_cursor + 1 < _order.length) ..._order.sublist(_cursor + 1),
      ];

  /// True when advancing would finish the queue (no repeat, nothing left).
  bool get isAtEnd =>
      _playNext.isEmpty &&
      repeatMode != RepeatMode.one &&
      (_order.isEmpty || _cursor + 1 >= _order.length);

  QueueEntry _newEntry(QueueItem item) => QueueEntry(_nextUid++, item);

  void addAll(Iterable<QueueItem> items) {
    final added = items.map(_newEntry).toList();
    if (added.isEmpty) return;
    _wrapCache = null;
    _originalOrder.addAll(added);
    if (_shuffleMode.isShuffled && _cursor >= 0) {
      // Keep played history; shuffle only what hasn't played yet.
      final rest = [..._order.sublist(_cursor + 1), ...added];
      _order
        ..removeRange(_cursor + 1, _order.length)
        ..addAll(_arrange(rest));
    } else if (_shuffleMode.isShuffled) {
      _rebuildOrder();
    } else {
      _order.addAll(added);
    }
  }

  /// Removes the main-queue entry at [index] of [entries].
  void removeAt(int index) {
    RangeError.checkValidIndex(index, _order, 'index');
    _wrapCache = null;
    _originalOrder.remove(_order.removeAt(index));
    if (index <= _cursor) _cursor--;
  }

  /// Drag-to-reorder with `ReorderableListView` semantics. Reorders the
  /// visible playback order (and the base order when shuffle is off).
  void reorder(int oldIndex, int newIndex) {
    RangeError.checkValidIndex(oldIndex, _order, 'oldIndex');
    if (newIndex > oldIndex) newIndex--;
    newIndex = newIndex.clamp(0, _order.length - 1);
    if (newIndex == oldIndex) return;
    _wrapCache = null;
    final anchor = _cursor >= 0 ? _order[_cursor] : null;
    _order.insert(newIndex, _order.removeAt(oldIndex));
    if (anchor != null) _cursor = _order.indexOf(anchor);
    if (!_shuffleMode.isShuffled) {
      _originalOrder
        ..clear()
        ..addAll(_order);
    }
  }

  void reorderPlayNext(int oldIndex, int newIndex) {
    RangeError.checkValidIndex(oldIndex, _playNext, 'oldIndex');
    if (newIndex > oldIndex) newIndex--;
    newIndex = newIndex.clamp(0, _playNext.length - 1);
    _playNext.insert(newIndex, _playNext.removeAt(oldIndex));
  }

  void playNext(QueueItem item) {
    final entry = _newEntry(item);
    if (preservePlayNextOrder) {
      _playNext.add(entry);
    } else {
      _playNext.insert(0, entry);
    }
  }

  void clearPlayNext() => _playNext.clear();

  /// Starts playback at [index] of the current order.
  QueueEntry? start([int index = 0]) {
    if (_order.isEmpty) return null;
    RangeError.checkValidIndex(index, _order, 'index');
    _current = _order[index];
    _cursor = index;
    if (_shuffleMode == ShuffleMode.on) _rebuildOrder();
    position = Duration.zero;
    return _current;
  }

  void setShuffleMode(ShuffleMode mode) {
    if (mode == _shuffleMode) return;
    final wasShuffled = _shuffleMode.isShuffled;
    _shuffleMode = mode;
    if (!wasShuffled && !mode.isShuffled) return;
    if (mode.isShuffled) {
      _rebuildOrder();
    } else {
      _restoreOriginalOrder();
    }
  }

  /// Insertion/manual order, restored when shuffle is turned off.
  void _restoreOriginalOrder() {
    final anchor = _cursor >= 0 && _cursor < _order.length ? _order[_cursor] : null;
    _wrapCache = null;
    _order
      ..clear()
      ..addAll(_originalOrder);
    _cursor = anchor == null ? -1 : _order.indexOf(anchor);
  }

  void _rebuildOrder() {
    _wrapCache = null;
    final anchor = _cursor >= 0 && _cursor < _order.length ? _order[_cursor] : null;
    var arranged = _arrange(List.of(_originalOrder));
    if (anchor != null && _shuffleMode == ShuffleMode.on) {
      // Non-stable shuffle: the playing item leads the new random order.
      arranged = [anchor, ...arranged.where((e) => e != anchor)];
    }
    _order
      ..clear()
      ..addAll(arranged);
    _cursor = anchor == null ? -1 : _order.indexOf(anchor);
  }

  List<QueueEntry> _arrange(List<QueueEntry> source) {
    if (!_shuffleMode.isShuffled) return source;
    final rnd = _shuffleMode.isStable ? math.Random(seed) : _random;
    // Sort by uid so stable orders don't depend on previous arrangement.
    final sorted = List.of(source)..sort((a, b) => a.uid.compareTo(b.uid));
    if (!_shuffleMode.groupsByAlbum) return sorted..shuffle(rnd);
    final groups = <String, List<QueueEntry>>{};
    for (final e in sorted) {
      groups.putIfAbsent(e.item.albumId ?? '\u0000${e.uid}', () => []).add(e);
    }
    final shuffled = groups.values.toList()..shuffle(rnd);
    return [for (final g in shuffled) ...g];
  }

  List<QueueEntry> _wrapOrder() {
    return _wrapCache ??= _shuffleMode == ShuffleMode.on ||
            _shuffleMode == ShuffleMode.randomAlbums
        ? _arrange(List.of(_order))
        : List.of(_order);
  }

  /// Next entry without changing state; null when the queue would end.
  QueueEntry? peekNext() {
    if (repeatMode == RepeatMode.one && _current != null) return _current;
    if (_playNext.isNotEmpty) return _playNext.first;
    if (_cursor + 1 < _order.length) return _order[_cursor + 1];
    if (repeatMode == RepeatMode.all && _order.isNotEmpty) return _wrapOrder().first;
    return null;
  }

  /// Advances to the next entry. [auto] is true for natural end-of-track
  /// (repeat-one replays) and false for a manual skip.
  QueueEntry? next({bool auto = false}) {
    if (auto && repeatMode == RepeatMode.one && _current != null) {
      position = Duration.zero;
      return _current;
    }
    if (_playNext.isNotEmpty) {
      _current = _playNext.removeAt(0);
    } else if (_cursor + 1 < _order.length) {
      _current = _order[++_cursor];
    } else if (repeatMode == RepeatMode.all && _order.isNotEmpty) {
      final wrapped = _wrapOrder();
      _order
        ..clear()
        ..addAll(wrapped);
      _wrapCache = null;
      _cursor = 0;
      _current = _order.first;
    } else {
      return null;
    }
    position = Duration.zero;
    return _current;
  }

  /// Goes back; restarts the current item if it has played past
  /// [restartThreshold].
  QueueEntry? previous() {
    if (_current == null) return null;
    final restart = position > restartThreshold;
    if (!restart && _cursor > 0) {
      _current = _order[--_cursor];
    } else if (!restart && repeatMode == RepeatMode.all && _order.isNotEmpty) {
      _cursor = _order.length - 1;
      _current = _order[_cursor];
    }
    position = Duration.zero;
    return _current;
  }
}

/// Equal-power fade gains for a crossfade at [progress] 0..1.
class CrossfadeGains {
  const CrossfadeGains(this.outgoing, this.incoming);
  final double outgoing;
  final double incoming;
}

class CrossfadePlan {
  const CrossfadePlan({
    required this.next,
    required this.fadeDuration,
    required this.startsAt,
  });

  final QueueEntry next;
  final Duration fadeDuration;

  /// Position in the current track where the fade begins.
  final Duration startsAt;

  CrossfadeGains gainsAt(Duration position) {
    if (fadeDuration == Duration.zero) return const CrossfadeGains(0, 1);
    final p = ((position - startsAt).inMicroseconds / fadeDuration.inMicroseconds)
        .clamp(0.0, 1.0);
    return CrossfadeGains(math.cos(p * math.pi / 2), math.sin(p * math.pi / 2));
  }
}

/// Owns several queues at once (audiobook + playlist + album, …), exactly
/// one of which is active.
class QueueManager {
  QueueManager({this.crossfade = Duration.zero, this.onSleep})
      : assert(!crossfade.isNegative && crossfade <= const Duration(seconds: 12));

  final Map<String, PlaybackQueue> _queues = {};
  final _activeController = StreamController<PlaybackQueue?>.broadcast();
  final _sleepController = StreamController<void>.broadcast();
  String? _activeId;

  Duration crossfade;
  void Function()? onSleep;

  Timer? _sleepTimer;
  SleepTimerOption? _sleepOption;
  DateTime? _sleepDeadline;

  Stream<PlaybackQueue?> get activeChanges => _activeController.stream;
  Stream<void> get sleepEvents => _sleepController.stream;

  List<PlaybackQueue> get queues => List.unmodifiable(_queues.values);
  PlaybackQueue? get active => _activeId == null ? null : _queues[_activeId];
  PlaybackQueue? queueById(String id) => _queues[id];

  PlaybackQueue add(PlaybackQueue queue, {bool activate = false}) {
    if (_queues.containsKey(queue.id)) {
      throw ArgumentError('Queue ${queue.id} already exists');
    }
    _queues[queue.id] = queue;
    if (activate || _activeId == null) switchTo(queue.id);
    return queue;
  }

  PlaybackQueue? remove(String id) {
    final removed = _queues.remove(id);
    if (id == _activeId) {
      _activeId = _queues.isEmpty ? null : _queues.keys.first;
      _activeController.add(active);
    }
    return removed;
  }

  /// Activates [id], storing [currentPosition] in the queue being left so
  /// it can be resumed exactly later.
  PlaybackQueue switchTo(String id, {Duration? currentPosition}) {
    final target = _queues[id];
    if (target == null) throw ArgumentError('Unknown queue $id');
    if (currentPosition != null) active?.position = currentPosition;
    _activeId = id;
    _activeController.add(target);
    return target;
  }

  void savePosition(Duration position) => active?.position = position;

  /// Advances the active queue. Honors the "end of queue" sleep timer by
  /// stopping instead of advancing when the queue would finish.
  QueueEntry? next({bool auto = false}) {
    final q = active;
    if (q == null) return null;
    if (auto && _sleepOption == SleepTimerOption.endOfQueue && q.isAtEnd) {
      _fireSleep();
      return null;
    }
    return q.next(auto: auto);
  }

  QueueEntry? previous() => active?.previous();

  /// Describes the crossfade to the next track, or null if none applies.
  CrossfadePlan? planCrossfade(Duration trackDuration) {
    final q = active;
    if (q == null || crossfade == Duration.zero || q.repeatMode == RepeatMode.one) {
      return null;
    }
    if (_sleepOption == SleepTimerOption.endOfQueue && q.isAtEnd) return null;
    final nextEntry = q.peekNext();
    if (nextEntry == null) return null;
    // Never fade longer than half the track.
    final fade = crossfade * 2 > trackDuration ? trackDuration ~/ 2 : crossfade;
    return CrossfadePlan(
      next: nextEntry,
      fadeDuration: fade,
      startsAt: trackDuration - fade,
    );
  }

  bool shouldStartCrossfade(CrossfadePlan? plan, Duration position) =>
      plan != null && position >= plan.startsAt;

  void startSleepTimer(SleepTimerOption option) {
    cancelSleepTimer();
    _sleepOption = option;
    final d = option.duration;
    if (d != null) {
      _sleepDeadline = DateTime.now().add(d);
      _sleepTimer = Timer(d, _fireSleep);
    }
  }

  /// Test/advanced hook: sleep after an arbitrary [duration].
  void startCustomSleepTimer(Duration duration) {
    cancelSleepTimer();
    _sleepDeadline = DateTime.now().add(duration);
    _sleepTimer = Timer(duration, _fireSleep);
  }

  void cancelSleepTimer() {
    _sleepTimer?.cancel();
    _sleepTimer = null;
    _sleepOption = null;
    _sleepDeadline = null;
  }

  SleepTimerOption? get sleepOption => _sleepOption;
  bool get sleepTimerActive => _sleepOption != null || _sleepTimer != null;

  Duration? get sleepRemaining {
    final d = _sleepDeadline;
    if (d == null) return null;
    final r = d.difference(DateTime.now());
    return r.isNegative ? Duration.zero : r;
  }

  void _fireSleep() {
    cancelSleepTimer();
    _sleepController.add(null);
    onSleep?.call();
  }

  Future<void> dispose() async {
    cancelSleepTimer();
    await _activeController.close();
    await _sleepController.close();
  }
}
