import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter_localizations/flutter_localizations.dart';

import 'api.dart';
import 'draft.dart';
import 'workspace.dart';

void main() => runApp(const KipEggApp());

class KipEggApp extends StatefulWidget {
  const KipEggApp({
    super.key,
    this.api,
    this.apiUrl = const String.fromEnvironment('API_BASE_URL'),
  });
  final FarmApi? api;
  final String apiUrl;

  @override
  State<KipEggApp> createState() => _KipEggAppState();
}

class _KipEggAppState extends State<KipEggApp> {
  FarmApi? api;

  @override
  void initState() {
    super.initState();
    final uri = Uri.tryParse(widget.apiUrl);
    api =
        widget.api ??
        (uri != null && FarmApi.validBase(uri) ? FarmApi(uri) : null);
  }

  @override
  void dispose() {
    if (widget.api == null) api?.close();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final demo = kDebugMode && widget.apiUrl.isEmpty && api == null;
    return MaterialApp(
      title: 'KipEgg',
      locale: const Locale('es'),
      supportedLocales: const [Locale('es')],
      localizationsDelegates: GlobalMaterialLocalizations.delegates,
      debugShowCheckedModeBanner: false,
      theme: ThemeData(
        colorScheme: ColorScheme.fromSeed(seedColor: const Color(0xFF38614D)),
        scaffoldBackgroundColor: const Color(0xFFF8F7EF),
        inputDecorationTheme: const InputDecorationTheme(
          border: OutlineInputBorder(),
          isDense: true,
          filled: true,
          fillColor: Colors.white,
        ),
        useMaterial3: true,
      ),
      home: api != null || demo
          ? Session(api: api)
          : const Scaffold(
              body: Center(
                child: Text(
                  'Configura API_BASE_URL con la dirección HTTPS de la API.',
                ),
              ),
            ),
    );
  }
}

const _demoFarms = [
  (id: 'a', name: 'Granja La Esperanza'),
  (id: 'b', name: 'Granja El Roble'),
];

class Session extends StatefulWidget {
  const Session({super.key, required this.api});
  final FarmApi? api;

  @override
  State<Session> createState() => _SessionState();
}

class _SessionState extends State<Session> {
  final drafts = <String, Draft>{};
  List<Farm> farms = [];
  Farm? farm;
  List<Lot> lots = [];
  bool authenticated = false;
  bool busy = false;
  String? error;

  @override
  void initState() {
    super.initState();
    if (widget.api == null) {
      authenticated = true;
      farms = _demoFarms;
      _useDemo(farms.first);
    }
  }

  void _useDemo(Farm selected) {
    farm = selected;
    lots = selected == _demoFarms.first
        ? const [(id: 'a1', code: 'LOT-A1', currentBirds: 500)]
        : const [(id: 'b1', code: 'LOT-B1', currentBirds: 320)];
  }

  void _logout() {
    widget.api?.logout();
    authenticated = false;
    farms = [];
    farm = null;
    lots = [];
    drafts.clear();
    error = null;
  }

