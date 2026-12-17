export class ApiError extends Error {
  constructor(status, message, traceId) {
    super(message);
    this.status = status;
    this.traceId = traceId;
  }
}

export async function request(path, { token, credentials, body = credentials, method = body ? 'POST' : 'GET', idempotencyKey, signal } = {}) {
  const headers = { Accept: 'application/json' };
  if (token) headers.Authorization = `Bearer ${token}`;
  if (body) headers['Content-Type'] = 'application/json';
  if (idempotencyKey) headers['Idempotency-Key'] = idempotencyKey;

  const response = await fetch(`/api/v1${path}`, {
    headers,
    method,
    body: body ? JSON.stringify(body) : undefined,
    signal,
    cache: 'no-store',
  });
  const data = await response.json().catch(() => null);
  if (!response.ok) {
    throw new ApiError(response.status, data?.message ?? 'No pudimos completar la consulta.', data?.traceId);
  }
  if (!data || typeof data !== 'object' || Array.isArray(data)) {
    throw new ApiError(response.status, 'La API devolvió una respuesta inesperada.');
  }
  return data;
}

export async function listAll(path, options) {
  const items = [];
  const seen = new Set();
  let cursor;
  do {
    const params = new URLSearchParams({ limit: '100' });
    if (cursor) params.set('cursor', cursor);
    const separator = path.includes('?') ? '&' : '?';
    const page = await request(`${path}${separator}${params}`, options);
    if (!Array.isArray(page.items) || (page.nextCursor && seen.has(page.nextCursor))) {
      throw new ApiError(200, 'La API devolvió una lista incompleta.');
    }
    items.push(...page.items);
    cursor = page.nextCursor;
    if (cursor) seen.add(cursor);
  } while (cursor);
  return items;
}

export function dashboardPath(farmId, filters) {
  const params = new URLSearchParams({ from: filters.from, to: filters.to });
  if (filters.lotId) params.set('lotId', filters.lotId);
  return `/farms/${encodeURIComponent(farmId)}/dashboard?${params}`;
}

export function comparisonPath(farmId, { baseline, comparison }) {
  const params = new URLSearchParams({
    from: baseline.from,
    to: baseline.to,
    compareFrom: comparison.from,
    compareTo: comparison.to,
  });
  if (baseline.lotId) params.set('lotId', baseline.lotId);
  if (comparison.lotId) params.set('compareLotId', comparison.lotId);
  return `/farms/${encodeURIComponent(farmId)}/reports/comparison?${params}`;
}
