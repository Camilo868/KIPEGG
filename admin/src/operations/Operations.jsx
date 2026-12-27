import { useEffect, useRef, useState } from 'react';
import DateField from '../components/DateField.jsx';
import { ConnectionError } from '../dashboard/Dashboard.jsx';
import { request } from '../dashboard/api.js';
import { formatIsoDateRangeError, isIsoDate } from '../dashboard/dateFormat.js';
import { lastWeek, showDate, showNumber } from '../dashboard/display.js';
import { useQuery } from '../dashboard/useQuery.js';
import { actionFor, modulePath, modules } from './modules.js';

const labels = {
  ACTIVE: 'Activo', CLOSED: 'Cerrado', CONFIRMED: 'Confirmado', VOIDED: 'Anulado',
  OWNER: 'Dueño', ADMIN: 'Administrador', OPERATOR: 'Operador',
  FEED: 'Alimento', MEDICATION: 'Medicamentos', TRANSPORT: 'Transporte',
  MAINTENANCE: 'Mantenimiento', OTHER: 'Otros',
};

const dateFields = new Set(['entryDate', 'recordDate', 'saleDate', 'expenseDate']);
const numericFields = new Set(['currentBirds', 'eggsTotal', 'goodEggs', 'feedKg', 'mortality', 'produced', 'sold', 'available', 'amount', 'total']);

function cell(field, value, farm, lots) {
  if (field === 'lotId') return lots.find((lot) => lot.id === value)?.code ?? value;
  if (dateFields.has(field)) return value ? showDate(value) : '—';
  if (['amount', 'total'].includes(field)) return value == null ? '—' : `${showNumber(value)} ${farm.currency}`;
  if (field === 'active') return value ? 'Activo' : 'Inactivo';
  return Object.hasOwn(labels, value) ? labels[value] : value ?? '—';
}

