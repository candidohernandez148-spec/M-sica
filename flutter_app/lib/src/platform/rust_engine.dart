import 'dart:convert';
import 'dart:ffi';
import 'dart:typed_data';
import 'package:ffi/ffi.dart';

typedef _VersionNative = Pointer<Utf8> Function();
typedef _VersionDart = Pointer<Utf8> Function();
typedef _FindCommentNative = UintPtr Function(Pointer<Uint8>, IntPtr, Pointer<Utf8>, Pointer<Uint8>, IntPtr);
typedef _FindCommentDart = int Function(Pointer<Uint8>, int, Pointer<Utf8>, Pointer<Uint8>, int);
typedef _FindLyricsNative = UintPtr Function(Pointer<Uint8>, IntPtr, Pointer<Uint8>, IntPtr);
typedef _FindLyricsDart = int Function(Pointer<Uint8>, int, Pointer<Uint8>, int);

class RustEngine {
  RustEngine._() {
    try {
      final lib = DynamicLibrary.open('libmusica_engine.so');
      _version = lib.lookupFunction<_VersionNative, _VersionDart>('musica_engine_version');
      _findComment = lib.lookupFunction<_FindCommentNative, _FindCommentDart>('musica_flac_find_comment');
      _findLyrics = lib.lookupFunction<_FindLyricsNative, _FindLyricsDart>('musica_flac_find_lyrics');
    } catch (_) {
      _version = null;
      _findComment = null;
      _findLyrics = null;
    }
  }

  static final instance = RustEngine._();
  _VersionDart? _version;
  _FindCommentDart? _findComment;
  _FindLyricsDart? _findLyrics;

  bool get available => _version != null && _findComment != null && _findLyrics != null;
  String get version => _version?.call().toDartString() ?? 'No disponible';

  String? extractFlacComment(Uint8List metadata, String key) {
    final find = _findComment;
    if (find == null || metadata.isEmpty) return null;
    final input = calloc<Uint8>(metadata.length);
    final output = calloc<Uint8>(metadata.length);
    final nativeKey = key.toNativeUtf8();
    try {
      input.asTypedList(metadata.length).setAll(0, metadata);
      final required = find(input, metadata.length, nullptr, 0);
      if (required <= 0 || required > metadata.length) return null;
      final output = calloc<Uint8>(required);
      try {
        final length = find(input, metadata.length, nativeKey, output, required);
        if (length <= 0 || length > required) return null;
        return utf8.decode(output.asTypedList(length), allowMalformed: true)
          .replaceAll(r'\n', '\n')
          .replaceAll(r'\r', '\r')
          .replaceAll('\r\n', '\n')
          .replaceAll('\r', '\n');
      } finally {
        calloc.free(output);
      }
    } finally {
      calloc.free(input);
      calloc.free(nativeKey);
    }
  }

  String? extractFlacLyrics(Uint8List metadata) {
    final find = _findLyrics;
    if (find == null || metadata.isEmpty) return null;
    // One bounded input/output allocation and one native pass replace up to
    // five separate parser calls and five 1 MiB output allocations.
    final input = calloc<Uint8>(metadata.length);
    try {
      input.asTypedList(metadata.length).setAll(0, metadata);
      final required = find(input, metadata.length, nullptr, 0);
      if (required <= 0 || required > metadata.length) return null;
      final output = calloc<Uint8>(required);
      try {
      final length = find(input, metadata.length, output, required);
      if (length <= 0 || length > required) return null;
      final value = utf8.decode(output.asTypedList(length), allowMalformed: true)
          .replaceAll(r'\n', '\n')
          .replaceAll(r'\r', '\r')
          .replaceAll('\r\n', '\n')
          .replaceAll('\r', '\n')
          .trim();
      return value.isEmpty ? null : value;
      } finally {
        calloc.free(output);
      }
    } finally {
      calloc.free(input);
    }
  }
}
