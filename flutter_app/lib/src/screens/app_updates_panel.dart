import 'dart:convert';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'package:open_filex/open_filex.dart';
import 'package:package_info_plus/package_info_plus.dart';
import 'package:path_provider/path_provider.dart';
import 'package:url_launcher/url_launcher.dart';

class _ReleaseInfo {
  const _ReleaseInfo({
    required this.version,
    required this.name,
    required this.notes,
    required this.apkUrl,
    required this.apkName,
  });

  final String version;
  final String name;
  final String notes;
  final String apkUrl;
  final String apkName;
}

class AppUpdatesPanel extends StatefulWidget {
  const AppUpdatesPanel({super.key});

  @override
  State<AppUpdatesPanel> createState() => _AppUpdatesPanelState();
}

class _AppUpdatesPanelState extends State<AppUpdatesPanel> {
  static final Uri _latestRelease = Uri.https(
    'api.github.com',
    '/repos/candidohernandez148-spec/M-sica/releases/latest',
  );
  static const _repositoryUrl = 'https://github.com/candidohernandez148-spec/M-sica';

  bool _checking = false;
  bool _downloading = false;
  double? _progress;
  String _installedVersion = 'Consultando…';
  String? _status;
  _ReleaseInfo? _release;
  String? _downloadedApk;

  @override
  void initState() {
    super.initState();
    _loadInstalledVersion();
  }

  Future<void> _loadInstalledVersion() async {
    try {
      final info = await PackageInfo.fromPlatform();
      if (mounted) setState(() => _installedVersion = info.version);
    } catch (_) {
      if (mounted) setState(() => _installedVersion = 'No disponible');
    }
  }

  List<int> _versionParts(String value) {
    final clean = value.trim().replaceFirst(RegExp(r'^[vV]'), '');
    return RegExp(r'\d+').allMatches(clean)
        .map((match) => int.parse(match.group(0)!)).toList();
  }

  int _compareVersions(String left, String right) {
    final a = _versionParts(left);
    final b = _versionParts(right);
    for (var i = 0; i < (a.length > b.length ? a.length : b.length); i++) {
      final av = i < a.length ? a[i] : 0;
      final bv = i < b.length ? b[i] : 0;
      if (av != bv) return av.compareTo(bv);
    }
    return 0;
  }

  Future<void> _checkForUpdates() async {
    setState(() {
      _checking = true;
      _status = null;
      _release = null;
      _downloadedApk = null;
    });
    try {
      final response = await http.get(_latestRelease, headers: const {
        'Accept': 'application/vnd.github+json',
        'X-GitHub-Api-Version': '2022-11-28',
        'User-Agent': 'Musica-Android-App',
      }).timeout(const Duration(seconds: 20));
      if (response.statusCode != 200) {
        throw HttpException('GitHub respondió con HTTP ${response.statusCode}.');
      }
      final json = jsonDecode(response.body) as Map<String, dynamic>;
      if (json['draft'] == true || json['prerelease'] == true) {
        throw const FormatException('La publicación más reciente no es estable.');
      }
      final tag = (json['tag_name'] as String? ?? '').trim();
      final assets = (json['assets'] as List<dynamic>? ?? const []);
      Map<String, dynamic>? apk;
      for (final item in assets) {
        if (item is! Map<String, dynamic>) continue;
        final name = item['name'] as String? ?? '';
        final url = item['browser_download_url'] as String? ?? '';
        if (name.toLowerCase().endsWith('.apk') &&
            url.startsWith('https://github.com/candidohernandez148-spec/M-sica/releases/download/')) {
          apk = item;
          break;
        }
      }
      if (tag.isEmpty || apk == null) {
        throw const FormatException('La publicación estable no contiene un APK oficial.');
      }
      final info = PackageInfo.fromPlatform();
      final installed = await info;
      final name = apk['name'] as String;
      final release = _ReleaseInfo(
        version: tag.replaceFirst(RegExp(r'^[vV]'), ''),
        name: (json['name'] as String? ?? 'Música $tag'),
        notes: (json['body'] as String? ?? '').trim(),
        apkUrl: apk['browser_download_url'] as String,
        apkName: name,
      );
      if (!mounted) return;
      setState(() {
        _release = release;
        _installedVersion = installed.version;
        _status = _compareVersions(release.version, installed.version) > 0
            ? 'Hay una actualización disponible.'
            : 'Ya tienes la versión más reciente.';
      });
    } catch (error) {
      if (mounted) setState(() => _status = 'No se pudo comprobar: $error');
    } finally {
      if (mounted) setState(() => _checking = false);
    }
  }

