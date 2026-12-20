import { useCallback, useMemo } from 'react';
import { useSearchParams } from 'react-router-dom';

/**
 * Bộ lọc + trang của một màn danh sách lưu trên URL (?keyword=…&page=3): tải lại trang,
 * Back/Forward hay gửi link đều giữ đúng chỗ đang xem. Trang trên URL đếm từ 1, trả ra từ 0.
 * Đổi bộ lọc luôn về trang đầu.
 */
export function useListParams<K extends string>(keys: readonly K[]) {
  const [searchParams, setSearchParams] = useSearchParams();
  const keyList = keys.join(',');

  const values = useMemo(() => {
    const out = {} as Record<K, string>;
    for (const k of keyList.split(',') as K[]) out[k] = searchParams.get(k) ?? '';
    return out;
  }, [searchParams, keyList]);

  const rawPage = Number(searchParams.get('page'));
  const page = Number.isInteger(rawPage) && rawPage > 1 ? rawPage - 1 : 0;

  const update = useCallback(
    (patch: Partial<Record<K, string>>) =>
      setSearchParams(
        (prev) => {
          const next = new URLSearchParams(prev);
          for (const [k, v] of Object.entries(patch) as [K, string | undefined][]) {
            if (v) next.set(k, v);
            else next.delete(k);
          }
          next.delete('page');
          return next;
        },
        { replace: true },
      ),
    [setSearchParams],
  );

  const setPage = useCallback(
    (p: number, replace = false) =>
      setSearchParams(
        (prev) => {
          const next = new URLSearchParams(prev);
          if (p > 0) next.set('page', String(p + 1));
          else next.delete('page');
          return next;
        },
        { replace },
      ),
    [setSearchParams],
  );

  const reset = useCallback(
    () => update(Object.fromEntries(keyList.split(',').map((k) => [k, ''])) as Partial<Record<K, string>>),
    [update, keyList],
  );

  const hasFilters = (Object.values(values) as string[]).some((v) => v.trim() !== '');

  return { values, page, update, setPage, reset, hasFilters };
}
