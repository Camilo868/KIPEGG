import { useState } from 'react';
import DateField from '../components/DateField.jsx';
import { dashboardPath } from './api.js';
import { formatIsoDateRangeError } from './dateFormat.js';
import { lastWeek, noticeFor, showDate, showNumber, showPeriod } from './display.js';
import { useQuery } from './useQuery.js';

function messageFor(error) {
  if (error.status === 401) return 'La sesión venció. Vuelve a ingresar para consultar los datos.';
  if (error.status === 403 || error.status === 404) {
    return 'La granja o el lote ya no están disponibles para esta cuenta.';
  }
  return error.message;
}

export function ConnectionError({ error, retry, children }) {
  return <section className="panel state-panel" role="alert">
    <p>{children ?? messageFor(error)}</p>
    {error?.traceId && <small>Referencia {error.traceId}</small>}
    {retry && <button className="secondary" onClick={retry}>Reintentar</button>}
  </section>;
}

function Indicator({ label, value, unit, cutoff }) {
  return <article className="indicator">
    <h3>{label}</h3>
    <strong>{showNumber(value)}</strong>
    <small>{value == null ? `Sin dato · ${unit}` : unit}{cutoff && ` · Al ${cutoff}`}</small>
  </article>;
}

function IndicatorGroup({ title, indicators }) {
  return <section className="indicator-group">
    <h2>{title}</h2>
    <div className="indicator-grid">{indicators.map(([label, value, unit, cutoff]) =>
      <Indicator key={label} {...{ label, value, unit, cutoff }} />
    )}</div>
  </section>;
}

function Results({ farm, token, filters }) {
  const [state, retry] = useQuery(dashboardPath(farm.id, filters), token);
  if (state.loading) return <p className="state-panel panel" role="status">Cargando indicadores…</p>;
  if (state.error) return <ConnectionError error={state.error} retry={retry} />;
  const d = state.data;
  const cutoff = showDate(d.to);
  const period = showPeriod(d.from, d.to);

  return <div className="dashboard-results" aria-label={`Indicadores del período ${period}`}>
    <p className="period">Período {period}</p>
    {d.warnings?.length > 0 && <aside className="notices">
      <h2>Calidad de los datos</h2>
      <ul>{d.warnings.map((warning) =>
        <li key={warning}>{noticeFor(warning)}</li>
      )}</ul>
    </aside>}
    <IndicatorGroup title="Producción y parvada" indicators={[
      ['Producción', d.eggsTotal, 'huevos'],
      ['Postura', d.layingRatePct, '%'],
      ['Aves vivas', d.liveBirds, 'aves', cutoff],
      ['Mortalidad', d.mortalityRatePct, '%'],
      ['Bajas registradas', d.deaths, 'aves'],
      ['Inventario disponible', d.availableEggs, 'huevos', cutoff],
      ['Consumo registrado', d.feedKg, 'kg'],
      ['Alimento por huevo bueno', d.feedKgPerGoodEgg, 'kg/huevo'],
    ]} />
    <IndicatorGroup title="Resultado económico" indicators={[
      ['Ingresos', d.revenue, d.currency],
      ['Gastos', d.expenses, d.currency],
      ['Margen', d.margin, d.currency],
      ['Costo de alimento por huevo', d.feedCostPerGoodEgg, `${d.currency}/huevo`],
    ]} />
  </div>;
}

export default function Dashboard({ farm, token }) {
  const [filters, setFilters] = useState(() => lastWeek(farm.timezone));
  const [draft, setDraft] = useState(filters);
  const [filterError, setFilterError] = useState('');
  const [lots, retryLots] = useQuery(`/farms/${encodeURIComponent(farm.id)}/lots`, token, true);
  const change = ({ target }) => setDraft((previous) => ({ ...previous, [target.name]: target.value }));

  function applyFilters(event) {
    event.preventDefault();
    const validationError = formatIsoDateRangeError(draft.from, draft.to);
    if (validationError) {
      setFilterError(validationError);
      return;
    }
    setFilterError('');
    setFilters(draft);
  }

  return <>
    <form className="dashboard-filters panel" onSubmit={applyFilters}>
      <DateField label="Desde" name="from" value={draft.from} onChange={change} required />
      <DateField label="Hasta" name="to" value={draft.to} onChange={change} required />
      <label><span>Lote</span><select name="lotId" value={draft.lotId} onChange={change} disabled={lots.loading}>
        <option value="">Todos los lotes</option>
        {lots.data?.map((lot) => <option key={lot.id} value={lot.id}>{lot.code}</option>)}
      </select></label>
      <button type="submit" className="primary">Aplicar filtros</button>
      {filterError && <p className="filter-error" role="alert" aria-live="polite">{filterError}</p>}
    </form>
    {lots.error && <ConnectionError error={lots.error} retry={retryLots}>No se pudo cargar la lista de lotes.</ConnectionError>}
    <Results key={JSON.stringify(filters)} {...{ farm, token, filters }} />
  </>;
}