  Future<void> _downloadAndInstall() async {
    final release = _release;
    if (release == null || _downloading) return;
    setState(() {
      _downloading = true;
      _progress = 0;
      _status = 'Descargando actualización…';
    });
    final client = http.Client();
    File? partial;
    try {
      final request = http.Request('GET', Uri.parse(release.apkUrl));
      request.headers['User-Agent'] = 'Musica-Android-App';
      final response = await client.send(request).timeout(const Duration(seconds: 30));
      if (response.statusCode != 200) {
        throw HttpException('No se pudo descargar el APK (HTTP ${response.statusCode}).');
      }
      final directory = await getApplicationSupportDirectory();
      final safeName = release.apkName.replaceAll(RegExp(r'[^A-Za-z0-9._-]'), '_');
      partial = File('${directory.path}/$safeName.part');
      final output = partial.openWrite();
      var received = 0;
      final total = response.contentLength ?? 0;
      await for (final chunk in response.stream) {
        output.add(chunk);
        received += chunk.length;
        if (mounted && total > 0) {
          setState(() => _progress = (received / total).clamp(0, 1).toDouble());
        }
      }
      await output.flush();
      await output.close();
      if (total > 0 && received != total) {
        throw const HttpException('La descarga quedó incompleta.');
      }
      final apk = File('${directory.path}/$safeName');
      if (await apk.exists()) await apk.delete();
      await partial.rename(apk.path);
      partial = null;
      if (!mounted) return;
      setState(() {
        _downloadedApk = apk.path;
        _status = 'Descarga completa. Android verificará la firma antes de instalar.';
        _progress = 1;
      });
      await _installDownloaded(apk.path);
    } catch (error) {
      if (partial != null && await partial.exists()) await partial.delete();
      if (mounted) setState(() => _status = 'No se pudo descargar la actualización: $error');
    } finally {
      client.close();
      if (mounted) setState(() => _downloading = false);
    }
  }

  Future<void> _installDownloaded(String path) async {
    try {
      final result = await OpenFilex.open(
        path,
        type: 'application/vnd.android.package-archive',
      );
      if (result.type != ResultType.done && mounted) {
        setState(() => _status = 'Android no abrió el instalador: ${result.message}');
      }
    } catch (error) {
      if (mounted) setState(() => _status = 'No se pudo abrir el instalador: $error');
    }
  }

