#!/usr/bin/env python3
"""측정용 합성 시험 문서 생성기 — .dnote 2.7 파일을 결정론적으로 만든다. 묶음은 둘이다(--set).

출력 (--out 디렉터리):
  --set memory (기본) — 메모리 측정
  mem-handwriting.dnote  A4 100 페이지, 페이지마다 합성 손글씨 획 100 개(점 40 ~ 160 개, 120 Hz 프레임당 점 하나)
  mem-images.dnote       A4 40 페이지, 페이지마다 합성 사진 1 장(4000 × 3000 JPEG 품질 90)
  visual-images.dnote    A4 4 페이지, 합성 사진 2100 × 1400 · 4000 × 3000 · 5000 × 3000(crop 0.25 ~ 0.75) · 8000 × 6000
                         — 1 px 격자 · 크기 표기 문자 · 1 px 경사 선으로 디코드 선명도를 눈으로 볼 수 있다
  --set frame — 프레임 시간 측정(측정 모듈 assets 로 커밋한다: benchmark/src/main/assets/fixtures/)
  frame-mixed.dnote      A4 12 페이지, 페이지마다 첫 단락 "프레임 측정 시험 문서 — N 쪽" + 혼합 문장 단락 13 개(12 pt),
                         본문 아래쪽 40 % 에 합성 손글씨 획 20 개, 1 쪽 가운데 위(중심 = 페이지 0.5, 0.45)에 사각형 하나,
                         3 · 7 쪽 본문 위쪽에 합성 사진 1600 × 1200

사용:
  python3 tools/dnote_testdoc.py --out <디렉터리> [--set memory|frame] [--rng-seed 346]
  python3 tools/dnote_testdoc.py --self-test

같은 --rng-seed 면 같은 실행 환경(Python · libm)에서 document.json 바이트가 같다 — 획 좌표 · 필압이 math.sin 을 거쳐
버림 · 반올림되므로 libm 이 다른 호스트에서는 드물게 끝자리가 어긋날 수 있다. JPEG 바이트는 NumPy · Pillow · libjpeg 판에 따라 다를
수 있어 .dnote 파일 전체의 바이트 동일은 보장하지 않는다(픽셀 크기 · 장 수 · 획 수 · 점 수는 같다).

wire 형태의 정본은 docs/Specs/dnote/dnote-format-spec.md(§2 · §3 · §4 · §5 · §6)다 — 이 생성기는 그 Spec 을 따르는 별개의
writer 이고, 앱이 실제로 읽는지는 실기기에서 확인한다. §3.2 의 UTF-8 이름 플래그(bit 11)는 Python zipfile 이 ASCII
이름에서 끄므로 싣지 않는다 — 항목 이름이 모두 ASCII 라 reader 가 읽는 이름은 같다. 아래 리터럴은 앱 기본값의 사본이며
시험 데이터의 값이다(앱 쪽 값이 바뀌어도 생성 문서는 여전히 유효하고, 측정 비교성을 위해 따라 바꾸지 않는다):
  A4 · 여백 40 mm      — app/src/main/java/com/starpiece/docunote/domain/document/model/PageSettings.kt
  빈 문단 · run 서식   — Document.createEmpty (Document.kt) · TextFormat.DOCUMENT_DEFAULT (TextFormat.kt, fontSize 24)
  획 bounds 의 +1      — StrokeElement.create · RectEMU.EPSILON (RectEMU.kt)
  획 최소 점 수 2      — HandwritingViewModel MIN_VALID_POINT_COUNT

요구: Python 3.10+, Pillow 10.1+(FreeType — 크기를 받는 기본 글꼴), NumPy(사용자 site-packages 에 있으면 `python3 -I` 로
돌리지 않는다).

종료 코드: 0 성공 · 1 자기 검사 실패(파일을 쓰지 않음) · 2 인자 오류
"""

from __future__ import annotations

import argparse
import hashlib
import io
import json
import math
import os
import random
import sys
import uuid
import zipfile
from dataclasses import dataclass

