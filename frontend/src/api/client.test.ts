import { afterEach, describe, expect, it, vi } from 'vitest';
import { ApiError, buildUrl, describeError, request, setTokenProvider } from './client';

const jsonResponse = (status: number, body: unknown, headers: Record<string, string> = {}) =>
  new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json', ...headers } });

describe('api client', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    setTokenProvider(async () => null);
  });

  it('builds query strings without empty values', () => {
    expect(buildUrl('/x', { a: 1, b: '', c: undefined, d: null, e: 'y z' })).toBe('/x?a=1&e=y+z');
    expect(buildUrl('/x')).toBe('/x');
  });

  it('sends auth, If-Match and Idempotency-Key headers and returns the ETag', async () => {
    setTokenProvider(async () => 'token-123');
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(jsonResponse(200, { ok: true }, { ETag: '"3"' }));

    const result = await request<{ ok: boolean }>('/thing', { method: 'PUT', body: { a: 1 }, ifMatch: '"2"', idempotencyKey: 'k1' });

    expect(result).toEqual({ data: { ok: true }, etag: '"3"', status: 200 });
    const [, init] = fetchMock.mock.calls[0];
    const headers = init!.headers as Record<string, string>;
    expect(headers.Authorization).toBe('Bearer token-123');
    expect(headers['If-Match']).toBe('"2"');
    expect(headers['Idempotency-Key']).toBe('k1');
    expect(init!.body).toBe('{"a":1}');
  });

  it('turns problem responses into ApiError with field errors', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      jsonResponse(422, {
        status: 422,
        code: 'invalid-definition',
        detail: 'The workflow definition has 2 problem(s)',
        requestId: 'req-1',
        errors: [
          { field: 'steps[0].config.url', message: 'is required' },
          { field: 'steps[0].config.url', message: 'must be absolute' },
        ],
      }),
    );

    const error = await request('/x').catch((e) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect(error.code).toBe('invalid-definition');
    expect(error.fieldErrors()).toEqual({ 'steps[0].config.url': 'is required; must be absolute' });
    expect(describeError(error)).toBe('The workflow definition has 2 problem(s) (request req-1)');
  });

  it('handles non-JSON error bodies and network failures', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(new Response('Bad gateway', { status: 502, statusText: 'Bad Gateway' }));
    const gateway = await request('/x').catch((e) => e);
    expect(gateway.status).toBe(502);
    expect(gateway.message).toBe('Bad gateway');

    vi.spyOn(globalThis, 'fetch').mockRejectedValueOnce(new TypeError('Failed to fetch'));
    const offline = await request('/x').catch((e) => e);
    expect(offline.status).toBe(0);
    expect(offline.message).toContain('could not be reached');
  });
});
