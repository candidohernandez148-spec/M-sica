import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:musica/src/models/track.dart';
import 'package:musica/src/screens/search_screen.dart';

void main() {
  testWidgets('La animación de carga de búsqueda permanece activa hasta recibir resultados',
      (tester) async {
    final completer = Completer<List<MusicTrack>>();
    await tester.pumpWidget(MaterialApp(
      home: Scaffold(
        body: SearchScreen(
          tracks: const [],
          onPlay: (_) {},
          onSearchTracks: (_) => completer.future,
          onLoadArtwork: (_) async => null,
        ),
      ),
    ));

    await tester.enterText(find.byType(TextField), 'espera');
    await tester.pump();
    expect(find.byType(CircularProgressIndicator), findsOneWidget);

    // Avanzar frames concretos: nunca esperar a que una animación continua
    // llegue a un estado "settled".
    await tester.pump(const Duration(milliseconds: 100));
    expect(find.byType(CircularProgressIndicator), findsOneWidget);
    await tester.pump(const Duration(milliseconds: 250));
    expect(find.byType(CircularProgressIndicator), findsOneWidget);

    completer.complete(const [
      MusicTrack(uri: 'content://music/loaded', title: 'Resultado listo'),
    ]);
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 50));
    expect(find.text('Resultado listo'), findsOneWidget);
    expect(find.byType(CircularProgressIndicator), findsNothing);
  });
}