import numpy as np
from PIL import Image, ImageDraw, ImageFont

MIMETYPE = b"application/vnd.docunote.document+zip"
FORMAT_VERSION = "2.7"
FIXED_TIMESTAMP = "2026-10-09T00:00:00Z"
ZIP_DATE_TIME = (2026, 10, 9, 0, 0, 0)

EMU_PER_MM = 36_000
PAGE_WIDTH = 7_560_000  # 210 mm
PAGE_HEIGHT = 10_692_000  # 297 mm
MARGIN = 1_440_000  # 40 mm
CONTENT_LEFT = MARGIN
CONTENT_TOP = MARGIN
CONTENT_WIDTH = PAGE_WIDTH - 2 * MARGIN  # 4,680,000 = 130 mm
CONTENT_HEIGHT = PAGE_HEIGHT - 2 * MARGIN  # 7,812,000 = 217 mm

BLACK = -16777216  # 0xFF000000 (ARGB, 부호 있는 Int)
RECT_EPSILON = 1
MIN_STROKE_POINTS = 2
RUN_FONT_SIZE = 24  # wire 단위 half-points = 12 pt — TextFormat.DOCUMENT_DEFAULT 의 사본

STROKES_PER_PAGE = 100
POINTS_MIN, POINTS_MAX = 40, 160
FRAME_MS = 8  # 120 Hz
SPEED_MM_PER_S = (30.0, 80.0)
LINE_HEIGHT = 10 * EMU_PER_MM
STROKE_GAP = 3 * EMU_PER_MM
TIMESTAMP_START = 1_760_000_000_000

JPEG_QUALITY = 90

# 프레임 측정 문서 — 측정 모듈의 시나리오 좌표(페이지 비율)가 이 배치에 기댄다(QA 문서 "프레임 성능 측정" 시나리오 정의)
FRAME_PAGES = 12
FRAME_PARAGRAPHS_PER_PAGE = 14
FRAME_PARAGRAPH_MIN_CHARS = 100
FRAME_STROKES_PER_PAGE = 20
FRAME_STROKE_TOP = CONTENT_TOP + CONTENT_HEIGHT * 6 // 10  # 본문 아래쪽 40 % — 첫 단락 · 사각형과 겹치지 않는다
FRAME_STROKE_HEIGHT = CONTENT_HEIGHT - CONTENT_HEIGHT * 6 // 10
FRAME_RECT_CENTER_Y = PAGE_HEIGHT * 45 // 100  # 페이지 높이의 0.45
FRAME_RECT_WIDTH = CONTENT_WIDTH // 2  # 본문 폭의 50 %
FRAME_RECT_HEIGHT = CONTENT_HEIGHT // 5  # 본문 높이의 20 %
FRAME_IMAGE_PAGES = (3, 7)  # 1 부터 센 쪽 번호
FRAME_IMAGE_SIZE = (1600, 1200)
FRAME_NOISE_SIGMA = 2.0  # 장당 0.6 MB 이하가 되는 잡음 세기 — 측정 APK assets 로 커밋하므로 문서를 작게 둔다
FRAME_MAX_BYTES = 2 * 1024 * 1024
FRAME_SENTENCES = [
    "강의 노트의 첫 단락은 오늘 다룰 개념을 짧게 정리한다. ",
    "The derivative measures how fast a quantity changes over time. ",
    "회의록에는 결정 사항과 담당자, 기한을 함께 적어 둔다. ",
    "Sketches and typed text live together on the same page. ",
    "손글씨 주석은 본문 위에 겹쳐 그려지고 따로 저장된다. ",
    "Each paragraph flows to the next page when it overflows. ",
    "도형과 이미지는 페이지 안에서 옮기고 크기를 바꿀 수 있다. ",
    "Frame time is measured while the page scrolls and zooms. ",
]


class SelfCheckError(Exception):
    """쓰기 전 자기 검사 실패."""


# ---------------------------------------------------------------------------
# 결정론 무작위 · id
# ---------------------------------------------------------------------------


