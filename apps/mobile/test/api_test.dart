import 'dart:async';
import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:kipegg/api.dart';

import 'fixtures.dart';

Matcher failsWith(String code) =>
    throwsA(isA<ApiFailure>().having((e) => e.code, 'code', code));

void main() {
  test('solo utiliza una base HTTPS sin credenciales ni parámetros', () {
    for (final value in [
      'http://example.test',
      'https://u:p@example.test',
      'https://example.test?key=value',
      '/api/v1',
    ]) {
      expect(FarmApi.validBase(Uri.parse(value)), isFalse);
    }
  });

  test(
    'login, paginación opaca, Bearer y consulta de lotes activos de la granja',
    () async {
      const cursor = 'a+b=&/ñ';
      final api = apiWith((request) async {
        if (request.method == 'POST') {
          expect(
            request.url.toString(),
            'https://example.test/api/v1/auth/login',
          );
          expect(request.headers.containsKey('Authorization'), isFalse);
          expect(jsonDecode(utf8.decode(request.bodyBytes)), {
            'username': 'operador',
            'password': 'ejemplo',
          });
          return response(session);
        }
        expect(request.headers['Authorization'], 'Bearer test-token');
        expect(request.method, 'GET');
        if (request.url.path == '/api/v1/farms') {
          if (!request.url.hasQuery) return page([farm], next: cursor);
          expect(request.url.queryParameters['cursor'], cursor);
          return page([
            {
              ...farm,
              'name': 'El Peñón',
              'id': '22222222-2222-4222-8222-222222222222',
            },
          ]);
        }
        expect(request.url.path, '/api/v1/farms/$farmId/lots');
        return page([
          lot,
          {
            ...lot,
            'status': 'CLOSED',
            'id': '33333333-3333-4333-8333-333333333302',
          },
        ]);
      });
      addTearDown(api.close);
      await api.login('operador', 'ejemplo');
      expect((await api.farms()).map((f) => f.name), [
        'Granja La Esperanza',
        'El Peñón',
      ]);
      final active = await api.activeLots(farmId);
      expect(active.single.code, 'LOT-A1');
      expect(active.single.currentBirds, 500);
      api.logout();
      await expectLater(api.farms(), failsWith('UNAUTHENTICATED'));
    },
  );

  test('error 422 conserva el campo, mensaje y traceId del contrato', () async {
    final api = apiWith(
      (_) async => response({
        'code': 'VALIDATION_ERROR',
        'message': 'Corrige los datos',
        'traceId': 't1',
        'fields': [
          {'field': 'eggsTotal', 'message': 'Valor inválido'},
        ],
      }, 422),
    );
    addTearDown(api.close);
    await expectLater(
      api.login('a', 'b'),
      throwsA(
        isA<ApiFailure>()
            .having((e) => e.status, 'status', 422)
            .having((e) => e.code, 'code', 'VALIDATION_ERROR')
            .having((e) => e.message, 'message', 'Corrige los datos')
            .having((e) => e.traceId, 'traceId', 't1')
            .having((e) => e.fields.single, 'field', (
              field: 'eggsTotal',
              message: 'Valor inválido',
            )),
      ),
    );
  });

  test('corta la espera de una respuesta pendiente', () async {
    final api = apiWith(
      (_) => Completer<http.Response>().future,
      timeout: const Duration(milliseconds: 20),
    );
    addTearDown(api.close);
    await expectLater(api.login('a', 'b'), failsWith('TIMEOUT'));
  });

  test('no acepta lotes ajenos ni cursores repetidos', () async {
    final api = apiWith(
      (request) async => switch (request.url.pathSegments.last) {
        'login' => response(session),
        'farms' => page([], next: 'repetido'),
        _ => page([
          {...lot, 'farmId': 'otra'},
        ]),
      },
    );
    addTearDown(api.close);
    await api.login('operador', 'ejemplo');
    await expectLater(api.farms(), failsWith('INVALID_RESPONSE'));
    await expectLater(api.activeLots(farmId), failsWith('INVALID_RESPONSE'));
  });

  test('cuerpo inválido en éxito y error HTTP sin JSON', () async {
    final api = apiWith((_) async => http.Response('sin JSON', 200));
    addTearDown(api.close);
    await expectLater(api.login('a', 'b'), failsWith('INVALID_RESPONSE'));
    final unavailable = apiWith(
      (_) async => http.Response('no disponible', 503),
    );
    addTearDown(unavailable.close);
    await expectLater(unavailable.login('a', 'b'), failsWith('HTTP_ERROR'));
  });
}
