import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { MediaPanel } from './MediaPanel';
import { api, ApiError, describeError } from '../api/client';
import { type AdminFoodDetail, type FoodOptions, type FoodRequest } from '../api/types';
import {
  Alert,
  Field,
  blankToNull,
  parseNumber,
  useModalBusy,
  useModalClose,
  useModalDirty,
  withoutFieldErrors,
} from '../components/common';

interface FormState {
  name: string;
  nameEn: string;
  slug: string;
  category: string;
  servingAmount: string;
  servingUnit: string;
  gramsPerServing: string;
  caloriesPerServing: string;
  proteinGPerServing: string;
  carbsGPerServing: string;
  fatGPerServing: string;
  dataSource: string;
  sourceNote: string;
  estimated: boolean;
  visible: boolean;
}

const EMPTY: FormState = {
  name: '',
  nameEn: '',
  slug: '',
  category: '',
  servingAmount: '',
  servingUnit: '',
  gramsPerServing: '',
  caloriesPerServing: '',
  proteinGPerServing: '',
  carbsGPerServing: '',
  fatGPerServing: '',
  dataSource: '',
  sourceNote: '',
  estimated: false,
  visible: false,
};

const NUMBER_FIELDS = [
  'servingAmount',
  'gramsPerServing',
  'caloriesPerServing',
  'proteinGPerServing',
  'carbsGPerServing',
  'fatGPerServing',
] as const;

/** Trường số bắt buộc (gramsPerServing có thể bỏ trống). */
const REQUIRED_NUMBERS = new Set<string>([
  'servingAmount',
  'caloriesPerServing',
  'proteinGPerServing',
  'carbsGPerServing',
  'fatGPerServing',
]);

function fromDetail(d: AdminFoodDetail): FormState {
  const s = (n: number | null) => (n === null || n === undefined ? '' : String(n));
  return {
    name: d.name,
    nameEn: d.nameEn ?? '',
    slug: d.slug ?? '',
    category: d.category,
    servingAmount: s(d.servingAmount),
    servingUnit: d.servingUnit,
    gramsPerServing: s(d.gramsPerServing),
    caloriesPerServing: s(d.caloriesPerServing),
    proteinGPerServing: s(d.proteinGPerServing),
    carbsGPerServing: s(d.carbsGPerServing),
    fatGPerServing: s(d.fatGPerServing),
    dataSource: d.dataSource ?? '',
    sourceNote: d.sourceNote ?? '',
    estimated: d.estimated,
    visible: d.visibility === 'PUBLIC',
  };
}

/** 4P + 4C + 9F; chỉ để admin tự đối chiếu, backend mới là nơi chặn (docs/20 §4). */
function atwater(f: FormState): number | null {
  const p = parseNumber(f.proteinGPerServing);
  const c = parseNumber(f.carbsGPerServing);
  const fat = parseNumber(f.fatGPerServing);
  if (p === null || c === null || fat === null || [p, c, fat].some(Number.isNaN)) return null;
  return 4 * p + 4 * c + 9 * fat;
}

