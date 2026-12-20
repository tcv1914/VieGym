// Kiểu dữ liệu theo docs/05 §13 và docs/31 §3 (admin API v2: AdminDtos.java).

export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  hasNext: boolean;
}

export interface Option {
  code: string;
  name: string;
}

export type DataQuality = 'SOURCED' | 'ESTIMATED' | 'DEMO';

export const DATA_QUALITY_LABELS: Record<DataQuality, string> = {
  SOURCED: 'Có nguồn',
  ESTIMATED: 'Ước tính',
  DEMO: 'Minh họa',
};

export type Visibility = 'PUBLIC' | 'HIDDEN';

export interface AdminFoodItem {
  id: string;
  code: string;
  name: string;
  nameEn: string | null;
  slug: string;
  category: string;
  servingAmount: number;
  servingUnit: string;
  gramsPerServing: number | null;
  caloriesPerServing: number;
  estimated: boolean;
  visibility: Visibility;
  deleted: boolean;
  revision: number;
}

export interface AdminFoodDetail {
  id: string;
  code: string;
  name: string;
  nameEn: string | null;
  slug: string;
  category: string;
  servingAmount: number;
  servingUnit: string;
  gramsPerServing: number | null;
  caloriesPerServing: number;
  proteinGPerServing: number;
  carbsGPerServing: number;
  fatGPerServing: number;
  dataSource: string | null;
  sourceNote: string | null;
  estimated: boolean;
  visibility: Visibility;
  deleted: boolean;
  revision: number;
  warnings: string[];
}

export interface FoodOptions {
  categories: Option[];
  regions: Option[];
  dataQualities: DataQuality[];
  servingUnits: string[];
}

export interface FoodRequest {
  name: string;
  nameEn: string | null;
  slug: string | null;
  category: string;
  servingAmount: number | null;
  servingUnit: string;
  gramsPerServing: number | null;
  caloriesPerServing: number | null;
  proteinGPerServing: number | null;
  carbsGPerServing: number | null;
  fatGPerServing: number | null;
  dataSource: string | null;
  sourceNote: string | null;
  estimated: boolean;
  visibility: Visibility;
  revision?: number;
}

export type Difficulty = 'BEGINNER' | 'INTERMEDIATE' | 'ADVANCED';
export type MuscleRole = 'PRIMARY' | 'SECONDARY';

export const DIFFICULTY_LABELS: Record<Difficulty, string> = {
  BEGINNER: 'Cơ bản',
  INTERMEDIATE: 'Trung bình',
  ADVANCED: 'Nâng cao',
};

/** GET /api/v1/muscle-groups (công khai). */
export interface MuscleGroupOption {
  id: string;
  code: string;
  name: string;
  nameEn: string | null;
  region: string | null;
}

/** GET /api/v1/equipment (công khai). */
export interface EquipmentOption {
  id: string;
  code: string;
  name: string;
  nameEn: string | null;
}

export interface ExerciseCatalog {
  muscleGroups: MuscleGroupOption[];
  equipment: EquipmentOption[];
}

export interface CatalogRef {
  id: string;
  code: string;
  name: string;
}

export interface AdminExerciseItem {
  id: string;
  code: string;
  name: string;
  nameVi: string | null;
  slug: string;
  difficulty: Difficulty;
  visibility: Visibility;
  movementPattern: string | null;
  primaryMuscleGroups: CatalogRef[];
  deleted: boolean;
  revision: number;
}

export interface MuscleGroupLine {
  muscleGroupId: string;
  code: string;
  name: string;
  role: MuscleRole;
}

export interface EquipmentLine {
  equipmentId: string;
  code: string;
  name: string;
  required: boolean;
}

export interface AdminExerciseDetail {
  youtubeUrl?: string | null;
  id: string;
  code: string;
  name: string;
  nameVi: string | null;
  slug: string;
  difficulty: Difficulty;
  description: string;
  instructionSteps: string[];
  commonMistakes: string[];
  safetyNotes: string[];
  visibility: Visibility;
  movementPattern: string | null;
  muscleGroups: MuscleGroupLine[];
  equipment: EquipmentLine[];
  deleted: boolean;
  revision: number;
}

export interface ExerciseRequest {
  youtubeUrl?: string;
  name: string;
  nameVi: string | null;
  slug: string | null;
  difficulty: Difficulty | null;
  description: string;
  instructionSteps: string[];
  commonMistakes: string[];
  safetyNotes: string[];
  visibility: Visibility;
  movementPattern: string | null;
  muscleGroups: { muscleGroupId: string; role: MuscleRole }[];
  equipment: { equipmentId: string; required: boolean }[];
  revision?: number;
}

/** PENDING = đã đăng ký nhưng chưa xác minh email (không được khóa/mở khóa). */
export type UserStatus = 'PENDING' | 'ACTIVE' | 'LOCKED';

/** Mẫu vận động hợp lệ ở backend (AdminExerciseService.MOVEMENT_PATTERNS). */
export const MOVEMENT_PATTERN_LABELS: Record<string, string> = {
  HORIZONTAL_PUSH: 'Đẩy ngang',
  VERTICAL_PUSH: 'Đẩy dọc',
  HORIZONTAL_PULL: 'Kéo ngang',
  VERTICAL_PULL: 'Kéo dọc',
  SQUAT: 'Squat',
  HINGE: 'Gập hông',
  LUNGE: 'Chùng chân',
  CARRY: 'Mang vác',
  ROTATION: 'Xoay thân',
  ANTI_ROTATION: 'Chống xoay thân',
  ISOLATION_UPPER: 'Cô lập thân trên',
  ISOLATION_LOWER: 'Cô lập thân dưới',
  CORE_FLEXION: 'Gập bụng',
  CARDIO: 'Cardio',
  MOBILITY: 'Linh hoạt',
};

export function movementPatternLabel(code: string): string {
  return MOVEMENT_PATTERN_LABELS[code] ?? code;
}

export interface AdminUserItem {
  id: string;
  email: string;
  fullName: string;
  role: 'USER' | 'ADMIN';
  status: UserStatus;
  createdAt: string;
}

// Audit logs (docs/51 §6).
export type AuditResult = 'SUCCEEDED' | 'DENIED' | 'FAILED';

export interface AuditLogItem {
  id: string;
  actorId: string | null;
  actorEmail: string | null;
  actorRole: string | null;
  action: string;
  targetType: string;
  targetId: string | null;
  result: AuditResult;
  /** JSON đã được server redact (giá trị nhạy cảm là "[REDACTED]"). */
  changeSummary: unknown;
  correlationId: string | null;
  ipAddress: string | null;
  userAgent: string | null;
  createdAt: string;
}
