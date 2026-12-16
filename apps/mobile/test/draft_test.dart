import 'dart:convert';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:kipegg/api.dart';
import 'package:kipegg/draft.dart';

import 'fixtures.dart';

const lots = [(id: 'lot-a', code: 'LOT-A1', currentBirds: 500)];

void main() {
  setUp(() => FlutterSecureStorage.setMockInitialValues({}));

  test('exige lote activo y fecha, no redondea entradas inválidas', () {
    final draft = Draft(lotId: 'inactivo');
    draft.values.addAll({
      'feedKg': '42.505',
      'eggsTotal': '410.7',
      'crackedEggs': '7',
      'mortality': '1',
    });
    expect(draft.prepare(lots), isNull);
    expect(
      draft.errors.keys,
      containsAll(['lotId', 'recordDate', 'feedKg', 'eggsTotal']),
    );
  });

  test(
    'formatea alimento sin perder decimales y omite notas y grados vacíos',
    () {
      final draft = Draft(lotId: 'lot-a');
      draft.values.addAll({
        'recordDate': '2026-12-14',
        'feedKg': '00042,05',
        'eggsTotal': '0',
        'crackedEggs': '0',
        'mortality': '0',
        'A': '0',
        'notes': '  ',
      });
      final result = jsonDecode(draft.prepare(lots)!.body);
      expect(result['feedKg'], '42.05');
      expect(result['grades'], isEmpty);
      expect(result.containsKey('notes'), isFalse);
    },
  );

  test(
    'la copia solo se recupera con el usuario y granja originales',
    () async {
      String user = 'operador';
      final api = apiWith((_) async => response({...session, 'userId': user}));
      addTearDown(api.close);
      await api.login('operador', 'ejemplo');
      final draft = await Draft.restore(api, farmId, lots);
      draft.values['notes'] = 'Turno mañana';
      await draft.save();
      expect((await Draft.restore(api, 'otra', lots)).values, isEmpty);
      user = 'otro';
      await api.login('otro', 'ejemplo');
      expect((await Draft.restore(api, farmId, lots)).values, isEmpty);
      user = 'operador';
      await api.login('operador', 'ejemplo');
      expect(
        (await Draft.restore(api, farmId, lots)).values['notes'],
        'Turno mañana',
      );
    },
  );

  test(
    'no toma una respuesta incompleta o de otro lote como confirmación',
    () async {
      for (final reply in [
        response({'id': 'a', 'lotId': 'lot-a', 'goodEggs': 1}),
        response({'id': 'b', 'lotId': 'otro', 'goodEggs': 1}, 201),
        response({}, 201),
      ]) {
        final api = apiWith(
          (req) async =>
              req.url.path.endsWith('login') ? response(session) : reply,
        );
        addTearDown(api.close);
        await api.login('operador', 'ejemplo');
        await expectLater(
          api.createDailyRecord(farmId, 'lot-a', key: 'test', body: '{}'),
          throwsA(
            isA<ApiFailure>().having((e) => e.code, 'code', 'INVALID_RESPONSE'),
          ),
        );
      }
    },
  );
}
