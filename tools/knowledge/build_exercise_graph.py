"""Làm giàu bài tập exercises-dataset-main bằng free-exercise-db (yuhonas, Unlicense)
và sinh cạnh đồ thị (ALTERNATIVE_OF / EASIER_VARIANT / HARDER_VARIANT).

Chạy:  python -I tools/knowledge/build_exercise_graph.py [--download] [--threshold 0.88] [--samples]
Chỉ dùng thư viện chuẩn.
"""
import argparse
import difflib
import json
import random
import re
import sys
import urllib.request
from collections import Counter, defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DS_PATH = ROOT / "exercises-dataset-main" / "data" / "exercises.json"
EXT_DIR = ROOT / "data" / "external" / "free-exercise-db"
FREE_PATH = EXT_DIR / "exercises.json"
OUT_DIR = ROOT / "knowledge" / "exercise-graph"
BASE_URL = "https://raw.githubusercontent.com/yuhonas/free-exercise-db/main/"

PATTERNS = {
    "horizontal_push", "vertical_push", "horizontal_pull", "vertical_pull", "squat", "hinge", "lunge",
    "carry", "core_flexion", "core_anti_extension", "core_rotation", "elbow_flexion", "elbow_extension",
    "shoulder_raise", "shoulder_shrug", "calf_raise", "knee_extension", "knee_flexion", "hip_abduction",
    "hip_adduction", "hip_extension_isolation", "wrist_forearm", "neck", "cardio", "mobility", "other",
}
MUSCLES = {
    "abs", "pectorals", "biceps", "glutes", "delts", "triceps", "upper back", "lats", "calves", "quads",
    "forearms", "cardiovascular system", "hamstrings", "spine", "traps", "adductors", "serratus anterior",
    "abductors", "levator scapulae",
}
FREE_MUSCLE_MAP = {
    "abdominals": "abs", "chest": "pectorals", "shoulders": "delts", "quadriceps": "quads",
    "middle back": "upper back", "lower back": "spine",
}
LEVELS = ["beginner", "intermediate", "expert"]

# ---------------------------------------------------------------- tải dữ liệu


def download():
    EXT_DIR.mkdir(parents=True, exist_ok=True)
    for remote, local in (("dist/exercises.json", "exercises.json"), ("LICENSE.md", "LICENSE.md")):
        with urllib.request.urlopen(BASE_URL + remote, timeout=60) as r:
            (EXT_DIR / local).write_bytes(r.read())
        print("downloaded", remote)


# ---------------------------------------------------------------- chuẩn hóa tên

EQUIP_TOKENS = {
    "dumbbell", "barbell", "cable", "lever", "leverage", "smith", "band", "resistance", "kettlebell", "ez",
    "bar", "medicine", "ball", "stability", "bosu", "sled", "machine", "weighted", "assisted", "rope",
    "roller", "wheel", "olympic", "trap", "bodyweight", "body", "weight", "exercise", "foam",
    "swiss", "kettlebells", "dumbbells", "barbells", "bands",
}
STOP = {"the", "a", "an", "with", "on", "to", "of", "and", "female", "male", "version", "v"}
SPLITS = {
    "pulldown": "pull down", "pushdown": "push down", "pressdown": "press down", "situp": "sit up",
    "pushup": "push up", "pullup": "pull up", "chinup": "chin up", "pullover": "pull over",
    "bodyweight": "body weight", "db": "dumbbell", "flye": "fly", "bicep": "biceps", "tricep": "triceps",
    "calves": "calf", "kb": "kettlebell",
}
GUARD = {
    "incline", "decline", "reverse", "close", "wide", "narrow", "single", "one", "alternate", "alternating",
    "seated", "standing", "lying", "kneeling", "front", "rear", "side", "lateral", "overhead", "behind",
    "supine", "prone", "sumo", "stiff", "straight", "bent", "romanian", "bulgarian", "split", "jump",
    "hanging", "decline", "upright", "pronated", "supinated", "neutral", "hammer", "arm", "leg", "legs",
    "up", "down", "raise", "curl", "press", "row", "squat", "lunge", "extension", "fly", "pull",
    "push", "twist", "crunch", "deadlift", "shrug", "stretch", "walk", "step", "hip", "knee",
    "plate", "wrist", "crawl", "drag", "calf", "hamstring", "quad", "shoulder", "glute", "grip", "lat", "inner", "outer", "high", "low", "full", "half", "elbow", "head", "chest", "back", "triceps", "biceps",
}


