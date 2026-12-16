import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { api, ApiError } from '../api/client';
import { ExerciseForm } from '../pages/ExerciseForm';
import { ExercisesPage } from '../pages/ExercisesPage';
import { FoodForm } from '../pages/FoodForm';

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

const catalog = {
  muscleGroups: [
    { id: 'mg-chest', code: 'CHEST', name: 'Ngực', nameEn: 'Chest', region: 'UPPER' },
    { id: 'mg-tri', code: 'TRICEPS', name: 'Tay sau', nameEn: 'Triceps', region: 'UPPER' },
  ],
  equipment: [{ id: 'eq-bar', code: 'BARBELL', name: 'Tạ đòn', nameEn: 'Barbell' }],
};

describe('ExerciseForm — payload admin API v2', () => {
  it('gửi muscleGroups[{muscleGroupId, role}], equipment và instructionSteps dạng mảng', async () => {
    const post = vi.spyOn(api, 'post').mockResolvedValue({ id: 'x', name: 'Bench' });
    render(<ExerciseForm id={null} catalog={catalog} onSaved={vi.fn()} onCancel={vi.fn()} />);

    fireEvent.change(screen.getByPlaceholderText('Ví dụ: Barbell Bench Press'), { target: { value: ' Bench Press ' } });
    fireEvent.change(screen.getByPlaceholderText('https://www.youtube.com/watch?v=…'), {
      target: { value: 'https://youtu.be/abc_DEF-123' },
    });
    fireEvent.change(screen.getByDisplayValue('— Chọn độ khó —'), { target: { value: 'BEGINNER' } });
    fireEvent.click(screen.getByLabelText('Ngực'));
    fireEvent.click(screen.getByLabelText('Tay sau'));
    fireEvent.change(screen.getByLabelText('Vai trò Ngực'), { target: { value: 'PRIMARY' } });
    fireEvent.click(screen.getByLabelText('Tạ đòn'));
    fireEvent.click(screen.getByLabelText('Bắt buộc Tạ đòn'));
    fireEvent.change(screen.getByLabelText(/Các bước thực hiện/), {
      target: { value: 'Nằm xuống\n\n  Đẩy tạ lên  \n' },
    });
    fireEvent.click(screen.getByText('Thêm bài tập'));

    await waitFor(() => expect(post).toHaveBeenCalledTimes(1));
    const [path, body] = post.mock.calls[0] as [string, Record<string, unknown>];
    expect(path).toBe('/api/v1/admin/exercises');
    expect(body.name).toBe('Bench Press');
    expect(body.youtubeUrl).toBe('https://youtu.be/abc_DEF-123');
    expect(body.difficulty).toBe('BEGINNER');
    expect(body.visibility).toBe('HIDDEN');
    expect(body.muscleGroups).toEqual([
      { muscleGroupId: 'mg-chest', role: 'PRIMARY' },
      { muscleGroupId: 'mg-tri', role: 'SECONDARY' },
    ]);
    expect(body.equipment).toEqual([{ equipmentId: 'eq-bar', required: true }]);
    expect(body.instructionSteps).toEqual(['Nằm xuống', 'Đẩy tạ lên']);
    expect(body.commonMistakes).toEqual([]);
  });

  it('chặn gửi khi không có nhóm cơ PRIMARY', async () => {
    const post = vi.spyOn(api, 'post').mockResolvedValue({});
    render(<ExerciseForm id={null} catalog={catalog} onSaved={vi.fn()} onCancel={vi.fn()} />);
    fireEvent.change(screen.getByPlaceholderText('Ví dụ: Barbell Bench Press'), { target: { value: 'Bench' } });
    fireEvent.change(screen.getByDisplayValue('— Chọn độ khó —'), { target: { value: 'BEGINNER' } });
    fireEvent.click(screen.getByLabelText('Ngực')); // mặc định SECONDARY
    fireEvent.click(screen.getByText('Thêm bài tập'));
    await screen.findByText('Cần ít nhất một nhóm cơ chính (PRIMARY)');
    expect(post).not.toHaveBeenCalled();
  });

  it('gắn lỗi theo trường của server lên đúng hàng nhóm cơ', async () => {
    vi.spyOn(api, 'post').mockRejectedValue(
      new ApiError(400, {
        code: 'VALIDATION_FAILED',
        message: 'x',
        errors: [{ field: 'muscleGroups[0].role', message: 'Vai trò là PRIMARY hoặc SECONDARY' }],
      }),
    );
    render(<ExerciseForm id={null} catalog={catalog} onSaved={vi.fn()} onCancel={vi.fn()} />);
    fireEvent.change(screen.getByPlaceholderText('Ví dụ: Barbell Bench Press'), { target: { value: 'Bench' } });
    fireEvent.change(screen.getByDisplayValue('— Chọn độ khó —'), { target: { value: 'BEGINNER' } });
    fireEvent.click(screen.getByLabelText('Ngực'));
    fireEvent.change(screen.getByLabelText('Vai trò Ngực'), { target: { value: 'PRIMARY' } });
    fireEvent.click(screen.getByText('Thêm bài tập'));
    await screen.findByText('Vai trò là PRIMARY hoặc SECONDARY');
  });
});

