import 'package:flutter/material.dart';

import 'api.dart';
import 'draft.dart';
import 'theme.dart';

class Journal extends StatefulWidget {
  const Journal({
    super.key,
    required this.farm,
    required this.lots,
    required this.draft,
    required this.api,
    required this.onBusy,
    required this.onSaved,
    required this.onExpired,
    required this.onDone,
  });
  final Farm farm;
  final List<Lot> lots;
  final Draft draft;
  final FarmApi? api;
  final ValueChanged<bool> onBusy;
  final VoidCallback onSaved;
  final VoidCallback onExpired;
  final VoidCallback onDone;

  @override
  State<Journal> createState() => _JournalState();
}

class _JournalState extends State<Journal> {
  Draft get draft => widget.draft;
  final scroll = ScrollController();
  bool busy = false;
  bool get locked => busy || draft.pending != null;

  @override
  void dispose() {
    scroll.dispose();
    super.dispose();
  }

  void setBusy(bool value) {
    if (!mounted) return;
    setState(() => busy = value);
    widget.onBusy(value);
  }

  void notice(String? message) {
    if (!mounted) return;
    setState(() => draft.message = message);
    if (scroll.hasClients) scroll.jumpTo(0);
  }

  Future<void> save() async {
    if (busy) return;
    setBusy(true);
    try {
      await draft.save();
      if (!mounted) return;
      setBusy(false);
      widget.onSaved();
    } catch (_) {
      setBusy(false);
      notice('No se pudo guardar en este dispositivo. Vuelve a intentarlo.');
    }
  }

  Future<void> send() async {
    if (busy || draft.confirmation != null) return;
    FocusScope.of(context).unfocus();
    final request = draft.prepare(widget.lots);
    if (request == null) {
      notice('Revisa los campos marcados.');
      return;
    }
    final previous = draft.pending;
    draft.message = null;
    draft.pending = request;
    setBusy(true);
    try {
      // A lost response is ambiguous. Keep the exact request until the API resolves it.
      try {
        await draft.save();
      } catch (_) {
        draft.pending = previous;
        notice('No se pudo guardar la copia local. No se envió la jornada.');
        return;
      }
      if (!mounted) return;
      final result = await widget.api!.createDailyRecord(
        widget.farm.id,
        draft.lotId!,
        key: request.key,
        body: request.body,
      );
      draft.confirmation = result;
      try {
        await draft.clear();
      } catch (_) {
        notice('Jornada confirmada. No se pudo eliminar la copia local.');
      }
    } on ApiFailure catch (failure) {
      draft.rejected(failure, request);
      if (failure.status == 401) {
        if (mounted) widget.onExpired();
        return;
      }
      if (draft.pending == null) {
        try {
          await draft.save();
        } catch (_) {
          draft.message =
              '${draft.message} No se pudo actualizar la copia local.';
        }
      }
      notice(draft.message);
    } finally {
      setBusy(false);
    }
  }

  Future<void> pickDate() async {
    final selected = await showDatePicker(
      context: context,
      initialDate:
          DateTime.tryParse(draft.values['recordDate'] ?? '') ?? DateTime.now(),
      firstDate: DateTime(1),
      lastDate: DateTime(9999, 12, 31),
      confirmText: 'Aceptar',
      helpText: 'Fecha de jornada',
      cancelText: 'Cancelar',
    );
    if (!mounted || selected == null) return;
    setState(() {
      draft.values['recordDate'] = selected.toIso8601String().split('T').first;
      draft.errors.remove('recordDate');
    });
  }