PROTECT = {"biceps", "triceps", "abs", "press", "cross", "dips", "lats", "pecs"}


def singular(t):
    if t in PROTECT or len(t) <= 3:
        return t
    if t.endswith(("ches", "shes", "sses", "xes")):
        return t[:-2]
    if t.endswith("s") and not t.endswith(("ss", "us", "is")):
        return t[:-1]
    return t


def tokens(name):
    s = name.lower()
    s = re.sub(r"v\.?\s*\d+", " ", s)
    s = s.replace("-", " ").replace("/", " ").replace("'", "")
    s = re.sub(r"[^a-z0-9 ]", " ", s)
    out = []
    for t in s.split():
        for u in SPLITS.get(t, t).split():
            u = singular(u)
            out.extend(SPLITS.get(u, u).split())
    return out


def core(name):
    return [t for t in tokens(name) if t not in EQUIP_TOKENS and t not in STOP]


DS_GROUP = {
    "body weight": "body", "weighted": "body", "dumbbell": "dumbbell", "cable": "cable", "barbell": "barbell",
    "ez barbell": "barbell", "olympic barbell": "barbell", "trap bar": "barbell", "leverage machine": "machine",
    "sled machine": "machine", "smith machine": "machine", "assisted": "machine", "skierg machine": "machine",
    "elliptical machine": "machine", "stepmill machine": "machine", "stationary bike": "machine",
    "upper body ergometer": "machine", "band": "band", "resistance band": "band", "kettlebell": "kettlebell",
    "medicine ball": "ball", "stability ball": "ball", "bosu ball": "ball", "roller": "roller",
    "wheel roller": "roller", "rope": "other", "hammer": "other", "tire": "other",
}
FREE_GROUP = {
    "body only": "body", "barbell": "barbell", "e-z curl bar": "barbell", "dumbbell": "dumbbell",
    "cable": "cable", "machine": "machine", "kettlebells": "kettlebell", "bands": "band",
    "medicine ball": "ball", "exercise ball": "ball", "foam roll": "roller", "other": "other", None: "other",
}
COMPAT_EXTRA = {("body", "other"), ("other", "body"), ("roller", "other"), ("other", "roller"),
                ("ball", "other"), ("other", "ball"), ("other", "other")}


def compat(a, b):
    return a == b or (a, b) in COMPAT_EXTRA


# ---------------------------------------------------------------- ghép


BENIGN = {"floor", "two", "flat", "rope", "attachment", "box", "strap", "tuck", "bosu", "sit", "wall", "version", "single",
          "the", "position", "hang", "bent"}


def token_compatible(a, b):
    """Các token khác nhau phải ghép được (sai chính tả) và dư tối đa 1 token không phải từ khóa phân biệt."""
    ra = [t for t in a if t not in b]
    rb = [t for t in b if t not in a]
    for t in list(ra):
        best = max(rb, key=lambda u: difflib.SequenceMatcher(None, t, u).ratio(), default=None)
        if best and difflib.SequenceMatcher(None, t, best).ratio() >= 0.75 and t not in GUARD and best not in GUARD:
            ra.remove(t)
            rb.remove(best)
    left = ra + rb
    if len(left) > 1 or any(len(t) < 3 for t in left):
        return False
    return all(t in BENIGN for t in left)


