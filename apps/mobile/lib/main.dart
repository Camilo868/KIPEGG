import 'package:flutter/material.dart';

void main() => runApp(const KipEggApp());

class KipEggApp extends StatelessWidget {
  const KipEggApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'KipEgg',
      theme: ThemeData(
        colorScheme: ColorScheme.fromSeed(seedColor: const Color(0xFF496547)),
        scaffoldBackgroundColor: const Color(0xFFF7F5ED),
        useMaterial3: true,
      ),
      home: const MobileHomePage(),
    );
  }
}

class MobileHomePage extends StatelessWidget {
  const MobileHomePage({super.key});

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text('KipEgg'),
        actions: [IconButton(onPressed: () {}, icon: const Icon(Icons.notifications_none))],
      ),
      body: ListView(
        padding: const EdgeInsets.all(20),
        children: [
          Text('Buenos días, productor', style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: 4),
          Text('Resumen de tu granja', style: Theme.of(context).textTheme.headlineSmall?.copyWith(fontWeight: FontWeight.bold)),
          const SizedBox(height: 20),
          Row(children: [
            Expanded(child: _MetricCard(label: 'Producción hoy', value: '—', icon: Icons.egg_alt_outlined)),
            const SizedBox(width: 12),
            Expanded(child: _MetricCard(label: 'Aves activas', value: '—', icon: Icons.pets_outlined)),
          ]),
          const SizedBox(height: 12),
          Row(children: [
            Expanded(child: _MetricCard(label: 'Mortalidad', value: '—', icon: Icons.monitor_heart_outlined)),
            const SizedBox(width: 12),
            Expanded(child: _MetricCard(label: 'Alimento', value: '— kg', icon: Icons.grass_outlined)),
          ]),
          const SizedBox(height: 24),
          FilledButton.icon(onPressed: () => _openDailyRecord(context), icon: const Icon(Icons.add), label: const Text('Registrar jornada')),
          const SizedBox(height: 12),
          OutlinedButton.icon(onPressed: () {}, icon: const Icon(Icons.insights_outlined), label: const Text('Ver indicadores')),
          const SizedBox(height: 24),
          Card(child: Padding(padding: const EdgeInsets.all(16), child: Row(children: [
            const Icon(Icons.auto_awesome, color: Color(0xFF496547)),
            const SizedBox(width: 12),
            Expanded(child: Text('El asistente KipEgg estará disponible cuando registres tus primeras jornadas.', style: Theme.of(context).textTheme.bodyMedium)),
          ]))),
        ],
      ),
      bottomNavigationBar: NavigationBar(
        destinations: const [
          NavigationDestination(icon: Icon(Icons.dashboard_outlined), label: 'Inicio'),
          NavigationDestination(icon: Icon(Icons.edit_note), label: 'Jornada'),
          NavigationDestination(icon: Icon(Icons.settings_outlined), label: 'Más'),
        ],
        selectedIndex: 0,
        onDestinationSelected: (_) {},
      ),
    );
  }

  void _openDailyRecord(BuildContext context) {
    showModalBottomSheet(context: context, isScrollControlled: true, builder: (_) => const DailyRecordSheet());
  }
}

class _MetricCard extends StatelessWidget {
  const _MetricCard({required this.label, required this.value, required this.icon});
  final String label;
  final String value;
  final IconData icon;

  @override
  Widget build(BuildContext context) => Card(child: Padding(padding: const EdgeInsets.all(14), child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [Icon(icon, color: const Color(0xFF496547)), const SizedBox(height: 10), Text(value, style: Theme.of(context).textTheme.headlineMedium?.copyWith(fontWeight: FontWeight.bold)), Text(label, style: Theme.of(context).textTheme.bodySmall)])));
}

class DailyRecordSheet extends StatelessWidget {
  const DailyRecordSheet({super.key});

  @override
  Widget build(BuildContext context) => Padding(padding: EdgeInsets.only(left: 20, right: 20, top: 20, bottom: MediaQuery.of(context).viewInsets.bottom + 20), child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
    Text('Registrar jornada', style: Theme.of(context).textTheme.headlineSmall?.copyWith(fontWeight: FontWeight.bold)),
    const SizedBox(height: 16),
    const TextField(decoration: InputDecoration(labelText: 'Lote', border: OutlineInputBorder())),
    const SizedBox(height: 12),
    const TextField(keyboardType: TextInputType.number, decoration: InputDecoration(labelText: 'Huevos producidos', border: OutlineInputBorder())),
    const SizedBox(height: 12),
    const TextField(keyboardType: TextInputType.number, decoration: InputDecoration(labelText: 'Alimento consumido (kg)', border: OutlineInputBorder())),
    const SizedBox(height: 12),
    const TextField(keyboardType: TextInputType.number, decoration: InputDecoration(labelText: 'Mortalidad', border: OutlineInputBorder())),
    const SizedBox(height: 16),
    FilledButton(onPressed: () => Navigator.pop(context), child: const Text('Guardar borrador')),
  ]));
}
