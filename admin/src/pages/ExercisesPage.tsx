import { useCallback, useEffect, useMemo, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { api, describeError } from '../api/client';
import {
  DIFFICULTY_LABELS,
  type AdminExerciseDetail,
  type AdminExerciseItem,
  type Difficulty,
  type EquipmentOption,
  type ExerciseCatalog,
  type MuscleGroupOption,
  movementPatternLabel,
} from '../api/types';
import { Alert, ListError, Modal, Pagination, StatusBadge } from '../components/common';
import { IconDumbbell, IconEdit, IconPlus, IconSearch } from '../components/icons';
import { useListParams } from '../components/useListParams';
import { useDebounced, usePagedList } from '../components/usePagedList';
import { ExerciseForm } from './ExerciseForm';

function difficultyClass(d: Difficulty): string {
  if (d === 'BEGINNER') return 'tag-diff-beginner';
  if (d === 'INTERMEDIATE') return 'tag-diff-intermediate';
  return 'tag-diff-advanced';
}

const FILTER_KEYS = ['keyword', 'muscleGroupId', 'equipmentId', 'difficulty', 'visibility'] as const;

export function ExercisesPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const { values, page, update, setPage, reset: resetFilters, hasFilters } = useListParams(FILTER_KEYS);
  const { keyword, muscleGroupId, equipmentId, difficulty, visibility } = values;
  const [filters, setFilters] = useState<ExerciseCatalog | null>(null);
  const [filtersError, setFiltersError] = useState<string | null>(null);
  const [editing, setEditing] = useState<string | null | undefined>(undefined);
  const [notice, setNotice] = useState<string | null>(null);
  const debouncedKeyword = useDebounced(keyword);

  const query = useMemo(() => {
    const q = new URLSearchParams();
    if (debouncedKeyword.trim()) q.set('q', debouncedKeyword.trim());
    if (muscleGroupId) q.set('muscleGroupId', muscleGroupId);
    if (equipmentId) q.set('equipmentId', equipmentId);
    if (difficulty) q.set('difficulty', difficulty);
    if (visibility) q.set('visibility', visibility);
    return q;
  }, [debouncedKeyword, muscleGroupId, equipmentId, difficulty, visibility]);

  const { data, loading, error, reload } = usePagedList<AdminExerciseItem>(
    '/api/v1/admin/exercises',
    query,
    page,
    20,
    keyword !== debouncedKeyword,
  );

  const loadFilters = useCallback(() => {
    setFiltersError(null);
    // Nhóm cơ và dụng cụ lấy từ API công khai (admin chưa có endpoint options riêng cho bài tập).
    Promise.all([
      api.get<MuscleGroupOption[]>('/api/v1/muscle-groups'),
      api.get<EquipmentOption[]>('/api/v1/equipment'),
    ]).then(([muscleGroups, equipment]) => setFilters({ muscleGroups, equipment }), (e) => setFiltersError(describeError(e)));
  }, []);

  useEffect(() => {
    loadFilters();
  }, [loadFilters]);

  useEffect(() => {
    if (filters && searchParams.get('new') === '1') {
      setEditing(null);
      const next = new URLSearchParams(searchParams);
      next.delete('new');
      setSearchParams(next, { replace: true });
    }
  }, [filters, searchParams, setSearchParams]);

  const saved = (exercise: AdminExerciseDetail, created: boolean) => {
    setEditing(undefined);
    setNotice(`${created ? 'Đã thêm' : 'Đã lưu'} bài “${exercise.name}”.`);
    void reload();
  };


  return (
    <section className="page-section">
      <div className="page-header">
        <div className="page-header-title">
          <div className="title-row">
            <span className="page-icon page-icon-emerald">
              <IconDumbbell size={20} />
            </span>
            <div>
              <h1>Thư viện Bài tập</h1>
              <p className="page-subtitle">
                Quản lý danh mục bài tập thể hình, phân nhóm cơ, dụng cụ và hướng dẫn kỹ thuật.
              </p>
            </div>
          </div>
        </div>
        <div className="page-header-actions">
          {data && <span className="count-pill">{data.totalElements.toLocaleString('vi-VN')} bài tập</span>}
          <button
            type="button"
            className="primary"
            disabled={!filters}
            onClick={() => {
              setNotice(null);
              setEditing(null);
            }}
          >
            <IconPlus size={16} />
            <span>Thêm bài</span>
          </button>
        </div>
      </div>

      <Alert kind="success">{notice}</Alert>
      {filtersError && (
        <Alert kind="error">
          Không tải được danh mục nhóm cơ và thiết bị: {filtersError}{' '}
          <button type="button" onClick={loadFilters}>
            Tải lại
          </button>
        </Alert>
      )}

      <div className="toolbar-card">
        <div className="filters">
          <div className="search-field">
            <IconSearch size={16} className="search-icon" />
            <input
              type="search"
              placeholder="Tìm theo tên bài tập (có dấu / không dấu) hoặc mã…"
              value={keyword}
              maxLength={100}
              onChange={(e) => update({ keyword: e.target.value })}
            />
          </div>
          <select value={muscleGroupId} onChange={(e) => update({ muscleGroupId: e.target.value })} aria-label="Nhóm cơ">
            <option value="">Mọi nhóm cơ</option>
            {muscleGroupId && !filters?.muscleGroups.some((o) => o.id === muscleGroupId) && (
              <option value={muscleGroupId}>{filters ? 'Nhóm cơ không còn tồn tại' : 'Đang tải…'}</option>
            )}
            {filters?.muscleGroups.map((o) => (
              <option key={o.id} value={o.id}>
                {o.name}
              </option>
            ))}
          </select>
          <select value={equipmentId} onChange={(e) => update({ equipmentId: e.target.value })} aria-label="Thiết bị">
            <option value="">Mọi thiết bị</option>
            {equipmentId && !filters?.equipment.some((o) => o.id === equipmentId) && (
              <option value={equipmentId}>{filters ? 'Thiết bị không còn tồn tại' : 'Đang tải…'}</option>
            )}
            {filters?.equipment.map((o) => (
              <option key={o.id} value={o.id}>
                {o.name}
              </option>
            ))}
          </select>
          <select value={difficulty} onChange={(e) => update({ difficulty: e.target.value })} aria-label="Độ khó">
            <option value="">Mọi độ khó</option>
            {(Object.keys(DIFFICULTY_LABELS) as Difficulty[]).map((d) => (
              <option key={d} value={d}>
                {DIFFICULTY_LABELS[d]}
              </option>
            ))}
          </select>
          <select value={visibility} onChange={(e) => update({ visibility: e.target.value })} aria-label="Trạng thái">
            <option value="">Mọi trạng thái</option>
            <option value="PUBLIC">Đang hiển thị</option>
            <option value="HIDDEN">Đã ẩn</option>
          </select>
          {hasFilters && (
            <button type="button" className="btn-ghost" onClick={resetFilters}>
              Xóa lọc
            </button>
          )}
        </div>
      </div>

      <ListError error={error} onRetry={() => void reload()} />

      <div className={`table-wrap${loading ? ' is-loading' : ''}${error ? ' is-hidden' : ''}`}>
        <table>
          <thead>
            <tr>
              <th>Tên bài tập</th>
              <th>Nhóm cơ</th>
              <th>Mẫu vận động</th>
              <th>Độ khó</th>
              <th>Trạng thái</th>
              <th className="action-col">Thao tác</th>
            </tr>
          </thead>
          <tbody>
            {data?.content.map((x) => (
              <tr key={x.id}>
                <td>
                  <div className="cell-title">{x.name}</div>
                  <div className="code-sub">{x.nameVi ? `${x.nameVi} · ${x.code}` : x.code}</div>
                </td>
                <td>
                  <span className="tag tag-muscle">{x.primaryMuscleGroups.map((m) => m.name).join(', ') || '—'}</span>
                </td>
                <td>
                  <span className="tag tag-neutral" title={x.movementPattern ?? undefined}>
                    {x.movementPattern ? movementPatternLabel(x.movementPattern) : '—'}
                  </span>
                </td>
                <td>
                  <span className={`tag ${difficultyClass(x.difficulty)}`}>{DIFFICULTY_LABELS[x.difficulty] ?? x.difficulty}</span>
                </td>
                <td>
                  <StatusBadge active={x.visibility === 'PUBLIC' && !x.deleted} off={x.deleted ? 'Đã xóa' : 'Đã ẩn'} offDanger={x.deleted} />
                </td>
                <td className="action-col">
                  <button
                    type="button"
                    className="btn-row-edit"
                    disabled={!filters}
                    onClick={() => {
                      setNotice(null);
                      setEditing(x.id);
                    }}
                  >
                    <IconEdit size={14} />
                    <span>Sửa</span>
                  </button>
                </td>
              </tr>
            ))}
            {!data && loading && (
              <tr>
                <td colSpan={6} className="empty-cell">
                  Đang tải thư viện bài tập…
                </td>
              </tr>
            )}
            {data && data.content.length === 0 && (
              <tr>
                <td colSpan={6} className="empty-cell">
                  Không có bài tập nào phù hợp với bộ lọc hiện tại.
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
      <Pagination page={data} onPage={setPage} />

      {editing !== undefined && filters && (
        <Modal
          title={editing ? 'Chỉnh sửa bài tập' : 'Thêm bài tập mới'}
          subtitle="Cập nhật phân loại nhóm cơ, dụng cụ và hướng dẫn từng bước."
          onClose={() => setEditing(undefined)}
        >
          <ExerciseForm id={editing} catalog={filters} onSaved={saved} onCancel={() => setEditing(undefined)} />
        </Modal>
      )}
    </section>
  );
}