def match_all(ds, free, threshold):
    fe = []
    for f in free:
        c = core(f["name"])
        fe.append({"f": f, "core": c, "set": tuple(sorted(c)), "str": " ".join(c), "group": FREE_GROUP.get(f.get("equipment"), "other")})
    by_seq = defaultdict(list)
    by_set = defaultdict(list)
    for e in fe:
        by_seq[tuple(e["core"])].append(e)
        by_set[e["set"]].append(e)

    def pick(cands, g):
        strict = [e for e in cands if e["group"] == g]
        if strict:
            return strict[0]
        loose = [e for e in cands if compat(g, e["group"])]
        return loose[0] if loose else None

    res = {}
    for x in ds:
        g = DS_GROUP.get(x["equipment"], "other")
        c = core(x["name"])
        e = pick(by_seq.get(tuple(c), []), g) or pick(by_set.get(tuple(sorted(c)), []), g)
        if e:
            res[x["id"]] = (e["f"], "exact", 1.0)
            continue
        s = " ".join(c)
        best, bs = None, 0.0
        cs = set(c)
        for e in fe:
            if not compat(g, e["group"]):
                continue
            if not token_compatible(c, e["core"]):
                continue
            r = difflib.SequenceMatcher(None, s, e["str"]).ratio()
            if r > bs:
                best, bs = e, r
        if best and bs >= threshold:
            res[x["id"]] = (best["f"], "fuzzy", round(bs, 3))
        else:
            res[x["id"]] = (None, "rule", None)
    return res


# ---------------------------------------------------------------- movement pattern


def has(words, *keys):
    return any(k in words for k in keys)


