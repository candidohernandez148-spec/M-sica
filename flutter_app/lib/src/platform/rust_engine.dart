import 'dart:convert';
import 'dart:ffi';
import 'dart:typed_data';
import 'package:ffi/ffi.dart';

typedef _VersionNative = Pointer<Utf8> Function();
typedef _VersionDart = Pointer<Utf8> Function();
typedef _FindCommentNative = UintPtr Function(Pointer<Uint8>, IntPtr, Pointer<Utf8>, Pointer<Uint8>, IntPtr);
typedef _FindCommentDart = int Function(Pointer<Uint8>, int, Pointer<Utf8>, Pointer<Uint8>, int);

class RustEngine {
  RustEngine._() {
    try {
      final lib = DynamicLibrary.open('libmusica_engine.so');
      _version = lib.lookupFunction<_VersionNative, _VersionDart>('musica_engine_version');
      _findComment = lib.lookupFunction<_FindCommentNative, _FindCommentDart>('musica_flac_find_comment');
    } catch (_) {
      _version = null;
      _findComment = null;
    }
  }
  static final instance = RustEngine._();
  _VersionDart? _version;
  _FindCommentDart? _findComment;
  bool get available => _version != null && _findComment != null;
  String get version => _version?.call().toDartString() ?? 'No disponible';

  String? extractFlacComment(Uint8List metadata, String key) {
    final find = _findComment;
    if (find == null || metadata.isEmpty) return null;
    final input = calloc<Uint8>(metadata.length);
    final output = calloc<Uint8>(1024 * 1024);
    final nativeKey = key.toNativeUtf8();
    try {
      input.asTypedList(metadata.length).setAll(0, metadata);
      final length = find(input, metadata.length, nativeKey, output, 1024 * 1024);
      if (length <= 0 || length > 1024 * 1024) return null;
      return utf8.decode(output.asTypedList(length), allowMalformed: true)
          .replaceAll(r'\n', '\n')
          .replaceAll(r'\r', '\r')
          .replaceAll('\r\n', '\n')
          .replaceAll('\r', '\n');
    } finally {
      calloc.free(input);
      calloc.free(output);
      calloc.free(nativeKey);
    }
  }

  String? extractFlacLyrics(Uint8List metadata) {
    for (final key in const ['SYNCEDLYRICS', 'SYNCED LYRICS', 'LYRICS', 'UNSYNCEDLYRICS', 'UNSYNCED LYRICS']) {
      final value = extractFlacComment(metadata, key)?.trim();
      if (value != null && value.isNotEmpty) return value;
    }
    return null;
  }
}