  Future<void> discard() async {
    final remove = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('¿Descartar la copia local?'),
        content: const Text(
          'La jornada puede estar registrada en el servidor. Verifica el resultado antes de crear otra. Esta acción elimina la clave para reintentar.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: const Text('Cancelar'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(context, true),
            child: const Text('Descartar'),
          ),
        ],
      ),
    );
    if (!mounted || remove != true) return;
    setBusy(true);
    try {
      await draft.clear();
      setBusy(false);
      if (mounted) widget.onDone();
    } catch (_) {
      setBusy(false);
      notice('No se pudo eliminar el borrador.');
    }
  }

  Widget field(String name, String label, {bool notes = false, String? hint}) =>
      TextFormField(
        key: ValueKey(name),
        initialValue: draft.values[name],
        enabled: !locked,
        style: notes
            ? null
            : const TextStyle(fontFeatures: [FontFeature.tabularFigures()]),
        keyboardType: notes
            ? TextInputType.multiline
            : TextInputType.numberWithOptions(decimal: name == 'feedKg'),
        textInputAction: notes ? TextInputAction.newline : TextInputAction.next,
        maxLines: notes ? 3 : 1,
        onChanged: (value) {
          draft.values[name] = value;
          if (draft.errors.containsKey(name)) {
            setState(() => draft.errors.remove(name));
          }
        },
        decoration: InputDecoration(
          labelText: label,
          hintText: hint,
          errorText: draft.errors[name],
          errorMaxLines: 4,
        ),
      );

  Widget confirmation(Confirmation result) => ListView(
    padding: const EdgeInsets.all(24),
    children: [
      const Icon(
        Icons.check_circle_rounded,
        color: KipEggColors.brandPrimaryInteractive,
        size: 64,
      ),
      const SizedBox(height: 16),
      Text(
        'Jornada confirmada',
        textAlign: TextAlign.center,
        style: Theme.of(context).textTheme.headlineSmall,
      ),
      const SizedBox(height: 12),
      Text('${result.goodEggs} huevos buenos', textAlign: TextAlign.center),
      const SizedBox(height: 24),
      const Text('Identificador del registro'),
      SelectableText(result.id),
      if (draft.message != null) Text(draft.message!),
      const SizedBox(height: 24),
      FilledButton(
        onPressed: busy ? null : widget.onDone,
        child: const Text('Volver a Inicio'),
      ),
    ],
  );

  @override
  Widget build(BuildContext context) {
    if (draft.confirmation case final result?) return confirmation(result);
    final selected = widget.lots.any((lot) => lot.id == draft.lotId)
        ? draft.lotId
        : null;
    final date = draft.values['recordDate'];
    final theme = Theme.of(context);
    final retry = draft.pending != null;
    return Column(
      children: [
        if (busy) const LinearProgressIndicator(),
        Expanded(
          child: SingleChildScrollView(
            controller: scroll,
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              spacing: 14,
              children: [
                Text(widget.farm.name, style: theme.textTheme.titleMedium),
                if (draft.message != null)
                  Semantics(
                    liveRegion: true,
                    child: Container(
                      padding: const EdgeInsets.all(12),
                      decoration: BoxDecoration(
                        color: KipEggColors.warningBg,
                        borderRadius: BorderRadius.circular(12),
                        border: const Border(
                          left: BorderSide(
                            color: KipEggColors.warningBorder,
                            width: 4,
                          ),
                        ),
                      ),
                      child: Text(
                        draft.message!,
                        style: const TextStyle(
                          color: KipEggColors.warningText,
                          fontWeight: FontWeight.w500,
                        ),
                      ),
                    ),
                  ),
                DropdownButtonFormField<String>(
                  initialValue: selected,
                  isExpanded: true,
                  decoration: InputDecoration(
                    labelText: 'Lote',
                    errorText: draft.errors['lotId'],
                    errorMaxLines: 3,
                    helperText: selected == null && draft.lotId != null
                        ? 'El lote anterior ya no está disponible.'
                        : null,
                  ),
                  items: [
                    for (final lot in widget.lots)
                      DropdownMenuItem(
                        value: lot.id,
                        child: Text(lot.code, overflow: TextOverflow.ellipsis),
                      ),
                  ],
                  onChanged: locked
                      ? null
                      : (value) => setState(() {
                          draft.lotId = value;
                          draft.errors.remove('lotId');
                        }),
                ),
                InkWell(
                  key: const ValueKey('recordDate'),
                  onTap: locked ? null : pickDate,
                  child: InputDecorator(
                    isEmpty: date == null,
                    decoration: InputDecoration(
                      labelText: 'Fecha de jornada',
                      suffixIcon: const Icon(Icons.calendar_month_outlined),
                      errorText: draft.errors['recordDate'],
                      errorMaxLines: 3,
                    ),
                    child: Text(
                      formatDisplayDate(date),
                      style: const TextStyle(
                        fontFeatures: [FontFeature.tabularFigures()],
                      ),
                    ),
                  ),
                ),
                field('eggsTotal', 'Huevos producidos'),
                field('feedKg', 'Alimento consumido (kg)', hint: '0,00'),
                Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Expanded(child: field('crackedEggs', 'Rotos')),
                    const SizedBox(width: 12),
                    Expanded(child: field('mortality', 'Mortalidad')),
                  ],
                ),
                Text('Clasificación', style: theme.textTheme.titleMedium),
                const Text(
                  'Deja vacías las categorías que no usaste. El resto quedará sin clasificar.',
                ),
                if (draft.errors['grades'] case final error?)
                  Text(error, style: TextStyle(color: theme.colorScheme.error)),
                LayoutBuilder(
                  builder: (context, bounds) {
                    final width = (bounds.maxWidth - 20) / 3;
                    return Wrap(
                      spacing: 10,
                      runSpacing: 12,
                      children: [
                        for (final grade in grades)
                          SizedBox(
                            width: grade == 'UNCLASSIFIED'
                                ? bounds.maxWidth
                                : width,
                            child: field(
                              grade,
                              grade == 'UNCLASSIFIED'
                                  ? 'Sin clasificar'
                                  : grade,
                            ),
                          ),
                      ],
                    );
                  },
                ),
                field('notes', 'Notas (opcional)', notes: true),
                if (widget.api == null)
                  const Text(
                    'Demo · Este borrador solo se conserva en memoria.',
                  ),
                if (retry)
                  TextButton(
                    onPressed: busy ? null : discard,
                    child: const Text('Descartar copia local'),
                  ),
              ],
            ),
          ),
        ),
        SafeArea(
          top: false,
          child: Padding(
            padding: const EdgeInsets.fromLTRB(12, 6, 12, 8),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                if (widget.api != null)
                  FilledButton(
                    onPressed: busy ? null : send,
                    child: Text(
                      busy
                          ? 'Procesando…'
                          : retry
                          ? 'Reintentar envío'
                          : 'Enviar jornada',
                    ),
                  ),
                if (!retry)
                  TextButton(
                    onPressed: busy ? null : save,
                    child: const Text('Guardar borrador'),
                  ),
              ],
            ),
          ),
        ),
      ],
    );
  }
}