def classify(x, m):
    """Trả (pattern, confidence). x: bài trong dataset, m: bản khớp free-db hoặc None."""
    name = x["name"].lower().replace("-", " ")
    w = " " + re.sub(r"[^a-z0-9 ]", " ", name) + " "
    tgt, bp = x["target"], x["body_part"]
    force = m.get("force") if m else None
    mech = m.get("mechanic") if m else None
    cat = m.get("category") if m else None

    def has_(*keys):
        return any((" " + k + " ") in w or (" " + k + "s ") in w for k in keys)

    def sub(*keys):
        return any(k in name for k in keys)

    # mobility / stretch
    if has_("stretch", "mobility", "foam roll", "release", "smr", "pose", "yoga", "toe touch", "circular", "lying twist") or cat == "stretching" or sub("stretch"):
        return "mobility", "high" if has_("stretch", "mobility") or cat == "stretching" else "medium"
    if bp == "cardio" or tgt == "cardiovascular system" or cat == "cardio":
        return "cardio", "high"
    if bp == "neck" or tgt == "levator scapulae" or has_("neck"):
        return "neck", "high" if bp == "neck" else "medium"
    if has_("farmer", "carry", "yoke", "suitcase") or sub("farmer"):
        return "carry", "high"
    if sub("calf raise", "calf press", "calf jump") or (tgt == "calves" and has_("raise", "press")):
        return "calf_raise", "high"
    if tgt == "calves":
        return "calf_raise", "medium"
    if sub("shrug"):
        return "shoulder_shrug", "high"
    if sub("wrist", "finger") or (tgt == "forearms" and sub("grip", "curl", "squeez", "pinch")):
        return "wrist_forearm", "high"

    # hip / knee isolation
    if sub("flutter kick"):
        return "core_flexion", "medium"
    if sub("monster walk", "lateral walk", "side walk") and tgt in ("glutes", "abductors"):
        return "hip_abduction", "medium"
    if sub("glute ham", "ham raise", "femoral"):
        return "knee_flexion", "medium"
    if sub("leg extension", "knee extension"):
        return "knee_extension", "high"
    if sub("leg curl", "hamstring curl", "nordic", "heel to glute"):
        return "knee_flexion", "high"
    if sub("abduction", "abductor", "clam", "fire hydrant", "lateral band walk", "side lying leg raise", "lateral leg raise"):
        return "hip_abduction", "high" if sub("abduct") else "medium"
    if sub("adduction", "adductor", "copenhagen", "inner thigh", "sumo squat to side"):
        return "hip_adduction", "high" if sub("adduct") else "medium"
    if sub("kickback", "kick back", "donkey kick", "hip extension", "glute kick", "cable pull through") and tgt in ("glutes", "hamstrings", "quads"):
        return ("hinge", "medium") if sub("pull through") else ("hip_extension_isolation", "high" if tgt == "glutes" else "medium")

    # hinge
    if sub("clean-grip", "clean grip") and sub("squat"):
        return "squat", "high"
    if sub("deadlift", "good morning", "hip thrust", "romanian", "rdl", "swing", "glute bridge", "pull through",
           "hyperextension", "back extension", "reverse hyper", "hyper extension", "rack pull", "stiff leg", "stiff-leg", "hip hinge", "clean", "snatch"):
        if sub("clean", "snatch") and not sub("clean grip", "clean-grip"):
            return "hinge", "low"
        return "hinge", "high"

    # lunge
    if sub("lunge", "split squat", "step up", "step-up", "bulgarian", "stepup") or has_("step up"):
        return "lunge", "high"
    # squat
    if sub("squat", "leg press", "hack", "wall sit", "pistol", "thruster", "sissy"):
        if sub("thruster"):
            return "squat", "medium"
        return "squat", "high"

    # core
    if tgt == "abs" or bp == "waist" or tgt == "spine" and bp == "waist":
        if sub("twist", "woodchop", "wood chop", "rotation", "rotate", "windmill", "oblique", "russian", "bicycle", "side bend", "side plank twist"):
            if sub("side bend"):
                return "other", "medium"
            return "core_rotation", "high" if sub("twist", "woodchop", "wood chop", "russian") else "medium"
        if sub("plank", "rollout", "roll out", "rollerout", "roller out", "wheel", "dead bug", "hollow", "body saw", "stir the pot",
               "bird dog", "bear crawl", "pallof", "hold", "isometric", "bridge", "superman"):
            return "core_anti_extension", "high" if sub("plank", "rollout", "roll out", "rollerout", "roller out", "wheel", "pallof") else "medium"
        if sub("crunch", "sit up", "sit-up", "situp", "leg raise", "knee raise", "v up", "v-up", "jackknife", "jack knife",
               "knee tuck", "tuck", "curl up", "curl-up", "toe touch", "reverse crunch", "flutter", "scissor", "leg lift", "mountain climber"):
            return "core_flexion", "high"
        if sub("jump", "burpee", "run", "jack"):
            return "cardio", "medium"
        return "core_flexion", "medium" if bp == "waist" else "low"

    # kéo
    if sub("upright row"):
        return "vertical_pull", "medium"
    if sub("face pull", "rear delt", "reverse fly", "reverse flye", "reverse pec", "rear lateral", "bent over raise", "bent over lateral", "reverse raise", "rear fly", "revers fly", "deltoid rear", "y raise", "rear lateral"):
        return "horizontal_pull", "medium"
    if sub("pushdown", "push down") and tgt == "lats":
        return "vertical_pull", "medium"
    if has_("row") or sub("rowing", "t bar", "inverted"):
        if has_("row"):
            return "horizontal_pull", "high"
    if sub("pull up", "pullup", "pull-up", "chin up", "chin-up", "chinup", "pulldown", "pull down", "lat pull", "muscle up", "muscle-up",
           "climb", "pullover", "pull over"):
        return "vertical_pull", "high" if not sub("pullover", "pull over") else "medium"

    # đẩy
    if sub("push up", "push-up", "pushup", "bench press", "chest press", "pec deck", "pec fly", "chest fly") or (sub("bench") and tgt == "pectorals"):
        if sub("bench dip", "bench jump", "bench squat", "bench pistol", "bench leg", "bench hip", "bench lunge"):
            pass
        else:
            return "horizontal_push", "high"
    if sub("handstand push", "overhead press", "military", "shoulder press", "arnold", "push press", "jerk", "pike push",
           "overhead", "shoulder-press", "z press", "landmine press"):
        if tgt == "triceps" and sub("extension"):
            pass
        else:
            return "vertical_push", "high"
    if sub("dip") and not sub("dips back", "hip dip"):
        if tgt == "pectorals":
            return "horizontal_push", "medium"
        if tgt == "triceps":
            return "elbow_extension", "medium"
    if sub("fly", "flye", "crossover", "cross over", "chest squeeze", "svend") and tgt == "pectorals":
        return "horizontal_push", "medium"

    # tay
    if sub("pushdown", "push down", "pressdown", "press down", "skull", "kickback", "kick back", "french press", "triceps extension",
           "tricep extension", "extension") and tgt in ("triceps",):
        return "elbow_extension", "high"
    if tgt == "triceps" and sub("press", "close grip", "close-grip", "dip"):
        return "horizontal_push", "medium"
    if sub("curl") and tgt in ("biceps", "forearms"):
        return "elbow_flexion", "high" if tgt == "biceps" else "medium"
    if sub("lateral raise", "front raise", "side raise", "raise") and tgt == "delts":
        return "shoulder_raise", "high" if sub("lateral raise", "front raise", "side raise") else "medium"
    if sub("external", "internal", "rotator", "cuban") and sub("rotation", "rotator", "cuban"):
        return "other", "medium"

    if tgt == "pectorals" and sub("press"):
        return "horizontal_push", "medium"
    if tgt == "delts" and sub("press"):
        return "vertical_push", "medium"

    # fallback theo target (+ force)
    if tgt == "pectorals":
        return "horizontal_push", "medium" if force == "push" else "low"
    if tgt == "delts":
        if force == "pull":
            return "shoulder_raise", "low"
        return ("vertical_push", "medium") if force == "push" else ("shoulder_raise", "low")
    if tgt == "lats":
        return "vertical_pull", "medium" if force == "pull" else "low"
    if tgt == "upper back":
        return "horizontal_pull", "medium" if force == "pull" else "low"
    if tgt == "traps":
        return "shoulder_shrug", "low"
    if tgt == "quads":
        return "squat", "low"
    if tgt == "glutes":
        return ("hinge", "low") if mech == "compound" else ("hip_extension_isolation", "low")
    if tgt == "hamstrings":
        return ("hinge", "low") if mech == "compound" else ("knee_flexion", "low")
    if tgt == "spine":
        return "hinge", "low"
    if tgt == "forearms":
        return "wrist_forearm", "medium"
    if tgt == "biceps":
        return "elbow_flexion", "medium"
    if tgt == "triceps":
        return "elbow_extension", "medium"
    if tgt == "adductors":
        return "hip_adduction", "medium"
    if tgt == "abductors":
        return "hip_abduction", "medium"
    return "other", "low"


