import 'dart:ui';
import 'package:flutter/material.dart';
import 'src/music_app.dart';
import 'src/platform/diagnostics_service.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  await DiagnosticsService.instance.initialize();
  FlutterError.onError = (details) {
    DiagnosticsService.instance.captureError(
      details.exception, details.stack ?? StackTrace.current,
      source: 'flutter_framework',
    );
    FlutterError.presentError(details);
  };
  PlatformDispatcher.instance.onError = (error, stack) {
    DiagnosticsService.instance.captureError(error, stack, source: 'platform_dispatcher');
    return true;
  };
  runApp(const MusicaApp());
}
