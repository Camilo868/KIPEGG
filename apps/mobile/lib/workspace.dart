import 'package:flutter/material.dart';

import 'api.dart';

class Draft {
  Draft({this.lotId});
  String? lotId;
  String eggs = '';
  String feed = '';
  String mortality = '';
}

class Workspace extends StatefulWidget {
  const Workspace({
    super.key,
    required this.farm,
    required this.lots,
    required this.demo,
    required this.draft,
    required this.changeFarm,
    required this.logout,
  });

  final Farm farm;
  final List<Lot> lots;
  final bool demo;
  final Draft draft;
  final VoidCallback changeFarm;
  final VoidCallback logout;

  @override
  State<Workspace> createState() => _WorkspaceState();
}

class _WorkspaceState extends State<Workspace> {
  int tab = 0;

  void select(int index) {
    FocusManager.instance.primaryFocus?.unfocus();
    setState(() => tab = index);
  }

  @override
  Widget build(BuildContext context) {
    final keyboard = MediaQuery.viewInsetsOf(context).bottom > 0;
    return PopScope(
      canPop: tab == 0,
      onPopInvokedWithResult: (popped, _) {
        if (!popped && tab != 0) select(0);
      },
      child: Scaffold(
        appBar: AppBar(
          title: Text(['KipEgg', 'Registrar jornada', 'Más'][tab]),
          actions: [
            if (widget.demo)
              const Padding(
                padding: EdgeInsets.only(right: 16),
                child: Text('Demo'),
              ),
          ],
        ),
        body: switch (tab) {
          0 => _Home(
            farm: widget.farm,
            lots: widget.lots,
            open: () => select(1),
          ),
          1 => _Journal(
            farm: widget.farm,
            lots: widget.lots,
            draft: widget.draft,
            save: () {
              select(0);
              ScaffoldMessenger.of(context).showSnackBar(
                const SnackBar(
                  content: Text('Borrador guardado solo en esta sesión.'),
                ),
              );
            },
          ),
          _ => ListView(
            padding: const EdgeInsets.all(16),
            children: [
              ListTile(
                leading: const Icon(Icons.home_work_outlined),
                title: Text(widget.farm.name),
                subtitle: const Text('Granja activa'),
              ),
              ListTile(
                leading: const Icon(Icons.swap_horiz),
                title: const Text('Cambiar de granja'),
                onTap: widget.changeFarm,
              ),
              if (!widget.demo)
                ListTile(
                  leading: const Icon(Icons.logout),
                  title: const Text('Cerrar sesión'),
                  subtitle: const Text(
                    'Se eliminarán los borradores de esta sesión.',
                  ),
                  onTap: widget.logout,
                ),
              if (widget.demo)
                const ListTile(
                  title: Text('Modo de demostración'),
                  subtitle: Text(
                    'Los datos son de ejemplo y se conservan hasta cerrar la app.',
                  ),
                ),
            ],
          ),
        },
        bottomNavigationBar: keyboard
            ? null
            : NavigationBar(
                selectedIndex: tab,
                onDestinationSelected: select,
                destinations: const [
                  NavigationDestination(
                    icon: Icon(Icons.dashboard_outlined),
                    label: 'Inicio',
                  ),
                  NavigationDestination(
                    icon: Icon(Icons.edit_note),
                    label: 'Jornada',
                  ),
                  NavigationDestination(
                    icon: Icon(Icons.settings_outlined),
                    label: 'Más',
                  ),
                ],
              ),
      ),
    );
  }
}

class _Home extends StatelessWidget {
  const _Home({required this.farm, required this.lots, required this.open});
  final Farm farm;
  final List<Lot> lots;
  final VoidCallback open;

