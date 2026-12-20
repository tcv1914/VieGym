// API client cho trang quản trị (docs/31 §5, docs/51 §6).
// Phiên admin nằm trong cookie HttpOnly (JS không đọc được); client chỉ giữ csrfToken trong bộ nhớ và
// gửi header X-CSRF-Token cho request ghi. 401 / 403 CSRF_INVALID → refresh đúng một lần rồi gửi lại.
// Chỉ đăng xuất ở client khi máy chủ từ chối phiên; lỗi tạm thời (mất mạng, 5xx) giữ phiên và báo lỗi.

export interface ApiErrorBody {
  code?: string;
  message?: string;
  /** Chi tiết riêng của từng lỗi (vd. currentRevision, workoutLogId). */
  data?: Record<string, unknown> | null;
  errors?: { field?: string; code?: string; message?: string }[];
  correlationId?: string;
  [key: string]: unknown;
}

export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly fieldErrors: Record<string, string>;
  readonly details: Record<string, unknown>;
  readonly correlationId: string | undefined;
  readonly body: ApiErrorBody;
  /** Số giây phải chờ (header Retry-After của 429), nếu có. */
  readonly retryAfterSeconds: number | undefined;

  constructor(
    status: number,
    body: ApiErrorBody,
    headerCorrelationId?: string | null,
    retryAfter?: string | null,
  ) {
    super(body.message ?? `Lỗi ${status}`);
    this.status = status;
    this.code = body.code ?? 'UNKNOWN';
    const fields: Record<string, string> = {};
    for (const e of body.errors ?? []) {
      if (e.field && !(e.field in fields)) fields[e.field] = e.message ?? e.code ?? '';
    }
    this.fieldErrors = fields;
    this.details = body.data && typeof body.data === 'object' ? body.data : {};
    this.correlationId = body.correlationId ?? headerCorrelationId ?? undefined;
    this.body = body;
    const secs = retryAfter ? Number(retryAfter) : NaN;
    this.retryAfterSeconds = Number.isFinite(secs) && secs > 0 ? Math.ceil(secs) : undefined;
  }
}

export interface SessionUser {
  id: string;
  email: string;
  role: 'USER' | 'ADMIN';
  /** Backend admin web không trả họ tên; để trống thì UI dùng email. */
  fullName?: string;
}

interface AuthData {
  admin: SessionUser;
  csrfToken?: string;
}

/** Lý do phiên kết thúc: 'expired' = máy chủ từ chối giữa chừng; 'logout' = người dùng chủ động đăng xuất. */
export type SessionEndReason = 'expired' | 'logout';

type FetchFn = typeof fetch;

const AUTH = '/api/v1/admin/auth';
const SAFE_METHODS = new Set(['GET', 'HEAD', 'OPTIONS']);

export class ApiClient {
  // Token đăng nhập nằm trong cookie HttpOnly; trong bộ nhớ chỉ có csrfToken.
  private csrfToken: string | null = null;
  private currentUser: SessionUser | null = null;
  private refreshing: Promise<boolean> | null = null;
  private bootstrapping: Promise<SessionUser | null> | null = null;
  private loggingOut = false;
  private readonly listeners = new Set<(user: SessionUser | null, reason?: SessionEndReason) => void>();

  constructor(private readonly fetchFn: FetchFn = (...args) => fetch(...args)) {}

  get user(): SessionUser | null {
    return this.currentUser;
  }

  onSessionChange(listener: (user: SessionUser | null, reason?: SessionEndReason) => void): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  async login(email: string, password: string): Promise<SessionUser> {
    const data = await this.send<AuthData>('POST', `${AUTH}/login`, { email, password });
    this.csrfToken = data.csrfToken ?? null;
    this.setUser(data.admin);
    return data.admin;
  }

  /**
   * Khởi động app: refresh (đọc cookie refresh, lấy lại csrfToken sau khi tải trang) rồi hỏi danh tính.
   * Không có phiên hợp lệ → null (hiện màn đăng nhập). Lỗi tạm thời khi refresh (mất mạng, 5xx, 429) thì
   * ném lỗi ra để UI báo "không kết nối được máy chủ" thay vì nhầm với "chưa đăng nhập".
   */
  bootstrap(): Promise<SessionUser | null> {
    // Dùng chung một lần chạy (StrictMode gắn effect hai lần; refresh token xoay vòng nên không gọi hai lần).
    this.bootstrapping ??= this.doBootstrap().finally(() => {
      this.bootstrapping = null;
    });
    return this.bootstrapping;
  }

  private async doBootstrap(): Promise<SessionUser | null> {
    // Lỗi tạm thời (mất mạng, 5xx): chưa biết phiên còn không; ném lỗi, cookie vẫn giữ nguyên.
    if (!(await this.refresh())) return null;
    try {
      const data = await this.send<{ admin: SessionUser }>('GET', `${AUTH}/session`);
      this.setUser(data.admin);
      return data.admin;
    } catch (e) {
      // Refresh vừa thành công (đã có admin): lỗi tạm thời thì giữ phiên, chỉ 401/403 mới kết thúc.
      if (e instanceof ApiError && (e.status === 401 || e.status === 403)) {
        this.clear();
        return null;
      }
      return this.currentUser;
    }
  }

