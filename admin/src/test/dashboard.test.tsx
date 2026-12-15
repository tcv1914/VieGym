import { cleanup, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { api } from '../api/client';
import { DashboardPage } from '../pages/DashboardPage';

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe('DashboardPage — Thống kê tổng quan Admin', () => {
  it('hiển thị KPI tổng hợp, phân bố nhóm cơ, danh mục món ăn và trạng thái hệ thống', async () => {
    vi.spyOn(api, 'get').mockImplementation(async (path: string) => {
      if (path === '/api/v1/system/health') {
        return { status: 'UP', service: 'viegym-backend', database: 'UP' };
      }
      if (path === '/api/v1/muscle-groups') {
        return [
          { id: 'mg-chest', code: 'CHEST', name: 'Ngực', nameEn: 'Chest', region: 'UPPER' },
          { id: 'mg-legs', code: 'LEGS', name: 'Chân', nameEn: 'Legs', region: 'LOWER' },
        ];
      }
      if (path === '/api/v1/admin/food-options') {
        return {
          categories: [{ code: 'PHO_BUN', name: 'Phở & Bún' }],
          regions: [],
          dataQualities: ['SOURCED', 'ESTIMATED', 'DEMO'],
          servingUnits: ['g'],
        };
      }
      if (path.startsWith('/api/v1/admin/users?status=ACTIVE')) {
        return { content: [], page: 0, size: 1, totalElements: 14, totalPages: 14, hasNext: true };
      }
      if (path.startsWith('/api/v1/admin/users?status=LOCKED')) {
        return { content: [], page: 0, size: 1, totalElements: 1, totalPages: 1, hasNext: false };
      }
      if (path.startsWith('/api/v1/admin/users')) {
        return {
          content: [
            {
              id: 'u1',
              email: 'admin@viegym.vn',
              fullName: 'Quản trị VieGym',
              role: 'ADMIN',
              status: 'ACTIVE',
              createdAt: '2026-01-10T00:00:00Z',
            },
          ],
          page: 0,
          size: 6,
          totalElements: 15,
          totalPages: 3,
          hasNext: true,
        };
      }
      if (path.startsWith('/api/v1/admin/exercises?muscleGroupId=mg-chest')) {
        return { content: [], page: 0, size: 1, totalElements: 180, totalPages: 180, hasNext: true };
      }
      if (path.startsWith('/api/v1/admin/exercises?muscleGroupId=mg-legs')) {
        return { content: [], page: 0, size: 1, totalElements: 320, totalPages: 320, hasNext: true };
      }
      if (path.startsWith('/api/v1/admin/exercises?visibility=PUBLIC')) {
        return { content: [], page: 0, size: 1, totalElements: 1324, totalPages: 1324, hasNext: true };
      }
      if (path.startsWith('/api/v1/admin/exercises?visibility=HIDDEN')) {
        return { content: [], page: 0, size: 1, totalElements: 3, totalPages: 3, hasNext: true };
      }
      if (path.startsWith('/api/v1/admin/exercises')) {
        return {
          content: [
            {
              id: 'ex1',
              code: 'EX-001',
              name: 'Đẩy ngực ngang',
              nameVi: null,
              slug: 'dap-nguc-ngang',
              difficulty: 'BEGINNER',
              visibility: 'PUBLIC',
              movementPattern: 'PUSH',
              primaryMuscleGroups: [{ id: 'mg-chest', code: 'CHEST', name: 'Ngực' }],
              deleted: false,
              revision: 1,
            },
          ],
          page: 0,
          size: 6,
          totalElements: 1327,
          totalPages: 222,
          hasNext: true,
        };
      }
      if (path.startsWith('/api/v1/admin/foods?category=' + encodeURIComponent('Phở & Bún'))) {
        return { content: [], page: 0, size: 1, totalElements: 24, totalPages: 24, hasNext: true };
      }
      if (path.startsWith('/api/v1/admin/foods?visibility=PUBLIC')) {
        return { content: [], page: 0, size: 1, totalElements: 58, totalPages: 58, hasNext: true };
      }
      if (path.startsWith('/api/v1/admin/foods?visibility=HIDDEN')) {
        return { content: [], page: 0, size: 1, totalElements: 2, totalPages: 2, hasNext: true };
      }
      if (path.startsWith('/api/v1/admin/foods')) {
        return {
          content: [
            {
              id: 'f1',
              code: 'VN-01',
              name: 'Phở bò tái',
              nameEn: null,
              slug: 'pho-bo-tai',
              category: 'Phở & Bún',
              servingAmount: 1,
              servingUnit: 'bowl',
              gramsPerServing: null,
              caloriesPerServing: 420,
              estimated: false,
              visibility: 'PUBLIC',
              deleted: false,
              revision: 1,
            },
          ],
          page: 0,
          size: 100,
          totalElements: 60,
          totalPages: 1,
          hasNext: false,
        };
      }
      throw new Error(`Unexpected path: ${path}`);
    });

    render(
      <MemoryRouter>
        <DashboardPage />
      </MemoryRouter>,
    );

    await waitFor(() => expect(screen.getByText('API & PostgreSQL: Trực tuyến')).toBeTruthy());
    expect(screen.getByText('1.327')).toBeTruthy();
    expect(screen.getByText('Chân')).toBeTruthy();
    expect(screen.getByText('Phở & Bún')).toBeTruthy();
    expect(screen.getByText('Đẩy ngực ngang')).toBeTruthy();
    expect(screen.getByText('admin@viegym.vn')).toBeTruthy();
  });
});
