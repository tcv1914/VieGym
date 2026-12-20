import { useCallback, useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, describeError } from '../api/client';
import {
  DIFFICULTY_LABELS,
  type AdminExerciseItem,
  type AdminFoodItem,
  type AdminUserItem,
  type MuscleGroupOption,
  type FoodOptions,
  type Page,
} from '../api/types';
import { useCurrentUser } from '../auth/AuthContext';
import { Alert, StatusBadge, UserStatusBadge, getInitials } from '../components/common';
import {
  IconActivity,
  IconBowl,
  IconDumbbell,
  IconPlus,
  IconRefresh,
  IconShield,
  IconUsers,
} from '../components/icons';

interface SystemHealth {
  status: string;
  service: string;
  database: string;
  message?: string;
}

interface BreakdownItem {
  code: string;
  name: string;
  count: number;
}

/** Số liệu từng phần có thể null khi request tương ứng lỗi (hiện "—" thay vì 0 giả). */
interface DashboardStats {
  totalUsers: number | null;
  activeUsers: number | null;
  lockedUsers: number | null;
  pendingUsers: number | null;
  recentUsers: AdminUserItem[] | null;

  totalExercises: number | null;
  activeExercises: number | null;
  hiddenExercises: number | null;
  sampleExercises: AdminExerciseItem[] | null;
  muscleBreakdown: BreakdownItem[] | null;

  totalFoods: number | null;
  activeFoods: number | null;
  hiddenFoods: number | null;
  categoryBreakdown: BreakdownItem[] | null;
  qualityBreakdown: { sourced: number; estimated: number } | null;
  avgKcal: number | null;
  /** Số món thực sự dùng để tính avgKcal / qualityBreakdown (chỉ lấy 100 món đầu). */
  foodSampleSize: number;

  health: SystemHealth | null;
  /** Tên các phần không tải được. */
  failed: string[];
}

const fmt = (v: number | null | undefined): string => (v === null || v === undefined ? '—' : v.toLocaleString('vi-VN'));
const pct = (part: number | null, total: number | null): number | null =>
  part === null || total === null ? null : total > 0 ? Math.round((part / total) * 100) : 0;

function settledValue<T>(r: PromiseSettledResult<T>): T | null {
  return r.status === 'fulfilled' ? r.value : null;
}

const DONUT_COLORS = ['#16a34a', '#0ea5e9', '#f59e0b', '#8b5cf6', '#ec4899', '#14b8a6', '#64748b'];

