import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'package:shared_preferences/shared_preferences.dart';

/// Temporary diagnostics for test builds. Keeps a bounded local event history.
class DiagnosticsService {
  DiagnosticsService._();
  static final DiagnosticsService instance = DiagnosticsService._();
  static const _storageKey = 'temporary_diagnostics_events_v1';
  static const int _maxEvents = 250;
  final List<Map<String, Object?>> _events = <Map<String, Object?>>[];
  bool _initialized = false;
  Timer? _persistTimer;

  Future<void> initialize() async {
    if (_initialized) return;
    _initialized = true;
    try {
      final prefs = await SharedPreferences.getInstance();
      final raw = prefs.getString(_storageKey);
      if (raw != null) {
        final decoded = jsonDecode(raw);
        if (decoded is List) {
          _events.addAll(decoded.whereType<Map>().map(
            (item) => Map<String, Object?>.from(item),
          ).take(_maxEvents));
        }
      }
    } catch (_) {}
    record('diagnostics_started', details: <String, Object?>{
      'platform': Platform.operatingSystem,
      'osVersion': Platform.operatingSystemVersion,
    });
  }

  Future<T> measure<T>(
    String operation,
    Future<T> Function() action, {
    bool persistStart = false,
    Map<String, Object?>? startDetails,
  }) async {
    final watch = Stopwatch()..start();
    record('started', operation: operation, details: startDetails);
    // Critical native operations can terminate the process before the
    // debounced diagnostics write runs. Persist their start breadcrumb first.
    if (persistStart) await _flushPersist();
    try {
      final result = await action();
      watch.stop();
      record('completed', operation: operation, durationMs: watch.elapsedMilliseconds);
      return result;
    } catch (error, stack) {
      watch.stop();
      record('error', operation: operation, durationMs: watch.elapsedMilliseconds,
        details: <String, Object?>{'error': error.toString(), 'stack': stack.toString()});
      rethrow;
    }
  }

  void captureError(Object error, StackTrace stack, {String source = 'uncaught'}) {
    record('error', operation: source, details: <String, Object?>{
      'error': error.toString(),
      'stack': stack.toString(),
    });
  }

  void record(String event, {String? operation, int? durationMs, Map<String, Object?>? details}) {
    _events.add(<String, Object?>{
      'time': DateTime.now().toIso8601String(),
      'event': event,
      if (operation != null) 'operation': operation,
      if (durationMs != null) 'durationMs': durationMs,
      if (details != null) 'details': details,
    });
    if (_events.length > _maxEvents) _events.removeRange(0, _events.length - _maxEvents);
    // Diagnostics can emit many events in a short burst (for example, dozens
    // of artwork loads). Coalesce preference writes instead of performing one
    // asynchronous disk write for every start/completed event.
    _persistTimer?.cancel();
    _persistTimer = Timer(const Duration(milliseconds: 250), () {
      _persistTimer = null;
      unawaited(_persist());
    });
  }

  Future<void> _flushPersist() async {
    _persistTimer?.cancel();
    _persistTimer = null;
    await _persist();
  }

  Future<void> _persist() async {
    try {
      final prefs = await SharedPreferences.getInstance();
      await prefs.setString(_storageKey, jsonEncode(_events));
    } catch (_) {}
  }

  Future<String> buildReport({Map<Object?, Object?>? nativeDiagnostics}) async {
    await initialize();
    await _flushPersist();
    final durations = <String, List<int>>{};
    final errors = <Map<String, Object?>>[];
    for (final event in _events) {
      final operation = event['operation']?.toString();
      final duration = event['durationMs'];
      if (event['event'] == 'completed' && operation != null && duration is num) {
        durations.putIfAbsent(operation, () => <int>[]).add(duration.toInt());
      }
      if (event['event'] == 'error') errors.add(event);
    }
    final summary = <String, Object?>{};
    durations.forEach((name, values) {
      final sorted = List<int>.from(values)..sort();
      summary[name] = <String, Object?>{
        'calls': values.length,
        'totalMs': values.fold<int>(0, (sum, value) => sum + value),
        'averageMs': (values.fold<int>(0, (sum, value) => sum + value) / values.length).round(),
        'minMs': sorted.first,
        'maxMs': sorted.last,
      };
    });
    final nativeErrors = nativeDiagnostics?['events'] is List
        ? nativeDiagnostics!['events'] as List
        : const <Object?>[];
    return const JsonEncoder.withIndent('  ').convert(<String, Object?>{
      'report': 'Música · diagnóstico temporal de pruebas',
      'generatedAt': DateTime.now().toIso8601String(),
      'appVersion': nativeDiagnostics?['appVersion'] ?? '2.0.0+2000',
      'platform': Platform.operatingSystem,
      'osVersion': Platform.operatingSystemVersion,
      'device': <String, Object?>{
        'manufacturer': nativeDiagnostics?['manufacturer'] ?? 'No disponible',
        'model': nativeDiagnostics?['model'] ?? 'No disponible',
        'androidVersion': nativeDiagnostics?['androidVersion'] ?? Platform.operatingSystemVersion,
        'sdkInt': nativeDiagnostics?['sdkInt'],
      },
      'nativeErrors': nativeDiagnostics?['events'] ?? const <Object?>[],
      'lastNativeScan': nativeDiagnostics?['lastScan'] ?? const <String, Object?>{},
      'summaryByOperation': summary,
      'errorCount': errors.length + nativeErrors.length,
      'flutterErrorCount': errors.length,
      'nativeErrorCount': nativeErrors.length,
      'errors': errors,
      'recentEvents': _events,
      'privacy': 'Informe local. No incluye contenido de audio; los mensajes técnicos pueden contener referencias del proveedor de almacenamiento.',
    });
  }

  Future<void> clear() async {
    _events.clear();
    record('diagnostics_cleared');
    await _flushPersist();
  }
}
