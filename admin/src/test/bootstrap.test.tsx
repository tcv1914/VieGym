import { cleanup, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { App } from '../App';
import { api } from '../api/client';
import { AuthProvider } from '../auth/AuthContext';

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe('Bootstrap phiên', () => {
  it('không có phiên → về màn đăng nhập', async () => {
    vi.spyOn(api, 'bootstrap').mockResolvedValue(null);
    render(
      <AuthProvider>
        <MemoryRouter initialEntries={['/audit-logs']}>
          <App />
        </MemoryRouter>
      </AuthProvider>,
    );
    await waitFor(() => expect(screen.getByText('Đăng nhập VieGym Admin')).toBeTruthy());
  });
});
