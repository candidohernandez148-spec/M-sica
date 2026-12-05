import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:musica/src/models/track.dart';
import 'package:musica/src/screens/search_screen.dart';

void main() {

  testWidgets('La búsqueda agrupa la escritura rápida y cancela consultas obsoletas',
      (tester) async {
    final queries = <String>[];
    final result = Completer<List<MusicTrack>>();
    await tester.pumpWidget(MaterialApp(
      home: Scaffold(
        body: SearchScreen(
          tracks: const [],
          onPlay: (_) {},
          onSearchTracks: (query) {
            queries.add(query);
            return result.future;
          },
          onLoadArtwork: (_) async => null,
        ),
      ),
    ));

    await tester.enterText(find.byType(TextField), 'f');
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 180));
    await tester.enterText(find.byType(TextField), 'flac');
    await tester.pump();
    expect(queries, isEmpty);

    await tester.pump(const Duration(milliseconds: 249));
    expect(queries, isEmpty);
    await tester.pump(const Duration(milliseconds: 1));
    expect(queries, ['flac']);

    result.complete(const [
      MusicTrack(uri: 'content://music/flac', title: 'FLAC local'),
    ]);
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 20));
    expect(find.text('FLAC local'), findsOneWidget);
  });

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
