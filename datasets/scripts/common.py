"""Tiện ích dùng chung cho pipeline dataset VieGym (chỉ dùng thư viện chuẩn)."""
from __future__ import annotations

import hashlib
import json
import re
import sys
import unicodedata
from pathlib import Path

for _stream in (sys.stdout, sys.stderr):  # Windows: -I bỏ qua PYTHONIOENCODING
    try:
        _stream.reconfigure(encoding="utf-8")
    except (AttributeError, ValueError):
        pass

SCRIPTS_DIR = Path(__file__).resolve().parent
DATASETS_DIR = SCRIPTS_DIR.parent
REPO_ROOT = DATASETS_DIR.parent
DATASET_VERSION = "v1"

# ---------------------------------------------------------------- catalog canonical

EQUIPMENT_CATALOG = [
    ("BODYWEIGHT", "Trọng lượng cơ thể", "Bodyweight"),
    ("DUMBBELL", "Tạ đơn", "Dumbbell"),
    ("BARBELL", "Tạ đòn", "Barbell"),
    ("BENCH", "Ghế phẳng", "Flat Bench"),
    ("CABLE_MACHINE", "Máy cáp", "Cable Machine"),
    ("MACHINE", "Máy tập", "Machine"),
    ("RESISTANCE_BAND", "Dây kháng lực", "Resistance Band"),
    ("KETTLEBELL", "Tạ ấm", "Kettlebell"),
    ("PULL_UP_BAR", "Xà đơn", "Pull-up Bar"),
    ("TREADMILL", "Máy chạy bộ", "Treadmill"),
    ("ADJUSTABLE_BENCH", "Ghế điều chỉnh độ dốc", "Adjustable Bench"),
    ("EZ_BAR", "Thanh EZ (tạ đòn cong)", "EZ Bar"),
    ("SMITH_MACHINE", "Máy Smith", "Smith Machine"),
    ("LEG_PRESS", "Máy đạp đùi", "Leg Press Machine"),
    ("DIP_STATION", "Xà kép (dip)", "Dip Station"),
    ("MEDICINE_BALL", "Bóng tạ", "Medicine Ball"),
    ("STABILITY_BALL", "Bóng thăng bằng", "Stability Ball"),
    ("FOAM_ROLLER", "Con lăn xốp", "Foam Roller"),
    ("EXERCISE_BIKE", "Xe đạp tập", "Exercise Bike"),
    ("ROWING_MACHINE", "Máy chèo", "Rowing Machine"),
]
EQUIPMENT_CODES = [c for c, _, _ in EQUIPMENT_CATALOG]

MUSCLE_CATALOG = [
    ("CHEST", "Ngực", "Chest", "CHEST"),
    ("LATS", "Cơ xô (lưng xô)", "Lats", "BACK"),
    ("UPPER_BACK", "Lưng trên", "Upper Back", "BACK"),
    ("LOWER_BACK", "Lưng dưới", "Lower Back", "BACK"),
    ("TRAPS", "Cơ thang", "Traps", "BACK"),
    ("FRONT_DELTS", "Vai trước", "Front Delts", "SHOULDERS"),
    ("SIDE_DELTS", "Vai giữa", "Side Delts", "SHOULDERS"),
    ("REAR_DELTS", "Vai sau", "Rear Delts", "SHOULDERS"),
    ("BICEPS", "Tay trước", "Biceps", "ARMS"),
    ("TRICEPS", "Tay sau", "Triceps", "ARMS"),
    ("FOREARMS", "Cẳng tay", "Forearms", "ARMS"),
    ("ABS", "Cơ bụng", "Abs", "CORE"),
    ("OBLIQUES", "Cơ bụng chéo", "Obliques", "CORE"),
    ("QUADRICEPS", "Đùi trước", "Quadriceps", "LEGS"),
    ("HAMSTRINGS", "Đùi sau", "Hamstrings", "LEGS"),
    ("GLUTES", "Mông", "Glutes", "LEGS"),
    ("CALVES", "Bắp chân", "Calves", "LEGS"),
    ("ADDUCTORS", "Đùi trong", "Adductors", "LEGS"),
    ("ABDUCTORS", "Đùi ngoài / hông", "Abductors", "LEGS"),
    ("CARDIO", "Tim mạch", "Cardio", "CARDIO"),
]
MUSCLE_CODES = [m[0] for m in MUSCLE_CATALOG]
MUSCLE_REGION = {m[0]: m[3] for m in MUSCLE_CATALOG}