function ConfirmAction({ action, token, done, cancel }) {
  const dialog = useRef(null);
  const [reason, setReason] = useState('');
  const [pendingBody, setPendingBody] = useState(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [key] = useState(() => action.idempotent ? crypto.randomUUID() : undefined);

  useEffect(() => {
    const element = dialog.current;
    element.showModal();
    return () => element.close();
  }, []);

  async function confirm(event) {
    event.preventDefault();
    if (!action.body && !reason.trim()) return;
    const payload = pendingBody ?? action.body ?? { reason: reason.trim() };
    setPendingBody(payload);
    setBusy(true);
    setError('');
    try {
      await request(action.path, {
        token, method: action.method ?? 'POST', body: payload,
        idempotencyKey: key, signal: AbortSignal.timeout(12000),
      });
      done();
    } catch (exception) {
      setError([404, 405].includes(exception.status)
        ? 'La API aún no permite completar esta acción en el módulo.'
        : exception.status ? exception.message : 'No se pudo confirmar el resultado. Puedes reintentar el mismo envío.');
      setBusy(false);
    }
  }

  const isDeactivate = action.label === 'Desactivar acceso';

  return <dialog ref={dialog} aria-labelledby="action-title" onCancel={(event) => {
    event.preventDefault();
    if (!busy) cancel();
  }}>
    <form className="action-form" onSubmit={confirm}>
      <h2 id="action-title">{action.label}</h2>
      <p>
        {isDeactivate
          ? <>Esta acción retirará el acceso de <strong>{action.target}</strong> a la granja. Confirma solo si deseas continuar.</>
          : <>Confirma el cambio para <strong>{action.target}</strong>.</>}
      </p>
      {!action.body && <label><span>Motivo</span><textarea value={reason} onChange={(event) => setReason(event.target.value)}
        maxLength={255} required readOnly={Boolean(pendingBody)} /></label>}
      {error && <p role="alert" aria-live="polite" className="filter-error">{error}</p>}
      <div className="action-buttons">
        <button type="button" className="secondary" onClick={cancel} disabled={busy} autoFocus>Cancelar</button>
        <button type="submit" className={isDeactivate ? 'danger-btn' : 'primary'} disabled={busy || (!action.body && !reason.trim())}>
          {busy ? 'Confirmando…' : isDeactivate ? 'Desactivar acceso' : 'Confirmar'}
        </button>
      </div>
    </form>
  </dialog>;
}

function ModuleRecords({ farm, module, token, filters, lots }) {
  const config = modules[module];
  const [state, retry] = useQuery(modulePath(farm.id, module, filters), token, !config.single);
  const [action, setAction] = useState(null);
  const [notice, setNotice] = useState('');

  if (state.loading) return <p className="panel state-panel" role="status">Cargando {module.toLowerCase()}…</p>;
  if (state.error) return <ConnectionError error={state.error} retry={retry}>
    {[404, 405].includes(state.error.status) ? 'La consulta no está disponible para esta granja.' : undefined}
  </ConnectionError>;
  const rows = config.single ? state.data.items : state.data;
  if (!Array.isArray(rows)) return <ConnectionError retry={retry}>La API devolvió una lista incompleta.</ConnectionError>;
  const fields = Object.entries(config.fields);
  const showActions = rows.some((row) => actionFor(farm, module, row));

  return <section className="panel operations-records">
    {notice && <p className="inline-notice" role="status" aria-live="polite">{notice}</p>}
    {rows.length === 0 ? <p className="empty-state" role="status">No hay registros para la selección actual.</p> :
      <div className="operations-scroll">
        <table aria-label={module}>
          <thead><tr>
            {fields.map(([field, name]) => <th key={field} scope="col" className={numericFields.has(field) ? 'num' : undefined}>{name}</th>)}
            {showActions && <th scope="col">Acciones</th>}
          </tr></thead>
          <tbody>{rows.map((row) => {
            const rowAction = actionFor(farm, module, row);
            return <tr key={row.id ?? row.userId ?? `${row.lotId}:${row.grade}`}>
              {fields.map(([field]) => <td key={field} className={numericFields.has(field) || dateFields.has(field) ? 'num' : undefined}>{cell(field, row[field], farm, lots)}</td>)}
              {showActions && <td>{rowAction && <button type="button" className="secondary action-trigger" onClick={() => setAction(rowAction)}>
                {rowAction.label}
              </button>}</td>}
            </tr>;
          })}</tbody>
        </table>
      </div>}
    {action && <ConfirmAction action={action} token={token} cancel={() => setAction(null)} done={() => {
      setAction(null);
      setNotice('La API confirmó el cambio.');
      retry();
    }} />}
  </section>;
}

function FilteredModule({ farm, token, module, lots }) {
  const config = modules[module];
  const [filters, setFilters] = useState(() => ({ ...lastWeek(farm.timezone), lotId: lots[0]?.id ?? '' }));
  const [draft, setDraft] = useState(filters);
  const [error, setError] = useState('');
  const change = ({ target }) => setDraft((previous) => ({ ...previous, [target.name]: target.value }));

  if (config.lot && !lots.length) return <p className="panel state-panel" role="status">Esta granja todavía no tiene lotes.</p>;

  return <>
    {(config.period || config.cutoff) && <form className="dashboard-filters panel" onSubmit={(event) => {
      event.preventDefault();
      if (config.period) {
        const validationError = formatIsoDateRangeError(draft.from, draft.to);
        if (validationError) {
          setError(validationError);
          return;
        }
      } else if (!isIsoDate(draft.to)) {
        setError('Ingresa una fecha de corte válida en formato DD/MM/AAAA.');
        return;
      }
      setError('');
      setFilters(draft);
    }}>
      {config.period && <DateField label="Desde" name="from" value={draft.from} onChange={change} required />}
      <DateField label={config.cutoff ? 'Fecha de corte' : 'Hasta'} name="to" value={draft.to} onChange={change} required />
      {config.lot && <label><span>Lote</span><select name="lotId" value={draft.lotId} onChange={change}>
        {lots.map((lot) => <option key={lot.id} value={lot.id}>{lot.code}</option>)}
      </select></label>}
      <button type="submit" className="primary">Aplicar filtros</button>
      {error && <p className="filter-error" role="alert" aria-live="polite">{error}</p>}
    </form>}
    <ModuleRecords key={JSON.stringify(filters)} {...{ farm, module, token, filters, lots }} />
  </>;
}

function WithLots({ farm, token, module }) {
  const [lots, retry] = useQuery(`/farms/${encodeURIComponent(farm.id)}/lots`, token, true);
  if (lots.loading) return <p className="panel state-panel" role="status">Cargando lotes…</p>;
  if (lots.error) return <ConnectionError error={lots.error} retry={retry} />;
  return <FilteredModule {...{ farm, token, module }} lots={lots.data} />;
}

export default function Operations({ farm, token, module }) {
  return ['Producción', 'Inventario'].includes(module) ? <WithLots {...{ farm, token, module }} />
    : <FilteredModule {...{ farm, token, module }} lots={[]} />;
}