# ---------------------------------------------------------------- cạnh

EQUIP_ORDER = ["body", "dumbbell", "band", "kettlebell", "cable", "barbell", "machine", "ball", "roller", "other"]


def sim(a, b):
    return difflib.SequenceMatcher(None, " ".join(core(a)), " ".join(core(b))).ratio()


def build_edges(items, ds_by_id):
    edges = []
    used = set()

    def add(f, t, typ, reason):
        if f == t or (f, t) in used:
            return False
        used.add((f, t))
        edges.append({"from": f, "to": t, "type": typ, "reason": reason})
        return True

    groups = defaultdict(list)
    for it in items:
        groups[(it["movement_pattern"], ds_by_id[it["id"]]["target"])].append(it)
    lvl = {it["id"]: LEVELS.index(it["level"]) for it in items if it["level"]}

    # EASIER / HARDER (cùng pattern + target, level khác, tên đủ giống)
    for (pat, tgt), grp in groups.items():
        if pat in ("other", "mobility", "cardio"):
            continue
        for a in grp:
            if a["id"] not in lvl:
                continue
            cands = []
            for b in grp:
                if b["id"] == a["id"] or b["id"] not in lvl or lvl[b["id"]] == lvl[a["id"]]:
                    continue
                s = sim(a["name"], b["name"])
                if s >= 0.6:
                    cands.append((s, b))
            harder = sorted([c for c in cands if lvl[c[1]["id"]] > lvl[a["id"]]], key=lambda c: (lvl[c[1]["id"]], -c[0]))
            easier = sorted([c for c in cands if lvl[c[1]["id"]] < lvl[a["id"]]], key=lambda c: (-lvl[c[1]["id"]], -c[0]))
            for s, b in sorted(harder, key=lambda c: (-c[0]))[:2]:
                add(a["id"], b["id"], "HARDER_VARIANT",
                    f"Cùng kiểu {pat} và nhóm cơ {tgt}, mức {a['level']} -> {b['level']} (tên tương tự {s:.2f})")
            for s, b in sorted(easier, key=lambda c: (-c[0]))[:2]:
                add(a["id"], b["id"], "EASIER_VARIANT",
                    f"Cùng kiểu {pat} và nhóm cơ {tgt}, mức {a['level']} -> {b['level']} (tên tương tự {s:.2f})")

    # ALTERNATIVE_OF
    for (pat, tgt), grp in groups.items():
        if pat == "other":
            continue
        for a in grp:
            if a["pattern_confidence"] == "low":
                continue
            ga = DS_GROUP.get(ds_by_id[a["id"]]["equipment"], "other")
            cands = []
            for b in grp:
                if b["id"] == a["id"] or (a["id"], b["id"]) in used:
                    continue
                gb = DS_GROUP.get(ds_by_id[b["id"]]["equipment"], "other")
                s = sim(a["name"], b["name"])
                if (s >= 0.999 and ga == gb) or s < 0.3 or b["pattern_confidence"] == "low":
                    continue
                lv = abs(lvl.get(a["id"], 1) - lvl.get(b["id"], 1))
                cands.append((gb, s, lv, b))
            chosen = []
            for g in EQUIP_ORDER:
                pool = sorted([c for c in cands if c[0] == g], key=lambda c: (-c[1], c[2], c[3]["id"]))
                if pool:
                    chosen.append(pool[0])
                if len(chosen) >= 6:
                    break
            if len(chosen) < 6:
                rest = sorted([c for c in cands if c not in chosen], key=lambda c: (-c[1], c[2], c[3]["id"]))
                chosen.extend(rest[: 6 - len(chosen)])
            for gb, s, lv, b in chosen[:6]:
                eb = ds_by_id[b["id"]]["equipment"]
                ea = ds_by_id[a["id"]]["equipment"]
                add(a["id"], b["id"], "ALTERNATIVE_OF",
                    f"Cùng kiểu vận động {pat} và nhóm cơ {tgt}; dụng cụ {ea} -> {eb}")
    return edges


