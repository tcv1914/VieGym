import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { MediaPanel } from './MediaPanel';
import { api, ApiError, describeError } from '../api/client';
import {
  DIFFICULTY_LABELS,
  MOVEMENT_PATTERN_LABELS,
  type AdminExerciseDetail,
  type Difficulty,
  type ExerciseCatalog,
  type ExerciseRequest,
  type MuscleRole,
} from '../api/types';
import {
  Alert,
  Field,
  blankToNull,
  useModalBusy,
  useModalClose,
  useModalDirty,
  withoutFieldErrors,
} from '../components/common';

interface FormState {
  name: string;
  nameVi: string;
  slug: string;
  difficulty: Difficulty | '';
  description: string;
  youtubeUrl: string;
  instructionSteps: string;
  commonMistakes: string;
  safetyNotes: string;
  movementPattern: string;
  muscles: { muscleGroupId: string; role: MuscleRole }[];
  equipment: { equipmentId: string; required: boolean }[];
  visible: boolean;
}

const EMPTY: FormState = {
  name: '',
  nameVi: '',
  slug: '',
  difficulty: '',
  description: '',
  youtubeUrl: '',
  instructionSteps: '',
  commonMistakes: '',
  safetyNotes: '',
  movementPattern: '',
  muscles: [],
  equipment: [],
  visible: false,
};

const MAX_ITEMS = 50;

/** Mỗi dòng một mục: bỏ khoảng trắng thừa và dòng trống (backend cũng làm lại bước này). */
function toLines(text: string): string[] {
  return text
    .split(/\r?\n/)
    .map((l) => l.trim())
    .filter((l) => l !== '');
}

function fromDetail(d: AdminExerciseDetail): FormState {
  return {
    name: d.name,
    nameVi: d.nameVi ?? '',
    slug: d.slug ?? '',
    difficulty: d.difficulty,
    description: d.description ?? '',
    youtubeUrl: d.youtubeUrl ?? '',
    instructionSteps: (d.instructionSteps ?? []).join('\n'),
    commonMistakes: (d.commonMistakes ?? []).join('\n'),
    safetyNotes: (d.safetyNotes ?? []).join('\n'),
    movementPattern: d.movementPattern ?? '',
    muscles: (d.muscleGroups ?? []).map((m) => ({ muscleGroupId: m.muscleGroupId, role: m.role })),
    equipment: (d.equipment ?? []).map((e) => ({ equipmentId: e.equipmentId, required: e.required })),
    visible: d.visibility === 'PUBLIC',
  };
}

/** Lỗi của một trường hoặc của các phần tử con (vd. "instructionSteps[2]", "muscleGroups[0].role"). */
function errorOf(fe: Record<string, string>, key: string): string | undefined {
  if (fe[key]) return fe[key];
  const child = Object.keys(fe).find((k) => k.startsWith(`${key}[`));
  return child ? fe[child] : undefined;
}

