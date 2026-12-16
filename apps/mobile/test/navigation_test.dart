import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:kipegg/main.dart';

void main() {
  for (final size in [const Size(320, 568), const Size(390, 844)]) {
    testWidgets('Jornada a un toque y borrador al volver en $size', (
      tester,
    ) async {
      tester.view.devicePixelRatio = 1;
      tester.view.physicalSize = size;
      addTearDown(tester.view.reset);
      await tester.pumpWidget(const KipEggApp());
      await tester.tap(find.text('Jornada'));
      await tester.pumpAndSettle();
      expect(find.text('Lote'), findsOneWidget);
      expect(find.text('LOT-A1'), findsOneWidget);
      await tester.enterText(find.byType(TextField).first, '410');
      await tester.enterText(find.byType(TextField).at(1), '42.50');
      tester.view.viewInsets = const FakeViewPadding(bottom: 240);
      await tester.pumpAndSettle();
      final mortality = find.byKey(const ValueKey('mortality'));
      await tester.ensureVisible(mortality);
      await tester.enterText(mortality, '1');
      final save = find.text('Guardar borrador');
      await tester.ensureVisible(save);
      await tester.pumpAndSettle();
      await tester.tap(save);
      tester.view.resetViewInsets();
      await tester.pumpAndSettle();
      expect(find.text('Resumen de tu granja'), findsOneWidget);
      await tester.tap(find.text('Más'));
      await tester.pumpAndSettle();
      expect(find.text('Cambiar de granja'), findsOneWidget);
      await tester.tap(find.text('Jornada'));
      await tester.pumpAndSettle();
      for (final value in ['410', '42.50', '1']) {
        expect(find.text(value), findsOneWidget);
      }
      await tester.binding.handlePopRoute();
      await tester.pumpAndSettle();
      expect(find.text('Resumen de tu granja'), findsOneWidget);
    });
  }
}
