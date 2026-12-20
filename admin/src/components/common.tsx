import { createContext, useCallback, useContext, useEffect, useRef, useState, type MutableRefObject, type ReactNode } from 'react';
import type { Page, UserStatus } from '../api/types';
import { IconAlertCircle, IconCheckCircle } from './icons';

/** Các trang cần hiện: đầu, cuối, quanh trang hiện tại; null = dấu "…". */
export function pageWindow(current: number, total: number, radius = 1): (number | null)[] {
  if (total <= 0) return [];
  const pages = new Set<number>([0, total - 1]);
  for (let p = current - radius; p <= current + radius; p++) if (p >= 0 && p < total) pages.add(p);
  const sorted = [...pages].sort((a, b) => a - b);
  const out: (number | null)[] = [];
  sorted.forEach((p, i) => {
    if (i > 0) {
      const gap = p - sorted[i - 1];
      if (gap === 2) out.push(p - 1);
      else if (gap > 2) out.push(null);
    }
    out.push(p);
  });
  return out;
}

export function Pagination<T>({ page, onPage }: { page: Page<T> | null; onPage: (p: number, replace?: boolean) => void }) {
  // Trang trên URL vượt quá tổng số trang (vd. sau khi lọc hoặc xóa bớt dữ liệu): tự về trang cuối.
  const outOfRange = !!page && page.totalPages > 0 && page.page >= page.totalPages;
  const lastPage = page ? page.totalPages - 1 : 0;
  useEffect(() => {
    if (outOfRange) onPage(lastPage, true);
  }, [outOfRange, lastPage, onPage]);
  if (!page || outOfRange) return null;
  const from = page.totalElements === 0 ? 0 : page.page * page.size + 1;
  const to = Math.min((page.page + 1) * page.size, page.totalElements);
  return (
    <nav className="pagination" aria-label="Phân trang">
      <span className="pagination-meta">
        {page.totalElements === 0 ? (
          'Không có bản ghi'
        ) : (
          <>
            Hiển thị <strong>{from.toLocaleString('vi-VN')}–{to.toLocaleString('vi-VN')}</strong> trên{' '}
            <strong>{page.totalElements.toLocaleString('vi-VN')}</strong> bản ghi
          </>
        )}
      </span>
      {page.totalPages > 1 && (
        <div className="pagination-controls">
          <button
            type="button"
            className="btn-subtle"
            aria-label="Trang trước"
            disabled={page.page === 0}
            onClick={() => onPage(page.page - 1)}
          >
            ‹
          </button>
          {pageWindow(page.page, page.totalPages).map((p, i) =>
            p === null ? (
              <span key={`gap-${i}`} className="pagination-gap" aria-hidden="true">
                …
              </span>
            ) : (
              <button
                key={p}
                type="button"
                className={`btn-subtle pagination-num${p === page.page ? ' is-current' : ''}`}
                aria-label={`Trang ${p + 1}`}
                aria-current={p === page.page ? 'page' : undefined}
                onClick={() => p !== page.page && onPage(p)}
              >
                {p + 1}
              </button>
            ),
          )}
          <button
            type="button"
            className="btn-subtle"
            aria-label="Trang sau"
            disabled={!page.hasNext}
            onClick={() => onPage(page.page + 1)}
          >
            ›
          </button>
        </div>
      )}
    </nav>
  );
}

export function Alert({ kind, children }: { kind: 'error' | 'success' | 'info'; children: ReactNode }) {
  if (!children) return null;
  return (
    <div className={`alert alert-${kind}`} role={kind === 'error' ? 'alert' : 'status'}>
      <span className="alert-icon">
        {kind === 'success' ? <IconCheckCircle size={17} /> : <IconAlertCircle size={17} />}
      </span>
      <div className="alert-body">{children}</div>
    </div>
  );
}

/** Lỗi tải danh sách kèm nút "Thử lại". */
export function ListError({ error, onRetry }: { error: string | null; onRetry: () => void }) {
  if (!error) return null;
  return (
    <Alert kind="error">
      {error}{' '}
      <button type="button" onClick={onRetry}>
        Thử lại
      </button>
    </Alert>
  );
}

export const USER_STATUS_LABELS: Record<UserStatus, string> = {
  PENDING: 'Chờ xác minh',
  ACTIVE: 'Hoạt động',
  LOCKED: 'Đã khóa',
};

