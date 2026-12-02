import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { Modal, useModalDirty } from '../components/common';
import { FoodForm } from '../pages/FoodForm';

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

function Child({ dirty }: { dirty: boolean }) {
  useModalDirty(dirty);
  return <input aria-label="ô nhập" />;
}

const CONFIRM = 'Bạn có thay đổi chưa lưu. Đóng và bỏ các thay đổi này?';

describe('Modal — chặn mất dữ liệu chưa lưu', () => {
  it('form sạch: Escape đóng ngay', () => {
    const onClose = vi.fn();
    render(
      <Modal title="Thử" onClose={onClose}>
        <Child dirty={false} />
      </Modal>,
    );
    fireEvent.keyDown(document, { key: 'Escape' });
    expect(onClose).toHaveBeenCalledTimes(1);
    expect(screen.queryByText(CONFIRM)).toBeNull();
  });

  it('form bẩn: Escape hỏi lại, "Tiếp tục sửa" giữ modal, "Bỏ thay đổi" mới đóng', () => {
    const onClose = vi.fn();
    render(
      <Modal title="Thử" onClose={onClose}>
        <Child dirty />
      </Modal>,
    );
    fireEvent.keyDown(document, { key: 'Escape' });
    expect(screen.getByText(CONFIRM)).toBeTruthy();
    expect(onClose).not.toHaveBeenCalled();

    fireEvent.click(screen.getByText('Tiếp tục sửa'));
    expect(screen.queryByText(CONFIRM)).toBeNull();

    fireEvent.click(screen.getByLabelText('Đóng'));
    expect(screen.getByText(CONFIRM)).toBeTruthy();
    fireEvent.keyDown(document, { key: 'Escape' });
    expect(screen.queryByText(CONFIRM)).toBeNull();
    expect(onClose).not.toHaveBeenCalled();

    fireEvent.keyDown(document, { key: 'Escape' });
    fireEvent.click(screen.getByText('Bỏ thay đổi'));
    expect(onClose).toHaveBeenCalledTimes(1);
  });

  it('FoodForm tạo mới: gõ tên rồi Escape thì hiện xác nhận', () => {
    const onClose = vi.fn();
    const options = { categories: [], regions: [], dataQualities: ['SOURCED' as const], servingUnits: ['g'] };
    render(
      <Modal title="Thêm món" onClose={onClose}>
        <FoodForm id={null} options={options} onSaved={vi.fn()} onCancel={onClose} />
      </Modal>,
    );
    fireEvent.keyDown(document, { key: 'Escape' });
    expect(onClose).toHaveBeenCalledTimes(1);

    onClose.mockClear();
    fireEvent.change(screen.getByPlaceholderText('Ví dụ: Phở bò tái nạm'), { target: { value: 'Phở' } });
    fireEvent.keyDown(document, { key: 'Escape' });
    expect(screen.getByText(CONFIRM)).toBeTruthy();
    expect(onClose).not.toHaveBeenCalled();

    fireEvent.click(screen.getByText('Tiếp tục sửa'));
    fireEvent.click(screen.getByText('Hủy'));
    expect(screen.getByText(CONFIRM)).toBeTruthy();
    expect(onClose).not.toHaveBeenCalled();
  });
});
