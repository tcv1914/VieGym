import { describe, expect, it, vi } from 'vitest';
import { ApiClient, ApiError, describeError } from '../api/client';

type Handler = (url: string, init: RequestInit) => Response | Promise<Response>;

function json(status: number, body?: unknown, headers: Record<string, string> = {}): Response {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', ...headers },
  });
}

const admin = { id: 'a1', email: 'a@x.vn', role: 'ADMIN' };
const ok = (data: unknown) => json(200, { success: true, message: 'OK', data });
const authData = (n: number) => ok({ admin, expiresIn: 900, csrfToken: `csrf-${n}` });

function client(handler: Handler) {
  const calls: { url: string; init: RequestInit }[] = [];
  const fetchFn = vi.fn(async (url: RequestInfo | URL, init?: RequestInit) => {
    calls.push({ url: String(url), init: init ?? {} });
    return handler(String(url), init ?? {});
  });
  return { api: new ApiClient(fetchFn as unknown as typeof fetch), calls };
}

const header = (init: RequestInit, name: string) => (init.headers as Record<string, string>)[name];

describe('ApiClient (cookie + CSRF)', () => {
  it('login gửi credentials include và không lưu token vào localStorage/sessionStorage', async () => {
    const { api, calls } = client(() => authData(1));
    const user = await api.login('a@x.vn', 'Matkhau123');
    expect(user.email).toBe('a@x.vn');
    expect(calls[0].url).toBe('/api/v1/admin/auth/login');
    expect(calls[0].init.credentials).toBe('include');
    expect(header(calls[0].init, 'Authorization')).toBeUndefined();
    const dump = JSON.stringify({ ...localStorage }) + JSON.stringify({ ...sessionStorage });
    expect(dump).not.toContain('csrf-1');
    expect(localStorage.length + sessionStorage.length).toBe(0);
  });

  it('request ghi gửi X-CSRF-Token, request đọc thì không', async () => {
    const { api, calls } = client((url) => (url.endsWith('/auth/login') ? authData(1) : ok({ ok: true })));
    await api.login('a@x.vn', 'Matkhau123');
    await api.put('/api/v1/admin/foods/1', { a: 1 });
    await api.get('/api/v1/admin/foods');
    expect(header(calls[1].init, 'X-CSRF-Token')).toBe('csrf-1');
    expect(calls[1].init.credentials).toBe('include');
    expect(header(calls[2].init, 'X-CSRF-Token')).toBeUndefined();
  });

  it('401 → refresh một lần → gửi lại thành công (nhiều request chung một refresh)', async () => {
    let refreshes = 0;
    let fresh = false;
    const { api, calls } = client((url) => {
      if (url.endsWith('/auth/login')) return authData(1);
      if (url.endsWith('/auth/refresh')) {
        refreshes++;
        fresh = true;
        return authData(2);
      }
      return fresh ? ok({ ok: true }) : json(401, { code: 'UNAUTHORIZED' });
    });
    await api.login('a@x.vn', 'Matkhau123');
    const results = await Promise.all([api.get('/api/v1/admin/foods'), api.get('/api/v1/admin/users')]);
    expect(results).toEqual([{ ok: true }, { ok: true }]);
    expect(refreshes).toBe(1);
    const refresh = calls.find((c) => c.url.endsWith('/auth/refresh'))!;
    expect(refresh.init.body).toBeUndefined();
    expect(refresh.init.credentials).toBe('include');
    expect(api.user).not.toBeNull();
  });

  it('403 CSRF_INVALID → refresh lấy csrf mới → gửi lại với token mới', async () => {
    const { api, calls } = client((url, init) => {
      if (url.endsWith('/auth/login')) return authData(1);
      if (url.endsWith('/auth/refresh')) return authData(2);
      return header(init, 'X-CSRF-Token') === 'csrf-2' ? ok({ saved: true }) : json(403, { code: 'CSRF_INVALID' });
    });
    await api.login('a@x.vn', 'Matkhau123');
    expect(await api.post('/api/v1/admin/foods', {})).toEqual({ saved: true });
    expect(calls.filter((c) => c.url.endsWith('/auth/refresh'))).toHaveLength(1);
  });

  it('refresh thất bại thì kết thúc phiên và báo listener', async () => {
    const seen: (string | null)[] = [];
    const { api } = client((url) => {
      if (url.endsWith('/auth/login')) return authData(1);
      if (url.endsWith('/auth/refresh')) return json(401, { code: 'INVALID_REFRESH_TOKEN' });
      return json(401, { code: 'UNAUTHORIZED' });
    });
    api.onSessionChange((u) => seen.push(u?.email ?? null));
    await api.login('a@x.vn', 'Matkhau123');
    await expect(api.get('/api/v1/admin/foods')).rejects.toBeInstanceOf(ApiError);
    expect(api.user).toBeNull();
    expect(seen).toEqual(['a@x.vn', null]);
  });

  it('refresh gặp lỗi tạm thời (500 / mất mạng) thì báo lỗi nhưng giữ phiên', async () => {
    let down = false;
    const { api } = client((url) => {
      if (url.endsWith('/auth/login')) return authData(1);
      if (url.endsWith('/auth/refresh')) {
        if (down) throw new TypeError('Failed to fetch');
        return json(500, { code: 'INTERNAL_ERROR', message: 'Lỗi máy chủ' });
      }
      return json(401, { code: 'UNAUTHORIZED' });
    });
    await api.login('a@x.vn', 'Matkhau123');
    await expect(api.get('/api/v1/admin/foods')).rejects.toMatchObject({ status: 500 });
    expect(api.user).not.toBeNull();
    down = true;
    await expect(api.get('/api/v1/admin/foods')).rejects.toMatchObject({ code: 'NETWORK_ERROR' });
    expect(api.user).not.toBeNull();
  });

  it('403 FORBIDDEN không refresh và không đăng xuất', async () => {
    const { api, calls } = client((url) =>
      url.endsWith('/auth/login') ? authData(1) : json(403, { code: 'FORBIDDEN', message: 'x' }));
    await api.login('a@x.vn', 'Matkhau123');
    await expect(api.get('/api/v1/admin/foods')).rejects.toMatchObject({ status: 403, code: 'FORBIDDEN' });
    expect(api.user).not.toBeNull();
    expect(calls.some((c) => c.url.endsWith('/auth/refresh'))).toBe(false);
  });

  it('bootstrap: refresh rồi session; có phiên → trả admin và có csrf cho request ghi', async () => {
    const { api, calls } = client((url) => {
      if (url.endsWith('/auth/refresh')) return authData(7);
      if (url.endsWith('/auth/session')) return ok({ admin, expiresAt: '2030-01-01T00:00:00Z' });
      return ok({});
    });
    expect((await api.bootstrap())?.email).toBe('a@x.vn');
    expect(calls.map((c) => c.url)).toEqual(['/api/v1/admin/auth/refresh', '/api/v1/admin/auth/session']);
    await api.post('/api/v1/admin/foods', {});
    expect(header(calls[2].init, 'X-CSRF-Token')).toBe('csrf-7');
  });

  it('bootstrap không có phiên (401) → null, không gọi session', async () => {
    const { api, calls } = client(() => json(401, { code: 'INVALID_REFRESH_TOKEN' }));
    expect(await api.bootstrap()).toBeNull();
    expect(api.user).toBeNull();
    expect(calls).toHaveLength(1);
  });

  it('logout gửi CSRF và xóa phiên; vẫn xóa kể cả khi request lỗi', async () => {
    let down = false;
    const { api, calls } = client((url) => {
      if (down) throw new TypeError('Failed to fetch');
      return url.endsWith('/auth/login') ? authData(1) : ok(null);
    });
    await api.login('a@x.vn', 'Matkhau123');
    await api.logout();
    expect(calls[1].url).toBe('/api/v1/admin/auth/logout');
    expect(header(calls[1].init, 'X-CSRF-Token')).toBe('csrf-1');
    expect(api.user).toBeNull();

    await api.login('a@x.vn', 'Matkhau123');
    down = true;
    expect(await api.logout()).toBe(false);
    expect(api.user).toBeNull();
  });

  it('logout với csrf cũ (tab khác đã refresh) → refresh rồi gửi lại logout với csrf mới', async () => {
    let revoked = false;
    const { api, calls } = client((url, init) => {
      if (url.endsWith('/auth/login')) return authData(1);
      if (url.endsWith('/auth/refresh')) return authData(2);
      if (header(init, 'X-CSRF-Token') !== 'csrf-2') return json(403, { code: 'CSRF_INVALID' });
      revoked = true;
      return ok(null);
    });
    await api.login('a@x.vn', 'Matkhau123');
    expect(await api.logout()).toBe(true);
    expect(revoked).toBe(true);
    expect(calls.map((c) => c.url.split('/').pop())).toEqual(['login', 'logout', 'refresh', 'logout']);
    expect(api.user).toBeNull();
  });

  it('429 giữ Retry-After; mô tả có số giây chờ', async () => {
    const { api } = client(() => json(429, { code: 'RATE_LIMITED', message: 'x' }, { 'Retry-After': '120' }));
    const err = (await api.login('a@x.vn', 'x').catch((e) => e)) as ApiError;
    expect(err.status).toBe(429);
    expect(err.retryAfterSeconds).toBe(120);
    expect(describeError(err)).toContain('120');
  });

  it('giữ fieldErrors và trường thêm của body lỗi (409 VERSION_CONFLICT)', async () => {
    const { api } = client((url) => {
      if (url.endsWith('/auth/login')) return authData(1);
      if (url.includes('/foods/1')) return json(409, { code: 'VERSION_CONFLICT', message: 'x', data: { currentRevision: 3 } });
      return json(400, { code: 'VALIDATION_ERROR', message: 'Dữ liệu không hợp lệ', data: null, errors: [{ field: 'source', code: 'REQUIRED', message: 'Thiếu' }], correlationId: 'c1' });
    });
    await api.login('a@x.vn', 'Matkhau123');
    const conflict = (await api.put('/api/v1/admin/foods/1', {}).catch((e) => e)) as ApiError;
    expect(conflict.details.currentRevision).toBe(3);
    expect(describeError(conflict)).toContain('tải lại');
    const invalid = (await api.post('/api/v1/admin/foods', {}).catch((e) => e)) as ApiError;
    expect(invalid.fieldErrors).toEqual({ source: 'Thiếu' });
  });

  it('bóc data khỏi envelope; 204 trả undefined; lỗi lấy correlationId từ header', async () => {
    const { api } = client((url) => {
      if (url.endsWith('/204')) return json(204);
      if (url.endsWith('/boom')) {
        return new Response(JSON.stringify({ success: false, code: 'INTERNAL', message: 'x', data: null }), {
          status: 500,
          headers: { 'X-Correlation-Id': 'hdr-1' },
        });
      }
      return ok({ content: [1], totalElements: 1 });
    });
    expect(await api.get('/api/v1/admin/foods')).toEqual({ content: [1], totalElements: 1 });
    expect(await api.get('/204')).toBeUndefined();
    const err = (await api.get('/boom').catch((e) => e)) as ApiError;
    expect(err.correlationId).toBe('hdr-1');
  });

  it('lỗi mạng thành NETWORK_ERROR', async () => {
    const { api } = client(() => {
      throw new TypeError('Failed to fetch');
    });
    await expect(api.get('/api/v1/admin/foods')).rejects.toMatchObject({ code: 'NETWORK_ERROR' });
  });
});
