import { useState } from 'react';
import DateField from '../components/DateField.jsx';
import { ConnectionError } from '../dashboard/Dashboard.jsx';
import { comparisonPath } from '../dashboard/api.js';
import { formatIsoDateRangeError } from '../dashboard/dateFormat.js';
import { lastWeek, noticeFor, shiftDay, showDateTime, showNumber, showPeriod } from '../dashboard/display.js';
import { useQuery } from '../dashboard/useQuery.js';

const metrics = [
  ['eggsTotal', 'Producción', 'huevos'],
  ['layingRatePct', 'Postura', '%'],
  ['mortalityRatePct', 'Mortalidad', '%'],
  ['feedKgPerGoodEgg', 'Alimento por huevo bueno', 'kg/huevo'],
  ['revenue', 'Ingresos'],
  ['expenses', 'Gastos'],
  ['margin', 'Margen'],
];

function initialFilters(timezone) {
  const comparison = lastWeek(timezone);
  const baseline = { from: shiftDay(comparison.from, -7), to: shiftDay(comparison.from, -1), lotId: '' };
  return { baseline, comparison };
}

function ScopeFields({ title, scope, update, lots, first, prefix }) {
  function change({ target }) {
    update(target.name, target.value);
  }

  return <fieldset className="report-scope">
    <legend>{title}</legend>
    <DateField label="Desde" name={`${prefix}-from`} value={scope.from}
      onChange={({ target }) => update('from', target.value)} required />
    <DateField label="Hasta" name={`${prefix}-to`} value={scope.to}
      onChange={({ target }) => update('to', target.value)} required />
    <label className="report-lot"><span>Lote</span><select name="lotId" value={scope.lotId} onChange={change} disabled={!lots}>
      <option value="">{first ? 'Todos los lotes' : 'Mismo lote del período base'}</option>
      {lots?.map(({ id, code }) => <option key={id} value={id}>{code}</option>)}
    </select></label>
  </fieldset>;
}

function ScopeHeading({ title, scope, lotNames }) {
  return <th scope="col">
    {title}
    <small>{showPeriod(scope.from, scope.to)}</small>
    <small>{scope.lotId ? lotNames.get(scope.lotId) ?? 'Lote seleccionado' : 'Toda la granja'}</small>
  </th>;
}

function ScopeNotices({ title, warnings }) {
  if (!warnings.length) return null;
  return <section className="notices">
    <h3>{title}</h3>
    <ul>{warnings.map((code) => <li key={code}>{noticeFor(code)}</li>)}</ul>
  </section>;
}

function ComparisonResult({ farm, token, filters, lots }) {
  const [state, retry] = useQuery(comparisonPath(farm.id, filters), token);
  if (state.loading) return <p className="state-panel panel" role="status">Generando comparación…</p>;
  if (state.error) return <ConnectionError error={state.error} retry={retry} />;
  const { baseline, comparison, generatedAt } = state.data;
  const lotNames = new Map(lots.map(({ id, code }) => [id, code]));
  const generated = showDateTime(generatedAt, farm.timezone);

  return <>
    <section className="panel comparison">
      <h2>Comparación de indicadores</h2>
      <p className="comparison-meta">Generado el <time dateTime={generatedAt}>{generated}</time> · {farm.timezone}</p>
      <div className="operations-scroll">
        <table aria-label="Indicadores de los períodos seleccionados">
          <thead><tr>
            <th scope="col">Indicador</th>
            <ScopeHeading title="Período base" scope={baseline} lotNames={lotNames} />
            <ScopeHeading title="Período comparado" scope={comparison} lotNames={lotNames} />
          </tr></thead>
          <tbody>{metrics.map(([field, label, unit]) => <tr key={field}>
            <th scope="row">{label}<small>{unit ?? baseline.currency}</small></th>
            <td className="num">{baseline[field] == null ? 'Sin dato' : showNumber(baseline[field])}</td>
            <td className="num">{comparison[field] == null ? 'Sin dato' : showNumber(comparison[field])}</td>
          </tr>)}</tbody>
        </table>
      </div>
    </section>
    <ScopeNotices title="Avisos del período base" warnings={baseline.warnings} />
    <ScopeNotices title="Avisos del período comparado" warnings={comparison.warnings} />
  </>;
}

export default function Reports({ farm, token }) {
  const [filters, setFilters] = useState(() => initialFilters(farm.timezone));
  const [draft, setDraft] = useState(filters);
  const [error, setError] = useState('');
  const [lots, retryLots] = useQuery(`/farms/${encodeURIComponent(farm.id)}/lots`, token, true);

  function update(scope, field, value) {
    setDraft((previous) => ({ ...previous, [scope]: { ...previous[scope], [field]: value } }));
  }

  function submit(event) {
    event.preventDefault();
    const invalidRange = Object.values(draft).some(({ from, to }) => Boolean(formatIsoDateRangeError(from, to)));
    if (invalidRange) {
      setError('En cada período, usa fechas válidas DD/MM/AAAA y verifica que la inicial sea anterior o igual a la final.');
      return;
    }
    setError('');
    setFilters(draft);
  }

  return <>
    <form className="panel report-filters" onSubmit={submit}>
      <ScopeFields title="Período base" prefix="baseline" scope={draft.baseline} first lots={lots.data}
        update={(field, value) => update('baseline', field, value)} />
      <ScopeFields title="Período comparado" prefix="comparison" scope={draft.comparison} lots={lots.data}
        update={(field, value) => update('comparison', field, value)} />
      <button type="submit" className="primary report-submit">Comparar</button>
      {error && <p role="alert" aria-live="polite" className="filter-error">{error}</p>}
    </form>
    {lots.error && <ConnectionError error={lots.error} retry={retryLots}>No se pudo cargar la lista de lotes.</ConnectionError>}
    <ComparisonResult key={JSON.stringify(filters)} {...{ farm, token, filters }} lots={lots.data ?? []} />
  </>;
}
