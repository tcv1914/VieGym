import { Fragment, useMemo, useState } from 'react';
import type { AuditLogItem, AuditResult } from '../api/types';
import { Alert, ListError, Modal, Pagination } from '../components/common';
import { dayToInstant, formatDateTime } from '../components/datetime';
import { IconActivity } from '../components/icons';
import { useListParams } from '../components/useListParams';
import { useDebounced, usePagedList } from '../components/usePagedList';

const FILTER_KEYS = ['action', 'targetType', 'result', 'from', 'to', 'correlationId', 'actorId'] as const;

const RESULT_LABELS: Record<AuditResult, string> = {
  SUCCEEDED: 'Thành công',
  DENIED: 'Bị từ chối',
  FAILED: 'Thất bại',
};

const RESULT_BADGE: Record<AuditResult, string> = {
  SUCCEEDED: 'badge-on',
  DENIED: 'badge-off',
  FAILED: 'badge-danger',
};

const REDACTED = '[REDACTED]';

const ACTION_LABELS: Record<string, string> = {
  CREATE: 'Tạo mới',
  UPDATE: 'Cập nhật',
  ACTIVATE: 'Hiển thị',
  DEACTIVATE: 'Ẩn / xóa',
  LOCK: 'Khóa tài khoản',
  UNLOCK: 'Mở khóa tài khoản',
  ADMIN_LOGIN: 'Đăng nhập quản trị',
  ADMIN_LOGOUT: 'Đăng xuất quản trị',
  REFRESH_TOKEN_REUSE: 'Dùng lại token đã thu hồi',
  PASSWORD_RESET: 'Đặt lại mật khẩu',
  PASSWORD_CHANGE: 'Đổi mật khẩu',
};

const TARGET_LABELS: Record<string, string> = {
  FOOD: 'Món ăn',
  EXERCISE: 'Bài tập',
  USER: 'Tài khoản',
  AUTH_SESSION: 'Phiên đăng nhập',
};

const ROLE_LABELS: Record<string, string> = { ADMIN: 'Quản trị', USER: 'Người dùng' };

const actionLabel = (code: string) => ACTION_LABELS[code] ?? code;
const targetLabel = (code: string) => TARGET_LABELS[code] ?? code;
const roleLabel = (code: string) => ROLE_LABELS[code] ?? code;

/** Select với các giá trị đã biết; giá trị lạ đang nằm trên URL vẫn được giữ làm một lựa chọn. */
function CodeSelect({
  value,
  labels,
  all,
  ariaLabel,
  onChange,
}: {
  value: string;
  labels: Record<string, string>;
  all: string;
  ariaLabel: string;
  onChange: (v: string) => void;
}) {
  return (
    <select value={value} aria-label={ariaLabel} onChange={(e) => onChange(e.target.value)}>
      <option value="">{all}</option>
      {value && !(value in labels) && <option value={value}>{value}</option>}
      {Object.entries(labels).map(([code, label]) => (
        <option key={code} value={code}>
          {label}
        </option>
      ))}
    </select>
  );
}

/** In JSON đẹp; giá trị "[REDACTED]" do server che được giữ nguyên chữ và tô mờ. */
export function ChangeSummaryView({ value }: { value: unknown }) {
  if (value === null || value === undefined) return <span className="muted">Không có dữ liệu thay đổi</span>;
  const text = JSON.stringify(value, null, 2);
  const parts = text.split(`"${REDACTED}"`);
  return (
    <pre className="audit-json" data-testid="change-summary">
      {parts.map((part, i) => (
        <Fragment key={i}>
          {i > 0 && <span className="muted">&quot;{REDACTED}&quot;</span>}
          {part}
        </Fragment>
      ))}
    </pre>
  );
}

