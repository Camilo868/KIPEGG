import 'package:flutter/material.dart';

import 'api.dart';
import 'draft.dart';
import 'journal.dart';
import 'theme.dart';

class Workspace extends StatefulWidget {
  const Workspace({
    super.key,
    required this.farm,
    required this.lots,
    required this.api,
    required this.onConfirmed,
    required this.onExpired,
    required this.draft,
    required this.changeFarm,
    required this.logout,
  });

  final Farm farm;
  final List<Lot> lots;
  bool get demo => api == null;
  final FarmApi? api;
  final VoidCallback onConfirmed;
  final VoidCallback onExpired;
  final Draft draft;
  final VoidCallback changeFarm;
  final VoidCallback logout;

  @override
  State<Workspace> createState() => _WorkspaceState();
}

class _WorkspaceState extends State<Workspace> {
  int tab = 0;
  bool busy = false;

  void select(int index) {
    if (busy) return;
    if (widget.draft.confirmation != null && index != 1) {
      widget.draft.confirmation = null;
      setState(() => tab = 0);
      widget.onConfirmed();
      return;
    }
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
          title: tab == 0
              ? const Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    KipEggBrandMark(),
                    SizedBox(width: 10),
                    Text('KipEgg'),
                  ],
                )
              : Text(['KipEgg', 'Registrar jornada', 'Más'][tab]),
          actions: [
            if (widget.demo)
              Padding(
                padding: const EdgeInsets.only(right: 16),
                child: Container(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 10,
                    vertical: 4,
                  ),
                  decoration: BoxDecoration(
                    color: KipEggColors.warningBg,
                    borderRadius: BorderRadius.circular(999),
                    border: Border.all(color: KipEggColors.warningBorder),
                  ),
                  child: const Text(
                    'Demo',
                    style: TextStyle(
                      color: KipEggColors.warningText,
                      fontSize: 12,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ),
              ),
          ],
        ),
        body: switch (tab) {
          0 => _Home(
            farm: widget.farm,
            lots: widget.lots,
            open: () => select(1),
          ),
          1 => Journal(
            api: widget.api,
            onBusy: (value) => setState(() => busy = value),
            onExpired: widget.onExpired,
            onDone: () => select(0),
            farm: widget.farm,
            lots: widget.lots,
            draft: widget.draft,
            onSaved: () {
              select(0);
              ScaffoldMessenger.of(context).showSnackBar(
                SnackBar(
                  content: Text(
                    widget.demo
                        ? 'Borrador de demostración guardado en memoria.'
                        : 'Borrador guardado en este dispositivo.',
                  ),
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
                    'Los borradores guardados se recuperan con la misma cuenta.',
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
        bottomNavigationBar:
            keyboard || busy || widget.draft.confirmation != null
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
          style: text.headlineSmall?.copyWith(
            fontWeight: FontWeight.w700,
            color: KipEggColors.brandPrimaryStrong,
          ),
        ),
        const SizedBox(height: 16),
        Container(
          padding: const EdgeInsets.all(20),
          decoration: BoxDecoration(
            color: KipEggColors.brandPrimary,
            borderRadius: BorderRadius.circular(20),
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              const Align(
                alignment: Alignment.centerLeft,
                child: Icon(
                  Icons.agriculture_outlined,
                  color: KipEggColors.brandAccent,
                  size: 32,
                ),
              ),
              const SizedBox(height: 12),
              Text(
                farm.name,
                style: text.titleLarge?.copyWith(
                  color: Colors.white,
                  fontWeight: FontWeight.w700,
                ),
              ),
              const SizedBox(height: 18),
              FilledButton.icon(
                style: FilledButton.styleFrom(
                  backgroundColor: KipEggColors.brandAccent,
                  foregroundColor: KipEggColors.brandPrimaryStrong,
                ),
                onPressed: open,
                icon: const Icon(Icons.add),
                label: const Text('Registrar jornada'),
              ),
            ],
          ),
        ),
        const SizedBox(height: 24),
        Text(
          'Lotes activos',
          style: text.titleMedium?.copyWith(
            fontWeight: FontWeight.w700,
            color: KipEggColors.brandPrimaryStrong,
          ),
        ),
        const SizedBox(height: 8),
        for (final lot in lots)
          Card(
            child: ListTile(
              contentPadding: const EdgeInsets.symmetric(
                horizontal: 16,
                vertical: 6,
              ),
              leading: const Icon(
                Icons.egg_alt_outlined,
                color: KipEggColors.brandPrimaryInteractive,
              ),
              title: Text(
                lot.code,
                style: const TextStyle(fontWeight: FontWeight.w600),
              ),
              subtitle: Text(
                '${lot.currentBirds} aves',
                style: const TextStyle(
                  color: KipEggColors.textSecondary,
                  fontFeatures: [FontFeature.tabularFigures()],
                ),
              ),
            ),
          ),
      ],
    );
  }
}
