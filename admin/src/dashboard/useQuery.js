import { useEffect, useState } from 'react';
import { listAll, request } from './api.js';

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