export function DashboardPage() {
  const user = useCurrentUser();
  const navigate = useNavigate();
  const [stats, setStats] = useState<DashboardStats | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    const get = <T,>(path: string) => api.get<T>(path);
    const [
      usersPage,
      activeUsersPage,
      lockedUsersPage,
      pendingUsersPage,
      exPage,
      activeExPage,
      hiddenExPage,
      muscleGroups,
      foodsPage,
      activeFoodsPage,
      hiddenFoodsPage,
      foodOptions,
      health,
    ] = await Promise.allSettled([
      get<Page<AdminUserItem>>('/api/v1/admin/users?page=0&size=6'),
      get<Page<AdminUserItem>>('/api/v1/admin/users?status=ACTIVE&page=0&size=1'),
      get<Page<AdminUserItem>>('/api/v1/admin/users?status=LOCKED&page=0&size=1'),
      get<Page<AdminUserItem>>('/api/v1/admin/users?status=PENDING&page=0&size=1'),
      get<Page<AdminExerciseItem>>('/api/v1/admin/exercises?page=0&size=6'),
      get<Page<AdminExerciseItem>>('/api/v1/admin/exercises?visibility=PUBLIC&page=0&size=1'),
      get<Page<AdminExerciseItem>>('/api/v1/admin/exercises?visibility=HIDDEN&page=0&size=1'),
      get<MuscleGroupOption[]>('/api/v1/muscle-groups'),
      get<Page<AdminFoodItem>>('/api/v1/admin/foods?page=0&size=100'),
      get<Page<AdminFoodItem>>('/api/v1/admin/foods?visibility=PUBLIC&page=0&size=1'),
      get<Page<AdminFoodItem>>('/api/v1/admin/foods?visibility=HIDDEN&page=0&size=1'),
      get<FoodOptions>('/api/v1/admin/food-options'),
      get<SystemHealth>('/api/v1/system/health'),
    ]);

    const groups = settledValue(muscleGroups);
    const options = settledValue(foodOptions);
    const [muscleCounts, categoryCounts] = await Promise.all([
      groups
        ? Promise.all(
            groups.map(async (mg) => {
              const res = await get<Page<AdminExerciseItem>>(
                `/api/v1/admin/exercises?muscleGroupId=${encodeURIComponent(mg.id)}&page=0&size=1`,
              );
              return { code: mg.id, name: mg.name, count: res.totalElements };
            }),
          ).catch(() => null)
        : null,
      options
        ? Promise.all(
            options.categories.map(async (cat) => {
              const res = await get<Page<AdminFoodItem>>(
                `/api/v1/admin/foods?category=${encodeURIComponent(cat.name)}&page=0&size=1`,
              );
              return { code: cat.name, name: cat.name, count: res.totalElements };
            }),
          ).catch(() => null)
        : null,
    ]);

    const foods = settledValue(foodsPage);
    let qualityBreakdown: DashboardStats['qualityBreakdown'] = null;
    let avgKcal: number | null = null;
    if (foods) {
      qualityBreakdown = { sourced: 0, estimated: 0 };
      let kcalSum = 0;
      for (const item of foods.content) {
        if (item.estimated) qualityBreakdown.estimated += 1;
        else qualityBreakdown.sourced += 1;
        kcalSum += item.caloriesPerServing;
      }
      avgKcal = foods.content.length > 0 ? Math.round(kcalSum / foods.content.length) : null;
    }

    const users = settledValue(usersPage);
    const exercises = settledValue(exPage);
    const total = (p: Page<unknown> | null) => (p ? p.totalElements : null);
    const failed: string[] = [];
    if (!users || !settledValue(activeUsersPage) || !settledValue(lockedUsersPage) || !settledValue(pendingUsersPage)) {
      failed.push('tài khoản');
    }
    if (!exercises || !settledValue(activeExPage) || !settledValue(hiddenExPage)) failed.push('bài tập');
    if (!groups || !muscleCounts) failed.push('nhóm cơ');
    if (!foods || !settledValue(activeFoodsPage) || !settledValue(hiddenFoodsPage)) failed.push('món ăn');
    if (!options || !categoryCounts) failed.push('danh mục món');

    if (failed.length >= 5) {
      const firstError = [usersPage, exPage, foodsPage].find((r) => r.status === 'rejected') as
        | PromiseRejectedResult
        | undefined;
      setError(`Không tải được số liệu tổng quan${firstError ? `: ${describeError(firstError.reason)}` : ''}`);
      setStats(null);
    } else {
      setStats({
        totalUsers: total(users),
        activeUsers: total(settledValue(activeUsersPage)),
        lockedUsers: total(settledValue(lockedUsersPage)),
        pendingUsers: total(settledValue(pendingUsersPage)),
        recentUsers: users ? users.content : null,

        totalExercises: total(exercises),
        activeExercises: total(settledValue(activeExPage)),
        hiddenExercises: total(settledValue(hiddenExPage)),
        sampleExercises: exercises ? exercises.content : null,
        muscleBreakdown: muscleCounts ? [...muscleCounts].sort((a, b) => b.count - a.count) : null,

        totalFoods: total(foods),
        activeFoods: total(settledValue(activeFoodsPage)),
        hiddenFoods: total(settledValue(hiddenFoodsPage)),
        categoryBreakdown: categoryCounts ? [...categoryCounts].sort((a, b) => b.count - a.count) : null,
        qualityBreakdown,
        avgKcal,
        foodSampleSize: foods ? foods.content.length : 0,

        health: settledValue(health),
        failed,
      });
    }
    setLoading(false);
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const catalogReady =
    stats !== null &&
    stats.totalExercises !== null &&
    stats.activeExercises !== null &&
    stats.totalFoods !== null &&
    stats.activeFoods !== null;
  const visibilityPct = catalogReady
    ? stats.totalExercises! + stats.totalFoods! === 0
      ? 100
      : pct(stats.activeExercises! + stats.activeFoods!, stats.totalExercises! + stats.totalFoods!)
    : null;
  const exActivePct = pct(stats?.activeExercises ?? null, stats?.totalExercises ?? null) ?? 0;
  const foodActivePct = pct(stats?.activeFoods ?? null, stats?.totalFoods ?? null) ?? 0;
  const userActivePct = pct(stats?.activeUsers ?? null, stats?.totalUsers ?? null) ?? 0;

  const maxMuscle = Math.max(1, ...(stats?.muscleBreakdown?.map((m) => m.count) ?? [1]));

  return (
    <section className="dashboard-section">
      <div className="dash-hero">
        <div className="dash-hero-copy">
          <div className="dash-hero-badges">
            <span className="hero-eyebrow">TRUNG TÂM ĐIỀU HÀNH VIEGYM</span>
            {stats?.health?.status === 'UP' && (
              <span className="health-pill">
                <span className="health-dot" />
                API &amp; PostgreSQL: Trực tuyến
              </span>
            )}
          </div>
          <h1>Xin chào, {user?.fullName || 'Quản trị viên'}!</h1>
          <p>
            Theo dõi tổng quan kho dữ liệu tập luyện, dinh dưỡng món Việt và trạng thái tài khoản người dùng theo thời
            gian thực.
          </p>
        </div>

        <div className="dash-hero-actions">
          <button type="button" className="btn-hero-ghost" onClick={load} disabled={loading}>
            <IconRefresh size={16} />
            <span>{loading ? 'Đang tải…' : 'Làm mới'}</span>
          </button>
          <button type="button" className="btn-hero-lime" onClick={() => navigate('/exercises?new=1')}>
            <IconPlus size={16} />
            <span>Thêm bài tập</span>
          </button>
          <button type="button" className="btn-hero-white" onClick={() => navigate('/foods?new=1')}>
            <IconPlus size={16} />
            <span>Thêm món ăn</span>
          </button>
        </div>
      </div>

      <Alert kind="error">{error}</Alert>
      {stats && stats.failed.length > 0 && (
        <Alert kind="info">
          Chưa tải được số liệu: {stats.failed.join(', ')}. Các phần còn lại vẫn hiển thị; bấm “Làm mới” để thử lại.
        </Alert>
      )}

      <div className={`kpi-grid${loading && !stats ? ' is-loading' : ''}`}>
        <Link to="/exercises" className="kpi-card kpi-emerald">
          <div className="kpi-top">
            <span className="kpi-label">Thư viện Bài tập</span>
            <span className="kpi-icon kpi-icon-emerald">
              <IconDumbbell size={20} />
            </span>
          </div>
          <div className="kpi-value">{fmt(stats?.totalExercises)}</div>
          <div className="kpi-sub">
            <span className="text-ok">{fmt(stats?.activeExercises)} hiển thị</span>
            <span>·</span>
            <span>{fmt(stats?.hiddenExercises)} đã ẩn</span>
          </div>
          <div className="kpi-progress">
            <div className="kpi-progress-bar bg-emerald" style={{ width: `${exActivePct}%` }} />
          </div>
        </Link>

        <Link to="/foods" className="kpi-card kpi-amber">
          <div className="kpi-top">
            <span className="kpi-label">Kho Món ăn Việt</span>
            <span className="kpi-icon kpi-icon-amber">
              <IconBowl size={20} />
            </span>
          </div>
          <div className="kpi-value">{fmt(stats?.totalFoods)}</div>
          <div className="kpi-sub">
            <span className="text-ok">{fmt(stats?.activeFoods)} hiển thị</span>
            <span>·</span>
            <span
              title={
                stats && stats.totalFoods !== null && stats.foodSampleSize < stats.totalFoods
                  ? `Tính trên ${stats.foodSampleSize} món đầu tiên, không phải toàn bộ kho`
                  : undefined
              }
            >
              {stats?.avgKcal === null || stats === null
                ? 'TB — kcal'
                : `TB ${stats.avgKcal} kcal/khẩu phần${
                    stats.totalFoods !== null && stats.foodSampleSize < stats.totalFoods
                      ? ` (${stats.foodSampleSize} món đầu)`
                      : ''
                  }`}
            </span>
          </div>
          <div className="kpi-progress">
            <div className="kpi-progress-bar bg-amber" style={{ width: `${foodActivePct}%` }} />
          </div>
        </Link>

        <Link to="/users" className="kpi-card kpi-sky">
          <div className="kpi-top">
            <span className="kpi-label">Tài khoản Hệ thống</span>
            <span className="kpi-icon kpi-icon-sky">
              <IconUsers size={20} />
            </span>
          </div>
          <div className="kpi-value">{fmt(stats?.totalUsers)}</div>
          <div className="kpi-sub">
            <span className="text-ok">{fmt(stats?.activeUsers)} hoạt động</span>
            <span>·</span>
            <span className={stats && (stats.lockedUsers ?? 0) > 0 ? 'text-danger' : ''}>
              {fmt(stats?.lockedUsers)} đã khóa
            </span>
            <span>·</span>
            <span>{fmt(stats?.pendingUsers)} chờ xác minh</span>
          </div>
          <div className="kpi-progress">
            <div className="kpi-progress-bar bg-sky" style={{ width: `${userActivePct}%` }} />
          </div>
        </Link>

        <div className="kpi-card kpi-violet">
          <div className="kpi-top">
            <span className="kpi-label">Độ phủ Danh mục</span>
            <span className="kpi-icon kpi-icon-violet">
              <IconActivity size={20} />
            </span>
          </div>
          <div className="kpi-value">{visibilityPct === null ? '—' : `${visibilityPct}%`}</div>
          <div className="kpi-sub">
            <span>{fmt(stats?.muscleBreakdown?.length)} nhóm cơ</span>
            <span>·</span>
            <span>{fmt(stats?.categoryBreakdown?.length)} nhóm món Việt</span>
          </div>
          <div className="kpi-progress">
            <div className="kpi-progress-bar bg-violet" style={{ width: `${visibilityPct ?? 0}%` }} />
          </div>
        </div>
      </div>

      {stats && (
        <>
          <div className="analytics-grid">
            <div className="panel">
              <div className="panel-header">
                <div>
                  <h2>Phân bố Bài tập theo Nhóm cơ</h2>
                  <p className="panel-subtitle">Nhấn vào từng nhóm cơ để lọc nhanh trong thư viện bài tập</p>
                </div>
                <Link to="/exercises" className="panel-link">
                  Xem toàn bộ →
                </Link>
              </div>

              {stats.muscleBreakdown === null && <p className="muted center">Không tải được số liệu nhóm cơ.</p>}
              <div className="bar-chart">
                {stats.muscleBreakdown?.map((item) => {
                  const pctOfMax = Math.max(4, Math.round((item.count / maxMuscle) * 100));
                  const share = stats.totalExercises !== null && stats.totalExercises > 0
                    ? ((item.count / stats.totalExercises) * 100).toFixed(1)
                    : '0.0';
                  return (
                    <button
                      key={item.code}
                      type="button"
                      className="bar-row"
                      onClick={() => navigate(`/exercises?muscleGroupId=${encodeURIComponent(item.code)}`)}
                    >
                      <span className="bar-label">{item.name}</span>
                      <span className="bar-track">
                        <span className="bar-fill" style={{ width: `${pctOfMax}%` }} />
                      </span>
                      <span className="bar-metrics">
                        <strong>{item.count.toLocaleString('vi-VN')}</strong>
                        <span className="muted small">({share}%)</span>
                      </span>
                    </button>
                  );
                })}
              </div>
            </div>

            <div className="panel">
              <div className="panel-header">
                <div>
                  <h2>Cơ cấu Món ăn Việt</h2>
                  <p className="panel-subtitle">Tỷ trọng danh mục ẩm thực và độ tin cậy nguồn dinh dưỡng</p>
                </div>
                <Link to="/foods" className="panel-link">
                  Quản lý món →
                </Link>
              </div>

              {stats.categoryBreakdown === null || stats.totalFoods === null ? (
                <p className="muted center">Không tải được số liệu danh mục món ăn.</p>
              ) : (
                <FoodDonutChart items={stats.categoryBreakdown} total={stats.totalFoods} onSelect={(code) => navigate(`/foods?category=${encodeURIComponent(code)}`)} />
              )}

              <div className="quality-strip">
                <div className="quality-strip-title">
                  Độ tin cậy số liệu (mẫu {stats.foodSampleSize} món đầu tiên):
                </div>
                <div className="quality-pills">
                  <span className="tag tag-quality-sourced">
                    Có nguồn: <strong>{stats.qualityBreakdown ? stats.qualityBreakdown.sourced : '—'}</strong>
                  </span>
                  <span className="tag tag-quality-estimated">
                    Ước tính: <strong>{stats.qualityBreakdown ? stats.qualityBreakdown.estimated : '—'}</strong>
                  </span>
                </div>
              </div>
            </div>
          </div>

          <div className="bottom-grid">
            <div className="panel">
              <div className="panel-header">
                <div>
                  <h2>Tài khoản mới nhất</h2>
                  <p className="panel-subtitle">Các tài khoản đăng ký gần đây trên hệ thống</p>
                </div>
                <Link to="/users" className="panel-link">
                  Quản lý tài khoản →
                </Link>
              </div>

              <div className="mini-list">
                {stats.recentUsers === null && <p className="muted center">Không tải được danh sách tài khoản.</p>}
                {stats.recentUsers?.map((u) => (
                  <div key={u.id} className="mini-row">
                    <div className="user-cell">
                      <span className={`avatar-sm${u.role === 'ADMIN' ? ' avatar-admin' : ''}`}>
                        {getInitials(u.fullName)}
                      </span>
                      <div>
                        <div className="cell-title">{u.fullName}</div>
                        <div className="muted small">{u.email}</div>
                      </div>
                    </div>
                    <div className="mini-row-right">
                      {u.role === 'ADMIN' ? (
                        <span className="tag tag-admin">
                          <IconShield size={12} /> Quản trị
                        </span>
                      ) : (
                        <span className="tag tag-neutral">Người dùng</span>
                      )}
                      <UserStatusBadge status={u.status} />
                    </div>
                  </div>
                ))}
                {stats.recentUsers?.length === 0 && <p className="muted center">Chưa có tài khoản nào.</p>}
              </div>
            </div>

            <div className="panel">
              <div className="panel-header">
                <div>
                  <h2>Thư viện Bài tập tiêu biểu</h2>
                  <p className="panel-subtitle">Xem nhanh trạng thái media và phân loại kỹ thuật</p>
                </div>
                <Link to="/exercises" className="panel-link">
                  Mở thư viện →
                </Link>
              </div>

              <div className="mini-list">
                {stats.sampleExercises === null && <p className="muted center">Không tải được danh sách bài tập.</p>}
                {stats.sampleExercises?.map((ex) => (
                  <div key={ex.id} className="mini-row">
                    <div className="user-cell">
                      <span className="thumb-sm placeholder">
                        <IconDumbbell size={16} />
                      </span>
                      <div>
                        <div className="cell-title">{ex.name}</div>
                        <div className="muted small">
                          {ex.primaryMuscleGroups.map((m) => m.name).join(', ') || '—'} ·{' '}
                          {DIFFICULTY_LABELS[ex.difficulty] ?? ex.difficulty}
                        </div>
                      </div>
                    </div>
                    <StatusBadge active={ex.visibility === 'PUBLIC' && !ex.deleted} />
                  </div>
                ))}
                {stats.sampleExercises?.length === 0 && <p className="muted center">Chưa có bài tập nào.</p>}
              </div>
            </div>
          </div>
        </>
      )}
    </section>
  );
}

