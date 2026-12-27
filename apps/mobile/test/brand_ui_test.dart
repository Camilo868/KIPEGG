import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:kipegg/main.dart';
import 'package:kipegg/theme.dart';

void main() {
  test('formatDisplayDate convierte ISO YYYY-MM-DD a DD/MM/AAAA', () {
    expect(formatDisplayDate('2026-12-27'), '27/12/2026');
    expect(formatDisplayDate('2024-02-29'), '29/02/2024');
    expect(formatDisplayDate(null), '');
    expect(formatDisplayDate(''), '');
    expect(formatDisplayDate('27/12/2026'), '27/12/2026');
  });

  test('kipEggTheme usa Inter local y borde de campos con contraste >= 3:1', () {
    final theme = kipEggTheme();
    expect(theme.textTheme.bodyMedium?.fontFamily, 'Inter');
    expect(
      theme.inputDecorationTheme.enabledBorder?.borderSide.color,
      KipEggColors.inputBorder,
    );
  });

  for (final size in [const Size(360, 640), const Size(375, 667)]) {
    testWidgets('LoginPage muestra el logo oficial sin overflow en $size', (
      tester,
    ) async {
      tester.view.devicePixelRatio = 1;
      tester.view.physicalSize = size;
      addTearDown(tester.view.reset);

      await tester.pumpWidget(
        MaterialApp(
          theme: kipEggTheme(),
          home: LoginPage(busy: false, error: null, onLogin: (_, _) {}),
        ),
      );

      final image = tester.widget<Image>(find.byType(Image).first);
      expect(
        (image.image as AssetImage).assetName,
        'assets/brand/logo-claro.png',
      );
      expect(tester.takeException(), isNull);
    });

    testWidgets('Workspace y Jornada no tienen overflow en $size', (
      tester,
    ) async {
      tester.view.devicePixelRatio = 1;
      tester.view.physicalSize = size;
      addTearDown(tester.view.reset);

      await tester.pumpWidget(const KipEggApp());
      expect(find.byType(KipEggBrandMark), findsOneWidget);
      expect(tester.takeException(), isNull);

      final open = find.text('Registrar jornada');
      await tester.ensureVisible(open);
      await tester.tap(open);
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('recordDate')), findsOneWidget);
      expect(tester.takeException(), isNull);
    });
  }
}