class Ids:
    """rng 한 줄기에서 UUID v4 문자열을 발급한다."""

    def __init__(self, rng: random.Random):
        self._rng = rng

    def new(self) -> str:
        return str(uuid.UUID(int=self._rng.getrandbits(128), version=4))


# ---------------------------------------------------------------------------
# 문서 JSON
# ---------------------------------------------------------------------------


def empty_paragraph(ids: Ids) -> dict:
    return text_paragraph(ids, "", RUN_FONT_SIZE)


def text_paragraph(ids: Ids, text: str, font_size: int) -> dict:
    """run 하나짜리 단락 — font_size 는 wire 값(half-points)."""
    return {
        "id": ids.new(),
        "format": {
            "alignment": "LEFT",
            "leftIndent": 0,
            "rightIndent": 0,
            "firstLineIndent": 0,
            "lineSpacing": 1.0,
            "spaceBefore": 0,
            "spaceAfter": 0,
        },
        "runs": [
            {
                "id": ids.new(),
                "text": text,
                "format": {
                    "fontFamily": "SANS_SERIF",
                    "fontSize": font_size,
                    "bold": False,
                    "italic": False,
                    "underline": False,
                    "strikethrough": False,
                    "color": BLACK,
                },
            }
        ],
    }


def page(ids: Ids, overlays: list[dict], paragraphs: list[dict] | None = None) -> dict:
    """permanent 페이지 — paragraphs 가 None 이면 빈 단락 하나.

    페이지 id 를 단락 id 보다 먼저 발급한다 — 메모리 측정 문서의 id 열(같은 씨앗 → 같은 document.json)이 이 순서에 기댄다.
    """
    page_id = ids.new()
    if paragraphs is None:
        paragraphs = [empty_paragraph(ids)]
    return {
        "type": "permanent",
        "id": page_id,
        "pageSettings": {
            "pageSize": {"widthEmu": PAGE_WIDTH, "heightEmu": PAGE_HEIGHT},
            "margins": {"top": MARGIN, "right": MARGIN, "bottom": MARGIN, "left": MARGIN},
        },
        "flow": {"paragraphs": paragraphs},
        "ephemeralPageIds": [],
        "overlays": overlays,
    }


def stroke_bounds(points: list[dict]) -> dict:
    xs = [p["x"] for p in points]
    ys = [p["y"] for p in points]
    left, right, top, bottom = min(xs), max(xs), min(ys), max(ys)
    return {
        "left": left,
        "top": top,
        "right": right if right > left else left + RECT_EPSILON,
        "bottom": bottom if bottom > top else top + RECT_EPSILON,
    }


def stroke(ids: Ids, points: list[dict]) -> dict:
    return {
        "type": "stroke",
        "id": ids.new(),
        "bounds": stroke_bounds(points),
        "zOrder": 1,
        "penType": "PRESSURE_PEN",
        "color": BLACK,
        "baseWidth": 2.0,
        "points": points,
    }


def rect_shape(ids: Ids, left: int, top: int, right: int, bottom: int) -> dict:
    """채움 없는 검은 2 pt 사각형 — format Spec 의 사각형 JSON 예시와 같은 형태."""
    return {
        "type": "shape",
        "id": ids.new(),
        "bounds": {"left": left, "top": top, "right": right, "bottom": bottom},
        "zOrder": 0,
        "shapeType": "RECTANGLE",
        "geometry": {"vertices": [{"x": left, "y": top}, {"x": right, "y": bottom}], "controlPoints": []},
        "style": {
            "lineStyle": {"color": BLACK, "width": 2.0, "dashPattern": "SOLID", "capStyle": "ROUND", "joinStyle": "ROUND"},
            "fillStyle": {"type": "NONE", "color": -1, "alpha": 255},
        },
        "transform": {"offsetX": 0, "offsetY": 0, "rotation": 0.0, "scaleX": 1.0, "scaleY": 1.0},
    }


