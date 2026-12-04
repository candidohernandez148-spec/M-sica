import 'dart:ui' show ImageFilter;
import 'package:flutter/material.dart';
import '../platform/rust_engine.dart';
import 'app_updates_panel.dart';

class SettingsScreen extends StatelessWidget {
  const SettingsScreen({
    super.key,
    required this.hasFolder,
    this.folderLabel = 'Carpeta seleccionada',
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
  final String folderLabel;
  final VoidCallback onChooseFolder, onRescan, onClearDiagnostics;
  final Future<void> Function() onCopyDiagnostics;
  final bool shuffleEnabled;
  final int repeatMode;
  final ValueChanged<bool> onShuffleChanged;
  final ValueChanged<int> onRepeatChanged;

  static const _accent = Color(0xFFB6A0E8);
  static const _muted = Color(0xFFA6A4AD);
  static const _surface = Color(0xFF15171B);
  static const _border = Color(0xFF292B31);

  @override
  Widget build(BuildContext context) {
    final compact = MediaQuery.sizeOf(context).width < 380;
    final repeatDescription = Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Text('Repetición', style: TextStyle(fontWeight: FontWeight.w600)),
        const SizedBox(height: 3),
        Text(switch (repeatMode) {
          1 => 'Repetir la canción actual',
          2 => 'Repetir toda la cola',
          _ => 'Desactivada',
        }, style: const TextStyle(color: _muted, fontSize: 12)),
      ],
    );
    final repeatSelector = SegmentedButton<int>(
      showSelectedIcon: false,
      style: const ButtonStyle(
        visualDensity: VisualDensity.compact,
        padding: WidgetStatePropertyAll(EdgeInsets.symmetric(horizontal: 9, vertical: 8)),
        textStyle: WidgetStatePropertyAll(TextStyle(fontSize: 11)),
      ),
      segments: const [
        ButtonSegment(value: 0, icon: Icon(Icons.repeat, size: 16), tooltip: 'Desactivada'),
        ButtonSegment(value: 1, icon: Icon(Icons.repeat_one, size: 16), tooltip: 'Canción'),
        ButtonSegment(value: 2, icon: Icon(Icons.repeat_rounded, size: 16), tooltip: 'Cola'),
      ],
      selected: {repeatMode},
      onSelectionChanged: (value) => onRepeatChanged(value.first),
    );
    final repeatLeading = Row(children: [
      const _LeadingIcon(Icons.repeat_rounded),
      const SizedBox(width: 13),
      Expanded(child: repeatDescription),
    ]);
    return ListView(
      padding: EdgeInsets.fromLTRB(compact ? 16 : 20, 18, compact ? 16 : 20, 30),
      children: [
        const Text('Ajustes', style: TextStyle(fontSize: 28, fontWeight: FontWeight.w800, letterSpacing: -.7)),
        const SizedBox(height: 5),
        const Text('Personaliza tu experiencia de música local', style: TextStyle(color: _muted, fontSize: 13)),
        const SizedBox(height: 22),
        _sectionTitle('Biblioteca', 'Gestiona la carpeta que música tiene permiso para leer'),
        _group([
          ListTile(
            contentPadding: const EdgeInsets.symmetric(horizontal: 15, vertical: 3),
            leading: const _LeadingIcon(Icons.folder_open_rounded),
            title: const Text('Carpeta de música', style: TextStyle(fontWeight: FontWeight.w600)),
            subtitle: Text(hasFolder ? folderLabel : 'Todavía no has seleccionado una carpeta'),
            trailing: const Icon(Icons.chevron_right_rounded, color: _muted),
            onTap: onChooseFolder,
          ),
          const _Hairline(),
          ListTile(
            contentPadding: const EdgeInsets.symmetric(horizontal: 15, vertical: 3),
            leading: const _LeadingIcon(Icons.sync_rounded),
            title: const Text('Buscar canciones nuevas', style: TextStyle(fontWeight: FontWeight.w600)),
            subtitle: const Text('Actualiza la biblioteca sin borrar tus favoritos ni listas'),
            trailing: const Icon(Icons.chevron_right_rounded, color: _muted),
            onTap: onRescan,
          ),
        ]),
        const SizedBox(height: 22),
        _sectionTitle('Reproducción', 'Controla cómo se comporta la cola local'),
        _group([
          SwitchListTile(
            contentPadding: const EdgeInsets.symmetric(horizontal: 15, vertical: 3),
            secondary: const _LeadingIcon(Icons.shuffle_rounded),
            title: const Text('Reproducción aleatoria', style: TextStyle(fontWeight: FontWeight.w600)),
            subtitle: const Text('Mezcla el orden de la cola actual'),
            value: shuffleEnabled,
            activeThumbColor: _accent,
            onChanged: onShuffleChanged,
          ),
          const _Hairline(),
          Padding(
            padding: const EdgeInsets.fromLTRB(15, 14, 15, 14),
            child: compact
                ? Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      repeatLeading,
                      const SizedBox(height: 12),
                      Align(
                        alignment: Alignment.centerRight,
                        child: repeatSelector,
                      ),
                    ],
                  )
                : Row(children: [
                    Expanded(child: repeatLeading),
                    const SizedBox(width: 12),
                    repeatSelector,
                  ]),
          ),
          const _Hairline(),
          const ListTile(
            contentPadding: EdgeInsets.symmetric(horizontal: 15, vertical: 3),
            leading: _LeadingIcon(Icons.all_inclusive_rounded),
            title: Text('Reproducción sin pausas', style: TextStyle(fontWeight: FontWeight.w600)),
            subtitle: Text('Media3 mantiene la transición continua cuando el archivo y el decodificador lo permiten. No aplica fundido cruzado.'),
          ),
        ]),
        const SizedBox(height: 22),
        _sectionTitle('Formatos de audio', 'Detección de archivos y reproducción son capacidades distintas'),
        _group([
          const Padding(
            padding: EdgeInsets.fromLTRB(15, 15, 15, 13),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text('Formatos reconocidos por la biblioteca', style: TextStyle(fontWeight: FontWeight.w700)),
              SizedBox(height: 8),
              Text('FLAC · MP3 · WAV · OGG · OPUS · M4A (AAC/ALAC) · AAC · AIFF/AIF',
                style: TextStyle(color: _muted, height: 1.5, fontSize: 13)),
            ]),
          ),
          const _Hairline(),
          const Padding(
            padding: EdgeInsets.fromLTRB(15, 13, 15, 15),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text('Decodificación', style: TextStyle(fontWeight: FontWeight.w700)),
              SizedBox(height: 7),
              Text('FLAC, MP3, WAV, OGG/Vorbis, OPUS/Ogg y AAC/M4A usan Media3 y Android. ALAC dentro de M4A usa el decodificador de software FFmpeg. AIFF/AIF admite PCM entero sin comprimir; 24/32 bits requiere Android 12 o posterior. Los AIFC con códecs comprimidos no están incluidos.',
                style: TextStyle(color: _muted, fontSize: 12, height: 1.5)),
            ]),
          ),
        ]),
        const SizedBox(height: 22),
        _sectionTitle('Privacidad', 'Tu biblioteca permanece en este dispositivo'),
        _group([
          const ListTile(
            contentPadding: EdgeInsets.symmetric(horizontal: 15, vertical: 4),
            leading: _LeadingIcon(Icons.shield_outlined),
            title: Text('Biblioteca privada', style: TextStyle(fontWeight: FontWeight.w600)),
            subtitle: Text('Música solo lee la carpeta que seleccionaste. No sube canciones ni consulta servicios de letras externos.'),
          ),
          const _Hairline(),
          const ListTile(
            contentPadding: EdgeInsets.symmetric(horizontal: 15, vertical: 4),
            leading: _LeadingIcon(Icons.cloud_off_outlined),
            title: Text('Funcionamiento local', style: TextStyle(fontWeight: FontWeight.w600)),
            subtitle: Text('No requiere cuenta, anuncios, streaming ni conexión para reproducir tu biblioteca.'),
          ),
        ]),
        const SizedBox(height: 22),
        _sectionTitle('Diagnóstico', 'Herramientas para investigar cierres o problemas'),
        _group([
          const ListTile(
            contentPadding: EdgeInsets.symmetric(horizontal: 15, vertical: 4),
            leading: _LeadingIcon(Icons.bug_report_outlined),
            title: Text('Informe detallado temporal', style: TextStyle(fontWeight: FontWeight.w600)),
            subtitle: Text('Registra errores y tiempos de operaciones localmente.'),
          ),
          const _Hairline(),
          ListTile(
            contentPadding: const EdgeInsets.symmetric(horizontal: 15, vertical: 3),
            leading: const _LeadingIcon(Icons.copy_all_outlined),
            title: const Text('Generar y copiar informe', style: TextStyle(fontWeight: FontWeight.w600)),
            subtitle: const Text('Incluye los últimos eventos para compartirlos en el soporte'),
            trailing: const Icon(Icons.chevron_right_rounded, color: _muted),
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
          const _Hairline(),
          ListTile(
            contentPadding: const EdgeInsets.symmetric(horizontal: 15, vertical: 3),
            leading: const _LeadingIcon(Icons.delete_sweep_outlined),
            title: const Text('Borrar historial de diagnóstico', style: TextStyle(fontWeight: FontWeight.w600)),
            trailing: const Icon(Icons.chevron_right_rounded, color: _muted),
            onTap: () => _confirmClearDiagnostics(context),
          ),
        ]),
        const SizedBox(height: 22),
        _sectionTitle('Acerca de música', 'Información del reproductor'),
        _group([
          const AppUpdatesPanel(),
          const _Hairline(),
          ListTile(
            contentPadding: const EdgeInsets.symmetric(horizontal: 15, vertical: 4),
            leading: const _LeadingIcon(Icons.memory_rounded),
            title: const Text('Motor nativo Rust', style: TextStyle(fontWeight: FontWeight.w600)),
            subtitle: Text(RustEngine.instance.available
              ? 'Activo · versión ${RustEngine.instance.version}'
              : 'No disponible en esta instalación'),
          ),
          const _Hairline(),
          const ListTile(
            contentPadding: EdgeInsets.symmetric(horizontal: 15, vertical: 4),
            leading: _LeadingIcon(Icons.music_note_rounded),
            title: Text('música', style: TextStyle(fontWeight: FontWeight.w700)),
            subtitle: Text('Reproductor de música local · Sin cuentas ni anuncios'),
          ),
        ]),
        const SizedBox(height: 18),
        const Center(child: Text('Sin descargas de música · Sin listas M3U/M3U8',
          style: TextStyle(color: _muted, fontSize: 11))),
      ],
    );
  }

  Widget _sectionTitle(String title, String subtitle) => Padding(
    padding: const EdgeInsets.only(bottom: 9),
    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      Text(title, style: const TextStyle(color: _accent, fontSize: 16, fontWeight: FontWeight.w800)),
      const SizedBox(height: 3),
      Text(subtitle, style: const TextStyle(color: _muted, fontSize: 11)),
    ]),
  );

  Widget _group(List<Widget> children) => ClipRRect(
    borderRadius: BorderRadius.circular(13),
    child: BackdropFilter(
      filter: ImageFilter.blur(sigmaX: 14, sigmaY: 14),
      child: Container(
        decoration: BoxDecoration(
          color: _surface.withValues(alpha: .88),
          borderRadius: BorderRadius.circular(13),
          border: const Border.fromBorderSide(
            BorderSide(color: _border, width: .7),
          ),
        ),
        // ListTile paints ink and selected states on its nearest Material.
        // Keep that Material inside the decorated glass surface so the
        // translucent background cannot cover ripple feedback.
        child: Material(
          type: MaterialType.transparency,
          child: Column(mainAxisSize: MainAxisSize.min, children: children),
        ),
      ),
    ),
  );

  Future<void> _confirmClearDiagnostics(BuildContext context) async {
    final clear = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('Borrar diagnóstico'),
        content: const Text('Se eliminarán los eventos técnicos guardados en este dispositivo. Tu música, favoritos y listas no cambiarán.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(dialogContext, false), child: const Text('Cancelar')),
          FilledButton(onPressed: () => Navigator.pop(dialogContext, true), child: const Text('Borrar')),
        ],
      ),
    );
    if (clear == true) {
      onClearDiagnostics();
      if (context.mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('Historial de diagnóstico borrado')),
        );
      }
    }
  }
}

class _LeadingIcon extends StatelessWidget {
  const _LeadingIcon(this.icon);
  final IconData icon;
  @override
  Widget build(BuildContext context) => Container(
    width: 37, height: 37,
    decoration: BoxDecoration(
      color: const Color(0xFF282431),
      borderRadius: BorderRadius.circular(10),
    ),
    alignment: Alignment.center,
    child: Icon(icon, color: SettingsScreen._accent, size: 19),
  );
}

class _Hairline extends StatelessWidget {
  const _Hairline();
  @override
  Widget build(BuildContext context) => const Divider(height: 1, indent: 64, endIndent: 14, color: SettingsScreen._border);
}
