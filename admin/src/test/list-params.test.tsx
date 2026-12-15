import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { api } from '../api/client';
import { pageWindow } from '../components/common';
import { FoodsPage } from '../pages/FoodsPage';

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe('pageWindow', () => {
  it('ít trang: hiện hết', () => {
    expect(pageWindow(0, 3)).toEqual([0, 1, 2]);
  });
  it('nhiều trang: đầu, cuối, quanh trang hiện tại, dấu … ở khoảng trống', () => {
    expect(pageWindow(5, 47)).toEqual([0, null, 4, 5, 6, null, 46]);
  });
  it('khoảng trống chỉ 1 trang thì hiện luôn số đó thay vì …', () => {
    expect(pageWindow(2, 10)).toEqual([0, 1, 2, 3, null, 9]);
  });
  it('không có trang', () => {
    expect(pageWindow(0, 0)).toEqual([]);
  });
});

function mockFoods() {
  const calls: string[] = [];
  vi.spyOn(api, 'get').mockImplementation(async (path: string) => {
    if (path.startsWith('/api/v1/admin/food-options')) {
      return { categories: [], regions: [], dataQualities: ['SOURCED'], servingUnits: ['g'] };
    }
    calls.push(path);
    const page = Number(new URL(path, 'http://x').searchParams.get('page'));
    return {
      content: [],
      page,
      size: 20,
      totalElements: 940,
      totalPages: 47,
      hasNext: page < 46,
    };
  });
  return calls;
}

describe('Bộ lọc và trang lưu trên URL', () => {
  it('mở link có ?keyword&page: gọi API đúng từ khóa và trang (page URL đếm từ 1)', async () => {
    const calls = mockFoods();
    render(
      <MemoryRouter initialEntries={['/foods?keyword=pho&visibility=PUBLIC&page=3']}>
        <FoodsPage />
      </MemoryRouter>,
    );
    await waitFor(() => expect(calls.length).toBeGreaterThan(0));
    const params = new URL(calls[calls.length - 1], 'http://x').searchParams;
    expect(params.get('q')).toBe('pho');
    expect(params.get('visibility')).toBe('PUBLIC');
    expect(params.get('page')).toBe('2');
    expect((screen.getByPlaceholderText(/Tìm theo tên món/) as HTMLInputElement).value).toBe('pho');
    await waitFor(() => expect(screen.getByText('41–60')).toBeTruthy());
  });

  it('chạm số trang gọi trang đó; đổi bộ lọc quay về trang đầu', async () => {
    const calls = mockFoods();
    render(
      <MemoryRouter initialEntries={['/foods']}>
        <FoodsPage />
      </MemoryRouter>,
    );
    await waitFor(() => expect(screen.getByLabelText('Trang 47')).toBeTruthy());
    fireEvent.click(screen.getByLabelText('Trang 47'));
    await waitFor(() =>
      expect(new URL(calls[calls.length - 1], 'http://x').searchParams.get('page')).toBe('46'),
    );
    fireEvent.change(screen.getByLabelText('Trạng thái'), { target: { value: 'HIDDEN' } });
    await waitFor(() => {
      const p = new URL(calls[calls.length - 1], 'http://x').searchParams;
      expect(p.get('visibility')).toBe('HIDDEN');
      expect(p.get('page')).toBe('0');
    });
  });
});