/** Huy hiệu trạng thái tài khoản dùng chung cho danh sách tài khoản và tổng quan. */
export function UserStatusBadge({ status }: { status: UserStatus }) {
  const cls = status === 'ACTIVE' ? 'badge-on' : status === 'LOCKED' ? 'badge-danger' : 'badge-off';
  return (
    <span className={`badge ${cls}`}>
      <span className="badge-dot" />
      {USER_STATUS_LABELS[status] ?? status}
    </span>
  );
}

export function StatusBadge({
  active,
  on = 'Hiển thị',
  off = 'Đã ẩn',
  offDanger = false,
}: {
  active: boolean;
  on?: string;
  off?: string;
  offDanger?: boolean;
}) {
  const cls = active ? 'badge-on' : offDanger ? 'badge-danger' : 'badge-off';
  return (
    <span className={`badge ${cls}`}>
      <span className="badge-dot" />
      {active ? on : off}
    </span>
  );
}

/** Ô nhập kèm nhãn và lỗi theo trường từ backend (fieldErrors). */
export function Field({
  label,
  error,
  children,
  hint,
}: {
  label: string;
  error?: string;
  hint?: string;
  children: ReactNode;
}) {
  return (
    <label className={`field${error ? ' field-invalid' : ''}`}>
      <span className="field-label">{label}</span>
      {children}
      {hint && !error && <span className="field-hint">{hint}</span>}
      {error && <span className="field-error">{error}</span>}
    </label>
  );
}

interface ModalGuard {
  dirtyRef: MutableRefObject<boolean>;
  busyRef: MutableRefObject<boolean>;
  /** +1 khi một form con bắt đầu bận, -1 khi xong (nhiều form con có thể bận cùng lúc). */
  setBusy: (delta: 1 | -1) => void;
  requestClose: () => void;
}

const ModalGuardContext = createContext<ModalGuard | null>(null);

/** Form trong Modal gọi hook này để báo "có thay đổi chưa lưu"; Modal sẽ hỏi lại trước khi đóng. */
export function useModalDirty(dirty: boolean): void {
  const guard = useContext(ModalGuardContext);
  useEffect(() => {
    if (!guard) return;
    guard.dirtyRef.current = dirty;
    return () => {
      guard.dirtyRef.current = false;
    };
  }, [guard, dirty]);
  useEffect(() => {
    if (!dirty) return;
    const onBeforeUnload = (e: BeforeUnloadEvent) => {
      e.preventDefault();
      e.returnValue = '';
    };
    window.addEventListener('beforeunload', onBeforeUnload);
    return () => window.removeEventListener('beforeunload', onBeforeUnload);
  }, [dirty]);
}

/** Form trong Modal báo "đang lưu": Modal không cho đóng bằng ×, Esc hay bấm nền cho tới khi xong. */
export function useModalBusy(busy: boolean): void {
  const guard = useContext(ModalGuardContext);
  useEffect(() => {
    if (!guard || !busy) return;
    guard.setBusy(1);
    return () => guard.setBusy(-1);
  }, [guard, busy]);
}

/** Hàm đóng có kiểm tra thay đổi chưa lưu; null nếu không nằm trong Modal (form tự gọi onCancel). */
export function useModalClose(): (() => void) | null {
  return useContext(ModalGuardContext)?.requestClose ?? null;
}

const FOCUSABLE =
  'a[href], button:not([disabled]), input:not([disabled]):not([type="hidden"]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])';

