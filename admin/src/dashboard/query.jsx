import { useEffect, useState } from 'react';
import { listAll, request } from './api.js';

export function lastWeek(timezone) {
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

export function useQuery(path, token, collection = false) {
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
