/** Minimal `fetch` stub: answers by "METHOD path" and records the calls. */
export type Reply = { status?: number; body?: unknown };

export function mockFetch(routes: Record<string, Reply | ((init: RequestInit) => Reply)>) {
  const calls: { method: string; path: string; init: RequestInit }[] = [];
  const fetchMock = jest.fn(async (input: RequestInfo | URL, init: RequestInit = {}) => {
    const url = new URL(String(input));
    const method = (init.method ?? 'GET').toUpperCase();
    calls.push({ method, path: url.pathname, init });
    const route = routes[`${method} ${url.pathname}`];
    if (!route) return new Response(JSON.stringify({ status: 404, detail: 'not mocked' }), { status: 404 });
    const reply = typeof route === 'function' ? route(init) : route;
    const status = reply.status ?? 200;
    return new Response(reply.body === undefined ? '' : JSON.stringify(reply.body), { status });
  });
  global.fetch = fetchMock as unknown as typeof fetch;
  return { calls, fetchMock };
}
