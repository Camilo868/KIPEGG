import 'dart:async';
import 'dart:convert';

import 'package:http/http.dart' as http;

typedef Json = Map<String, dynamic>;
typedef Farm = ({String id, String name});
typedef Lot = ({String id, String code, int currentBirds});
typedef Confirmation = ({String id, int goodEggs});

class ApiFailure implements Exception {
  const ApiFailure(
    this.code,
    this.message, {
    this.status,
    this.traceId,
    this.fields = const [],
  });

  final String code;
  final String message;
  final int? status;
  final String? traceId;
  final List<({String field, String message})> fields;

  factory ApiFailure.response(int status, Json data) {
    final fields = data['fields'];
    return ApiFailure(
      data['code'] is String ? data['code'] : 'HTTP_ERROR',
      data['message'] is String
          ? data['message']
          : 'Error del servidor ($status).',
      status: status,
      traceId: data['traceId'] is String ? data['traceId'] : null,
      fields: [
        if (fields is List)
          for (final error in fields)
            if (error case {'field': String field, 'message': String message})
              (field: field, message: message),
      ],
    );
  }
}

const _invalid = ApiFailure(
  'INVALID_RESPONSE',
  'La respuesta de la API no es válida.',
);

class FarmApi {
  FarmApi(
    this.base, {
    http.Client? client,
    this.timeout = const Duration(seconds: 15),
  }) : _client = client ?? http.Client() {
    if (!validBase(base)) {
      throw ArgumentError('Se requiere una URL HTTPS de la API.');
    }
  }

  static bool validBase(Uri uri) =>
      uri.isScheme('https') &&
      uri.host.isNotEmpty &&
      uri.userInfo.isEmpty &&
      !uri.hasQuery &&
      !uri.hasFragment;

  final Uri base;
  final Duration timeout;
  final http.Client _client;
  String? _token;
  String? _userId;
  String get userId => _userId ?? (throw StateError('Sin sesión'));

  void logout() {
    _token = null;
    _userId = null;
  }

  void close() {
    logout();
    _client.close();
  }

  Future<void> login(String username, String password) async {
    logout();
    final data = await _request(
      ['auth', 'login'],
      body: jsonEncode({'username': username, 'password': password}),
      authenticated: false,
    );
    if (data
        case {
          'tokenType': 'Bearer',
          'accessToken': String token,
          'userId': String id,
        }
        when id.isNotEmpty &&
            token.isNotEmpty &&
            !token.contains(RegExp(r'\s'))) {
      _token = token;
      _userId = id;
    } else {
      throw _invalid;
    }
  }

  Future<Confirmation> createDailyRecord(
    String farmId,
    String lotId, {
    required String key,
    required String body,
  }) async {
    final data = await _request(
      ['farms', farmId, 'lots', lotId, 'daily-records'],
      body: body,
      idempotencyKey: key,
    );
    if (data case {
      'id': String id,
      'lotId': String lot,
      'goodEggs': int good,
    } when id.isNotEmpty && lot == lotId && good >= 0) {
      return (id: id, goodEggs: good);
    }
    throw _invalid;
  }

  Future<List<Farm>> farms() => _list(['farms'], (item) {
    if (item case {
      'id': String id,
      'name': String name,
    } when id.isNotEmpty && name.isNotEmpty) {
      return (id: id, name: name);
    }
    throw _invalid;
  });

  Future<List<Lot>> activeLots(String farmId) async {
    final seen = <String>{};
    final lots = await _list<Lot?>(['farms', farmId, 'lots'], (item) {
      if (item['farmId'] != farmId) throw _invalid;
      if (item['status'] == 'CLOSED') return null;
      if (item case {
        'status': 'ACTIVE',
        'id': String id,
        'code': String code,
        'currentBirds': int birds,
      } when id.isNotEmpty && code.isNotEmpty && seen.add(id)) {
        return (id: id, code: code, currentBirds: birds);
      }
      throw _invalid;
    });
    return lots.nonNulls.toList();
  }

  Future<List<T>> _list<T>(List<String> path, T Function(Json) read) async {
    final items = <T>[];
    final seen = <String>{};
    String? cursor;
    do {
      final page = await _request(path, cursor: cursor);
      if (page case {'items': List rows, 'nextCursor': String? next}) {
        for (final row in rows) {
          if (row is! Json) throw _invalid;
          items.add(read(row));
        }
        if (next != null && (next.isEmpty || !seen.add(next))) throw _invalid;
        cursor = next;
      } else {
        throw _invalid;
      }
    } while (cursor != null);
    return items;
  }

  Future<Json> _request(
    List<String> path, {
    String? body,
    bool authenticated = true,
    String? idempotencyKey,
    String? cursor,
  }) async {
    final uri = base.replace(
      pathSegments: [...base.pathSegments.where((s) => s.isNotEmpty), ...path],
      queryParameters: cursor == null ? null : {'cursor': cursor},
    );
    final request = http.Request(body == null ? 'GET' : 'POST', uri)
      ..followRedirects = false
      ..headers['Accept'] = 'application/json';
    if (body != null) {
      request.headers['Content-Type'] = 'application/json';
      request.bodyBytes = utf8.encode(body);
    }
    if (idempotencyKey != null) {
      request.headers['Idempotency-Key'] = idempotencyKey;
    }
    if (authenticated) {
      if (_token == null) {
        throw const ApiFailure(
          'UNAUTHENTICATED',
          'Inicia sesión.',
          status: 401,
        );
      }
      request.headers['Authorization'] = 'Bearer $_token';
    }
    final http.Response response;
    try {
      response = await _client
          .send(request)
          .then(http.Response.fromStream)
          .timeout(timeout);
    } on TimeoutException {
      throw const ApiFailure('TIMEOUT', 'La solicitud tardó demasiado.');
    } on http.ClientException {
      throw const ApiFailure(
        'OFFLINE',
        'Sin conexión. Revisa la red e inténtalo de nuevo.',
      );
    } on Exception {
      throw const ApiFailure(
        'CONNECTION_ERROR',
        'No se pudo establecer la conexión con la API.',
      );
    }
    final status = response.statusCode;
    if (status == 401) logout();
    final success = status >= 200 && status < 300;
    Object? data;
    try {
      data = jsonDecode(utf8.decode(response.bodyBytes));
    } on FormatException {
      if (success) throw _invalid;
    }
    if (!success) throw ApiFailure.response(status, data is Json ? data : {});
    if (data is! Json || (idempotencyKey != null && status != 201)) {
      throw _invalid;
    }
    return data;
  }
}
