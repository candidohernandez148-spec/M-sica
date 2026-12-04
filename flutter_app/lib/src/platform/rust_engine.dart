import 'dart:ffi';
import 'package:ffi/ffi.dart';

typedef _VersionNative = Pointer<Utf8> Function();
typedef _VersionDart = Pointer<Utf8> Function();

class RustEngine {
  RustEngine._() {
    try {
      final lib = DynamicLibrary.open('libmusica_engine.so');
      _version = lib.lookupFunction<_VersionNative, _VersionDart>('musica_engine_version');
    } catch (_) { _version = null; }
  }
  static final instance = RustEngine._();
  _VersionDart? _version;
  bool get available => _version != null;
  String get version => _version?.call().toDartString() ?? 'No disponible';
}
