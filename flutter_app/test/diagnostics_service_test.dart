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

    final report = jsonDecode(await diagnostics.buildReport()) as Map<String, dynamic>;
    expect(report['report'], contains('diagnóstico'));
    expect(report['summaryByOperation']['scanLibrary']['averageMs'], 1250);
    expect(report['errorCount'], 1);
    expect(report['errors'].toString(), contains('test failure'));
  });
}
