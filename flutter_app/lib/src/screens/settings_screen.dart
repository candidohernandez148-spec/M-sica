import 'package:flutter/material.dart';
import '../platform/rust_engine.dart';

class SettingsScreen extends StatelessWidget {
  const SettingsScreen({
    super.key,
    required this.hasFolder,
    required this.onChooseFolder,
    required this.onRescan,
    required this.onCopyDiagnostics,
    required this.onClearDiagnostics,
  });
  final bool hasFolder;
  final VoidCallback onChooseFolder, onRescan, onClearDiagnostics;
  final Future<void> Function() onCopyDiagnostics;

  @override
  Widget build(BuildContext context) {
    final compactWidth = MediaQuery.sizeOf(context).width < 380;
    return ListView(padding: EdgeInsets.all(compactWidth ? 16 : 18), children: [
      const Text('Ajustes', style: TextStyle(fontSize: 24, fontWeight: FontWeight.bold)),
      const SizedBox(height: 18),
      const Text('Biblioteca local', style: TextStyle(color: Color(0xFFB6A0E8), fontSize: 17)),
      Card(child: Column(children: [
        ListTile(leading: const Icon(Icons.folder_open), title: const Text('Carpeta de música'), subtitle: Text(hasFolder ? 'Carpeta guardada' : 'Selecciona una carpeta'), onTap: onChooseFolder),
        const Divider(height: 1),
        ListTile(leading: const Icon(Icons.sync), title: const Text('Buscar canciones nuevas'), onTap: onRescan),
      ])),
      const SizedBox(height: 18),
      const Text('Diagnóstico de pruebas', style: TextStyle(color: Color(0xFFB6A0E8), fontSize: 17)),
      Card(child: Column(children: [
        const ListTile(
          leading: Icon(Icons.bug_report_outlined),
          title: Text('Informe detallado temporal'),
          subtitle: Text('Registra errores, trazas y duración de operaciones. Los datos permanecen en este dispositivo.'),
        ),
        ListTile(
          leading: const Icon(Icons.copy_all_outlined),
          title: const Text('Generar y copiar informe'),
          subtitle: const Text('Incluye tiempos, resumen de funciones y últimos eventos'),
          onTap: () async {
            try {
              await onCopyDiagnostics();
              if (context.mounted) {
                ScaffoldMessenger.of(context).showSnackBar(
                  const SnackBar(content: Text('Informe copiado. Puedes pegarlo aquí.')),
                );
              }
            } catch (error) {
              if (context.mounted) {
                ScaffoldMessenger.of(context).showSnackBar(
                  SnackBar(content: Text('No se pudo copiar el informe: $error')),
                );
              }
            }
          },
        ),
        const Divider(height: 1),
        ListTile(
          leading: const Icon(Icons.delete_sweep_outlined),
          title: const Text('Borrar historial de diagnóstico'),
          onTap: onClearDiagnostics,
        ),
      ])),
      const SizedBox(height: 18),
      const Text('Privacidad y conexión', style: TextStyle(color: Color(0xFFB6A0E8), fontSize: 17)),
      const Card(child: Padding(padding: EdgeInsets.all(16), child: Text('Biblioteca y reproducción locales. Las funciones por Internet serán opcionales y no enviarán archivos de audio.'))),
      const SizedBox(height: 18),
      const Text('Motor de procesamiento', style: TextStyle(color: Color(0xFFB6A0E8), fontSize: 17)),
      Card(child: ListTile(leading: const Icon(Icons.memory), title: const Text('Motor Rust'),
        subtitle: Text(RustEngine.instance.available ? 'Biblioteca nativa activa · ' + RustEngine.instance.version : 'Biblioteca nativa no disponible'))),
      const SizedBox(height: 18),
      const Text('Sin cuentas, anuncios, streaming, descargas de música ni listas M3U.'),
    ]);
  }
}
