import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { api } from '../api/client';
import { AuditLogsPage } from '../pages/AuditLogsPage';

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

const item = {
  id: 'l1', actorId: 'a1', actorEmail: 'admin@viegym.vn', actorRole: 'ADMIN', action: 'LOCK',
  targetType: 'USER', targetId: 't1', result: 'SUCCEEDED',
  changeSummary: { reason: 'spam', password: '[REDACTED]' },
  correlationId: 'corr-1', ipAddress: '1.1.1.1', userAgent: 'UA', createdAt: '2026-12-01T10:00:00Z',
};

describe('Audit Logs', () => {
  it('gửi tham số lọc và hiển thị changeSummary đã che', async () => {
    const get = vi.spyOn(api, 'get').mockResolvedValue({
      content: [item], page: 0, size: 20, totalElements: 1, totalPages: 1, hasNext: false,
    });
    render(
      <MemoryRouter initialEntries={['/audit-logs?action=LOCK&result=DENIED&correlationId=corr-1&from=2026-12-01']}>
        <AuditLogsPage />
      </MemoryRouter>,
    );
    await waitFor(() => expect(screen.getByText('admin@viegym.vn')).toBeTruthy());
    const path = String(get.mock.calls[get.mock.calls.length - 1][0]);
    expect(path.startsWith('/api/v1/admin/audit-logs?')).toBe(true);
    const q = new URLSearchParams(path.split('?')[1]);
    expect(q.get('action')).toBe('LOCK');
    expect(q.get('result')).toBe('DENIED');
    expect(q.get('correlationId')).toBe('corr-1');
    expect(q.get('from')).toMatch(/^2026-1[12]-\d\dT.*Z$/);
    expect(q.get('page')).toBe('0');
    expect(q.get('size')).toBe('20');

    fireEvent.click(screen.getByText('Xem'));
    const pre = await screen.findByTestId('change-summary');
    expect(pre.textContent).toContain('"reason": "spam"');
    expect(pre.textContent).toContain('"[REDACTED]"');
    expect(pre.querySelector('.muted')?.textContent).toBe('"[REDACTED]"');
  });
});
