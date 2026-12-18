import { API_BASE_URL } from '@/config';

/**
 * HTTP client for the ClubNesh backend. Every request carries the session token (`Authorization: Bearer …`) and the
 * active club (`X-Club-Id`, design decision 3). Errors arrive as RFC 9457 problem responses and are raised as
 * {@link ApiError}.
 */

export type Credentials = { token: string | null; clubId: string | null };

let credentials: Credentials = { token: null, clubId: null };
let onUnauthorized: (() => void) | null = null;

/** Called by the session provider whenever login state or the active club changes. */
export function setCredentials(next: Credentials): void {
  credentials = next;
}

export function getCredentials(): Credentials {
  return credentials;
}

/** The session provider registers a handler that logs out when the server rejects the token (401). */
export function setUnauthorizedHandler(handler: (() => void) | null): void {
  onUnauthorized = handler;
}

export class ApiError extends Error {
  constructor(
    readonly status: number,
    /** Translated message from the server (`detail`), or empty for network errors. */
    readonly detail: string,
    /** Field errors (`errors` map field → message) for validation failures. */
    readonly fieldErrors: Record<string, string> = {},
    /** All further properties of the problem response. */
    readonly properties: Record<string, unknown> = {},
  ) {
    super(detail || `HTTP ${status}`);
    this.name = 'ApiError';
  }

  /** True when no answer came back (offline, DNS, CORS); status 0. */
  get isNetworkError(): boolean {
    return this.status === 0;
  }
}

export type Query = Record<string, string | number | boolean | null | undefined | (string | number)[]>;

export function buildUrl(path: string, query?: Query): string {
  const url = `${API_BASE_URL}${path}`;
  if (!query) return url;
  const parts: string[] = [];
  for (const [key, value] of Object.entries(query)) {
    if (value === undefined || value === null || value === '') continue;
    const values = Array.isArray(value) ? value : [value];
    for (const v of values) parts.push(`${encodeURIComponent(key)}=${encodeURIComponent(String(v))}`);
  }
  return parts.length ? `${url}?${parts.join('&')}` : url;
}

export function authHeaders(): Record<string, string> {
  const headers: Record<string, string> = {};
  if (credentials.token) headers.Authorization = `Bearer ${credentials.token}`;
  if (credentials.clubId) headers['X-Club-Id'] = credentials.clubId;
  return headers;
}

type RequestOptions = {
  query?: Query;
  /** JSON body; use `form` for multipart uploads. */
  body?: unknown;
  form?: FormData;
  signal?: AbortSignal;
};

async function send(method: string, path: string, options: RequestOptions = {}): Promise<Response> {
  const headers: Record<string, string> = { Accept: 'application/json, application/problem+json, */*', ...authHeaders() };
  let body: BodyInit | undefined;
  if (options.form) {
    body = options.form;
  } else if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json';
    body = JSON.stringify(options.body);
  }
  let response: Response;
  try {
    response = await fetch(buildUrl(path, options.query), { method, headers, body, signal: options.signal });
  } catch (error) {
    if ((error as Error)?.name === 'AbortError') throw error;
    throw new ApiError(0, '');
  }
  if (!response.ok) {
    throw await toApiError(response);
  }
  return response;
}

export async function toApiError(response: Response): Promise<ApiError> {
  let problem: Record<string, unknown> = {};
  try {
    const text = await response.text();
    problem = text ? (JSON.parse(text) as Record<string, unknown>) : {};
  } catch {
    problem = {};
  }
  if (response.status === 401 && credentials.token) {
    onUnauthorized?.();
  }
  const { detail, errors, type: _type, title: _title, status: _status, instance: _instance, ...rest } = problem;
  return new ApiError(
    response.status,
    typeof detail === 'string' ? detail : '',
    errors && typeof errors === 'object' ? (errors as Record<string, string>) : {},
    rest,
  );
}

async function json<T>(response: Response): Promise<T> {
  const text = await response.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

export const api = {
  get: async <T>(path: string, query?: Query, signal?: AbortSignal) =>
    json<T>(await send('GET', path, { query, signal })),
  post: async <T = void>(path: string, body?: unknown, query?: Query) =>
    json<T>(await send('POST', path, { body, query })),
  put: async <T = void>(path: string, body?: unknown, query?: Query) =>
    json<T>(await send('PUT', path, { body, query })),
  delete: async <T = void>(path: string, query?: Query) => json<T>(await send('DELETE', path, { query })),
  /** Multipart upload (`file` parts etc.). */
  upload: async <T>(path: string, form: FormData, query?: Query, method: 'POST' | 'PUT' = 'POST') =>
    json<T>(await send(method, path, { form, query })),
  /** Raw response, e.g. for binary content (PDF, ZIP, CSV). */
  raw: (path: string, query?: Query) => send('GET', path, { query }),
};