export function ExerciseForm({
  id,
  catalog,
  onSaved,
  onCancel,
}: {
  id: string | null;
  catalog: ExerciseCatalog;
  onSaved: (exercise: AdminExerciseDetail, created: boolean) => void;
  onCancel: () => void;
}) {
  const [form, setForm] = useState<FormState>(EMPTY);
  const [baseline, setBaseline] = useState<FormState>(EMPTY);
  const [detail, setDetail] = useState<AdminExerciseDetail | null>(null);
  const [loading, setLoading] = useState(id !== null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [conflict, setConflict] = useState(false);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});

  const load = useCallback(async () => {
    if (!id) return;
    setLoading(true);
    setError(null);
    setConflict(false);
    setFieldErrors({});
    try {
      const d = await api.get<AdminExerciseDetail>(`/api/v1/admin/exercises/${id}`);
      setDetail(d);
      setForm(fromDetail(d));
      setBaseline(fromDetail(d));
    } catch (e) {
      setError(describeError(e));
    } finally {
      setLoading(false);
    }
  }, [id]);

  useEffect(() => {
    void load();
  }, [load]);

  useModalDirty(!loading && JSON.stringify(form) !== JSON.stringify(baseline));
  useModalBusy(busy);
  const requestClose = useModalClose();

  const FIELD_ERROR_KEY: Partial<Record<keyof FormState, string>> = {
    muscles: 'muscleGroups',
    visible: 'visibility',
  };
  const clearErrors = (...keys: string[]) => setFieldErrors((fe) => withoutFieldErrors(fe, ...keys));
  const set = <K extends keyof FormState>(key: K, value: FormState[K]) => {
    setForm((f) => ({ ...f, [key]: value }));
    clearErrors(FIELD_ERROR_KEY[key] ?? key);
  };

  // Giữ thứ tự theo danh mục để so sánh "chưa lưu" ổn định và chỉ số lỗi từ backend khớp hàng.
  const catalogOrder = (list: { id: string }[], itemId: string) => list.findIndex((o) => o.id === itemId);

  const toggleMuscle = (muscleGroupId: string, on: boolean) => {
    clearErrors('muscleGroups');
    setForm((f) => {
      const rest = f.muscles.filter((m) => m.muscleGroupId !== muscleGroupId);
      const next = on ? [...rest, { muscleGroupId, role: 'SECONDARY' as MuscleRole }] : rest;
      next.sort((a, b) => catalogOrder(catalog.muscleGroups, a.muscleGroupId) - catalogOrder(catalog.muscleGroups, b.muscleGroupId));
      return { ...f, muscles: next };
    });
  };

  const setRole = (muscleGroupId: string, role: MuscleRole) => {
    clearErrors('muscleGroups');
    setForm((f) => ({
      ...f,
      muscles: f.muscles.map((m) => (m.muscleGroupId === muscleGroupId ? { ...m, role } : m)),
    }));
  };

  const toggleEquipment = (equipmentId: string, on: boolean) => {
    clearErrors('equipment');
    setForm((f) => {
      const rest = f.equipment.filter((e) => e.equipmentId !== equipmentId);
      const next = on ? [...rest, { equipmentId, required: false }] : rest;
      next.sort((a, b) => catalogOrder(catalog.equipment, a.equipmentId) - catalogOrder(catalog.equipment, b.equipmentId));
      return { ...f, equipment: next };
    });
  };

  const setRequired = (equipmentId: string, required: boolean) => {
    clearErrors('equipment');
    setForm((f) => ({
      ...f,
      equipment: f.equipment.map((e) => (e.equipmentId === equipmentId ? { ...e, required } : e)),
    }));
  };

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const steps = toLines(form.instructionSteps);
    const mistakes = toLines(form.commonMistakes);
    const notes = toLines(form.safetyNotes);
    const localErrors: Record<string, string> = {};
    if (form.name.trim() === '') localErrors.name = 'Vui lòng nhập tên bài';
    if (form.difficulty === '') localErrors.difficulty = 'Vui lòng chọn độ khó';
    if (!form.muscles.some((m) => m.role === 'PRIMARY')) {
      localErrors.muscleGroups = 'Cần ít nhất một nhóm cơ chính (PRIMARY)';
    }
    if (steps.length > MAX_ITEMS) localErrors.instructionSteps = `Tối đa ${MAX_ITEMS} bước`;
    if (mistakes.length > MAX_ITEMS) localErrors.commonMistakes = `Tối đa ${MAX_ITEMS} mục`;
    if (notes.length > MAX_ITEMS) localErrors.safetyNotes = `Tối đa ${MAX_ITEMS} mục`;
    if (Object.keys(localErrors).length > 0) {
      setFieldErrors(localErrors);
      setError('Vui lòng sửa các trường được đánh dấu.');
      return;
    }
    const payload: ExerciseRequest = {
      name: form.name.trim(),
      nameVi: blankToNull(form.nameVi),
      slug: blankToNull(form.slug),
      difficulty: form.difficulty === '' ? null : form.difficulty,
      description: form.description.trim(),
      youtubeUrl: form.youtubeUrl.trim(),
      instructionSteps: steps,
      commonMistakes: mistakes,
      safetyNotes: notes,
      visibility: form.visible ? 'PUBLIC' : 'HIDDEN',
      movementPattern: blankToNull(form.movementPattern),
      muscleGroups: form.muscles.map((m) => ({ muscleGroupId: m.muscleGroupId, role: m.role })),
      equipment: form.equipment.map((q) => ({ equipmentId: q.equipmentId, required: q.required })),
      ...(detail ? { revision: detail.revision } : {}),
    };
    setBusy(true);
    setError(null);
    setConflict(false);
    setFieldErrors({});
    try {
      const saved = detail
        ? await api.put<AdminExerciseDetail>(`/api/v1/admin/exercises/${detail.id}`, payload)
        : await api.post<AdminExerciseDetail>('/api/v1/admin/exercises', payload);
      onSaved(saved, !detail);
    } catch (err) {
      if (err instanceof ApiError && err.code === 'VERSION_CONFLICT') setConflict(true);
      else if (err instanceof ApiError && Object.keys(err.fieldErrors).length > 0) {
        setFieldErrors(err.fieldErrors);
        setError('Vui lòng sửa các trường được đánh dấu.');
      } else setError(describeError(err));
    } finally {
      setBusy(false);
    }
  };

  if (loading) return <p className="muted">Đang tải thông tin bài tập…</p>;
  if (id && !detail) return <Alert kind="error">{error ?? 'Không tải được bài tập'}</Alert>;
  const fe = fieldErrors;
  const muscleOf = (groupId: string) => form.muscles.find((m) => m.muscleGroupId === groupId);
  const equipmentOf = (equipmentId: string) => form.equipment.find((q) => q.equipmentId === equipmentId);

  return (
    <form onSubmit={submit} noValidate className="form">
      <MediaPanel ownerId={id} ownerType="EXERCISE" />
      {detail && (
        <div className="meta-banner">
          <span>
            Mã định danh: <code>{detail.code}</code>
          </span>
          <span>·</span>
          <span>Phiên bản (revision): <strong>#{detail.revision}</strong></span>
        </div>
      )}
      {conflict && (
        <div className="alert alert-error" role="alert">
          <div className="alert-body">
            Bài này đã được sửa ở nơi khác sau khi bạn mở. Tải lại để xem bản mới (thay đổi chưa lưu sẽ mất).{' '}
            <button type="button" onClick={load}>
              Tải lại
            </button>
          </div>
        </div>
      )}
      <Alert kind="error">{error}</Alert>

      <div className="grid-2">
        <Field label="Tên bài tập (tiếng Anh) *" error={fe.name}>
          <input
            placeholder="Ví dụ: Barbell Bench Press"
            value={form.name}
            maxLength={180}
            onChange={(e) => set('name', e.target.value)}
          />
        </Field>
        <Field label="Tên tiếng Việt" error={fe.nameVi}>
          <input
            placeholder="Ví dụ: Đẩy ngực ngang với tạ đòn"
            value={form.nameVi}
            maxLength={200}
            onChange={(e) => set('nameVi', e.target.value)}
          />
        </Field>
        <Field label="Slug" error={fe.slug} hint="Chữ thường, số, dấu gạch ngang; bỏ trống để hệ thống tự tạo">
          <input value={form.slug} maxLength={200} onChange={(e) => set('slug', e.target.value)} />
        </Field>
        <Field label="Mẫu vận động" error={fe.movementPattern}>
          <select value={form.movementPattern} onChange={(e) => set('movementPattern', e.target.value)}>
            <option value="">— Không xác định —</option>
            {form.movementPattern !== '' && !(form.movementPattern in MOVEMENT_PATTERN_LABELS) && (
              <option value={form.movementPattern}>{form.movementPattern}</option>
            )}
            {Object.entries(MOVEMENT_PATTERN_LABELS).map(([code, label]) => (
              <option key={code} value={code}>
                {label}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Độ khó *" error={fe.difficulty}>
          <select value={form.difficulty} onChange={(e) => set('difficulty', e.target.value as Difficulty | '')}>
            <option value="">— Chọn độ khó —</option>
            {(Object.keys(DIFFICULTY_LABELS) as Difficulty[]).map((d) => (
              <option key={d} value={d}>
                {DIFFICULTY_LABELS[d]}
              </option>
            ))}
          </select>
        </Field>
      </div>

      <Field label="Video hướng dẫn trên YouTube" error={fe.youtubeUrl}
        hint="Dán link video, Shorts hoặc youtu.be. Xóa đường dẫn rồi lưu để gỡ liên kết.">
        <input type="url" maxLength={2048} placeholder="https://www.youtube.com/watch?v=…"
          value={form.youtubeUrl} onChange={(e) => set('youtubeUrl', e.target.value)} />
      </Field>
      <Field label="Mô tả" error={fe.description}>
        <textarea rows={3} maxLength={4000} value={form.description} onChange={(e) => set('description', e.target.value)} />
      </Field>

      <fieldset>
        <legend>Nhóm cơ tác động *</legend>
        {errorOf(fe, 'muscleGroups') && <span className="field-error">{errorOf(fe, 'muscleGroups')}</span>}
        <div className="picker-list">
          {catalog.muscleGroups.map((g) => {
            const row = muscleOf(g.id);
            const rowIndex = form.muscles.findIndex((m) => m.muscleGroupId === g.id);
            const rowError = rowIndex >= 0 ? errorOf(fe, `muscleGroups[${rowIndex}]`) : undefined;
            return (
              <div key={g.id} className="picker-row">
                <label className="picker-check">
                  <input
                    type="checkbox"
                    checked={Boolean(row)}
                    onChange={(e) => toggleMuscle(g.id, e.target.checked)}
                  />
                  <span>{g.name}</span>
                </label>
                {row && (
                  <select
                    aria-label={`Vai trò ${g.name}`}
                    value={row.role}
                    onChange={(e) => setRole(g.id, e.target.value as MuscleRole)}
                  >
                    <option value="PRIMARY">Chính (PRIMARY)</option>
                    <option value="SECONDARY">Phụ (SECONDARY)</option>
                  </select>
                )}
                {rowError && <span className="field-error">{rowError}</span>}
              </div>
            );
          })}
        </div>
      </fieldset>

      <fieldset>
        <legend>Dụng cụ</legend>
        {errorOf(fe, 'equipment') && <span className="field-error">{errorOf(fe, 'equipment')}</span>}
        <div className="picker-list">
          {catalog.equipment.map((q) => {
            const row = equipmentOf(q.id);
            const rowIndex = form.equipment.findIndex((x) => x.equipmentId === q.id);
            const rowError = rowIndex >= 0 ? errorOf(fe, `equipment[${rowIndex}]`) : undefined;
            return (
              <div key={q.id} className="picker-row">
                <label className="picker-check">
                  <input
                    type="checkbox"
                    checked={Boolean(row)}
                    onChange={(e) => toggleEquipment(q.id, e.target.checked)}
                  />
                  <span>{q.name}</span>
                </label>
                {row && (
                  <label className="picker-check">
                    <input
                      type="checkbox"
                      aria-label={`Bắt buộc ${q.name}`}
                      checked={row.required}
                      onChange={(e) => setRequired(q.id, e.target.checked)}
                    />
                    <span>Bắt buộc</span>
                  </label>
                )}
                {rowError && <span className="field-error">{rowError}</span>}
              </div>
            );
          })}
        </div>
      </fieldset>

      <Field
        label="Các bước thực hiện"
        error={errorOf(fe, 'instructionSteps')}
        hint={`Mỗi dòng một bước (tối đa ${MAX_ITEMS})`}
      >
        <textarea
          rows={5}
          value={form.instructionSteps}
          onChange={(e) => set('instructionSteps', e.target.value)}
        />
      </Field>
      <Field label="Lỗi thường gặp" error={errorOf(fe, 'commonMistakes')} hint="Mỗi dòng một lỗi">
        <textarea rows={3} value={form.commonMistakes} onChange={(e) => set('commonMistakes', e.target.value)} />
      </Field>
      <Field label="Lưu ý an toàn" error={errorOf(fe, 'safetyNotes')} hint="Mỗi dòng một lưu ý tránh chấn thương">
        <textarea rows={3} value={form.safetyNotes} onChange={(e) => set('safetyNotes', e.target.value)} />
      </Field>

      <label className="checkbox-card">
        <input type="checkbox" disabled={!id} checked={form.visible} onChange={(e) => set('visible', e.target.checked)} />
        <div>
          <strong>Hiển thị trong thư viện bài tập</strong>
          {!id && <span className="field-hint">Lưu xong mới bật hiển thị được (bài mới được lưu ở trạng thái ẩn).</span>}
          <span className="muted small">
            Bỏ chọn để ẩn khỏi danh sách chọn mới; các giáo án và lịch tập đã lưu bài này vẫn hoạt động bình thường.
          </span>
        </div>
      </label>
      {fe.visibility && <span className="field-error">{fe.visibility}</span>}

      <div className="form-actions">
        <button type="button" onClick={requestClose ?? onCancel} disabled={busy}>
          Hủy
        </button>
        <button type="submit" className="primary" disabled={busy || conflict}>
          {busy ? 'Đang lưu…' : detail ? 'Lưu thay đổi' : 'Thêm bài tập'}
        </button>
      </div>
    </form>
  );
}