function FoodDonutChart({
  items,
  total,
  onSelect,
}: {
  items: BreakdownItem[];
  total: number;
  onSelect: (code: string) => void;
}) {
  const nonZero = items.filter((i) => i.count > 0);
  const top = nonZero.slice(0, 6);
  const restCount = nonZero.slice(6).reduce((acc, x) => acc + x.count, 0);
  const segments = restCount > 0 ? [...top, { code: '', name: 'Danh mục khác', count: restCount }] : top;
  const sum = Math.max(1, segments.reduce((acc, x) => acc + x.count, 0));

  const radius = 54;
  const circumference = 2 * Math.PI * radius;
  let offset = 0;

  return (
    <div className="donut-layout">
      <div className="donut-figure">
        <svg width="148" height="148" viewBox="0 0 148 148" aria-hidden="true">
          <circle cx="74" cy="74" r={radius} fill="none" stroke="#edf2ef" strokeWidth="18" />
          {segments.map((seg, idx) => {
            const len = (seg.count / sum) * circumference;
            const dashOffset = -offset;
            offset += len;
            return (
              <circle
                key={seg.code || 'other'}
                cx="74"
                cy="74"
                r={radius}
                fill="none"
                stroke={DONUT_COLORS[idx % DONUT_COLORS.length]}
                strokeWidth="18"
                strokeDasharray={`${len} ${circumference - len}`}
                strokeDashoffset={dashOffset}
                transform="rotate(-90 74 74)"
              />
            );
          })}
        </svg>
        <div className="donut-center">
          <strong>{total.toLocaleString('vi-VN')}</strong>
          <span>món Việt</span>
        </div>
      </div>

      <div className="donut-legend">
        {segments.map((seg, idx) => {
          const pct = total > 0 ? Math.round((seg.count / total) * 100) : 0;
          const color = DONUT_COLORS[idx % DONUT_COLORS.length];
          return seg.code ? (
            <button key={seg.code} type="button" className="legend-row" onClick={() => onSelect(seg.code)}>
              <span className="legend-dot" style={{ background: color }} />
              <span className="legend-name">{seg.name}</span>
              <span className="legend-val">
                {seg.count} <span className="muted">({pct}%)</span>
              </span>
            </button>
          ) : (
            <div key="other" className="legend-row legend-row-static">
              <span className="legend-dot" style={{ background: color }} />
              <span className="legend-name">{seg.name}</span>
              <span className="legend-val">
                {seg.count} <span className="muted">({pct}%)</span>
              </span>
            </div>
          );
        })}
        {segments.length === 0 && <p className="muted small">Chưa có dữ liệu phân loại món ăn.</p>}
      </div>
    </div>
  );
}
