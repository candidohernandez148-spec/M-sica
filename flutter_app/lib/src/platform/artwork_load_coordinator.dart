import 'dart:async';
import 'dart:collection';

/// Deduplicates artwork requests and bounds concurrent native bitmap reads.
class ArtworkLoadCoordinator {
  ArtworkLoadCoordinator(
    this._loader, {
    this.maxConcurrent = 3,
    this.maxCacheEntries = 192,
  })  : assert(maxConcurrent > 0),
        assert(maxCacheEntries > 0);

  final Future<String?> Function(String uri) _loader;
  final int maxConcurrent;
  final int maxCacheEntries;

  final LinkedHashMap<String, String?> _cache = LinkedHashMap();
  final Map<String, Future<String?>> _inFlight = {};
  final Queue<_ArtworkRequest> _pending = Queue();
  int _active = 0;

  Future<String?> load(String uri) {
    if (uri.isEmpty) return Future<String?>.value(null);
    if (_cache.containsKey(uri)) {
      final value = _cache.remove(uri);
      _cache[uri] = value;
      return Future<String?>.value(value);
    }
    final active = _inFlight[uri];
    if (active != null) return active;

    final completer = Completer<String?>();
    _inFlight[uri] = completer.future;
    _pending.add(_ArtworkRequest(uri, completer));
    _pump();
    return completer.future;
  }

  void _pump() {
    while (_active < maxConcurrent && _pending.isNotEmpty) {
      final request = _pending.removeFirst();
      _active++;
      unawaited(_run(request));
    }
  }

  Future<void> _run(_ArtworkRequest request) async {
    try {
      final path = await _loader(request.uri);
      _cache[request.uri] = path;
      while (_cache.length > maxCacheEntries) {
        _cache.remove(_cache.keys.first);
      }
      request.completer.complete(path);
    } catch (error, stack) {
      request.completer.completeError(error, stack);
    } finally {
      _inFlight.remove(request.uri);
      _active--;
      _pump();
    }
  }

  /// Clears completed results; in-flight requests are allowed to finish.
  void clearCache() => _cache.clear();

  int get cachedCount => _cache.length;
  int get activeCount => _active;
  int get pendingCount => _pending.length;
}

class _ArtworkRequest {
  const _ArtworkRequest(this.uri, this.completer);
  final String uri;
  final Completer<String?> completer;
}
