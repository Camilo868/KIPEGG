import { useEffect, useState } from 'react';
import { dashboardPath, listAll, request } from './api.js';

const notices = {
  MISSING_DAILY_RECORDS: 'Faltan jornadas en el período. Los indicadores por ave solo aparecen con cobertura completa.',
  INCONSISTENT_POPULATION: 'El historial de movimientos y el saldo de aves requieren conciliación.',
  INCONSISTENT_PRODUCTION: 'Hay jornadas con datos de producción inconsistentes en el período.',
  LEGACY_UNALLOCATED: 'El saldo de inventario requiere conciliación de ventas y lotes.',
  UNASSIGNED_FARM_EXPENSES: 'El margen de este lote excluye los gastos generales de la granja.',
  ZERO_DENOMINATOR: 'Algunos indicadores están pendientes hasta contar con aves o huevos registrados.',
};

const number = new Intl.NumberFormat('es-CO', { maximumFractionDigits: 4 });
const dateFormat = new Intl.DateTimeFormat('es-CO', { dateStyle: 'medium', timeZone: 'UTC' });

function showDate(date) {
  return dateFormat.format(new Date(`${date}T00:00:00Z`));
}

function lastWeek(timezone) {
  const parts = new Intl.DateTimeFormat('en', {
    timeZone: timezone, year: 'numeric', month: '2-digit', day: '2-digit',
  }).formatToParts(new Date());
  const { year, month, day } = Object.fromEntries(parts.map(({ type, value }) => [type, value]));
  const to = `${year}-${month}-${day}`;
  const start = new Date(`${to}T00:00:00Z`);
  start.setUTCDate(start.getUTCDate() - 6);
  return { from: start.toISOString().slice(0, 10), to, lotId: '' };
}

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

function useQuery(path, token, collection = false) {
  const [retryCount, setRetryCount] = useState(0);
  const [state, setState] = useState({ loading: true });
  useEffect(() => {
    const controller = new AbortController();
    const timeout = setTimeout(() => {
      controller.abort();
      setState({ error: new Error('La API tardó demasiado en responder.') });
    }, 12000);
    const fetcher = collection ? listAll : request;
    fetcher(path, { token, signal: controller.signal })
      .then((data) => {
        if (!controller.signal.aborted) setState({ data });
      })
      .catch((error) => {
        if (!controller.signal.aborted) {
          setState({ error: error instanceof TypeError ? new Error('No se pudo conectar con la API.') : error });
        }
      })
      .finally(() => clearTimeout(timeout));
    return () => {
      clearTimeout(timeout);
      controller.abort();
    };
  }, [path, token, collection, retryCount]);

  return [state, () => {
    setState({ loading: true });
    setRetryCount((value) => value + 1);
  }];
}

function Indicator({ label, value, unit, cutoff }) {
  return <article className="indicator">
    <h3>{label}</h3>
    <strong>{value == null ? '—' : number.format(value)}</strong>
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
  const period = d.from === d.to ? cutoff : `${showDate(d.from)} – ${cutoff}`;

  return <div className="dashboard-results" aria-label={`Indicadores del período ${period}`}>
    <p className="period">Período {period}</p>
    {d.warnings?.length > 0 && <aside className="notices">
      <h2>Calidad de los datos</h2>
      <ul>{d.warnings.map((warning) =>
        <li key={warning}>{notices[warning] ?? 'Revisa la cobertura de los datos del período.'}</li>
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

function FarmDashboard({ farm, token }) {
  const [filters, setFilters] = useState(() => lastWeek(farm.timezone));
  const [draft, setDraft] = useState(filters);
  const [filterError, setFilterError] = useState('');
  const [lots, retryLots] = useQuery(`/farms/${encodeURIComponent(farm.id)}/lots`, token, true);
  const change = ({ target }) => setDraft((previous) => ({ ...previous, [target.name]: target.value }));

  function applyFilters(event) {
    event.preventDefault();
    if (draft.from > draft.to) {
      setFilterError('La fecha inicial debe ser anterior o igual a la fecha final.');
      return;
    }
    setFilterError('');
    setFilters(draft);
  }

  return <>
    <form className="dashboard-filters panel" onSubmit={applyFilters}>
      <label>Desde<input type="date" name="from" value={draft.from} onChange={change} required /></label>
      <label>Hasta<input type="date" name="to" value={draft.to} onChange={change} required /></label>
      <label>Lote<select name="lotId" value={draft.lotId} onChange={change} disabled={lots.loading}>
        <option value="">Todos los lotes</option>
        {lots.data?.map((lot) => <option key={lot.id} value={lot.id}>{lot.code}</option>)}
      </select></label>
      <button className="primary">Aplicar filtros</button>
      {filterError && <p className="filter-error" role="alert">{filterError}</p>}
    </form>
    {lots.error && <ConnectionError error={lots.error} retry={retryLots}>No se pudo cargar la lista de lotes.</ConnectionError>}
    <Results key={JSON.stringify(filters)} {...{ farm, token, filters }} />
  </>;
}

export default function Dashboard({ token }) {
  const [farms, retryFarms] = useQuery('/farms', token, true);
  const [farmId, setFarmId] = useState('');
  if (farms.loading) return <p className="state-panel panel" role="status">Cargando granjas…</p>;
  if (farms.error) return <ConnectionError error={farms.error} retry={retryFarms} />;
  const authorized = farms.data.filter(({ role }) => role === 'OWNER' || role === 'ADMIN');
  if (!authorized.length) return <p className="state-panel panel" role="status">
    Tu cuenta necesita acceso de dueño o administrador a una granja para ver el resumen.
  </p>;

  const farm = authorized.find(({ id }) => id === farmId) ?? authorized[0];
  return <>
    <label className="farm-selector">Granja<select value={farm.id} onChange={(event) => setFarmId(event.target.value)}>
      {authorized.map(({ id, name }) => <option key={id} value={id}>{name}</option>)}
    </select></label>
    <FarmDashboard key={farm.id} farm={farm} token={token} />
  </>;
}
