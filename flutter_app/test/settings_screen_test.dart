import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:musica/src/screens/settings_screen.dart';

void main() {
  testWidgets('Ajustes muestra categorías y conecta los controles de reproducción', (tester) async {
    var folderRequests = 0;
    var rescans = 0;
    bool? shuffle;
    int? repeat;
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: SettingsScreen(
      hasFolder: true,
      onChooseFolder: () => folderRequests++,
      onRescan: () => rescans++,
      onCopyDiagnostics: () async {},
      onClearDiagnostics: () {},
      shuffleEnabled: false,
      repeatMode: 0,
      onShuffleChanged: (value) => shuffle = value,
      onRepeatChanged: (value) => repeat = value,
    ))));

    expect(find.text('Ajustes'), findsOneWidget);
    expect(find.text('Biblioteca'), findsOneWidget);
    expect(find.text('Reproducción'), findsOneWidget);
    expect(find.text('Formatos de audio'), findsOneWidget);
    expect(find.text('Privacidad'), findsOneWidget);
    expect(find.text('Diagnóstico'), findsOneWidget);

    await tester.scrollUntilVisible(find.text('Carpeta de música'), 280);
    await tester.tap(find.text('Carpeta de música'));
    expect(folderRequests, 1);
    await tester.scrollUntilVisible(find.text('Buscar canciones nuevas'), 280);
    await tester.tap(find.text('Buscar canciones nuevas'));
    expect(rescans, 1);

    await tester.scrollUntilVisible(find.byType(Switch).first, 280);
    await tester.tap(find.byType(Switch).first);
    expect(shuffle, isTrue);
    await tester.scrollUntilVisible(find.byTooltip('Cola'), 280);
    await tester.tap(find.byTooltip('Cola'));
    expect(repeat, 2);
  });

  testWidgets('Borrar diagnóstico solicita confirmación antes de eliminar', (tester) async {
    var cleared = 0;
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: SettingsScreen(
      hasFolder: false,
      onChooseFolder: () {},
      onRescan: () {},
      onCopyDiagnostics: () async {},
      onClearDiagnostics: () => cleared++,
      shuffleEnabled: false,
      repeatMode: 0,
      onShuffleChanged: (_) {},
      onRepeatChanged: (_) {},
    ))));

    await tester.scrollUntilVisible(find.text('Borrar historial de diagnóstico'), 280);
    await tester.tap(find.text('Borrar historial de diagnóstico'));
    await tester.pumpAndSettle();
    expect(cleared, 0);
    expect(find.text('Borrar diagnóstico'), findsOneWidget);

    await tester.tap(find.widgetWithText(FilledButton, 'Borrar'));
    await tester.pumpAndSettle();
    expect(cleared, 1);
  });
}
