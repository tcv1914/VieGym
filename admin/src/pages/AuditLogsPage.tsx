import { Fragment, useMemo, useState } from 'react';
import type { AuditLogItem, AuditResult } from '../api/types';
import { Alert, Modal, Pagination } from '../components/common';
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

/** yyyy-mm-dd (ô chọn ngày) → ISO instant theo giờ địa phương; đầu ngày cho "từ", cuối ngày cho "đến". */
function dayToInstant(value: string, endOfDay: boolean): string | null {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return null;
  const d = new Date(`${value}T${endOfDay ? '23:59:59.999' : '00:00:00.000'}`);
  return Number.isNaN(d.getTime()) ? null : d.toISOString();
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

  const query = useMemo(() => {
    const q = new URLSearchParams();
    if (action.trim()) q.set('action', action.trim());
    if (targetType.trim()) q.set('targetType', targetType.trim());
    if (values.result) q.set('result', values.result);
    const from = dayToInstant(values.from, false);
    const to = dayToInstant(values.to, true);
    if (from) q.set('from', from);
    if (to) q.set('to', to);
    if (correlationId.trim()) q.set('correlationId', correlationId.trim());
    if (actorId.trim()) q.set('actorId', actorId.trim());
    return q;
  }, [action, targetType, values.result, values.from, values.to, correlationId, actorId]);

  const { data, loading, error } = usePagedList<AuditLogItem>('/api/v1/admin/audit-logs', query, page);

  return (
    <section className="page-section">
      <div className="page-header">
        <div className="page-header-title">
          <div className="title-row">
            <span className="page-icon page-icon-emerald">
              <IconActivity size={20} />
            </span>
            <div>
              <h1>Audit Logs</h1>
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
          <input
            type="search"
            placeholder="Hành động (vd. LOCK)"
            aria-label="Hành động"
            value={values.action}
            maxLength={60}
            onChange={(e) => update({ action: e.target.value })}
          />
          <input
            type="search"
            placeholder="Loại đối tượng (vd. USER)"
            aria-label="Loại đối tượng"
            value={values.targetType}
            maxLength={60}
            onChange={(e) => update({ targetType: e.target.value })}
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

      <Alert kind="error">{error}</Alert>

      <div className={`table-wrap${loading ? ' is-loading' : ''}`}>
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
                <td>{new Date(log.createdAt).toLocaleString('vi-VN')}</td>
                <td>{log.actorEmail ?? <span className="muted">—</span>}</td>
                <td>
                  <span className="tag tag-neutral">{log.action}</span>
                </td>
                <td>
                  {log.targetType}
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
      <Pagination page={data} onPage={setPage} />

      {selected && (
        <Modal title="Chi tiết nhật ký" subtitle={`${selected.action} · ${selected.targetType}`} size="md" onClose={() => setSelected(null)}>
          <dl className="audit-detail">
            <dt>Thời gian</dt>
            <dd>{new Date(selected.createdAt).toLocaleString('vi-VN')}</dd>
            <dt>Người thực hiện</dt>
            <dd>
              {selected.actorEmail ?? '—'} {selected.actorRole && <span className="muted">({selected.actorRole})</span>}
            </dd>
            <dt>Kết quả</dt>
            <dd>{RESULT_LABELS[selected.result] ?? selected.result}</dd>
            <dt>Đối tượng</dt>
            <dd>
              {selected.targetType} {selected.targetId}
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
