import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { App } from '../App';
import { api, ApiError, type SessionUser } from '../api/client';
import { AuthProvider } from '../auth/AuthContext';
import { UsersPage } from '../pages/UsersPage';

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

const admin: SessionUser = { id: 'a1', email: 'admin@viegym.vn', role: 'ADMIN' };
const userRow = (id: string, status: string) => ({
  id, email: `${id}@x.vn`, fullName: `Người ${id}`, role: 'USER', status, createdAt: '2026-12-01T10:00:00Z',
});
const page = (content: unknown[]) => ({
  content, page: 0, size: 20, totalElements: content.length, totalPages: 1, hasNext: false,
});

describe('UsersPage — tài khoản chờ xác minh (PENDING)', () => {
  it('hiện nhãn "Chờ xác minh", không có nút Khóa/Mở khóa cho PENDING', async () => {
    vi.spyOn(api, 'get').mockResolvedValue(page([userRow('p1', 'PENDING'), userRow('l1', 'LOCKED'), userRow('k1', 'ACTIVE')]));
    render(
      <MemoryRouter>
        <UsersPage />
      </MemoryRouter>,
    );
    await waitFor(() => expect(screen.getByText('p1@x.vn')).toBeTruthy());
    const rows = screen.getAllByRole('row');
    const pendingRow = rows.find((r) => r.textContent?.includes('p1@x.vn'))!;
    expect(pendingRow.textContent).toContain('Chờ xác minh');
    expect(pendingRow.textContent).toContain('Chưa xác minh email');
    expect(pendingRow.querySelector('button')).toBeNull();
    const lockedRow = rows.find((r) => r.textContent?.includes('l1@x.vn'))!;
    expect(lockedRow.textContent).toContain('Mở khóa');
    expect(screen.getByRole('option', { name: 'Chờ xác minh' })).toBeTruthy();
  });

  it('lỗi tải: ẩn dữ liệu cũ và có nút Thử lại', async () => {
    const get = vi
      .spyOn(api, 'get')
      .mockResolvedValueOnce(page([userRow('k1', 'ACTIVE')]))
      .mockRejectedValueOnce(new ApiError(500, { message: 'Lỗi máy chủ' }))
      .mockResolvedValue(page([userRow('k2', 'ACTIVE')]));
    render(
      <MemoryRouter>
        <UsersPage />
      </MemoryRouter>,
    );
    await waitFor(() => expect(screen.getByText('k1@x.vn')).toBeTruthy());
    fireEvent.change(screen.getByLabelText('Trạng thái'), { target: { value: 'ACTIVE' } });
    await waitFor(() => expect(screen.getByText('Lỗi máy chủ')).toBeTruthy());
    expect(screen.queryByText('k1@x.vn')).toBeNull();
    fireEvent.click(screen.getByText('Thử lại'));
    await waitFor(() => expect(screen.getByText('k2@x.vn')).toBeTruthy());
    expect(get).toHaveBeenCalledTimes(3);
  });
});

describe('Phiên hết hạn giữa chừng', () => {
  it('chuyển /login kèm cảnh báo, đăng nhập lại quay về đúng trang kèm query', async () => {
    vi.spyOn(api, 'bootstrap').mockImplementation(async () => {
      (api as unknown as { currentUser: SessionUser }).currentUser = admin;
      return admin;
    });
    const get = vi.spyOn(api, 'get').mockResolvedValue(page([userRow('k1', 'LOCKED')]));
    vi.spyOn(api, 'login').mockImplementation(async () => {
      (api as unknown as { setUser: (u: SessionUser) => void }).setUser(admin);
      return admin;
    });
    render(
      <AuthProvider>
        <MemoryRouter initialEntries={['/users?status=LOCKED']}>
          <App />
        </MemoryRouter>
      </AuthProvider>,
    );
    await waitFor(() => expect(screen.getByText('k1@x.vn')).toBeTruthy());

    act(() => {
      (api as unknown as { clear: () => void }).clear();
    });
    await waitFor(() => expect(screen.getByText('Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.')).toBeTruthy());

    fireEvent.change(screen.getByPlaceholderText('admin@viegym.vn'), { target: { value: 'admin@viegym.vn' } });
    fireEvent.change(screen.getByPlaceholderText('Nhập mật khẩu của bạn'), { target: { value: 'Matkhau123' } });
    fireEvent.click(screen.getByText('Đăng nhập hệ thống'));
    await waitFor(() => expect(screen.getByText('k1@x.vn')).toBeTruthy());
    const last = String(get.mock.calls[get.mock.calls.length - 1][0]);
    expect(last).toContain('status=LOCKED');
  });

  it('bootstrap lỗi mạng: báo không kết nối được máy chủ và có nút Thử lại', async () => {
    const boot = vi
      .spyOn(api, 'bootstrap')
      .mockRejectedValueOnce(new ApiError(0, { code: 'NETWORK_ERROR', message: 'Không kết nối được máy chủ' }))
      .mockResolvedValue(null);
    render(
      <AuthProvider>
        <MemoryRouter initialEntries={['/dashboard']}>
          <App />
        </MemoryRouter>
      </AuthProvider>,
    );
    await waitFor(() => expect(screen.getByText(/Không kết nối được máy chủ nên chưa kiểm tra/)).toBeTruthy());
    fireEvent.click(screen.getByText('Thử lại'));
    await waitFor(() => expect(boot).toHaveBeenCalledTimes(2));
    await waitFor(() => expect(screen.queryByText(/Không kết nối được máy chủ nên chưa kiểm tra/)).toBeNull());
  });
});