export function FoodForm({
  id,
  options,
  onSaved,
  onCancel,
}: {
  id: string | null;
  options: FoodOptions;
  onSaved: (food: AdminFoodDetail, created: boolean) => void;
  onCancel: () => void;
}) {
  const [form, setForm] = useState<FormState>(EMPTY);
  const [baseline, setBaseline] = useState<FormState>(EMPTY);
  const [detail, setDetail] = useState<AdminFoodDetail | null>(null);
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
      const d = await api.get<AdminFoodDetail>(`/api/v1/admin/foods/${id}`);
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

  const set = <K extends keyof FormState>(key: K, value: FormState[K]) => {
    setForm((f) => ({ ...f, [key]: value }));
    setFieldErrors((fe) => withoutFieldErrors(fe, key === 'visible' ? 'visibility' : key));
  };

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const localErrors: Record<string, string> = {};
    if (form.name.trim() === '') localErrors.name = 'Vui lòng nhập tên món';
    if (form.category.trim() === '') localErrors.category = 'Vui lòng nhập nhóm món';
    if (form.servingUnit === '') localErrors.servingUnit = 'Vui lòng chọn đơn vị';
    for (const key of NUMBER_FIELDS) {
      const raw = form[key].trim();
      if (raw === '') {
        if (REQUIRED_NUMBERS.has(key)) localErrors[key] = 'Vui lòng nhập số';
        continue;
      }
      const n = parseNumber(raw);
      if (n === null || !Number.isFinite(n)) localErrors[key] = 'Không phải số hợp lệ';
      else if (n < 0) localErrors[key] = 'Không được là số âm';
      else if (key === 'servingAmount' && n === 0) localErrors[key] = 'Phải lớn hơn 0';
    }
    if (Object.keys(localErrors).length > 0) {
      setFieldErrors(localErrors);
      setError('Vui lòng sửa các trường được đánh dấu.');
      return;
    }
    const body: FoodRequest = {
      name: form.name.trim(),
      nameEn: blankToNull(form.nameEn),
      slug: blankToNull(form.slug),
      category: form.category.trim(),
      servingAmount: parseNumber(form.servingAmount),
      servingUnit: form.servingUnit,
      gramsPerServing: parseNumber(form.gramsPerServing),
      caloriesPerServing: parseNumber(form.caloriesPerServing),
      proteinGPerServing: parseNumber(form.proteinGPerServing),
      carbsGPerServing: parseNumber(form.carbsGPerServing),
      fatGPerServing: parseNumber(form.fatGPerServing),
      dataSource: blankToNull(form.dataSource),
      sourceNote: blankToNull(form.sourceNote),
      estimated: form.estimated,
      visibility: form.visible ? 'PUBLIC' : 'HIDDEN',
      ...(detail ? { revision: detail.revision } : {}),
    };
    setBusy(true);
    setError(null);
    setConflict(false);
    setFieldErrors({});
    try {
      const saved = detail
        ? await api.put<AdminFoodDetail>(`/api/v1/admin/foods/${detail.id}`, body)
        : await api.post<AdminFoodDetail>('/api/v1/admin/foods', body);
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

  if (loading) return <p className="muted">Đang tải thông tin món ăn…</p>;
  if (id && !detail) return <Alert kind="error">{error ?? 'Không tải được món ăn'}</Alert>;

  const estimated = atwater(form);
  const kcal = parseNumber(form.caloriesPerServing);
  const diffPct =
    estimated !== null && kcal !== null && !Number.isNaN(kcal) && kcal > 0
      ? Math.round((Math.abs(kcal - estimated) / kcal) * 100)
      : null;
  const atwaterOk = diffPct === null || diffPct <= 15;
  const fe = fieldErrors;
  
  return (
    <form onSubmit={submit} noValidate className="form">
      <MediaPanel ownerId={id} ownerType="FOOD" />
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
            Món này đã được sửa ở nơi khác sau khi bạn mở. Tải lại để xem bản mới (thay đổi chưa lưu sẽ mất).{' '}
            <button type="button" onClick={load}>
              Tải lại
            </button>
          </div>
        </div>
      )}
      <Alert kind="error">{error}</Alert>

      {detail && detail.warnings.length > 0 && (
        <Alert kind="info">
          {detail.warnings.map((w) => (
            <div key={w}>{w}</div>
          ))}
        </Alert>
      )}

      <div className="grid-2">
        <Field label="Tên món *" error={fe.name}>
          <input
            placeholder="Ví dụ: Phở bò tái nạm"
            value={form.name}
            maxLength={180}
            onChange={(e) => set('name', e.target.value)}
          />
        </Field>
        <Field label="Tên tiếng Anh" error={fe.nameEn}>
          <input
            placeholder="Ví dụ: Beef Noodle Soup"
            value={form.nameEn}
            maxLength={200}
            onChange={(e) => set('nameEn', e.target.value)}
          />
        </Field>
        <Field label="Nhóm món *" error={fe.category} hint="Chọn nhóm có sẵn hoặc nhập tên nhóm mới">
          <input
            list="food-categories"
            value={form.category}
            maxLength={100}
            onChange={(e) => set('category', e.target.value)}
          />
          <datalist id="food-categories">
            {options.categories.map((c) => (
              <option key={c.code} value={c.name} />
            ))}
          </datalist>
        </Field>
        <Field label="Slug" error={fe.slug} hint="Chữ thường, số, dấu gạch ngang; bỏ trống để hệ thống tự tạo">
          <input value={form.slug} maxLength={200} onChange={(e) => set('slug', e.target.value)} />
        </Field>
      </div>

      <fieldset>
        <legend>Khẩu phần chuẩn &amp; Thành phần dinh dưỡng</legend>
        <div className="grid-3">
          <Field label="Lượng khẩu phần *" error={fe.servingAmount} hint="Ví dụ: 1, 100, 250">
            <input
              inputMode="decimal"
              value={form.servingAmount}
              onChange={(e) => set('servingAmount', e.target.value)}
            />
          </Field>
          <Field label="Đơn vị *" error={fe.servingUnit}>
            <select value={form.servingUnit} onChange={(e) => set('servingUnit', e.target.value)}>
              <option value="">— Chọn đơn vị —</option>
              {options.servingUnits.map((u) => (
                <option key={u} value={u}>
                  {u}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Khối lượng (gram)" error={fe.gramsPerServing} hint="Bỏ trống nếu nguồn không ghi">
            <input
              inputMode="decimal"
              value={form.gramsPerServing}
              onChange={(e) => set('gramsPerServing', e.target.value)}
            />
          </Field>
        </div>
        <div className="grid-4">
          <Field label="Năng lượng (kcal) *" error={fe.caloriesPerServing}>
            <input
              inputMode="decimal"
              value={form.caloriesPerServing}
              onChange={(e) => set('caloriesPerServing', e.target.value)}
            />
          </Field>
          <Field label="Đạm / Protein (g) *" error={fe.proteinGPerServing}>
            <input
              inputMode="decimal"
              value={form.proteinGPerServing}
              onChange={(e) => set('proteinGPerServing', e.target.value)}
            />
          </Field>
          <Field label="Tinh bột / Carbs (g) *" error={fe.carbsGPerServing}>
            <input
              inputMode="decimal"
              value={form.carbsGPerServing}
              onChange={(e) => set('carbsGPerServing', e.target.value)}
            />
          </Field>
          <Field label="Chất béo / Fat (g) *" error={fe.fatGPerServing}>
            <input
              inputMode="decimal"
              value={form.fatGPerServing}
              onChange={(e) => set('fatGPerServing', e.target.value)}
            />
          </Field>
        </div>
        {estimated !== null && kcal !== null && !Number.isNaN(kcal) && (
          <div className={`atwater-box ${atwaterOk ? 'atwater-ok' : 'atwater-warn'}`}>
            <span>
              Đối chiếu Atwater (4×Đạm + 4×Tinh bột + 9×Béo):{' '}
              <strong>{estimated.toLocaleString('vi-VN', { maximumFractionDigits: 1 })} kcal</strong>
            </span>
            {diffPct !== null && (
              <span className="atwater-badge">
                Độ lệch {diffPct}% {atwaterOk ? '· Đạt ngưỡng ≤ 15%' : '· Vượt ngưỡng 15% (chỉ cảnh báo, vẫn lưu được)'}
              </span>
            )}
          </div>
        )}
      </fieldset>

      <fieldset>
        <legend>Nguồn dữ liệu</legend>
        <Field label="Nguồn số liệu" error={fe.dataSource}>
          <input
            placeholder="Ví dụ: Bảng thành phần thực phẩm Việt Nam - Viện Dinh Dưỡng"
            value={form.dataSource}
            maxLength={255}
            onChange={(e) => set('dataSource', e.target.value)}
          />
        </Field>
        <Field label="Ghi chú nguồn / cách ước lượng" error={fe.sourceNote}>
          <textarea
            rows={2}
            value={form.sourceNote}
            maxLength={2000}
            onChange={(e) => set('sourceNote', e.target.value)}
          />
        </Field>
        <label className="checkbox-card">
          <input type="checkbox" checked={form.estimated} onChange={(e) => set('estimated', e.target.checked)} />
          <div>
            <strong>Số liệu ước lượng</strong>
            <span className="muted small">Chọn nếu số liệu không lấy nguyên từ nguồn truy xuất được.</span>
          </div>
        </label>
        {fe.estimated && <span className="field-error">{fe.estimated}</span>}
      </fieldset>

      <label className="checkbox-card">
        <input type="checkbox" disabled={!id} checked={form.visible} onChange={(e) => set('visible', e.target.checked)} />
        <div>
          <strong>Hiển thị món ăn trong ứng dụng người dùng</strong>
          {!id && <span className="field-hint">Lưu xong mới bật hiển thị được (món mới được lưu ở trạng thái ẩn).</span>}
          <span className="muted small">
            Bỏ chọn để ẩn khỏi danh sách tìm kiếm; các bữa ăn lịch sử đã lưu snapshot dinh dưỡng vẫn giữ nguyên.
          </span>
        </div>
      </label>
      {fe.visibility && <span className="field-error">{fe.visibility}</span>}

      <div className="form-actions">
        <button type="button" onClick={requestClose ?? onCancel} disabled={busy}>
          Hủy
        </button>
        <button type="submit" className="primary" disabled={busy || conflict}>
          {busy ? 'Đang lưu…' : detail ? 'Lưu thay đổi' : 'Thêm món ăn'}
        </button>
      </div>
    </form>
  );
}
