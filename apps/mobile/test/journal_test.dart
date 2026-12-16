import 'dart:async';
import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:kipegg/main.dart';

import 'fixtures.dart';

const recordId = '77777777-7777-4777-8777-777777777777';

http.Response confirmed(http.Request request) => response({
  ...jsonDecode(utf8.decode(request.bodyBytes)) as Map<String, dynamic>,
  'id': recordId,
  'goodEggs': 403,
  'lotId': lot['id'],
  'createdBy': session['userId'],
  'createdAt': '2026-12-14T13:00:00Z',
}, 201);

Future<void> press(WidgetTester tester, String label) async {
  final target = find.text(label).last;
  await tester.ensureVisible(target);
  await tester.pumpAndSettle();
  await tester.tap(target);
  await tester.pumpAndSettle();
}

Future<void> openJournal(
  WidgetTester tester,
  Future<http.Response> Function(http.Request) post,
) async {
  final api = apiWith(
    (request) async => switch (request.url.pathSegments.last) {
      'login' => response(session),
      'farms' => page([farm]),
      'lots' => page([lot]),
      'daily-records' => post(request),
      _ => throw StateError('Ruta inesperada'),
    },
  );
  addTearDown(api.close);
  await tester.pumpWidget(KipEggApp(key: UniqueKey(), api: api));
  await tester.enterText(find.byType(TextField).first, 'operador');
  await tester.enterText(find.byType(TextField).last, 'ejemplo');
  await press(tester, 'Ingresar');
  await press(tester, 'Jornada');
}

Future<void> fill(WidgetTester tester) async {
  final date = find.byKey(const ValueKey('recordDate'));
  await tester.ensureVisible(date);
  await tester.pumpAndSettle();
  await tester.tap(date);
  await tester.pumpAndSettle();
  await press(tester, 'Aceptar');
  for (final e in {
    'eggsTotal': '410',
    'crackedEggs': '7',
    'mortality': '1',
    'feedKg': '42,5',
    'A': '120',
    'AA': '180',
    'AAA': '103',
    'notes': 'Galpón norte',
  }.entries) {
    final target = find.byKey(ValueKey(e.key));
    await tester.ensureVisible(target);
    await tester.enterText(target, e.value);
  }
  await tester.pumpAndSettle();
}

