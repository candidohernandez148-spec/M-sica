import 'dart:async';

/// Coalesces concurrent asynchronous initialization into one shared future.
///
/// Adapted from Mornye's SQLite startup helper. A failed initialization is not
/// cached, so a later caller can retry; a successful value is reused until
/// [reset] is called.
class SingleFlightInitializer<T extends Object> {
  T? _value;
  Future<T>? _initializing;

  T? get value => _value;
  Future<T>? get pending => _initializing;

  Future<T> getOrCreate(Future<T> Function() create) {
    final value = _value;
    if (value != null) return Future<T>.value(value);

    final initializing = _initializing;
    if (initializing != null) return initializing;

    late final Future<T> future;
    future = Future<T>.sync(create)
        .then((value) {
          _value = value;
          return value;
        })
        .whenComplete(() {
          if (identical(_initializing, future)) {
            _initializing = null;
          }
        });
    _initializing = future;
    return future;
  }

  void reset() {
    _value = null;
  }
}