MOVEMENT_PATTERNS = [
    "HORIZONTAL_PUSH", "VERTICAL_PUSH", "HORIZONTAL_PULL", "VERTICAL_PULL", "SQUAT", "HINGE",
    "LUNGE", "CARRY", "ROTATION", "ANTI_ROTATION", "ISOLATION_UPPER", "ISOLATION_LOWER",
    "CORE_FLEXION", "CARDIO", "MOBILITY",
]
DIFFICULTIES = ["BEGINNER", "INTERMEDIATE", "ADVANCED"]
ROLES = ["PRIMARY", "SECONDARY"]
VISIBILITIES = ["PUBLIC", "HIDDEN"]

# ---------------------------------------------------------------- text

_WS = re.compile(r"\s+")


def collapse_ws(text: str) -> str:
    return _WS.sub(" ", unicodedata.normalize("NFC", text)).strip()


def normalize_search(text: str) -> str:
    """Chuẩn hóa tìm kiếm: chữ thường, bỏ dấu (đ -> d), gộp khoảng trắng."""
    text = unicodedata.normalize("NFD", text or "")
    text = "".join(ch for ch in text if unicodedata.category(ch) != "Mn")
    text = text.replace("đ", "d").replace("Đ", "D").lower()
    return _WS.sub(" ", text).strip()


def slugify(text: str) -> str:
    return re.sub(r"[^a-z0-9]+", "-", normalize_search(text)).strip("-")


def dedupe_slugs(items: list[tuple[str, str]]) -> dict[str, str]:
    """items: [(key, baseSlug)] theo thứ tự xác định -> {key: slugDuyNhat} (hậu tố -2, -3...)."""
    used: set[str] = set()
    result: dict[str, str] = {}
    for key, base in items:
        base = base or "item"
        slug, n = base, 1
        while slug in used:
            n += 1
            slug = f"{base}-{n}"
        used.add(slug)
        result[key] = slug
    return result


# ---------------------------------------------------------------- io / checksum

def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_file(path: Path | str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as fh:
        for chunk in iter(lambda: fh.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def dumps(obj) -> str:
    """JSON xác định: sort_keys, giữ Unicode, indent 2, xuống dòng cuối."""
    return json.dumps(obj, sort_keys=True, ensure_ascii=False, indent=2) + "\n"


def write_json(path: Path | str, obj) -> None:
    p = Path(path)
    p.parent.mkdir(parents=True, exist_ok=True)
    with open(p, "w", encoding="utf-8", newline="\n") as fh:
        fh.write(dumps(obj))


def read_json(path: Path | str):
    with open(path, "r", encoding="utf-8") as fh:
        return json.load(fh)


# ---------------------------------------------------------------- tương thích thiết bị

def required_equipment(exercise: dict) -> set[str]:
    return {e["code"] for e in exercise.get("equipment", []) if e.get("required", True)}


def is_compatible(exercise: dict, user_equipment_codes) -> bool:
    """Bài tập dùng được khi mọi thiết bị bắt buộc nằm trong bộ của user (BODYWEIGHT luôn có)."""
    available = set(user_equipment_codes) | {"BODYWEIGHT"}
    return required_equipment(exercise) <= available


def selectable(items: list[dict]) -> list[dict]:
    """Chỉ bản ghi PUBLIC được đưa vào lựa chọn mới."""
    return [x for x in items if x.get("visibility") == "PUBLIC"]


class BuildError(Exception):
    """Lỗi dữ liệu làm pipeline dừng (exit code != 0)."""