# ---------------------------------------------------------------- chính


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--download", action="store_true")
    ap.add_argument("--threshold", type=float, default=0.82)
    ap.add_argument("--samples", action="store_true", help="in mẫu kiểm tra chất lượng (seed cố định)")
    args = ap.parse_args()
    if args.download:
        download()
    sys.stdout.reconfigure(encoding="utf-8")
    ds = json.loads(DS_PATH.read_text(encoding="utf-8"))
    free = json.loads(FREE_PATH.read_text(encoding="utf-8"))
    ds_by_id = {x["id"]: x for x in ds}
    matches = match_all(ds, free, args.threshold)

    items = []
    for x in ds:
        f, method, score = matches[x["id"]]
        pat, conf = classify(x, f)
        if f:
            prim = [FREE_MUSCLE_MAP.get(m, m) for m in f.get("primaryMuscles", [])]
            sec = [FREE_MUSCLE_MAP.get(m, m) for m in f.get("secondaryMuscles", [])]
        else:
            prim = [x["target"]]
            sec = list(x.get("secondary_muscles") or [])
        items.append({
            "id": x["id"], "name": x["name"], "movement_pattern": pat, "pattern_method": "rule",
            "pattern_confidence": conf,
            "mechanic": f.get("mechanic") if f else None, "force": f.get("force") if f else None,
            "level": f.get("level") if f else None, "category": f.get("category") if f else None,
            "primary_muscles": prim, "secondary_muscles": sec,
            "match": {"free_db_id": f["id"] if f else None, "method": method, "score": score},
        })

    # assert enum
    for it in items:
        assert it["movement_pattern"] in PATTERNS, it
        assert it["pattern_confidence"] in ("high", "medium", "low"), it
        assert it["match"]["method"] in ("exact", "fuzzy", "rule"), it
        assert it["force"] in (None, "push", "pull", "static"), it
        assert it["mechanic"] in (None, "compound", "isolation"), it
        assert it["level"] in (None, *LEVELS), it
        assert it["primary_muscles"], it
    assert len({it["id"] for it in items}) == len(ds) == 1324

    edges = build_edges(items, ds_by_id)
    ids = {it["id"] for it in items}
    seen = set()
    per_alt = Counter()
    for e in edges:
        assert e["from"] in ids and e["to"] in ids and e["from"] != e["to"]
        assert e["type"] in ("ALTERNATIVE_OF", "EASIER_VARIANT", "HARDER_VARIANT")
        k = (e["from"], e["to"])
        assert k not in seen
        seen.add(k)
        if e["type"] == "ALTERNATIVE_OF":
            per_alt[e["from"]] += 1
    assert max(per_alt.values()) <= 6

    OUT_DIR.mkdir(parents=True, exist_ok=True)
    meta = {
        "source_name": "free-exercise-db (yuhonas) + VieGym rules",
        "source_url": "https://github.com/yuhonas/free-exercise-db",
        "license": "Unlicense (public domain); movement_pattern do luật VieGym tự suy",
        "retrieved_at": "2026-11-30", "evidence": "CURATED",
    }
    (OUT_DIR / "exercise_enrichment.json").write_text(
        json.dumps({"$meta": meta, "items": items}, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    ameta = dict(meta, source_name="VieGym rules trên exercise_enrichment.json")
    (OUT_DIR / "alternatives.json").write_text(
        json.dumps({"$meta": ameta, "items": edges}, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")

    # thống kê
    mc = Counter(it["match"]["method"] for it in items)
    pc = Counter(it["movement_pattern"] for it in items)
    cc = Counter(it["pattern_confidence"] for it in items)
    ec = Counter(e["type"] for e in edges)
    print("threshold", args.threshold)
    print("match", dict(mc), {k: round(v / len(items) * 100, 1) for k, v in mc.items()})
    print("confidence", dict(cc))
    print("patterns", pc.most_common())
    print("edges", len(edges), dict(ec), "bài có ALT:", len(per_alt), "/", len(items))

    if args.samples:
        rnd = random.Random(20261130)
        fz = [it for it in items if it["match"]["method"] == "fuzzy"]
        freeb = {f["id"]: f for f in free}
        print("\n=== FUZZY (40) ===")
        for it in rnd.sample(fz, min(40, len(fz))):
            print(it["id"], "|", it["name"], "|", ds_by_id[it["id"]]["equipment"], "<=>", freeb[it["match"]["free_db_id"]]["name"],
                  "|", freeb[it["match"]["free_db_id"]].get("equipment"), "|", it["match"]["score"])
        print("\n=== ANY (40) ===")
        for it in rnd.sample(items, 40):
            x = ds_by_id[it["id"]]
            print(it["id"], "|", it["name"], "|", x["target"], "|", it["movement_pattern"], it["pattern_confidence"], "|", it["match"]["method"])
        print("\n=== ALT examples ===")
        alts = [e for e in edges if e["type"] == "ALTERNATIVE_OF"]
        nm = {it["id"]: it["name"] for it in items}
        for e in rnd.sample(alts, 10):
            print(e["from"], nm[e["from"]], "->", e["to"], nm[e["to"]], "|", e["reason"])


if __name__ == "__main__":
    main()
