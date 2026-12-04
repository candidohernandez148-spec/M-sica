import 'package:flutter_test/flutter_test.dart';
import 'package:musica/src/music_app.dart';

void main() {
  testWidgets('Música muestra navegación principal', (tester) async {
    await tester.pumpWidget(const MusicaApp());
    await tester.pump();
    expect(find.text('MÚSICA'), findsOneWidget);
    expect(find.text('Inicio'), findsOneWidget);
    expect(find.text('Biblioteca'), findsOneWidget);
  });
}
