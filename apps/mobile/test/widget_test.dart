import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:kipegg/main.dart';

void main() {
  testWidgets('muestra el resumen inicial de KipEgg', (
    WidgetTester tester,
  ) async {
    await tester.pumpWidget(const KipEggApp());
    expect(find.text('Resumen de tu granja'), findsOneWidget);
    expect(find.text('Registrar jornada'), findsOneWidget);
  });

  for (final size in [const Size(320, 568), const Size(390, 844)]) {
    testWidgets('abre la jornada y vuelve a Inicio en $size', (tester) async {
      tester.view.devicePixelRatio = 1;
      tester.view.physicalSize = size;
      addTearDown(tester.view.resetDevicePixelRatio);
      addTearDown(tester.view.resetPhysicalSize);

      await tester.pumpWidget(const KipEggApp());
      final open = find.text('Registrar jornada');
      await tester.scrollUntilVisible(
        open,
        150,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.tap(open);
      await tester.pumpAndSettle();

      expect(find.text('Lote'), findsOneWidget);
      expect(find.text('Huevos producidos'), findsOneWidget);
      expect(find.text('Guardar borrador').hitTestable(), findsOneWidget);

      await tester.binding.handlePopRoute();
      await tester.pumpAndSettle();
      expect(find.text('Guardar borrador'), findsNothing);
      expect(open.hitTestable(), findsOneWidget);
    });
  }
}