export function AuditLogsPage() {
  const { values, page, update, setPage, reset, hasFilters } = useListParams(FILTER_KEYS);
  const [selected, setSelected] = useState<AuditLogItem | null>(null);
  const action = useDebounced(values.action);
  const targetType = useDebounced(values.targetType);
  const correlationId = useDebounced(values.correlationId);
  const actorId = useDebounced(values.actorId);

  const fromInstant = dayToInstant(values.from, false);
  const toInstant = dayToInstant(values.to, true);
  const rangeInvalid = fromInstant !== null && toInstant !== null && fromInstant > toInstant;

  const query = useMemo(() => {
    const q = new URLSearchParams();
    if (action.trim()) q.set('action', action.trim());
    if (targetType.trim()) q.set('targetType', targetType.trim());
    if (values.result) q.set('result', values.result);
    if (fromInstant) q.set('from', fromInstant);
    if (toInstant) q.set('to', toInstant);
    if (correlationId.trim()) q.set('correlationId', correlationId.trim());
    if (actorId.trim()) q.set('actorId', actorId.trim());
    return q;
  }, [action, targetType, values.result, fromInstant, toInstant, correlationId, actorId]);

  const pending =
    values.action !== action ||
    values.targetType !== targetType ||
    values.correlationId !== correlationId ||
    values.actorId !== actorId;
  const { data, loading, error, reload } = usePagedList<AuditLogItem>(
    '/api/v1/admin/audit-logs',
    query,
    page,
    20,
    pending || rangeInvalid,
  );

  return (
    <section className="page-section">
      <div className="page-header">
        <div className="page-header-title">
          <div className="title-row">
            <span className="page-icon page-icon-emerald">
              <IconActivity size={20} />
            </span>
            <div>
              <h1>Nhật ký kiểm toán</h1>
              <p className="page-subtitle">
                Nhật ký kiểm toán các thao tác quản trị và sự kiện bảo mật. Giá trị nhạy cảm đã được máy chủ che.
              </p>
            </div>
          </div>
        </div>
        <div className="page-header-actions">
          {data && <span className="count-pill">{data.totalElements.toLocaleString('vi-VN')} bản ghi</span>}
        </div>
      </div>

      <div className="toolbar-card">
        <div className="filters">
          <CodeSelect
            value={values.action}
            labels={ACTION_LABELS}
            all="Mọi hành động"
            ariaLabel="Hành động"
            onChange={(v) => update({ action: v })}
          />
          <CodeSelect
            value={values.targetType}
            labels={TARGET_LABELS}
            all="Mọi đối tượng"
            ariaLabel="Loại đối tượng"
            onChange={(v) => update({ targetType: v })}
          />
          <select value={values.result} onChange={(e) => update({ result: e.target.value })} aria-label="Kết quả">
            <option value="">Mọi kết quả</option>
            {(Object.keys(RESULT_LABELS) as AuditResult[]).map((r) => (
              <option key={r} value={r}>
                {RESULT_LABELS[r]}
              </option>
            ))}
          </select>
          <input
            type="date"
            aria-label="Từ ngày"
            value={values.from}
            onChange={(e) => update({ from: e.target.value })}
          />
          <input type="date" aria-label="Đến ngày" value={values.to} onChange={(e) => update({ to: e.target.value })} />
          <input
            type="search"
            placeholder="Correlation id"
            aria-label="Correlation id"
            value={values.correlationId}
            maxLength={80}
            onChange={(e) => update({ correlationId: e.target.value })}
          />
          <input
            type="search"
            placeholder="Actor id (UUID)"
            aria-label="Actor id"
            value={values.actorId}
            maxLength={40}
            onChange={(e) => update({ actorId: e.target.value })}
          />
          {hasFilters && (
            <button type="button" className="btn-ghost" onClick={reset}>
              Xóa lọc
            </button>
          )}
        </div>
      </div>

      {rangeInvalid && <Alert kind="info">“Từ ngày” đang sau “Đến ngày” nên chưa thể lọc. Hãy chọn lại khoảng ngày.</Alert>}
      <ListError error={error} onRetry={() => void reload()} />

      <div className={`table-wrap${loading ? ' is-loading' : ''}${error || rangeInvalid ? ' is-hidden' : ''}`}>
        <table>
          <thead>
            <tr>
              <th>Thời gian</th>
              <th>Người thực hiện</th>
              <th>Hành động</th>
              <th>Đối tượng</th>
              <th>Kết quả</th>
              <th>Correlation id</th>
              <th className="action-col">Chi tiết</th>
            </tr>
          </thead>
          <tbody>
            {data?.content.map((log) => (
              <tr key={log.id}>
                <td>{formatDateTime(log.createdAt)}</td>
                <td>{log.actorEmail ?? <span className="muted">—</span>}</td>
                <td>
                  <span className="tag tag-neutral" title={log.action}>
                    {actionLabel(log.action)}
                  </span>
                </td>
                <td title={log.targetType}>
                  {targetLabel(log.targetType)}
                  {log.targetId && <div className="muted small">{log.targetId}</div>}
                </td>
                <td>
                  <span className={`badge ${RESULT_BADGE[log.result] ?? 'badge-off'}`}>
                    <span className="badge-dot" />
                    {RESULT_LABELS[log.result] ?? log.result}
                  </span>
                </td>
                <td className="muted small">{log.correlationId ?? '—'}</td>
                <td className="action-col">
                  <button type="button" onClick={() => setSelected(log)}>
                    Xem
                  </button>
                </td>
              </tr>
            ))}
            {!data && loading && (
              <tr>
                <td colSpan={7} className="empty-cell">
                  Đang tải nhật ký…
                </td>
              </tr>
            )}
            {data && data.content.length === 0 && (
              <tr>
                <td colSpan={7} className="empty-cell">
                  Không có bản ghi nào phù hợp với bộ lọc hiện tại.
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
      <Pagination page={rangeInvalid ? null : data} onPage={setPage} />

      {selected && (
        <Modal title="Chi tiết nhật ký" subtitle={`${actionLabel(selected.action)} · ${targetLabel(selected.targetType)}`} size="md" onClose={() => setSelected(null)}>
          <dl className="audit-detail">
            <dt>Thời gian</dt>
            <dd>{formatDateTime(selected.createdAt)}</dd>
            <dt>Người thực hiện</dt>
            <dd>
              {selected.actorEmail ?? '—'} {selected.actorRole && (
                <span className="muted" title={selected.actorRole}>
                  ({roleLabel(selected.actorRole)})
                </span>
              )}
            </dd>
            <dt>Kết quả</dt>
            <dd>{RESULT_LABELS[selected.result] ?? selected.result}</dd>
            <dt>Đối tượng</dt>
            <dd title={selected.targetType}>
              {targetLabel(selected.targetType)} {selected.targetId}
            </dd>
            <dt>Correlation id</dt>
            <dd>{selected.correlationId ?? '—'}</dd>
            <dt>IP</dt>
            <dd>{selected.ipAddress ?? '—'}</dd>
            <dt>Trình duyệt</dt>
            <dd>{selected.userAgent ?? '—'}</dd>
          </dl>
          <h3 style={{ marginBottom: 6 }}>Tóm tắt thay đổi</h3>
          <ChangeSummaryView value={selected.changeSummary} />
        </Modal>
      )}
    </section>
  );
}