def image_element(ids: Ids, reference_key: str, pixel_w: int, pixel_h: int, crop: dict | None) -> dict:
    # 본문 영역 안에 비율을 지켜 맞추고 왼쪽 위에 둔다.
    scale = min(CONTENT_WIDTH / pixel_w, CONTENT_HEIGHT / pixel_h)
    width = max(1, int(pixel_w * scale))
    height = max(1, int(pixel_h * scale))
    return {
        "type": "image",
        "id": ids.new(),
        "bounds": {
            "left": CONTENT_LEFT,
            "top": CONTENT_TOP,
            "right": CONTENT_LEFT + width,
            "bottom": CONTENT_TOP + height,
        },
        "zOrder": 0,
        "referenceKey": reference_key,
        "mimeType": "image/jpeg",
        "transform": {"offsetX": 0, "offsetY": 0, "rotation": 0.0, "scaleX": 1.0, "scaleY": 1.0},
        "style": {"border": None, "crop": crop},
    }


# ---------------------------------------------------------------------------
# 합성 손글씨
# ---------------------------------------------------------------------------


def handwriting_page_strokes(rng: random.Random, ids: Ids, clock: list[int], count: int,
                             top: int = CONTENT_TOP, height: int = CONTENT_HEIGHT) -> list[dict]:
    """[top, top + height) 띠 안에 줄을 이루며 왼쪽에서 오른쪽으로 '낱말' 단위 획을 쓴다. 띠 높이를 넘으면 위에서 다시 시작한다.

    기본값은 본문 영역 전체다 — 메모리 측정 문서의 바이트가 이 기본값에 기댄다.
    """
    strokes = []
    x = CONTENT_LEFT
    line = 0
    lines_per_page = height // LINE_HEIGHT
    amplitude_max = LINE_HEIGHT * 0.4
    for _ in range(count):
        n = rng.randint(POINTS_MIN, POINTS_MAX)
        speed_mm_s = rng.uniform(*SPEED_MM_PER_S)
        step = speed_mm_s * EMU_PER_MM * FRAME_MS / 1000.0  # 점 간격 EMU
        length = step * (n - 1)
        if x + length > CONTENT_LEFT + CONTENT_WIDTH:
            x = CONTENT_LEFT
            line += 1
        baseline = top + (line % lines_per_page) * LINE_HEIGHT + LINE_HEIGHT // 2
        a1 = rng.uniform(0.3, 1.0) * amplitude_max * 0.6
        a2 = rng.uniform(0.0, 1.0) * amplitude_max * 0.4
        w1 = rng.uniform(0.15, 0.35)
        w2 = rng.uniform(0.4, 0.9)
        phase = rng.uniform(0.0, 2 * math.pi)
        pw = rng.uniform(0.02, 0.08)
        points = []
        px = float(x)
        for i in range(n):
            px += step * rng.uniform(0.85, 1.15)
            py = baseline + a1 * math.sin(w1 * i + phase) + a2 * math.sin(w2 * i) + rng.uniform(-0.15, 0.15) * EMU_PER_MM
            pressure = 0.6 + 0.3 * math.sin(pw * i + phase)
            points.append(
                {
                    "x": int(min(px, CONTENT_LEFT + CONTENT_WIDTH)),
                    "y": int(py),
                    "pressure": round(min(0.9, max(0.3, pressure)), 4),
                    "timestamp": clock[0],
                }
            )
            clock[0] += FRAME_MS
        clock[0] += 300  # 획 사이 쉼
        strokes.append(stroke(ids, points))
        x = int(px) + STROKE_GAP
    return strokes


# ---------------------------------------------------------------------------
# 합성 사진
# ---------------------------------------------------------------------------