void main() {
  setUp(() => FlutterSecureStorage.setMockInitialValues({}));

  testWidgets('sin copia local nunca se intenta el POST', (tester) async {
    FlutterSecureStorage.setMockInitialValues(const <String, String>{});
    var attempts = 0;
    await openJournal(tester, (request) async {
      attempts++;
      return confirmed(request);
    });
    await fill(tester);
    await press(tester, 'Enviar jornada');
    expect(attempts, 0);
    expect(find.textContaining('No se envió la jornada'), findsOneWidget);
    expect(find.text('410'), findsOneWidget);
  });

  testWidgets('409 informa del duplicado y conserva la jornada', (
    tester,
  ) async {
    await openJournal(
      tester,
      (_) async => response({
        'code': 'DAILY_RECORD_EXISTS',
        'message': 'Duplicado',
        'traceId': 't2',
      }, 409),
    );
    await fill(tester);
    await press(tester, 'Enviar jornada');
    expect(find.textContaining('Ya hay una jornada'), findsOneWidget);
    expect(find.text('410'), findsOneWidget);
    expect(find.text('Jornada confirmada'), findsNothing);
    expect(await const FlutterSecureStorage().readAll(), isNotEmpty);
  });

  testWidgets('401 pide acceso antes de recuperar el mismo envío', (
    tester,
  ) async {
    final sent = <http.Request>[];
    Future<http.Response> post(http.Request request) async {
      sent.add(request);
      if (sent.length == 1) {
        return response({
          'code': 'UNAUTHENTICATED',
          'message': 'Sesión vencida',
          'traceId': 't3',
        }, 401);
      }
      return confirmed(request);
    }

    await openJournal(tester, post);
    await fill(tester);
    await press(tester, 'Enviar jornada');
    expect(find.text('Iniciar sesión'), findsOneWidget);
    await openJournal(tester, post);
    await press(tester, 'Reintentar envío');
    expect(
      sent.last.headers['Idempotency-Key'],
      sent.first.headers['Idempotency-Key'],
    );
    expect(find.text(recordId), findsOneWidget);
  });

  testWidgets(
    'guarda una jornada parcial en pantalla pequeña y recupera al reabrir',
    (tester) async {
      tester.view.devicePixelRatio = 1;
      tester.view.physicalSize = const Size(320, 568);
      addTearDown(tester.view.reset);
      Future<http.Response> unexpected(http.Request _) async =>
          throw StateError('No debe enviar');
      await openJournal(tester, unexpected);
      tester.view.viewInsets = const FakeViewPadding(bottom: 240);
      final field = find.byKey(const ValueKey('notes'));
      await tester.ensureVisible(field);
      await tester.enterText(field, 'Turno de tarde');
      await tester.pumpAndSettle();
      await press(tester, 'Guardar borrador');
      tester.view.resetViewInsets();
      await openJournal(tester, unexpected);
      expect(find.text('Turno de tarde'), findsOneWidget);
      expect(find.textContaining('Borrador recuperado'), findsOneWidget);
    },
  );

  testWidgets('envía el ejemplo una vez y muestra el ID confirmado', (
    tester,
  ) async {
    final pending = Completer<http.Response>();
    final sent = <http.Request>[];
    await openJournal(tester, (request) async {
      sent.add(request);
      return pending.future;
    });
    await press(tester, 'Enviar jornada');
    expect(find.text('Elige la fecha de la jornada.'), findsOneWidget);
    expect(sent, isEmpty);
    await fill(tester);
    final submit = find.text('Enviar jornada');
    await tester.tap(submit);
    await tester.tap(submit);
    await tester.pump();
    expect(sent, hasLength(1));
    final request = sent.single;
    expect(
      request.url.path,
      '/api/v1/farms/$farmId/lots/${lot['id']}/daily-records',
    );
    expect(request.headers['Authorization'], 'Bearer test-token');
    expect(
      request.headers['Idempotency-Key'],
      matches(RegExp(r'^[a-f0-9-]{36}$')),
    );
    expect(request.method, 'POST');
    final body = jsonDecode(utf8.decode(request.bodyBytes));
    expect(body['feedKg'], '42.50');
    expect(body['notes'], 'Galpón norte');
    expect(body['recordDate'], matches(RegExp(r'^\d{4}-\d{2}-\d{2}$')));
    expect(body['grades'], [
      {'grade': 'A', 'quantity': 120},
      {'grade': 'AA', 'quantity': 180},
      {'grade': 'AAA', 'quantity': 103},
    ]);
    expect(body['eggsTotal'], 410);
    expect(body['crackedEggs'], 7);
    expect(body['mortality'], 1);
    pending.complete(confirmed(request));
    await tester.pumpAndSettle();
    expect(find.text(recordId), findsOneWidget);
    expect(find.textContaining('403'), findsOneWidget);
    expect(await const FlutterSecureStorage().readAll(), isEmpty);
    await press(tester, 'Volver a Inicio');
    expect(find.text('Resumen de tu granja'), findsOneWidget);
    await press(tester, 'Jornada');
    expect(find.text('410'), findsNothing);
    expect(find.text('Enviar jornada'), findsOneWidget);
  });

  testWidgets(
    'recupera la solicitud sin respuesta con el mismo UUID tras reiniciar',
    (tester) async {
      final sent = <http.Request>[];
      Future<http.Response> post(http.Request request) async {
        sent.add(request);
        if (sent.length == 1) throw http.ClientException('corte de red');
        return confirmed(request);
      }

      await openJournal(tester, post);
      await fill(tester);
      await press(tester, 'Enviar jornada');
      expect(find.textContaining('Sin conexión'), findsOneWidget);
      final saved = await const FlutterSecureStorage().readAll();
      expect(saved.values.single, isNot(contains('test-token')));
      await openJournal(tester, post);
      expect(find.text('410'), findsOneWidget);
      await press(tester, 'Reintentar envío');
      expect(sent, hasLength(2));
      expect(sent.last.bodyBytes, sent.first.bodyBytes);
      expect(
        sent.last.headers['Idempotency-Key'],
        sent.first.headers['Idempotency-Key'],
      );
      expect(find.text(recordId), findsOneWidget);
    },
  );

  testWidgets('422 conserva los campos y permite corregir la clasificación', (
    tester,
  ) async {
    final sent = <http.Request>[];
    await openJournal(tester, (request) async {
      sent.add(request);
      if (sent.length == 1) {
        return response({
          'message': 'Corrige los valores',
          'code': 'VALIDATION_ERROR',
          'traceId': 't1',
          'fields': [
            {'field': 'grades[1].quantity', 'message': 'Revisa AA'},
            {'field': 'mortality', 'message': 'Revisa las bajas'},
          ],
        }, 422);
      }
      return confirmed(request);
    });
    await fill(tester);
    await press(tester, 'Enviar jornada');
    expect(find.text('Revisa las bajas'), findsOneWidget);
    expect(find.text('Revisa AA'), findsOneWidget);
    expect(find.text('410'), findsOneWidget);
    await tester.enterText(find.byKey(const ValueKey('AA')), '179');
    await press(tester, 'Enviar jornada');
    expect(
      sent.first.headers['Idempotency-Key'],
      isNot(sent.last.headers['Idempotency-Key']),
    );
    expect(find.text(recordId), findsOneWidget);
  });
}
