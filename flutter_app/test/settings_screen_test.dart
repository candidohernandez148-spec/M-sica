import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:musica/src/screens/settings_screen.dart';

Future<void> scrollToVisible(WidgetTester tester, Finder target) async {
  var attempts = 0;
  while (target.evaluate().isEmpty && attempts < 40) {
    await tester.drag(find.byType(ListView), const Offset(0, -280));
    await tester.pumpAndSettle();
    attempts++;
  }
  expect(target, findsOneWidget);
  await tester.ensureVisible(target);
  await tester.pumpAndSettle();
}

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
    for (final section in ['Biblioteca', 'Reproducción', 'Formatos de audio', 'Privacidad', 'Diagnóstico']) {
      await scrollToVisible(tester, find.text(section));
    }

    await tester.drag(find.byType(ListView), const Offset(0, 10000));
    await tester.pumpAndSettle();
    await scrollToVisible(tester, find.text('Carpeta de música'));
    await tester.tap(find.text('Carpeta de música'));
    expect(folderRequests, 1);
    await scrollToVisible(tester, find.text('Buscar canciones nuevas'));
    await tester.tap(find.text('Buscar canciones nuevas'));
    expect(rescans, 1);

    await scrollToVisible(tester, find.byType(Switch).first);
    await tester.tap(find.byType(Switch).first);
    expect(shuffle, isTrue);
    await scrollToVisible(tester, find.byTooltip('Cola'));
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

    final clearButton = find.text('Borrar historial de diagnóstico');
    await scrollToVisible(tester, clearButton);
    await tester.tap(clearButton);
    await tester.pumpAndSettle();
    expect(cleared, 0);
    expect(find.text('Borrar diagnóstico'), findsOneWidget);

    await tester.tap(find.widgetWithText(FilledButton, 'Borrar'));
    await tester.pumpAndSettle();
    expect(cleared, 1);
  });
}
