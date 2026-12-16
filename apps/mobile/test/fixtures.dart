import 'dart:convert';

import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:kipegg/api.dart';

const farmId = '11111111-1111-4111-8111-111111111111';
const farm = {
  'id': farmId,
  'name': 'Granja La Esperanza',
  'role': 'OPERATOR',
  'timezone': 'America/Bogota',
  'currency': 'COP',
  'unitsPerCarton': 30,
  'createdAt': '2026-12-14T15:00:00Z',
};
const lot = {
  'id': '33333333-3333-4333-8333-333333333301',
  'farmId': farmId,
  'code': 'LOT-A1',
  'currentBirds': 500,
  'initialBirds': 500,
  'status': 'ACTIVE',
  'entryDate': '2026-12-14',
  'closedAt': null,
  'closeReason': null,
};
const session = {
  'tokenType': 'Bearer',
  'accessToken': 'test-token',
  'expiresIn': 3600,
  'userId': 'aaaa1111-1111-4111-8111-111111111111',
  'username': 'operador',
};

http.Response response(Json data, [int status = 200]) => http.Response.bytes(
  utf8.encode(jsonEncode(data)),
  status,
  headers: {'content-type': 'application/json'},
);

http.Response page(List<Json> items, {String? next}) =>
    response({'items': items, 'nextCursor': next});

FarmApi apiWith(
  Future<http.Response> Function(http.Request) handle, {
  Duration timeout = const Duration(seconds: 5),
}) => FarmApi(
  Uri.parse('https://example.test/api/v1/'),
  client: MockClient(handle),
  timeout: timeout,
);