  Future<void> _load(Future<void> Function() operation) async {
    if (busy) return;
    setState(() {
      busy = true;
      error = null;
    });
    try {
      await operation();
    } on ApiFailure catch (failure) {
      if (failure.status == 401) {
        final expired = authenticated;
        _logout();
        error = expired
            ? 'Tu sesión venció. Vuelve a ingresar.'
            : 'Usuario o contraseña incorrectos.';
      } else {
        error = switch (failure.status) {
          403 => 'No tienes permiso para consultar estos datos.',
          404 => 'La granja ya no está disponible.',
          _ => failure.message,
        };
      }
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> _fetchFarms() async {
    farms = await widget.api!.farms();
    if (farms.length == 1) await _fetchLots(farms.single);
  }

  Future<void> _fetchLots(Farm selected) async {
    farm = selected;
    lots = [];
    if (widget.api == null) {
      _useDemo(selected);
    } else {
      lots = await widget.api!.activeLots(selected.id);
      if (!drafts.containsKey(selected.id)) {
        drafts[selected.id] = await Draft.restore(
          widget.api!,
          selected.id,
          lots,
        );
      }
    }
  }

  void _changeFarm() => setState(() {
    error = null;
    farm = null;
    lots = [];
  });

  @override
  Widget build(BuildContext context) {
    if (!authenticated) {
      return LoginPage(
        busy: busy,
        error: error,
        onLogin: (user, password) => _load(() async {
          await widget.api!.login(user, password);
          authenticated = true;
          await _fetchFarms();
        }),
      );
    }
    if (busy) {
      return const Scaffold(
        body: Center(
          child: CircularProgressIndicator(semanticsLabel: 'Cargando datos'),
        ),
      );
    }
    final selected = farm;
    if (error == null &&
        selected != null &&
        (lots.isNotEmpty || drafts[selected.id]?.pending != null)) {
      return Workspace(
        key: ValueKey(selected.id),
        api: widget.api,
        onExpired: () => setState(() {
          _logout();
          error =
              'Tu sesión venció. Vuelve a ingresar para recuperar tu jornada.';
        }),
        onConfirmed: () => _load(() => _fetchLots(selected)),
        farm: selected,
        lots: lots,
        draft: drafts.putIfAbsent(
          selected.id,
          () => Draft(lotId: lots.length == 1 ? lots.single.id : null),
        ),
        changeFarm: _changeFarm,
        logout: () => setState(_logout),
      );
    }
    final empty = selected == null
        ? 'No hay granjas disponibles.'
        : 'No hay lotes activos en esta granja.';
    return Scaffold(
      appBar: AppBar(title: Text(selected?.name ?? 'Elige una granja')),
      body: ListView(
        padding: const EdgeInsets.all(20),
        children: [
          if (error != null || farms.isEmpty || selected != null) ...[
            Text(
              error ?? empty,
              style: Theme.of(context).textTheme.titleMedium,
            ),
            const SizedBox(height: 16),
            FilledButton(
              onPressed: () => _load(
                selected == null ? _fetchFarms : () => _fetchLots(selected),
              ),
              child: Text(error == null ? 'Actualizar' : 'Reintentar'),
            ),
          ] else
            for (final option in farms)
              Card(
                child: ListTile(
                  leading: const Icon(Icons.agriculture_outlined),
                  title: Text(option.name),
                  trailing: const Icon(Icons.chevron_right),
                  onTap: () => _load(() => _fetchLots(option)),
                ),
              ),
          if (selected != null)
            TextButton(
              onPressed: _changeFarm,
              child: const Text('Cambiar de granja'),
            ),
          if (widget.api != null)
            TextButton(
              onPressed: () => setState(_logout),
              child: const Text('Cerrar sesión'),
            ),
        ],
      ),
    );
  }
}

class LoginPage extends StatefulWidget {
  const LoginPage({
    super.key,
    required this.busy,
    required this.error,
    required this.onLogin,
  });
  final bool busy;
  final String? error;
  final void Function(String, String) onLogin;

  @override
  State<LoginPage> createState() => _LoginPageState();
}

class _LoginPageState extends State<LoginPage> {
  final user = TextEditingController();
  final password = TextEditingController();

  @override
  void dispose() {
    user.dispose();
    password.dispose();
    super.dispose();
  }

  void submit() {
    if (widget.busy) return;
    if (user.text.trim().isEmpty || password.text.isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Escribe tu usuario y contraseña.')),
      );
      return;
    }
    FocusScope.of(context).unfocus();
    widget.onLogin(user.text.trim(), password.text);
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: const Text('KipEgg')),
    body: ListView(
      padding: const EdgeInsets.all(24),
      children: [
        Text(
          'Iniciar sesión',
          style: Theme.of(context).textTheme.headlineMedium,
        ),
        const SizedBox(height: 24),
        TextField(
          controller: user,
          enabled: !widget.busy,
          textInputAction: TextInputAction.next,
          decoration: const InputDecoration(labelText: 'Usuario'),
        ),
        const SizedBox(height: 16),
        TextField(
          controller: password,
          enabled: !widget.busy,
          obscureText: true,
          autocorrect: false,
          enableSuggestions: false,
          onSubmitted: (_) => submit(),
          decoration: const InputDecoration(labelText: 'Contraseña'),
        ),
        if (widget.error != null)
          Padding(
            padding: const EdgeInsets.only(top: 16),
            child: Text(
              widget.error!,
              style: TextStyle(color: Theme.of(context).colorScheme.error),
            ),
          ),
        const SizedBox(height: 20),
        if (widget.busy)
          const LinearProgressIndicator()
        else
          FilledButton(onPressed: submit, child: const Text('Ingresar')),
      ],
    ),
  );
}
