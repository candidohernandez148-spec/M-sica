import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:musica/src/music_app.dart';

void main() {
  setUp(() => SharedPreferences.setMockInitialValues({}));
  testWidgets('Música muestra navegación principal', (tester) async {
    await tester.pumpWidget(const MusicaApp());
    await tester.pump(const Duration(milliseconds: 100));
    expect(find.text('MÚSICA'), findsOneWidget);
    expect(find.text('Inicio'), findsOneWidget);
    expect(find.text('Biblioteca'), findsOneWidget);
  });
}