  @override
  Widget build(BuildContext context) {
    final text = Theme.of(context).textTheme;
    return ListView(
      padding: const EdgeInsets.fromLTRB(20, 8, 20, 24),
      children: [
        Text(
          'Resumen de tu granja',
          style: text.headlineSmall?.copyWith(fontWeight: FontWeight.bold),
        ),
        const SizedBox(height: 16),
        Container(
          padding: const EdgeInsets.all(20),
          decoration: BoxDecoration(
            color: const Color(0xff224D3F),
            borderRadius: BorderRadius.circular(24),
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              const Align(
                alignment: Alignment.centerLeft,
                child: Icon(
                  Icons.agriculture_outlined,
                  color: Color(0xffffd483),
                  size: 32,
                ),
              ),
              const SizedBox(height: 12),
              Text(
                farm.name,
                style: text.titleLarge?.copyWith(
                  color: Colors.white,
                  fontWeight: FontWeight.bold,
                ),
              ),
              const SizedBox(height: 18),
              FilledButton.icon(
                style: FilledButton.styleFrom(
                  backgroundColor: const Color(0xffffd483),
                  foregroundColor: const Color(0xff243927),
                ),
                onPressed: open,
                icon: const Icon(Icons.add),
                label: const Text('Registrar jornada'),
              ),
            ],
          ),
        ),
        const SizedBox(height: 24),
        Text('Lotes activos', style: text.titleMedium),
        const SizedBox(height: 8),
        for (final lot in lots)
          Card(
            color: Colors.white,
            elevation: 0,
            child: ListTile(
              leading: const Icon(Icons.egg_alt_outlined),
              title: Text(lot.code),
              subtitle: Text('${lot.currentBirds} aves'),
            ),
          ),
      ],
    );
  }
}

class _Journal extends StatefulWidget {
  const _Journal({
    required this.farm,
    required this.lots,
    required this.draft,
    required this.save,
  });
  final Farm farm;
  final List<Lot> lots;
  final Draft draft;
  final VoidCallback save;

  @override
  State<_Journal> createState() => _JournalState();
}

class _JournalState extends State<_Journal> {
  @override
  Widget build(BuildContext context) {
    final draft = widget.draft;
    final lots = widget.lots;
    final selected = lots.any((lot) => lot.id == draft.lotId)
        ? draft.lotId
        : null;
    return SingleChildScrollView(
      padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 8),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        spacing: 12,
        children: [
          Text(
            widget.farm.name,
            style: Theme.of(context).textTheme.titleMedium,
          ),
          DropdownButtonFormField<String>(
            initialValue: selected,
            isExpanded: true,
            decoration: InputDecoration(
              labelText: 'Lote',
              helperText: selected == null && draft.lotId != null
                  ? 'El lote anterior ya no está disponible.'
                  : null,
            ),
            items: [
              for (final lot in lots)
                DropdownMenuItem(
                  value: lot.id,
                  child: Text(lot.code, overflow: TextOverflow.ellipsis),
                ),
            ],
            onChanged: (value) => setState(() => draft.lotId = value),
          ),
          TextFormField(
            initialValue: draft.eggs,
            onChanged: (v) => draft.eggs = v,
            keyboardType: TextInputType.number,
            textInputAction: TextInputAction.next,
            decoration: const InputDecoration(labelText: 'Huevos producidos'),
          ),
          TextFormField(
            initialValue: draft.feed,
            onChanged: (v) => draft.feed = v,
            keyboardType: const TextInputType.numberWithOptions(decimal: true),
            textInputAction: TextInputAction.next,
            decoration: const InputDecoration(
              labelText: 'Alimento consumido (kg)',
            ),
          ),
          TextFormField(
            initialValue: draft.mortality,
            onChanged: (v) => draft.mortality = v,
            keyboardType: TextInputType.number,
            decoration: const InputDecoration(labelText: 'Mortalidad'),
          ),
          FilledButton(
            onPressed: widget.save,
            child: const Text('Guardar borrador'),
          ),
          Text(
            'El borrador queda en este dispositivo hasta cerrar la sesión o la app.',
            style: Theme.of(context).textTheme.bodySmall,
          ),
        ],
      ),
    );
  }
}