  /**
   * Đăng xuất thật trên máy chủ. csrfToken lệch (vd. mở admin ở 2 tab, tab kia đã refresh) → 403
   * CSRF_INVALID: refresh để lấy csrfToken mới rồi gửi lại đúng một lần; refresh thất bại nghĩa là phiên
   * đã hết/bị thu hồi trên máy chủ (cookie đã bị xóa) nên coi là đăng xuất xong.
   * Luôn xóa trạng thái ở client. Trả về false nếu KHÔNG xác nhận được phiên trên máy chủ đã bị thu hồi
   * (mất mạng, 5xx...) để UI có thể cảnh báo người dùng.
   */
  async logout(): Promise<boolean> {
    let revoked = true;
    this.loggingOut = true;
    try {
      await this.send('POST', `${AUTH}/logout`);
    } catch (e) {
      if (e instanceof ApiError && e.status === 403 && e.code === 'CSRF_INVALID') {
        try {
          if (await this.refresh()) await this.send('POST', `${AUTH}/logout`);
        } catch {
          revoked = false;
        }
      } else {
        revoked = false;
      }
    }
    this.clear('logout');
    this.loggingOut = false;
    return revoked;
  }

  get<T>(path: string): Promise<T> {
    return this.request<T>('GET', path);
  }

  post<T>(path: string, body: unknown): Promise<T> {
    return this.request<T>('POST', path, body);
  }

  put<T>(path: string, body: unknown): Promise<T> {
    return this.request<T>('PUT', path, body);
  }

  patch<T>(path: string, body: unknown): Promise<T> {
    return this.request<T>('PATCH', path, body);
  }

  delete<T>(path: string): Promise<T> {
    return this.request<T>('DELETE', path);
  }

  private async request<T>(method: string, path: string, body?: unknown): Promise<T> {
    try {
      return await this.send<T>(method, path, body);
    } catch (e) {
      const retryable =
        e instanceof ApiError && (e.status === 401 || (e.status === 403 && e.code === 'CSRF_INVALID'));
      if (retryable) {
        // Access cookie hết hạn / csrfToken lệch: refresh một lần rồi gửi lại đúng một lần.
        if (await this.refresh()) {
          try {
            return await this.send<T>(method, path, body);
          } catch (retry) {
            if (retry instanceof ApiError && retry.status === 401) this.clear();
            throw retry;
          }
        }
        throw e;
      }
      // Bị khóa giữa chừng: kết thúc phiên ở client.
      if (e instanceof ApiError && e.code === 'ACCOUNT_LOCKED') this.clear();
      throw e;
    }
  }

  /**
   * Nhiều request cùng gặp 401 chỉ refresh một lần (refresh token xoay vòng). Máy chủ từ chối phiên
   * (401/403) → kết thúc phiên ở client, trả false. Lỗi tạm thời (mất mạng, 5xx, 429) → ném lỗi đó ra và
   * GIỮ phiên, để màn hình báo lỗi thay vì đá về màn đăng nhập.
   */
  private refresh(): Promise<boolean> {
    if (!this.refreshing) {
      this.refreshing = (async () => {
        try {
          const data = await this.send<AuthData>('POST', `${AUTH}/refresh`);
          this.csrfToken = data.csrfToken ?? null;
          this.setUser(data.admin);
          return true;
        } catch (e) {
          if (e instanceof ApiError && (e.status === 401 || e.status === 403)) {
            this.clear();
            return false;
          }
          throw e;
        } finally {
          this.refreshing = null;
        }
      })();
    }
    return this.refreshing;
  }

  private async send<T>(method: string, path: string, body?: unknown): Promise<T> {
    const headers: Record<string, string> = { Accept: 'application/json' };
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    if (!SAFE_METHODS.has(method) && this.csrfToken) headers['X-CSRF-Token'] = this.csrfToken;
    let response: Response;
    try {
      response = await this.fetchFn(path, {
        method,
        headers,
        credentials: 'include',
        body: body === undefined ? undefined : JSON.stringify(body),
      });
    } catch {
      throw new ApiError(0, { code: 'NETWORK_ERROR', message: 'Không kết nối được máy chủ' });
    }
    if (response.status === 204) return undefined as T;
    const text = await response.text();
    let json: unknown = undefined;
    if (text) {
      try {
        json = JSON.parse(text);
      } catch {
        json = undefined;
      }
    }
    if (!response.ok) {
      const errorBody = (json && typeof json === 'object' ? json : {}) as ApiErrorBody;
      throw new ApiError(
        response.status,
        errorBody,
        response.headers?.get('X-Correlation-Id'),
        response.headers?.get('Retry-After'),
      );
    }
    // Envelope {success, message, data}: trả riêng `data`.
    if (json && typeof json === 'object' && typeof (json as { success?: unknown }).success === 'boolean') {
      return (json as { data: T }).data;
    }
    return json as T;
  }

  private clear(reason: SessionEndReason = 'expired') {
    this.csrfToken = null;
    this.setUser(null, this.loggingOut ? 'logout' : reason);
  }

  private setUser(user: SessionUser | null, reason?: SessionEndReason) {
    if (user === null && this.currentUser === null) return;
    this.currentUser = user;
    for (const listener of this.listeners) listener(user, reason);
  }
}

export const api = new ApiClient();

/** Thông báo chung cho lỗi không gắn với trường nào. */
export function describeError(e: unknown): string {
  if (e instanceof ApiError) {
    switch (e.code) {
      case 'VERSION_CONFLICT':
        return 'Dữ liệu đã được sửa ở nơi khác. Hãy tải lại rồi sửa tiếp.';
      case 'FORBIDDEN':
        return 'Bạn không có quyền thực hiện chức năng này.';
      case 'ACCOUNT_LOCKED':
        return 'Tài khoản đã bị khóa.';
      case 'RATE_LIMITED':
        return e.retryAfterSeconds
          ? `Thử quá nhiều lần. Vui lòng thử lại sau ${e.retryAfterSeconds} giây.`
          : 'Thử quá nhiều lần. Vui lòng thử lại sau ít phút.';
      default:
        return e.message;
    }
  }
  return 'Đã có lỗi xảy ra';
}
