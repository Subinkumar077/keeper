const configuredApiBase = import.meta.env.VITE_API_BASE?.trim() ?? '';

export const API_BASE = configuredApiBase.replace(/\/+$/, '');
export const API_BASE_LABEL = API_BASE || 'same origin';

export async function fetchJson<TResponse, TBody = undefined>(
  path: string,
  options: Omit<RequestInit, 'body'> & { body?: TBody } = {},
): Promise<TResponse> {
  const normalizedPath = path.startsWith('/') ? path : `/${path}`;
  const { body: jsonBody, ...requestOptions } = options;
  const headers = new Headers(requestOptions.headers);
  if (!headers.has('Accept')) {
    headers.set('Accept', 'application/json');
  }
  if (jsonBody !== undefined && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }

  const response = await fetch(`${API_BASE}${normalizedPath}`, {
    ...requestOptions,
    headers,
    body: jsonBody === undefined ? undefined : JSON.stringify(jsonBody),
  });
  const body = await response.text();
  let payload: unknown;

  if (body) {
    try {
      payload = JSON.parse(body);
    } catch {
      if (response.ok) {
        throw new Error('The API returned invalid JSON.');
      }
    }
  }

  if (!response.ok) {
    if (
      typeof payload === 'object'
      && payload !== null
      && 'error' in payload
      && typeof payload.error === 'string'
      && payload.error.trim()
    ) {
      throw new Error(payload.error);
    }
    throw new Error(`Request failed with status ${response.status}.`);
  }

  if (payload === undefined) {
    throw new Error('The API returned an empty response.');
  }

  return payload as TResponse;
}