describe('ExercisesPage — bộ lọc mới', () => {
  it('gửi q/muscleGroupId/equipmentId/difficulty/visibility và hiện nhóm cơ chính', async () => {
    const calls: string[] = [];
    vi.spyOn(api, 'get').mockImplementation(async (path: string) => {
      if (path === '/api/v1/muscle-groups') return catalog.muscleGroups;
      if (path === '/api/v1/equipment') return catalog.equipment;
      calls.push(path);
      return {
        content: [{
          id: 'e1', code: 'EX-1', name: 'Bench', nameVi: null, slug: 'bench', difficulty: 'BEGINNER',
          visibility: 'PUBLIC', movementPattern: 'PUSH', deleted: false, revision: 0,
          primaryMuscleGroups: [
            { id: 'mg-chest', code: 'CHEST', name: 'Ngực' },
            { id: 'mg-tri', code: 'TRICEPS', name: 'Tay sau' },
          ],
        }],
        page: 0, size: 20, totalElements: 1, totalPages: 1, hasNext: false,
      };
    });
    render(
      <MemoryRouter initialEntries={['/exercises?keyword=bench&muscleGroupId=mg-chest&equipmentId=eq-bar&difficulty=BEGINNER&visibility=HIDDEN']}>
        <ExercisesPage />
      </MemoryRouter>,
    );
    await waitFor(() => expect(calls.length).toBeGreaterThan(0));
    const p = new URL(calls[calls.length - 1], 'http://x').searchParams;
    expect(p.get('q')).toBe('bench');
    expect(p.get('muscleGroupId')).toBe('mg-chest');
    expect(p.get('equipmentId')).toBe('eq-bar');
    expect(p.get('difficulty')).toBe('BEGINNER');
    expect(p.get('visibility')).toBe('HIDDEN');
    await screen.findByText('Ngực, Tay sau');
  });
});

describe('FoodForm — payload admin API v2', () => {
  it('gửi servingAmount/servingUnit/caloriesPerServing và các trường dinh dưỡng mới', async () => {
    const post = vi.spyOn(api, 'post').mockResolvedValue({ id: 'f', name: 'Phở', warnings: [] });
    const options = {
      categories: [{ code: 'PHO_BUN', name: 'Phở & Bún' }],
      regions: [],
      dataQualities: ['SOURCED' as const],
      servingUnits: ['g', 'ml'],
    };
    render(<FoodForm id={null} options={options} onSaved={vi.fn()} onCancel={vi.fn()} />);
    fireEvent.change(screen.getByPlaceholderText('Ví dụ: Phở bò tái nạm'), { target: { value: 'Phở bò' } });
    fireEvent.change(screen.getByLabelText(/Nhóm món/), { target: { value: 'Phở & Bún' } });
    fireEvent.change(screen.getByLabelText(/Lượng khẩu phần/), { target: { value: '250,5' } });
    fireEvent.change(screen.getByLabelText(/Đơn vị/), { target: { value: 'g' } });
    fireEvent.change(screen.getByLabelText(/Năng lượng/), { target: { value: '420' } });
    fireEvent.change(screen.getByLabelText(/Đạm/), { target: { value: '25' } });
    fireEvent.change(screen.getByLabelText(/Bột đường/), { target: { value: '50' } });
    fireEvent.change(screen.getByLabelText(/Chất béo/), { target: { value: '12' } });
    fireEvent.click(screen.getByText('Thêm món ăn'));

    await waitFor(() => expect(post).toHaveBeenCalledTimes(1));
    const [path, body] = post.mock.calls[0] as [string, Record<string, unknown>];
    expect(path).toBe('/api/v1/admin/foods');
    expect(body).toMatchObject({
      name: 'Phở bò',
      category: 'Phở & Bún',
      servingAmount: 250.5,
      servingUnit: 'g',
      gramsPerServing: null,
      caloriesPerServing: 420,
      proteinGPerServing: 25,
      carbsGPerServing: 50,
      fatGPerServing: 12,
      estimated: false,
      visibility: 'HIDDEN',
    });
    expect(body).not.toHaveProperty('servingDescription');
  });
});
