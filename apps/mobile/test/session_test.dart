import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:kipegg/api.dart';
import 'package:kipegg/main.dart';

import 'fixtures.dart';

Future<void> tap(WidgetTester tester, String label) async {
  await tester.tap(find.text(label));
  await tester.pumpAndSettle();
}

Future<void> login(WidgetTester tester, FarmApi api) async {
  addTearDown(api.close);
  await tester.pumpWidget(KipEggApp(api: api));
  await tester.enterText(find.byType(TextField).first, 'operador');
  await tester.enterText(find.byType(TextField).last, 'ejemplo');
  await tester.tap(find.text('Ingresar'));
  await tester.pump();
}

void main() {
  setUp(() => FlutterSecureStorage.setMockInitialValues({}));
  testWidgets('si el lote deja de estar activo no se reasigna el borrador', (
    tester,
  ) async {
    var visits = 0;
    final otherLot = {
      ...lot,
      'id': '33333333-3333-4333-8333-333333333302',
      'code': 'LOT-A2',
    };
    final api = apiWith(
      (request) async => switch (request.url.pathSegments.last) {
        'login' => response(session),
        'farms' => page([farm]),
        _ => page([if (++visits == 1) lot, otherLot]),
      },
    );
    await login(tester, api);
    await tester.pumpAndSettle();
    await tap(tester, 'Jornada');
    await tester.tap(find.byType(DropdownButtonFormField<String>));
    await tester.pumpAndSettle();
    await tester.tap(find.text('LOT-A1').last);
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField).first, '410');
    await tap(tester, 'Más');
    await tap(tester, 'Cambiar de granja');
    await tap(tester, 'Granja La Esperanza');
    await tap(tester, 'Jornada');
    expect(find.textContaining('El lote anterior'), findsOneWidget);
    expect(find.text('410'), findsOneWidget);
    expect(
      tester
          .widget<DropdownButtonFormField<String>>(
            find.byType(DropdownButtonFormField<String>),
          )
          .initialValue,
      isNull,
    );
  });

  testWidgets(
    'carga, pierde la red y recupera los lotes al reintentar una vez',
    (tester) async {
      final pending = Completer<http.Response>();
      var attempts = 0;
      final api = apiWith((request) async {
        switch (request.url.pathSegments.last) {
          case 'login':
            return pending.future;
          case 'farms':
            return page([farm]);
          default:
            if (++attempts == 1) throw http.ClientException('sin red');
            return page([lot]);
        }
      });
      await login(tester, api);
      expect(find.byType(LinearProgressIndicator), findsOneWidget);
      pending.complete(response(session));
      await tester.pumpAndSettle();
      expect(find.textContaining('Sin conexión'), findsOneWidget);
      await tap(tester, 'Reintentar');
      expect(attempts, 2);
      expect(find.text('Granja La Esperanza'), findsOneWidget);
      expect(find.text('500 aves'), findsOneWidget);
      await tap(tester, 'Registrar jornada');
      expect(find.text('LOT-A1'), findsOneWidget);
      await tap(tester, 'Más');
      await tap(tester, 'Cerrar sesión');
      expect(find.text('Iniciar sesión'), findsOneWidget);
      await expectLater(api.farms(), throwsA(isA<ApiFailure>()));
    },
  );

  for (final (status, message) in [
    (401, 'Tu sesión venció'),
    (403, 'No tienes permiso'),
    (404, 'ya no está disponible'),
  ]) {
    testWidgets('distingue HTTP $status al abrir la granja', (tester) async {
      final api = apiWith(
        (request) async => switch (request.url.pathSegments.last) {
          'login' => response(session),
          'farms' => page([farm]),
          _ => response({
            'code': {
              401: 'UNAUTHENTICATED',
              403: 'FORBIDDEN',
              404: 'NOT_FOUND',
            }[status],
            'message': 'Error',
            'traceId': 't2',
          }, status),
        },
      );
      await login(tester, api);
      await tester.pumpAndSettle();
      expect(find.textContaining(message), findsOneWidget);
      expect(find.text('Registrar jornada'), findsNothing);
      if (status == 401) {
        expect(find.text('Iniciar sesión'), findsOneWidget);
        await expectLater(
          api.farms(),
          throwsA(isA<ApiFailure>().having((e) => e.status, 'status', 401)),
        );
      } else {
        await tap(tester, 'Cambiar de granja');
        expect(find.text('Elige una granja'), findsOneWidget);
      }
    });
  }

  testWidgets('sin granjas y sin lotes permite actualizar', (tester) async {
    var farms = 0;
    final api = apiWith(
      (request) async => switch (request.url.pathSegments.last) {
        'login' => response(session),
        'farms' => page(++farms == 1 ? [] : [farm]),
        _ => page([]),
      },
    );
    await login(tester, api);
    await tester.pumpAndSettle();
    expect(find.text('No hay granjas disponibles.'), findsOneWidget);
    await tap(tester, 'Actualizar');
    expect(find.textContaining('No hay lotes activos'), findsOneWidget);
    expect(find.text('Actualizar'), findsOneWidget);
  });

  testWidgets(
    'la granja seleccionada determina los lotes y aísla los borradores',
    (tester) async {
      const other = '22222222-2222-4222-8222-222222222222';
      final api = apiWith(
        (request) async => switch (request.url.path) {
          '/api/v1/auth/login' => response(session),
          '/api/v1/farms' => page([
            farm,
            {...farm, 'id': other, 'name': 'El Roble'},
          ]),
          '/api/v1/farms/$farmId/lots' => page([lot]),
          '/api/v1/farms/$other/lots' => page([
            {...lot, 'farmId': other, 'code': 'LOT-B1'},
          ]),
          _ => throw StateError('Ruta inesperada'),
        },
      );
      await login(tester, api);
      await tester.pumpAndSettle();
      await tap(tester, 'Granja La Esperanza');
      await tap(tester, 'Jornada');
      await tester.enterText(find.byType(TextField).first, '410');
      await tap(tester, 'Más');
      await tap(tester, 'Cambiar de granja');
      await tap(tester, 'El Roble');
      await tap(tester, 'Jornada');
      expect(find.text('LOT-B1'), findsOneWidget);
      expect(find.text('410'), findsNothing);
      await tap(tester, 'Más');
      await tap(tester, 'Cambiar de granja');
      await tap(tester, 'Granja La Esperanza');
      await tap(tester, 'Jornada');
      expect(find.text('410'), findsOneWidget);
    },
  );
}