  @override
  Widget build(BuildContext context) {
    final updateAvailable = _release != null &&
        _compareVersions(_release!.version, _installedVersion) > 0;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _brandHeader(),
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 15, 16, 3),
          child: Row(children: [
            const Expanded(child: Text('Tu música, siempre contigo',
              style: TextStyle(color: Colors.white, fontSize: 14, fontWeight: FontWeight.w700))),
            _versionPill('v' + _installedVersion),
          ]),
        ),
        _repositoryRow(),
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 4, 16, 12),
          child: DecoratedBox(
            decoration: BoxDecoration(
              borderRadius: BorderRadius.circular(14),
              gradient: const LinearGradient(colors: [
                Color(0xFF7A35FF), Color(0xFF385BFF), Color(0xFF079EEB),
              ]),
            ),
            child: ElevatedButton.icon(
              onPressed: _checking || _downloading ? null : _checkForUpdates,
              icon: _checking
                ? const SizedBox(width: 17, height: 17,
                    child: CircularProgressIndicator(strokeWidth: 2, color: Colors.white))
                : const Icon(Icons.sync_rounded, size: 20),
              label: Text(_checking ? 'Comprobando…' : 'Buscar actualizaciones'),
              style: ElevatedButton.styleFrom(
                foregroundColor: Colors.white,
                backgroundColor: Colors.transparent,
                disabledBackgroundColor: Colors.transparent,
                shadowColor: Colors.transparent,
                minimumSize: const Size.fromHeight(48),
                shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
                textStyle: const TextStyle(fontSize: 13, fontWeight: FontWeight.w700),
              ),
            ),
          ),
        ),
        if (_status != null)
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 0, 16, 12),
            child: Text(_status!,
              style: const TextStyle(color: Color(0xFFA8AEC5), fontSize: 12, height: 1.4)),
          ),
        if (_release != null && updateAvailable)
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 0, 16, 12),
            child: Container(
              padding: const EdgeInsets.all(13),
              decoration: BoxDecoration(
                color: const Color(0xFF20213A),
                borderRadius: BorderRadius.circular(13),
                border: Border.all(color: Colors.white.withValues(alpha: .08)),
              ),
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text(_release!.name + ' · v' + _release!.version,
                  style: const TextStyle(color: Colors.white, fontWeight: FontWeight.w700, fontSize: 12)),
                if (_release!.notes.isNotEmpty) ...[
                  const SizedBox(height: 5),
                  Text(_release!.notes, maxLines: 4, overflow: TextOverflow.ellipsis,
                    style: const TextStyle(color: Color(0xFFA8AEC5), fontSize: 11, height: 1.35)),
                ],
                const SizedBox(height: 10),
                SizedBox(width: double.infinity, child: FilledButton.icon(
                  onPressed: _downloading ? null : _downloadAndInstall,
                  icon: const Icon(Icons.download_rounded, size: 17),
                  label: const Text('Descargar e instalar'),
                  style: FilledButton.styleFrom(backgroundColor: const Color(0xFF292D53)),
                )),
              ]),
            ),
          ),
        if (_downloading)
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 0, 16, 14),
            child: ClipRRect(
              borderRadius: BorderRadius.circular(20),
              child: LinearProgressIndicator(value: _progress, minHeight: 5,
                backgroundColor: Colors.white12,
                valueColor: const AlwaysStoppedAnimation(Color(0xFF19D9FF))),
            ),
          ),
        const Padding(
          padding: EdgeInsets.fromLTRB(16, 2, 16, 14),
          child: Row(children: [
            Icon(Icons.rocket_launch_rounded, color: Color(0xFFE52BDF), size: 19),
            SizedBox(width: 9),
            Expanded(child: Text('Versiones estables publicadas desde main',
              style: TextStyle(color: Color(0xFFA8AEC5), fontSize: 11))),
          ]),
        ),
        const Padding(
          padding: EdgeInsets.only(bottom: 13),
          child: Center(child: Text.rich(TextSpan(children: [
            TextSpan(text: 'Desarrollado con ', style: TextStyle(color: Color(0xFFA8AEC5), fontSize: 11)),
            TextSpan(text: '♥', style: TextStyle(color: Color(0xFFE52BDF), fontSize: 12)),
            TextSpan(text: ' por Candido Hernandez', style: TextStyle(color: Colors.white70, fontSize: 11)),
          ]))),
        ),
      ],
    );
  }

  Widget _brandHeader() => Container(
    height: 176,
    decoration: const BoxDecoration(
      borderRadius: BorderRadius.vertical(top: Radius.circular(18)),
      gradient: LinearGradient(begin: Alignment.topLeft, end: Alignment.bottomRight,
        colors: [Color(0xFF080B18), Color(0xFF10103A), Color(0xFF210B39)]),
    ),
    child: Stack(children: [
      Positioned(right: -32, top: -68, child: Container(width: 190, height: 190,
        decoration: BoxDecoration(shape: BoxShape.circle,
          border: Border.all(color: const Color(0xFF19D9FF).withValues(alpha: .16))))),
      Positioned(left: -42, bottom: -96, child: Container(width: 230, height: 180,
        decoration: BoxDecoration(shape: BoxShape.circle,
          border: Border.all(color: const Color(0xFFE52BDF).withValues(alpha: .18))))),
      Center(child: Column(mainAxisSize: MainAxisSize.min, children: [
        Container(width: 92, height: 92, padding: const EdgeInsets.all(2),
          decoration: BoxDecoration(borderRadius: BorderRadius.circular(27),
            gradient: const LinearGradient(begin: Alignment.topLeft, end: Alignment.bottomRight,
              colors: [Color(0xFF19D9FF), Color(0xFF7A35FF), Color(0xFFE52BDF)]),
            boxShadow: [BoxShadow(color: const Color(0xFF7A35FF).withValues(alpha: .36),
              blurRadius: 28, spreadRadius: 1)]),
          child: Container(decoration: BoxDecoration(color: const Color(0xFF080B18),
            borderRadius: BorderRadius.circular(25)),
            child: const Icon(Icons.music_note_rounded, size: 62, color: Colors.white))),
        const SizedBox(height: 10),
        const Text('Música', style: TextStyle(color: Colors.white, fontSize: 27,
          fontWeight: FontWeight.w800, letterSpacing: -.7)),
        const SizedBox(height: 2),
        const Text('REPRODUCTOR LOCAL', style: TextStyle(color: Color(0xFFB8C3E5),
          fontSize: 9, fontWeight: FontWeight.w700, letterSpacing: 2.4)),
      ])),
    ]),
  );

  Widget _versionPill(String value) => Container(
    padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 6),
    decoration: BoxDecoration(color: const Color(0xFF252641),
      borderRadius: BorderRadius.circular(30),
      border: Border.all(color: Colors.white.withValues(alpha: .08))),
    child: Text(value, style: const TextStyle(color: Colors.white,
      fontSize: 11, fontWeight: FontWeight.w700)),
  );

  Widget _repositoryRow() => InkWell(
    onTap: () => launchUrl(Uri.parse(_repositoryUrl), mode: LaunchMode.externalApplication),
    child: Padding(
      padding: const EdgeInsets.fromLTRB(16, 13, 16, 13),
      child: Row(children: [
        Container(width: 39, height: 39,
          decoration: BoxDecoration(color: const Color(0xFF252641),
            borderRadius: BorderRadius.circular(13)),
          child: const Icon(Icons.code_rounded, color: Color(0xFFB7A5FF), size: 21)),
        const SizedBox(width: 11),
        const Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text('Repositorio oficial', style: TextStyle(color: Colors.white,
            fontSize: 13, fontWeight: FontWeight.w700)),
          SizedBox(height: 3),
          Text('github.com/candidohernandez148-spec/M-sica', maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: TextStyle(color: Color(0xFF19D9FF), fontSize: 10)),
        ])),
        const SizedBox(width: 7),
        const Icon(Icons.open_in_new_rounded, color: Color(0xFFA8AEC5), size: 18),
      ]),
    ),
  );
}

class _UpdateIcon extends StatelessWidget {
  const _UpdateIcon(this.icon);
  final IconData icon;
  @override
  Widget build(BuildContext context) => Container(
    width: 37,
    height: 37,
    decoration: BoxDecoration(
      color: const Color(0xFF282431),
      borderRadius: BorderRadius.circular(10),
    ),
    alignment: Alignment.center,
    child: Icon(icon, color: const Color(0xFFB6A0E8), size: 19),
  );
}
