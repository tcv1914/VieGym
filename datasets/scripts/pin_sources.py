"""E0/F0 — ghi lại manifest (checksum, license, cờ redistribution/media) cho nguồn raw cục bộ.

Chạy lại khi raw đổi có chủ đích:  python -I datasets/scripts/pin_sources.py
Build sẽ dừng nếu checksum raw không khớp manifest.
"""
from __future__ import annotations

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from common import DATASETS_DIR, REPO_ROOT, sha256_bytes, sha256_file, write_json  # noqa: E402

FEDB_DIR = "data/external/free-exercise-db"
HASAN_DIR = "exercises-dataset-main"
VI_DIR = "data/exercises-vi/out"
FOOD_FILE = "data/viendinhduong_mon_an.json"


def vi_drafts_checksum() -> str:
    parts = [f"{p.name}:{sha256_file(p)}" for p in sorted((REPO_ROOT / VI_DIR).glob("batch_*.json"))]
    return sha256_bytes("\n".join(parts).encode("utf-8"))


def main() -> None:
    r = REPO_ROOT
    exercise = {
        "datasetVersion": "v1",
        "sources": [
            {
                "source": "FREE_EXERCISE_DB",
                "url": "https://github.com/yuhonas/free-exercise-db",
                "sourceVersion": "local-snapshot-2026-11-30",
                "downloadedAt": "2026-11-30T22:02:22+07:00",
                "license": "Unlicense",
                "licenseFile": f"{FEDB_DIR}/LICENSE.md",
                "licenseFileChecksum": sha256_file(r / FEDB_DIR / "LICENSE.md"),
                "dataFile": f"{FEDB_DIR}/exercises.json",
                "dataChecksum": sha256_file(r / FEDB_DIR / "exercises.json"),
                "redistributionAllowed": True,
                "mediaAllowed": False,
                "notes": "Commit SHA chưa ghi lúc tải; cần pin lại SHA khi tải mới. Chỉ dùng text/metadata; ảnh (images) không dùng ở đợt 1.",
            },
            {
                "source": "HASANEYLDRM",
                "url": "https://github.com/hasaneyldrm/exercises-dataset",
                "sourceVersion": "local-snapshot-2026-10-27",
                "downloadedAt": "2026-10-27T09:35:38+07:00",
                "license": "MIT (data); media: Gym Visual, KHÔNG dùng",
                "licenseFile": f"{HASAN_DIR}/LICENSE",
                "licenseFileChecksum": sha256_file(r / HASAN_DIR / "LICENSE"),
                "dataFile": f"{HASAN_DIR}/data/exercises.json",
                "dataChecksum": sha256_file(r / HASAN_DIR / "data/exercises.json"),
                "redistributionAllowed": True,
                "mediaAllowed": False,
                "notes": "Giữ attribution MIT (Hasan Emir Yildirim). Media (image/gif_url, © Gym visual) bị bỏ hoàn toàn theo NOTICE.md: mọi export có media=[].",
            },
            {
                "source": "VIEGYM_VI_DRAFT",
                "url": "local:data/exercises-vi/out",
                "sourceVersion": "local-draft-33-batches",
                "downloadedAt": "2026-11-30T00:00:00+07:00",
                "license": "VieGym internal (bản nháp dịch máy, chưa review)",
                "licenseFile": None,
                "licenseFileChecksum": None,
                "dataFile": f"{VI_DIR}/batch_*.json",
                "dataChecksum": vi_drafts_checksum(),
                "redistributionAllowed": True,
                "mediaAllowed": False,
                "notes": "Bản dịch tiếng Việt nháp cho id hasaneyldrm (name_vi, steps_vi, mistakes_vi). Checksum = sha256 của chuỗi 'tênfile:sha256' các batch xếp theo tên. Chưa có safetyNotes; verified=false cho tới khi review tay.",
            },
            {
                "source": "VIEGYM",
                "url": "local:backend/src/main/resources/db/migration/V5__seed_exercises.sql",
                "sourceVersion": "v5-seed-2026-12",
                "downloadedAt": "2026-12-15T00:00:00+07:00",
                "license": "VieGym internal (nội dung biên soạn bởi VieGym)",
                "licenseFile": None,
                "licenseFileChecksum": None,
                "dataFile": "datasets/exercise/mappings/viegym_authored.json",
                "dataChecksum": sha256_file(r / "datasets/exercise/mappings/viegym_authored.json"),
                "redistributionAllowed": True,
                "mediaAllowed": False,
                "notes": "Bài V5 tự biên soạn không có bài tương ứng trong hasaneyldrm (sinh bằng extract_legacy_vi.py). Cơ/thiết bị đặt tay ở viegym_authored_meta.json.",
            },
        ],
    }
    nutrition = {
        "datasetVersion": "v1",
        "sources": [
            {
                "source": "VIENDINHDUONG",
                "url": "https://viendinhduong.vn/vi/cong-cu-va-tien-ich/gia-tri-dinh-duong-mon-an",
                "sourceVersion": "crawl-2026-11-04",
                "downloadedAt": "2026-11-04T13:59:43+00:00",
                "license": "UNKNOWN (trang công khai của Viện Dinh dưỡng; chưa có giấy phép tái sử dụng)",
                "licenseFile": None,
                "licenseFileChecksum": None,
                "dataFile": FOOD_FILE,
                "dataChecksum": sha256_file(r / FOOD_FILE),
                "redistributionAllowed": False,
                "mediaAllowed": False,
                "decision": "docs/49 D5/Q1-c (2026-12-15): dùng làm nguồn chính, ghi attribution, mục đích học thuật.",
                "attribution": "Viện Dinh dưỡng — viendinhduong.vn, dùng cho mục đích học thuật",
                "notes": "Ảnh món KHÔNG dùng. Số liệu là 1 phần ăn theo nguồn, nguồn không ghi gram. TODO: kiểm chéo với USDA FDC (CC0) ở đợt sau.",
            }
        ],
    }
    write_json(DATASETS_DIR / "manifests/exercise_sources.json", exercise)
    write_json(DATASETS_DIR / "manifests/nutrition_sources.json", nutrition)
    print("Đã ghi manifests.")


if __name__ == "__main__":
    main()