/** Hộp thoại tự vẽ (không dùng window.confirm/prompt). */
export function Modal({
  title,
  subtitle,
  size = 'lg',
  children,
  onClose,
  busy = false,
}: {
  title: string;
  subtitle?: string;
  size?: 'md' | 'lg';
  children: ReactNode;
  onClose: () => void;
  /** Đang lưu: chặn đóng bằng ×, Esc, bấm nền. (Form con cũng có thể báo qua useModalBusy.) */
  busy?: boolean;
}) {
  const ref = useRef<HTMLDivElement>(null);
  const dirtyRef = useRef(false);
  const busyRef = useRef(false);
  const busyCount = useRef(0);
  const confirmingRef = useRef(false);
  const [confirming, setConfirmingState] = useState(false);
  const [childBusy, setChildBusy] = useState(false);
  const setConfirming = (v: boolean) => {
    confirmingRef.current = v;
    setConfirmingState(v);
  };
  // onClose của trang thường là arrow mới mỗi lần render: giữ qua ref để requestClose ổn định.
  const onCloseRef = useRef(onClose);
  onCloseRef.current = onClose;
  const propBusyRef = useRef(busy);
  propBusyRef.current = busy;
  const requestClose = useCallback(() => {
    if (busyRef.current || propBusyRef.current) return;
    if (dirtyRef.current) {
      confirmingRef.current = true;
      setConfirmingState(true);
    } else onCloseRef.current();
  }, []);
  // Chỉ đặt focus khi mở; trang cha render lại không giật focus khỏi ô đang gõ. Đóng thì trả focus cho nút đã mở modal.
  useEffect(() => {
    const opener = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    const root = ref.current;
    const first =
      root?.querySelector<HTMLElement>('.modal-body input:not([disabled]):not([type="hidden"]):not([type="file"]), .modal-body textarea:not([disabled]), .modal-body select:not([disabled])') ??
      root?.querySelector<HTMLElement>('.modal-body button:not([disabled]), button:not([disabled])');
    first?.focus();
    return () => {
      if (opener && document.contains(opener)) opener.focus();
    };
  }, []);
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        if (confirmingRef.current) {
          confirmingRef.current = false;
          setConfirmingState(false);
        } else requestClose();
        return;
      }
      if (e.key !== 'Tab') return;
      const root = ref.current;
      if (!root) return;
      const items = [...root.querySelectorAll<HTMLElement>(FOCUSABLE)].filter((el) => el.getClientRects().length > 0 || el === document.activeElement);
      if (items.length === 0) return;
      const first = items[0];
      const last = items[items.length - 1];
      const active = document.activeElement;
      if (!root.contains(active)) {
        e.preventDefault();
        first.focus();
      } else if (e.shiftKey && active === first) {
        e.preventDefault();
        last.focus();
      } else if (!e.shiftKey && active === last) {
        e.preventDefault();
        first.focus();
      }
    };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, [requestClose]);
  const guard = useRef<ModalGuard>({
    dirtyRef,
    busyRef,
    setBusy: (delta) => {
      busyCount.current += delta;
      busyRef.current = busyCount.current > 0;
      setChildBusy(busyRef.current);
    },
    requestClose,
  });
  guard.current.requestClose = requestClose;
  const isBusy = busy || childBusy;
  return (
    <div className="modal-backdrop" onMouseDown={(e) => e.target === e.currentTarget && requestClose()}>
      <div className={`modal modal-${size}`} role="dialog" aria-modal="true" aria-label={title} ref={ref}>
        <div className="modal-header">
          <div>
            <h2>{title}</h2>
            {subtitle && <p className="modal-subtitle">{subtitle}</p>}
          </div>
          <button type="button" className="icon-button" aria-label="Đóng" disabled={isBusy} onClick={requestClose}>
            ×
          </button>
        </div>
        {confirming && (
          <div className="modal-confirm" role="alert">
            <p>Bạn có thay đổi chưa lưu. Đóng và bỏ các thay đổi này?</p>
            <div className="modal-confirm-actions">
              <button type="button" autoFocus onClick={() => setConfirming(false)}>
                Tiếp tục sửa
              </button>
              <button type="button" className="danger" onClick={() => onCloseRef.current()}>
                Bỏ thay đổi
              </button>
            </div>
          </div>
        )}
        <ModalGuardContext.Provider value={guard.current}>
          <div className="modal-body">{children}</div>
        </ModalGuardContext.Provider>
      </div>
    </div>
  );
}

/** Bỏ lỗi của các trường (và phần tử con dạng "key[0]") khi người dùng sửa chúng. */
export function withoutFieldErrors(fe: Record<string, string>, ...keys: string[]): Record<string, string> {
  const hit = Object.keys(fe).some((k) => keys.some((key) => k === key || k.startsWith(`${key}[`) || k.startsWith(`${key}.`)));
  if (!hit) return fe;
  const next: Record<string, string> = {};
  for (const [k, v] of Object.entries(fe)) {
    if (!keys.some((key) => k === key || k.startsWith(`${key}[`) || k.startsWith(`${key}.`))) next[k] = v;
  }
  return next;
}

/** Chuỗi rỗng → null; dùng khi gửi các trường không bắt buộc. */
export function blankToNull(value: string): string | null {
  const trimmed = value.trim();
  return trimmed === '' ? null : trimmed;
}

/** "12,5" hoặc "12.5" → 12.5; rỗng → null; sai → NaN (backend sẽ báo lỗi trường). */
export function parseNumber(value: string): number | null {
  const trimmed = value.trim().replace(',', '.');
  if (trimmed === '') return null;
  return Number(trimmed);
}

export function formatNumber(value: number | null | undefined): string {
  if (value === null || value === undefined) return '';
  return value.toLocaleString('vi-VN', { maximumFractionDigits: 2 });
}

export function getInitials(name: string | null | undefined): string {
  if (!name) return 'AD';
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return 'AD';
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
}
