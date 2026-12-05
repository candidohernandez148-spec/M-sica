import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:musica/src/platform/diagnostics_service.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();


  test('records playback start without blocking the native action', () async {
    SharedPreferences.setMockInitialValues(<String, Object>{});
    final diagnostics = DiagnosticsService.instance;
    await diagnostics.clear();
    var actionStarted = false;

    await diagnostics.measure(
      'playQueue',
      () async {
        actionStarted = true;
      },
      persistStart: true,
      startDetails: <String, Object?>{'trackCount': 399, 'format': 'flac'},
    );

    expect(actionStarted, isTrue);
    final report = jsonDecode(await diagnostics.buildReport()) as Map<String, dynamic>;
    final events = report['recentEvents'] as List<dynamic>;
    expect(events.any((event) =>
        event is Map &&
        event['event'] == 'started' &&
        event['operation'] == 'playQueue'), isTrue);
  });

  test('aggregates high-frequency playback diagnostics', () async {
    SharedPreferences.setMockInitialValues(<String, Object>{});
    final diagnostics = DiagnosticsService.instance;
    await diagnostics.clear();
    await diagnostics.measure('loadArtwork', () async {});
    await diagnostics.measure('loadArtwork', () async {});
    final report = jsonDecode(await diagnostics.buildReport()) as Map<String, dynamic>;
    final counters = report['aggregatedOperations']['loadArtwork'] as Map<String, dynamic>;
    expect(counters['calls'], 2);
    expect(counters['completed'], 2);
  });

  test('builds a local report with operation timings and captured errors', () async {
    SharedPreferences.setMockInitialValues(<String, Object>{});
    final diagnostics = DiagnosticsService.instance;
    await diagnostics.clear();
    await diagnostics.initialize();
    diagnostics.record('completed', operation: 'scanLibrary', durationMs: 1250);
    diagnostics.record('completed', operation: 'miniPlayerVisible', durationMs: 16,
      details: <String, Object?>{'queueSize': 399});
    diagnostics.record('completed', operation: 'openFullPlayer', durationMs: 28);
    diagnostics.record('completed', operation: 'miniPlayerToggle', durationMs: 12);
    diagnostics.record('completed', operation: 'fullPlayerArtwork', durationMs: 42);
    diagnostics.captureError(
      StateError('test failure'),
      StackTrace.current,
      source: 'test_operation',
    );

    final report = jsonDecode(await diagnostics.buildReport(
      nativeDiagnostics: <Object?, Object?>{
        'lastScan': <String, Object?>{
          'durationMs': 24814,
          'audioFilesVisited': 399,
          'cacheHits': 0,
          'metadataReads': 399,
        },
      },
    )) as Map<String, dynamic>;
    expect(report['report'], contains('diagnóstico'));
    expect(report['summaryByOperation']['scanLibrary']['averageMs'], 1250);
    expect(report['summaryByOperation']['miniPlayerVisible']['averageMs'], 16);
    expect(report['summaryByOperation']['miniPlayerVisible']['calls'], 1);
    expect(report['summaryByOperation']['openFullPlayer']['averageMs'], 28);
    expect(report['summaryByOperation']['miniPlayerToggle']['averageMs'], 12);
    expect(report['summaryByOperation']['fullPlayerArtwork']['averageMs'], 42);
    expect(report['lastNativeScan']['durationMs'], 24814);
    expect(report['lastNativeScan']['audioFilesVisited'], 399);
    expect(report['lastNativeScan']['metadataReads'], 399);
    expect(report['errorCount'], 1);
    expect(report['errors'].toString(), contains('test failure'));
  });
}
