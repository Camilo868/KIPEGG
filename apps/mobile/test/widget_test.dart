import 'package:flutter_test/flutter_test.dart';

import 'package:kipegg/main.dart';

void main() {
  testWidgets('muestra el resumen inicial de KipEgg', (WidgetTester tester) async {
    await tester.pumpWidget(const KipEggApp());
    expect(find.text('Resumen de tu granja'), findsOneWidget);
    expect(find.text('Registrar jornada'), findsOneWidget);
  });
}
