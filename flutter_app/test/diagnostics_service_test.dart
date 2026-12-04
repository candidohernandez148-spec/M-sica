import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:musica/src/platform/diagnostics_service.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  test('builds a local report with operation timings and captured errors', () async {
    SharedPreferences.setMockInitialValues(<String, Object>{});
    final diagnostics = DiagnosticsService.instance;
    await diagnostics.initialize();
    diagnostics.record('completed', operation: 'scanLibrary', durationMs: 1250);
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
    expect(report['lastNativeScan']['durationMs'], 24814);
    expect(report['lastNativeScan']['audioFilesVisited'], 399);
    expect(report['lastNativeScan']['metadataReads'], 399);
    expect(report['errorCount'], 1);
    expect(report['errors'].toString(), contains('test failure'));
  });
}