def synthetic_photo(width: int, height: int, seed: int, noise_sigma: float, label: str) -> bytes:
    """매끄러운 색 그라데이션 + 잡음 + 1 px 격자 · 경사 띠 · 크기 표기 문자를 JPEG 로 부호화한다."""
    gen = np.random.default_rng(seed)
    coarse = gen.integers(40, 216, size=(9, 12, 3), dtype=np.uint8)
    base = Image.fromarray(coarse, "RGB").resize((width, height), Image.Resampling.BICUBIC)
    pixels = np.asarray(base, dtype=np.float32)
    pixels += gen.standard_normal(pixels.shape, dtype=np.float32) * noise_sigma
    image = Image.fromarray(np.clip(pixels, 0, 255).astype(np.uint8), "RGB")

    draw = ImageDraw.Draw(image)
    grid = 64
    for gx in range(0, width, grid):
        draw.line([(gx, 0), (gx, height - 1)], fill=(255, 255, 255), width=1)
    for gy in range(0, height, grid):
        draw.line([(0, gy), (width - 1, gy)], fill=(255, 255, 255), width=1)
    band = max(width, height) // 40
    for offset in range(-height, width, band * 4):
        draw.line([(offset, 0), (offset + height, height)], fill=(0, 0, 0), width=1)
    font = ImageFont.load_default(size=max(24, height // 20))
    draw.text((grid + 8, grid + 8), label, fill=(255, 255, 0), font=font)

    out = io.BytesIO()
    image.save(out, format="JPEG", quality=JPEG_QUALITY)
    return out.getvalue()


# ---------------------------------------------------------------------------
# 컨테이너
# ---------------------------------------------------------------------------


@dataclass
class Built:
    name: str
    document_json: bytes
    media: list[tuple[str, bytes]]
    stats: dict


def sha256_hex(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def self_check(document: dict, media_keys: set[str]) -> None:
    seen: set[str] = set()

    def unique(kind: str, value: str) -> None:
        if value in seen:
            raise SelfCheckError(f"중복 id ({kind}): {value}")
        seen.add(value)

    unique("document", document["id"])
    pages = document["pages"]
    if not pages or pages[0]["type"] != "permanent":
        raise SelfCheckError("첫 페이지가 permanent 가 아니다")
    for p in pages:
        unique("page", p["id"])
        if p["ephemeralPageIds"]:
            raise SelfCheckError(f"ephemeralPageIds 가 비어 있지 않다: {p['id']}")
        for para in p["flow"]["paragraphs"]:
            unique("paragraph", para["id"])
            for run in para["runs"]:
                unique("run", run["id"])
        for e in p["overlays"]:
            unique("element", e["id"])
            if e["type"] == "stroke":
                if len(e["points"]) < MIN_STROKE_POINTS:
                    raise SelfCheckError(f"점 수 부족: {e['id']}")
                if e["bounds"] != stroke_bounds(e["points"]):
                    raise SelfCheckError(f"획 bounds 가 점 범위와 다르다: {e['id']}")
            elif e["type"] == "image":
                if e["referenceKey"] not in media_keys:
                    raise SelfCheckError(f"media 항목 없음: {e['referenceKey']}")


def container_bytes(built: Built) -> bytes:
    parts = []
    out = io.BytesIO()
    with zipfile.ZipFile(out, "w") as zf:
        def put(name: str, data: bytes, compress: int) -> None:
            info = zipfile.ZipInfo(name, date_time=ZIP_DATE_TIME)
            info.compress_type = compress
            if compress == zipfile.ZIP_DEFLATED:
                zf.writestr(info, data, compresslevel=6)
            else:
                zf.writestr(info, data)

        put("mimetype", MIMETYPE, zipfile.ZIP_STORED)
        for key, data in built.media:
            put(key, data, zipfile.ZIP_STORED)
            parts.append({"name": key, "type": "image/jpeg", "required": False, "checksum": "sha256:" + sha256_hex(data)})
        put("document.json", built.document_json, zipfile.ZIP_DEFLATED)
        parts.insert(0, {
            "name": "document.json",
            "type": "application/json",
            "required": True,
            "checksum": "sha256:" + sha256_hex(built.document_json),
        })
        manifest = {
            "format": "dnote",
            "formatVersion": FORMAT_VERSION,
            "appVersion": "dnote_testdoc",
            "displayName": built.name,
            "createdAt": FIXED_TIMESTAMP,
            "modifiedAt": FIXED_TIMESTAMP,
            "parts": parts,
        }
        put("manifest.json", json.dumps(manifest, ensure_ascii=False, separators=(",", ":")).encode("utf-8"),
            zipfile.ZIP_DEFLATED)
    return out.getvalue()


def finish(name: str, ids: Ids, pages: list[dict], media: list[tuple[str, bytes]], stats: dict) -> Built:
    document = {"id": ids.new(), "pages": pages, "metadata": None}
    self_check(document, {key for key, _ in media})
    document_json = json.dumps(document, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    return Built(name, document_json, media, stats)


# ---------------------------------------------------------------------------
# 세 문서
# ---------------------------------------------------------------------------


def build_handwriting(rng_seed: int, page_count: int = 100, strokes_per_page: int = STROKES_PER_PAGE) -> Built:
    rng = random.Random(rng_seed * 1000 + 1)
    ids = Ids(rng)
    clock = [TIMESTAMP_START]
    pages = [page(ids, handwriting_page_strokes(rng, ids, clock, strokes_per_page)) for _ in range(page_count)]
    strokes = [e for p in pages for e in p["overlays"]]
    stats = {"pages": page_count, "strokes": len(strokes), "points": sum(len(s["points"]) for s in strokes)}
    return finish("mem-handwriting", ids, pages, [], stats)


def build_images(name: str, rng_seed: int, specs: list[tuple[int, int, dict | None]], noise_sigma: float) -> Built:
    rng = random.Random(rng_seed * 1000 + (2 if name == "mem-images" else 3))
    ids = Ids(rng)
    pages = []
    media = []
    for index, (w, h, crop) in enumerate(specs):
        key = f"media/img-{ids.new()}.jpg"
        data = synthetic_photo(w, h, seed=rng.getrandbits(32), noise_sigma=noise_sigma, label=f"{name} #{index + 1}  {w} x {h}")
        media.append((key, data))
        pages.append(page(ids, [image_element(ids, key, w, h, crop)]))
    sizes = [len(d) for _, d in media]
    stats = {"pages": len(pages), "images": len(media), "imageBytesMin": min(sizes), "imageBytesMax": max(sizes),
             "imageBytesAvg": sum(sizes) // len(sizes)}
    return finish(name, ids, pages, media, stats)


def frame_paragraph_text(rng: random.Random) -> str:
    """혼합 문장 풀에서 FRAME_PARAGRAPH_MIN_CHARS 자 이상이 될 때까지 고른다."""
    text = ""
    while len(text) < FRAME_PARAGRAPH_MIN_CHARS:
        text += rng.choice(FRAME_SENTENCES)
    return text.rstrip()


def frame_heading(page_number: int) -> str:
    return f"프레임 측정 시험 문서 — {page_number} 쪽"


def build_frame_mixed(rng_seed: int, page_count: int = FRAME_PAGES) -> Built:
    rng = random.Random(rng_seed * 1000 + 4)
    ids = Ids(rng)
    clock = [TIMESTAMP_START]
    pages = []
    media = []
    for number in range(1, page_count + 1):
        paragraphs = [text_paragraph(ids, frame_heading(number), RUN_FONT_SIZE)]
        paragraphs += [text_paragraph(ids, frame_paragraph_text(rng), RUN_FONT_SIZE)
                       for _ in range(FRAME_PARAGRAPHS_PER_PAGE - 1)]
        overlays = []
        if number == 1:
            cx = PAGE_WIDTH // 2
            overlays.append(rect_shape(ids, cx - FRAME_RECT_WIDTH // 2, FRAME_RECT_CENTER_Y - FRAME_RECT_HEIGHT // 2,
                                       cx + FRAME_RECT_WIDTH // 2, FRAME_RECT_CENTER_Y + FRAME_RECT_HEIGHT // 2))
        if number in FRAME_IMAGE_PAGES:
            w, h = FRAME_IMAGE_SIZE
            key = f"media/img-{ids.new()}.jpg"
            media.append((key, synthetic_photo(w, h, seed=rng.getrandbits(32), noise_sigma=FRAME_NOISE_SIGMA,
                                               label=f"frame-mixed p{number}  {w} x {h}")))
            overlays.append(image_element(ids, key, w, h, None))
        overlays += handwriting_page_strokes(rng, ids, clock, FRAME_STROKES_PER_PAGE,
                                             top=FRAME_STROKE_TOP, height=FRAME_STROKE_HEIGHT)
        pages.append(page(ids, overlays, paragraphs))
    stats = {"pages": page_count, "paragraphs": page_count * FRAME_PARAGRAPHS_PER_PAGE,
             "shapes": 1, "images": len(media), "strokes": page_count * FRAME_STROKES_PER_PAGE}
    return finish("frame-mixed", ids, pages, media, stats)


NOISE_SIGMA = 6.0  # 4000 × 3000 품질 90 에서 장당 약 3.2 MB 가 되는 잡음 세기(목표 장당 2.5 ~ 4 MB)
MEM_IMAGE_SPECS = [(4000, 3000, None)] * 40
VISUAL_IMAGE_SPECS = [
    (2100, 1400, None),
    (4000, 3000, None),
    (5000, 3000, {"left": 0.25, "top": 0.25, "right": 0.75, "bottom": 0.75}),
    (8000, 6000, None),
]


def build_set(name: str, rng_seed: int) -> list[Built]:
    return build_all(rng_seed) if name == "memory" else [build_frame_mixed(rng_seed)]


def build_all(rng_seed: int) -> list[Built]:
    return [
        build_handwriting(rng_seed),
        build_images("mem-images", rng_seed, MEM_IMAGE_SPECS, NOISE_SIGMA),
        build_images("visual-images", rng_seed, VISUAL_IMAGE_SPECS, NOISE_SIGMA),
    ]


def write(built: Built, out_dir: str) -> dict:
    data = container_bytes(built)
    path = os.path.join(out_dir, built.name + ".dnote")
    tmp = path + ".tmp"
    with open(tmp, "wb") as f:
        f.write(data)
    os.replace(tmp, path)
    return {"file": path, "bytes": len(data), "sha256": sha256_hex(data),
            "documentJsonSha256": sha256_hex(built.document_json), **built.stats}


# ---------------------------------------------------------------------------
# --self-test
# ---------------------------------------------------------------------------


def run_self_test() -> int:
    def check(cond: bool, message: str) -> None:
        if not cond:
            raise SelfCheckError(message)

    def small(seed: int) -> Built:
        hand = build_handwriting(seed, page_count=3, strokes_per_page=5)
        photo = build_images("self-test", seed, [(2100, 1400, None)], NOISE_SIGMA)
        # 손글씨 페이지 셋 + 사진 페이지 하나를 한 문서로
        doc_pages = json.loads(hand.document_json)["pages"] + json.loads(photo.document_json)["pages"]
        ids = Ids(random.Random(seed))
        return finish("self-test", ids, doc_pages, photo.media, {})

    built = small(346)
    data = container_bytes(built)
    with zipfile.ZipFile(io.BytesIO(data)) as zf:
        infos = zf.infolist()
        names = [i.filename for i in infos]
        check(names[0] == "mimetype", f"첫 항목이 mimetype 이 아니다: {names[0]}")
        check(infos[0].compress_type == zipfile.ZIP_STORED, "mimetype 이 STORED 가 아니다")
        check(zf.read("mimetype") == MIMETYPE, "mimetype 내용 불일치")
        check(names[-2:] == ["document.json", "manifest.json"], f"항목 순서: {names}")
        check(all(n.startswith("media/") for n in names[1:-2]) and len(names) == 4, f"media 항목: {names}")
        for info in infos:
            expected = zipfile.ZIP_STORED if info.filename == "mimetype" or info.filename.startswith("media/") \
                else zipfile.ZIP_DEFLATED
            check(info.compress_type == expected, f"압축 방식: {info.filename}")
        manifest = json.loads(zf.read("manifest.json"))
        check(manifest["formatVersion"] == FORMAT_VERSION and manifest["format"] == "dnote", "manifest 머리")
        for part in manifest["parts"]:
            check(part["checksum"] == "sha256:" + sha256_hex(zf.read(part["name"])), f"체크섬: {part['name']}")
        check(manifest["parts"][0]["name"] == "document.json" and manifest["parts"][0]["required"] is True,
              "document.json part")
        document = json.loads(zf.read("document.json"))
        check(len(document["pages"]) == 4, "페이지 수")
    check(small(346).document_json == built.document_json, "같은 rng 씨앗의 document.json 이 다르다")
    check(small(347).document_json != built.document_json, "다른 rng 씨앗인데 document.json 이 같다")

    # 자기 검사가 실제로 거부하는지
    broken = json.loads(built.document_json)
    broken["pages"][1]["id"] = broken["pages"][0]["id"]
    try:
        self_check(broken, {k for k, _ in built.media})
        raise SelfCheckError("중복 페이지 id 를 거부하지 않았다")
    except SelfCheckError as e:
        check("중복 id" in str(e), str(e))

    # 프레임 측정 문서 — 결정론 · 배치 · 크기
    frame = build_frame_mixed(346)
    check(build_frame_mixed(346).document_json == frame.document_json, "프레임 문서: 같은 씨앗의 document.json 이 다르다")
    frame_doc = json.loads(frame.document_json)
    check(len(frame_doc["pages"]) == 12, f"프레임 문서 페이지 수: {len(frame_doc['pages'])}")
    first = frame_doc["pages"][0]
    check(len(first["flow"]["paragraphs"]) == 14, "프레임 문서 첫 페이지 단락 수")
    check(first["flow"]["paragraphs"][0]["runs"][0]["text"] == "프레임 측정 시험 문서 — 1 쪽", "프레임 문서 첫 단락")
    check(all(r["text"] and r["format"]["fontSize"] == 24
              for p in frame_doc["pages"] for para in p["flow"]["paragraphs"] for r in para["runs"]),
          "프레임 문서: 빈 run 또는 12 pt 아닌 run")
    shapes = [e for e in first["overlays"] if e["type"] == "shape"]
    check(len(shapes) == 1 and shapes[0]["bounds"] == {"left": 2610000, "top": 4030200, "right": 4950000, "bottom": 5592600},
          f"프레임 문서 사각형: {shapes}")
    check(sum(e["type"] == "image" for p in frame_doc["pages"] for e in p["overlays"]) == 2, "프레임 문서 이미지 수")
    check(all(sum(e["type"] == "stroke" for e in p["overlays"]) == 20 for p in frame_doc["pages"]), "프레임 문서 획 수")
    # 본문 아래쪽 40 % 띠 = [1,440,000 + 4,687,200, 1,440,000 + 7,812,000) EMU
    check(all(6_127_200 <= pt["y"] < 9_252_000 for p in frame_doc["pages"] for e in p["overlays"] if e["type"] == "stroke"
              for pt in e["points"]), "프레임 문서 획이 본문 아래쪽 40 % 밖에 있다")
    frame_bytes = len(container_bytes(frame))
    check(frame_bytes <= FRAME_MAX_BYTES, f"프레임 문서 크기 {frame_bytes} B > {FRAME_MAX_BYTES} B")

    print("self-test: OK")
    return 0


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description="측정용 합성 .dnote 생성기 (메모리 · 프레임 시간)")
    parser.add_argument("--out", help="출력 디렉터리")
    parser.add_argument("--set", choices=["memory", "frame"], default="memory", help="문서 묶음 (기본 memory)")
    parser.add_argument("--rng-seed", type=int, default=346)
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args(argv)
    try:
        if args.self_test:
            return run_self_test()
        if not args.out:
            parser.print_usage(sys.stderr)
            return 2
        os.makedirs(args.out, exist_ok=True)
        built = build_set(args.set, args.rng_seed)
        for b in built:
            print(json.dumps(write(b, args.out), ensure_ascii=False))
        return 0
    except SelfCheckError as e:
        print(f"자기 검사 실패: {e}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
