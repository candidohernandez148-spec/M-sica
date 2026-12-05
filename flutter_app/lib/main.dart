import 'dart:async';
import 'dart:ui';
import 'package:flutter/material.dart';
import 'src/music_app.dart';
import 'src/platform/diagnostics_service.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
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
  // Diagnostics restore a bounded local history; do it after the first frame
  // so preferences I/O and JSON decoding cannot delay the initial UI.
  unawaited(DiagnosticsService.instance.initialize());
}
