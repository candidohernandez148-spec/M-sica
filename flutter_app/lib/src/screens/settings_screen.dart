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
    required this.shuffleEnabled,
    required this.repeatMode,
    required this.onShuffleChanged,
    required this.onRepeatChanged,
  });
  final bool hasFolder;
  final VoidCallback onChooseFolder, onRescan, onClearDiagnostics;
  final Future<void> Function() onCopyDiagnostics;
  final bool shuffleEnabled;
  final int repeatMode;
  final ValueChanged<bool> onShuffleChanged;
  final ValueChanged<int> onRepeatChanged;

  @override
  Widget build(BuildContext context) {
    final compactWidth = MediaQuery.sizeOf(context).width < 380;
    return ListView(padding: EdgeInsets.all(compactWidth ? 16 : 18), children: [
      const Text('Ajustes', style: TextStyle(fontSize: 24, fontWeight: FontWeight.bold)),
      const SizedBox(height: 18),
      const Text('Tu música', style: TextStyle(color: Color(0xFFB6A0E8), fontSize: 17, fontWeight: FontWeight.w700)),
      Card(child: Column(children: [
        ListTile(leading: const Icon(Icons.folder_open), title: const Text('Carpeta de música'), subtitle: Text(hasFolder ? 'Carpeta guardada' : 'Selecciona una carpeta'), onTap: onChooseFolder),
        const Divider(height: 1),
        ListTile(leading: const Icon(Icons.sync), title: const Text('Buscar canciones nuevas'), onTap: onRescan),
      ])),
      const SizedBox(height: 18),
      const Text('Reproducción', style: TextStyle(color: Color(0xFFB6A0E8), fontSize: 17, fontWeight: FontWeight.w700)),
      Card(child: Column(children: [
        SwitchListTile(
          secondary: const Icon(Icons.shuffle_rounded),
          title: const Text('Reproducción aleatoria'),
          subtitle: const Text('Mezcla el orden de la cola actual.'),
          value: shuffleEnabled,
          onChanged: onShuffleChanged,
        ),
        const Divider(height: 1),
        ListTile(
          leading: const Icon(Icons.repeat_rounded),
          title: const Text('Repetición'),
          subtitle: Text(switch (repeatMode) { 1 => 'Repetir canción', 2 => 'Repetir cola', _ => 'Desactivada' }),
          trailing: SegmentedButton<int>(
            segments: const [
              ButtonSegment(value: 0, icon: Icon(Icons.repeat_one, size: 17), tooltip: 'Desactivada'),
              ButtonSegment(value: 1, icon: Icon(Icons.music_note, size: 17), tooltip: 'Canción'),
              ButtonSegment(value: 2, icon: Icon(Icons.repeat, size: 17), tooltip: 'Cola'),
            ],
            selected: {repeatMode},
            onSelectionChanged: (value) => onRepeatChanged(value.first),
            showSelectedIcon: false,
          ),
        ),
        const Divider(height: 1),
        const ListTile(
          leading: Icon(Icons.all_inclusive_rounded),
          title: Text('Reproducción sin pausas'),
          subtitle: Text('Transición continua entre pistas cuando el formato y el decodificador lo permiten.'),
        ),
      ])),
      const SizedBox(height: 18),
      const Text('Diagnóstico', style: TextStyle(color: Color(0xFFB6A0E8), fontSize: 17, fontWeight: FontWeight.w700)),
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
      const Text('Formatos de audio', style: TextStyle(color: Color(0xFFB6A0E8), fontSize: 17, fontWeight: FontWeight.w700)),
      Card(child: Padding(padding: const EdgeInsets.all(16), child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: const [
          Text('Detectados en tu carpeta', style: TextStyle(fontWeight: FontWeight.w700)),
          SizedBox(height: 6),
          Text('FLAC · MP3 · WAV · OGG · OPUS · M4A · AAC · ALAC · AIFF/AIF'),
          SizedBox(height: 12),
          Text('Decodificación', style: TextStyle(fontWeight: FontWeight.w700)),
          SizedBox(height: 6),
          Text('Media3 utiliza los extractores y decodificadores disponibles en Android para FLAC, MP3, WAV, OGG/Vorbis, OPUS/Ogg, AAC y M4A con AAC. ALAC (incluido dentro de algunos M4A) y AIFF/AIF se detectan, pero todavía requieren integrar y validar un decodificador adicional. La extensión por sí sola no garantiza reproducción.'),
        ],
      ))),
      const SizedBox(height: 18),
      const Text('Privacidad', style: TextStyle(color: Color(0xFFB6A0E8), fontSize: 17, fontWeight: FontWeight.w700)),
      const Card(child: Padding(padding: EdgeInsets.all(16), child: Text('Biblioteca y reproducción locales. Las funciones por Internet serán opcionales y no enviarán archivos de audio.'))),
      const SizedBox(height: 18),
      const Text('Información técnica', style: TextStyle(color: Color(0xFFB6A0E8), fontSize: 17, fontWeight: FontWeight.w700)),
      Card(child: ListTile(leading: const Icon(Icons.memory), title: const Text('Motor Rust'),
        subtitle: Text(RustEngine.instance.available ? 'Biblioteca nativa activa · ' + RustEngine.instance.version : 'Biblioteca nativa no disponible'))),
      const SizedBox(height: 18),
      const Text('Sin cuentas, anuncios, streaming, descargas de música ni listas M3U.'),
    ]);
  }
}
