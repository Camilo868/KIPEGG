import 'dart:convert';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:uuid/uuid.dart';

import 'api.dart';

const grades = ['A', 'AA', 'AAA', 'B', 'C', 'JUMBO', 'UNCLASSIFIED'];

typedef Submission = ({String key, String body});

class Draft {
  Draft({this.lotId, this.storageKey});

  static const storage = FlutterSecureStorage();
  final String? storageKey;
  String? lotId;
  final values = <String, String>{};
  final errors = <String, String>{};
  Submission? pending;
  String? message;
  Confirmation? confirmation;

  static Future<Draft> restore(
    FarmApi api,
    String farmId,
    List<Lot> lots,
  ) async {
    final scope = jsonEncode([api.base.toString(), api.userId, farmId]);
    final key = 'journal.v1.${base64Url.encode(utf8.encode(scope))}';
    final draft = Draft(
      storageKey: key,
      lotId: lots.length == 1 ? lots.single.id : null,
    );
    try {
      final stored = await storage.read(key: key);
      if (stored == null) return draft;
      final data = jsonDecode(stored) as Json;
      draft.lotId = data['lotId'] as String?;
      draft.values.addAll(Map<String, String>.from(data['values']));
      if (data['pending'] != null) {
        final request = data['pending'] as Json;
        draft.pending = (
          key: request['key'] as String,
          body: request['body'] as String,
        );
        draft.message =
            'Hay un envío sin confirmar. Reintenta para consultar el resultado.';
      } else {
        draft.message = 'Borrador recuperado en este dispositivo.';
      }
      return draft;
    } catch (_) {
      throw const ApiFailure(
        'DRAFT_READ',
        'No se pudo recuperar el borrador. Reintenta para evitar sobrescribirlo.',
      );
    }
  }

  Future<void> save() async {
    if (storageKey == null) return;
    await storage.write(
      key: storageKey!,
      value: jsonEncode({
        'lotId': lotId,
        'values': values,
        if (pending case final request?)
          'pending': {'body': request.body, 'key': request.key},
      }),
    );
  }

  Future<void> clear() async {
    if (storageKey != null) await storage.delete(key: storageKey!);
    pending = null;
    values.clear();
    errors.clear();
    message = null;
  }

  // Only check transport types here. The API owns production and population rules.
  Submission? prepare(List<Lot> lots) {
    if (pending != null) return pending;
    errors.clear();
    if (!lots.any((l) => l.id == lotId)) {
      errors['lotId'] = 'Elige un lote activo.';
    }
    if (values['recordDate'] == null) {
      errors['recordDate'] = 'Elige la fecha de la jornada.';
    }
    final feed = (values['feedKg'] ?? '').trim().replaceAll(',', '.');
    final match = RegExp(r'^(\d+)(?:\.(\d{1,2}))?$').firstMatch(feed);
    if (match == null) errors['feedKg'] = 'Usa hasta dos decimales.';
    int? integer(String field) {
      final raw = (values[field] ?? '').trim();
      final n = int.tryParse(raw, radix: 10);
      if (n == null || !RegExp(r'^\d+$').hasMatch(raw)) {
        errors[field] = 'Escribe un número entero.';
      }
      return n;
    }

    final lines = <Json>[];
    for (final grade in grades) {
      if ((values[grade] ?? '').trim().isEmpty) continue;
      final quantity = integer(grade);
      if (quantity != null && quantity > 0) {
        lines.add({'grade': grade, 'quantity': quantity});
      }
    }
    final counts = {
      for (final field in ['eggsTotal', 'crackedEggs', 'mortality'])
        field: integer(field),
    };
    if (errors.isNotEmpty || match == null) return null;
    final whole = match[1]!.replaceFirst(RegExp(r'^0+(?=\d)'), '');
    final fraction = (match[2] ?? '').padRight(2, '0');
    final notes = (values['notes'] ?? '').trim();
    final body = jsonEncode({
      'recordDate': values['recordDate'],
      'feedKg': '$whole.$fraction',
      ...counts,
      'grades': lines,
      if (notes.isNotEmpty) 'notes': notes,
    });
    return (key: const Uuid().v4(), body: body);
  }

  void rejected(ApiFailure failure, Submission request) {
    final lines = (jsonDecode(request.body) as Json)['grades'] as List;
    errors.clear();
    for (final error in failure.fields) {
      final match = RegExp(r'^grades\[(\d+)\]').firstMatch(error.field);
      String field = error.field;
      if (match != null) {
        final index = int.tryParse(match[1]!);
        field = index != null && index < lines.length
            ? lines[index]['grade'] as String
            : 'grades';
      }
      errors[field] = error.message;
    }
    message = switch (failure.code) {
      'DAILY_RECORD_EXISTS' =>
        'Ya hay una jornada para este lote y fecha. Revisa el registro antes de continuar.',
      'IDEMPOTENCY_KEY_REUSED' =>
        'La clave pertenece a otro envío. Revisa la jornada antes de volver a enviar.',
      'LOT_CLOSED' => 'El lote está cerrado. Revisa la selección de lote.',
      _ => failure.message,
    };
    if (failure.code == 'LOT_CLOSED') errors['lotId'] = message!;
    if (failure.status == 422 ||
        failure.status == 400 ||
        failure.status == 409) {
      pending = null;
    }
  }
}
