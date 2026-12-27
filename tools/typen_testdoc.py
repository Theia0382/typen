#!/usr/bin/env python3
"""측정 · 검증용 합성 시험 문서 생성기 — .typen 2.7 · 3.0 · 4.1 파일을 결정론적으로 만든다. 묶음은 넷이다(--set).

출력 (--out 디렉터리):
  --set memory (기본) — 메모리 측정
  mem-handwriting.typen  A4 100 페이지, 페이지마다 합성 손글씨 획 100 개(점 40 ~ 160 개, 120 Hz 프레임당 점 하나)
  mem-images.typen       A4 40 페이지, 페이지마다 합성 사진 1 장(4000 × 3000 JPEG 품질 90)
  visual-images.typen    A4 4 페이지, 합성 사진 2100 × 1400 · 4000 × 3000 · 5000 × 3000(crop 0.25 ~ 0.75) · 8000 × 6000
                         — 1 px 격자 · 크기 표기 문자 · 1 px 경사 선으로 디코드 선명도를 눈으로 볼 수 있다
  --set frame — 프레임 시간 측정(측정 모듈 assets 로 커밋한다: benchmark/src/main/assets/fixtures/)
  frame-mixed.typen      A4 12 페이지, 페이지마다 첫 단락 "프레임 측정 시험 문서 — N 쪽" + 혼합 문장 단락 13 개(12 pt),
                         본문 아래쪽 40 % 에 합성 손글씨 획 20 개, 1 쪽 가운데 위(중심 = 페이지 0.5, 0.45)에 사각형 하나,
                         3 · 7 쪽 본문 위쪽에 합성 사진 1600 × 1200
  frame-bundle.typen     A4 2 페이지 — 큰 묶음 끌기 시험. 1 쪽에 첫 단락 "프레임 측정 묶음 시험 문서 — 1 쪽", frame-mixed 와 같은
                         자리의 사각형 하나(페이지 x 0.345 ~ 0.655 · y 0.377 ~ 0.523), 본문 아래쪽 40 %(페이지 y 0.573 ~ 0.865)에
                         합성 손글씨 획 120 개(띠를 넘는 줄은 위에서 다시 시작해 겹쳐 쓴다), 그 띠 오른쪽 위에 합성 사진 1600 × 1200
                         하나(본문 폭 25 % — 페이지 x 0.655 ~ 0.810 · y 0.573 ~ 0.655). 모든 element 는 본문 영역(페이지 x 0.190 ~
                         0.810) 안이고 사각형과 획 띠 · 사진은 겹치지 않는다. 2 쪽은 첫 단락만
  --set scale — 규모 목표 메모리 측정(사진 축은 memory 묶음의 mem-images 를 함께 쓴다)
  scale-text.typen       A4 1,000 페이지, 페이지마다 첫 단락 "메모리 측정 시험 문서 — N 쪽" + 혼합 문장 단락 9 개(12 pt) —
                         단락 10,000 개, 한 페이지 본문 안에 드는 분량, 획 · 이미지 없음 (2.7)
  scale-handwriting.typen  A4 1,000 페이지, 페이지마다 합성 손글씨 획 100 개(점 40 ~ 160 개) — 획 100,000 개 (3.0 — 2.7 이면
                         document.json 이 Import 게이트의 2.x 합 상한을 넘는다)
  scale-mixed.typen      A4 100 페이지, 페이지마다 scale-text 와 같은 단락 10 개 + 본문 아래쪽 40 % 에 합성 손글씨 획 20 개,
                         10 · 20 · … · 100 쪽에 합성 사진 1600 × 1200, 1 쪽에 사각형 하나 (2.7)
  --set formula — 수식 실기기 검증(저장 모듈의 단위 테스트 자원으로도 커밋한다: core/storage/src/test/resources/typen-formula/)
  formula-inline.typen   A4 permanent 페이지 하나(4.1, 획 · 이미지 없음) — 결과 없는 인라인 수식(layout null)만 싣는다:
                         혼합 문장 단락(왼쪽 정렬) · 수식 많은 단락(줄바꿈) · 양쪽 정렬 단락 · 오류 수식 둘 · 줄보다 넓은 수식 ·
                         텍스트 Run 안 U+FFFC · 큰 글자(20 pt) 수식 단락, 이어서 수식 든 단락 40 개가 페이지 경계를 넘긴다
  formula-block.typen    A4 permanent 페이지 하나(4.1, 획 · 이미지 없음) — 결과 없는 블록 수식 문단(수식 run 하나만 담은 단락,
                         가운데 정렬 · 줄 간격 1.0) 6 개: 합 · 극한 · 분수(같은 소스의 인라인 수식 단락 바로 뒤) · 적분(블록 둘
                         이웃) · 본문보다 넓은 블록 수식, 이어서 한 줄 채움 단락 15 개 뒤 첫 페이지 끝 근처에 블록 수식 하나와
                         끝 단락 — 실 줄 높이는 내장 폰트 측정 · 열기 채움 조판에 달려 정확한 페이지 경계는 맞추지 않는다(위 단락에
                         줄을 더하면 그 블록이 다음 페이지로 넘어간다)

사용:
  python3 tools/typen_testdoc.py --out <디렉터리> [--set memory|frame|scale|formula] [--rng-seed 346]
  python3 tools/typen_testdoc.py --self-test

같은 --rng-seed 면 같은 실행 환경(Python · libm)에서 document.json 바이트가 같다 — 획 좌표 · 필압이 math.sin 을 거쳐
버림 · 반올림되므로 libm 이 다른 호스트에서는 드물게 끝자리가 어긋날 수 있다. JPEG 바이트는 NumPy · Pillow · libjpeg 판에 따라 다를
수 있어 .typen 파일 전체의 바이트 동일은 보장하지 않는다(픽셀 크기 · 장 수 · 획 수 · 점 수는 같다).

wire 형태의 정본은 docs/Specs/file-format/file-format-spec.md(§2 · §3 · §4 · §5 · §6, 3.0 항목 · 레코드 부호는 §16 · §17, 수식 run 은
Run 의 formula 키)다 — 이 생성기는 그 Spec 을 따르는 별개의
writer 이고, 앱이 실제로 읽는지는 실기기에서 확인한다. §3.2 의 UTF-8 이름 플래그(bit 11)는 Python zipfile 이 ASCII
이름에서 끄므로 싣지 않는다 — 항목 이름이 모두 ASCII 라 reader 가 읽는 이름은 같다. 아래 리터럴은 앱 기본값의 사본이며
시험 데이터의 값이다(앱 쪽 값이 바뀌어도 생성 문서는 여전히 유효하고, 측정 비교성을 위해 따라 바꾸지 않는다 — 마지막 줄의
획 LOD 두 값만 예외로 앱을 따른다):
  A4 · 여백 40 mm      — core/document/src/main/kotlin/com/starpiece/typen/core/document/model/PageSettings.kt
  빈 문단 · run 서식   — Document.createEmpty (Document.kt) · TextFormat.DOCUMENT_DEFAULT (TextFormat.kt, fontSize 24)
  획 bounds 의 +1      — StrokeElement.create · RectEMU.EPSILON (RectEMU.kt)
  획 최소 점 수 2      — HandwritingViewModel MIN_VALID_POINT_COUNT
  획 LOD 허용 오차 1,440 EMU · 필압 255 단계 — LodFactory.STROKE_TOLERANCE_EMU · PRESSURE_STEPS
                       (core/document/src/main/kotlin/com/starpiece/typen/core/document/body/LodFactory.kt — 3.0 의 LOD 레코드는
                       앱이 만드는 LOD 와 같아야 하므로 이 둘과 솎기 산술을 그대로 옮겼다. 앱이 바꾸면 따라 바꾼다)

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
import struct
import sys
import uuid
import zipfile
from dataclasses import dataclass, field

import numpy as np
from PIL import Image, ImageDraw, ImageFont

MIMETYPE = b"application/vnd.typen.document+zip"
FORMAT_V27 = "2.7"
FORMAT_V30 = "3.0"
FORMAT_V41 = "4.1"  # 수식 run(Run 의 formula 키 — 인라인 · 블록)이 든 문서 — 컨테이너는 3.0 과 같다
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
FRAME_BUNDLE_PAGES = 2
FRAME_BUNDLE_STROKES = 120
FRAME_BUNDLE_IMAGE_WIDTH = CONTENT_WIDTH // 4  # 본문 폭의 25 % — 오른쪽 변을 본문 오른쪽 변에 맞춘다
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

# 규모 목표 메모리 측정 문서 — 규모는 메모리 품질 목표 ADR-0251 이 인용하는 규모 목표(문서당 10,000 단락 · 획 100,000 개),
# 기준 문서 · 측정 정의는 QA 문서 "메모리 측정"
SCALE_PAGES = 1_000
SCALE_PARAGRAPHS_PER_PAGE = 10  # 머리 1 + 문장 9 — 1,000 쪽 × 10 = 단락 10,000
SCALE_PARAGRAPH_MIN_CHARS = 50  # 문장 한두 개(한두 줄) — 10 단락이 한 페이지 본문(130 × 217 mm) 안에 든다
SCALE_STROKES_PER_PAGE = STROKES_PER_PAGE  # 1,000 쪽 × 100 = 획 100,000
SCALE_MIXED_PAGES = 100
SCALE_MIXED_IMAGE_EVERY = 10  # 10 · 20 · … 쪽에 사진

# 3.0 레코드 · LOD (형식 Spec §16 · §17, LodFactory 의 사본 — 머리 주석)
STROKE_BODY_MAGIC = b"DNSB"
STROKE_LOD_MAGIC = b"DNSL"
RECORD_CODEC_VERSION = 1
STROKE_TOLERANCE_EMU = 1_440
PRESSURE_STEPS = 255
STROKES_PART_TYPE = "application/vnd.typen.strokes"
STROKE_LOD_PART_TYPE = "application/vnd.typen.stroke-lod"


# 수식 문서(인라인 · 블록) — 수식 run 의 텍스트는 개체 대체 문자 1 자(Run.FORMULA_CHAR, 불변식 I-R3). 넓은 수식 항 수는
# 두 문서가 함께 쓴다
FORMULA_CHAR = "\ufffc"
FORMULA_PAGE_FILL_PARAGRAPHS = 40  # 앞 단락들과 합쳐 A4 본문(130 × 217 mm) 한 쪽을 넘는다 — 수식 든 줄이 페이지 경계에 걸린다
FORMULA_LARGE_FONT_SIZE = 40  # 20 pt
FORMULA_WIDE_TERMS = 40  # a_1 + … + a_40 — 12 pt 에서 본문 폭 130 mm 보다 넓다
FORMULA_ERROR_SOURCES = ("frac(a,", "undefinedfn(x)")  # 닫히지 않은 괄호 · 없는 함수 — 조판 실패(자리 표지)
FORMULA_SOURCES = ("pi r^2", "2 pi r", "x_i^2", "sqrt(a^2 + b^2)", "sum_(k=1)^n k", "integral_0^1 x dif x",
                   "e^(i pi) + 1 = 0", "frac(1, 2)")
# 블록 수식 문서 — display 조판에서 인라인과 크기 · 위치가 달라지는 소스(큰 연산자 극한 · 분수 크기)
FORMULA_BLOCK_SOURCES = ("sum_(i=1)^n i = frac(n(n+1), 2)", "lim_(x -> 0) (sin x) / x = 1", "frac(a, b)",
                         "integral_0^1 f(x) dif x")
FORMULA_BLOCK_FILL_PARAGRAPHS = 15  # 한 줄 채움 단락 — 그 뒤 블록 수식이 첫 페이지 끝 근처에 놓인다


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
                "format": run_format(font_size),
            }
        ],
    }


def run_format(font_size: int) -> dict:
    return {
        "fontFamily": "SANS_SERIF",
        "fontSize": font_size,
        "bold": False,
        "italic": False,
        "underline": False,
        "strikethrough": False,
        "color": BLACK,
    }


def formula_run(ids: Ids, source: str, font_size: int, display: str = "INLINE") -> dict:
    """결과 없는 수식 run — layout 키는 null 로 명시한다(앱의 FormulaPiece.layout 은 기본값 없는 필수 키)."""
    return {
        "id": ids.new(),
        "text": FORMULA_CHAR,
        "format": run_format(font_size),
        "formula": {"source": source, "display": display, "layout": None},
    }


def block_formula_paragraph(ids: Ids, source: str, font_size: int) -> dict:
    """블록 수식 문단 — 표시 형식 BLOCK 수식 run 하나만 담는다(불변식 I-PA4), 가운데 정렬 · 첫 줄 들여쓰기 0."""
    paragraph = text_paragraph(ids, "", font_size)
    paragraph["format"]["alignment"] = "CENTER"
    paragraph["runs"] = [formula_run(ids, source, font_size, display="BLOCK")]
    return paragraph


def mixed_paragraph(ids: Ids, parts: list[str | tuple[str]], font_size: int, alignment: str = "LEFT") -> dict:
    """텍스트 조각(str)과 수식 조각(소스 하나짜리 tuple)을 차례로 run 으로 — 빈 텍스트 조각은 건너뛴다."""
    runs = []
    for part in parts:
        if isinstance(part, tuple):
            runs.append(formula_run(ids, part[0], font_size))
        elif part:
            runs.append({"id": ids.new(), "text": part, "format": run_format(font_size)})
    paragraph = text_paragraph(ids, "", font_size)
    paragraph["format"]["alignment"] = alignment
    paragraph["runs"] = runs
    return paragraph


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
# 3.0 레코드 부호 (형식 Spec §17) · 획 LOD (LodFactory.strokeLod 이식)
# ---------------------------------------------------------------------------


def varint(value: int) -> bytes:
    """부호 없는 LEB128 — 7 bit 씩, 최상위 비트 = 이어짐. 0 ≤ value < 2**64."""
    if not 0 <= value < 1 << 64:
        raise ValueError(f"varint 범위 밖: {value}")
    out = bytearray()
    while True:
        byte = value & 0x7F
        value >>= 7
        if value:
            out.append(byte | 0x80)
        else:
            out.append(byte)
            return bytes(out)


def zigzag(value: int) -> int:
    """부호 있는 값 → 부호 없는 값: 0 → 0, −1 → 1, 1 → 2, −2 → 3 …"""
    return value << 1 if value >= 0 else ((-value) << 1) - 1


def record_entry(magic: bytes, records: list[tuple[str, bytes]]) -> bytes:
    """항목 = 매직 4 B · 부호 판 1 B · 레코드 수 varint · (keyLen varint · key UTF-8 · payloadLen varint · payload) × 수."""
    out = bytearray(magic)
    out.append(RECORD_CODEC_VERSION)
    out += varint(len(records))
    for key, payload in records:
        key_bytes = key.encode("utf-8")
        out += varint(len(key_bytes)) + key_bytes + varint(len(payload)) + payload
    return bytes(out)


def stroke_body_payload(rel_points: list[tuple[int, int, float, int]]) -> bytes:
    """원본 payload = n varint · n × (zigzag Δx · zigzag Δy · 필압 f32 big-endian · zigzag Δt) — 차분은 직전 점 기준(첫 점은 0)."""
    out = bytearray(varint(len(rel_points)))
    px = py = pt = 0
    for x, y, pressure, t in rel_points:
        out += varint(zigzag(x - px)) + varint(zigzag(y - py)) + struct.pack(">f", pressure) + varint(zigzag(t - pt))
        px, py, pt = x, y, t
    return bytes(out)


def quantize_pressure(pressure: float) -> int:
    """LodFactory.quantizePressure — f32 필압을 [0, 1] 로 자르고 f32 로 255 를 곱해 0.5 올림(Kotlin roundToInt)."""
    p = min(max(np.float32(pressure), np.float32(0.0)), np.float32(1.0))
    return math.floor(float(np.float32(p) * np.float32(PRESSURE_STEPS)) + 0.5)


def stroke_lod(rel_points: list[tuple[int, int, float, int]]) -> list[tuple[int, int, int]]:
    """LodFactory.strokeLod — 양 끝을 남기고 Douglas–Peucker(허용 오차 STROKE_TOLERANCE_EMU)로 솎는다.

    산술은 앱과 같은 순서의 Double(float) 이다 — cross² ≤ tol² × len² 비교, 가장 먼 점은 엄격한 > 로 갱신(같으면 앞 점).
    """
    n = len(rel_points)
    xs = [p[0] for p in rel_points]
    ys = [p[1] for p in rel_points]
    for v in xs + ys:
        if not -(1 << 31) <= v < 1 << 31:
            raise SelfCheckError(f"획 상대 좌표가 Int 범위를 넘는다: {v}")
    keep = [False] * n
    if n > 0:
        keep[0] = True
        keep[n - 1] = True
        tolerance = float(STROKE_TOLERANCE_EMU)
        tolerance_squared = tolerance * tolerance
        stack = [(0, n - 1)]
        while stack:
            start, end = stack.pop()
            if end - start < 2:
                continue
            ax = float(xs[start])
            ay = float(ys[start])
            dx = float(xs[end]) - ax
            dy = float(ys[end]) - ay
            length_squared = dx * dx + dy * dy
            farthest = -1
            farthest_value = -1.0
            for i in range(start + 1, end):
                px = float(xs[i]) - ax
                py = float(ys[i]) - ay
                if length_squared == 0.0:
                    value = px * px + py * py
                else:
                    cross = dx * py - dy * px
                    value = cross * cross
                if value > farthest_value:
                    farthest_value = value
                    farthest = i
            threshold = tolerance_squared if length_squared == 0.0 else tolerance_squared * length_squared
            if farthest_value <= threshold:
                continue
            keep[farthest] = True
            stack.append((start, farthest))
            stack.append((farthest, end))
    return [(xs[i], ys[i], quantize_pressure(rel_points[i][2])) for i in range(n) if keep[i]]


def stroke_lod_payload(lod: list[tuple[int, int, int]]) -> bytes:
    """LOD payload = n varint · n × (zigzag Δx · zigzag Δy · 필압 단계 u8) — 차분은 직전 점 기준(첫 점은 0)."""
    out = bytearray(varint(len(lod)))
    px = py = 0
    for x, y, step in lod:
        out += varint(zigzag(x - px)) + varint(zigzag(y - py)) + bytes([step])
        px, py = x, y
    return bytes(out)


def to_v3_stroke(ids: Ids, stroke_json: dict) -> tuple[dict, str, bytes, bytes, int]:
    """2.7 획 객체(절대 점) → (3.0 획 머리, 원본 키, 원본 payload, LOD payload, LOD 점 수).

    원본 · LOD 점은 bounds 좌상단 기준 상대 EMU 다(형식 Spec §6.6.2 · §17.2).
    """
    bounds = stroke_json["bounds"]
    left, top = bounds["left"], bounds["top"]
    rel = [(p["x"] - left, p["y"] - top, p["pressure"], p["timestamp"]) for p in stroke_json["points"]]
    key = f"stroke-{ids.new()}"
    head = {k: v for k, v in stroke_json.items() if k != "points"}
    head["body"] = key
    lod = stroke_lod(rel)
    return head, key, stroke_body_payload(rel), stroke_lod_payload(lod), len(lod)


# ---------------------------------------------------------------------------
# 컨테이너
# ---------------------------------------------------------------------------


@dataclass
class Built:
    name: str
    document_json: bytes
    media: list[tuple[str, bytes]]
    stats: dict
    format_version: str = FORMAT_V27
    page_entries: list[tuple[str, bytes, bytes]] = field(default_factory=list)  # (pageId, 원본 항목, LOD 항목) — 3.0 만


def sha256_hex(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def self_check(document: dict, media_keys: set[str], stroke_bodies: set[str] | None = None) -> None:
    """stroke_bodies 가 있으면 3.0 — 획 객체는 점 대신 body 를 싣고, body 는 문서 안에서 유일하며 레코드가 있어야 한다."""
    seen: set[str] = set()
    seen_bodies: set[str] = set()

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
                formula = run.get("formula")
                if formula is not None:
                    if run["text"] != FORMULA_CHAR:
                        raise SelfCheckError(f"수식 run 의 텍스트가 대체 문자 1 자가 아니다: {run['id']}")
                    if set(formula) != {"source", "display", "layout"} or formula["display"] not in ("INLINE", "BLOCK"):
                        raise SelfCheckError(f"수식 조각의 키 · 표시 형식: {run['id']}")
                    if formula["display"] == "BLOCK" and len(para["runs"]) != 1:
                        raise SelfCheckError(f"블록 수식 run 이 든 단락의 run 이 하나가 아니다(I-PA4): {para['id']}")
        for e in p["overlays"]:
            unique("element", e["id"])
            if e["type"] == "stroke" and stroke_bodies is not None:
                if "points" in e:
                    raise SelfCheckError(f"3.0 획 객체가 점을 싣는다: {e['id']}")
                if e["body"] in seen_bodies:
                    raise SelfCheckError(f"중복 body: {e['body']}")
                seen_bodies.add(e["body"])
                if e["body"] not in stroke_bodies:
                    raise SelfCheckError(f"body 레코드 없음: {e['body']}")
            elif e["type"] == "stroke":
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

        if built.format_version in (FORMAT_V30, FORMAT_V41) and built.media:
            raise SelfCheckError("3.0 이미지는 lod/ 항목이 함께 있어야 하는데 이 생성기는 이미지 LOD 를 쓰지 않는다")
        put("mimetype", MIMETYPE, zipfile.ZIP_STORED)
        for key, data in built.media:
            put(key, data, zipfile.ZIP_STORED)
            parts.append({"name": key, "type": "image/jpeg", "required": False, "checksum": "sha256:" + sha256_hex(data)})
        if built.page_entries and built.format_version != FORMAT_V30:
            raise SelfCheckError("페이지 획 항목은 3.0 문서에만 있다")
        for page_id, strokes_entry, lod_entry in built.page_entries:
            for name, data, part_type in ((f"pages/{page_id}/strokes", strokes_entry, STROKES_PART_TYPE),
                                          (f"pages/{page_id}/lod", lod_entry, STROKE_LOD_PART_TYPE)):
                put(name, data, zipfile.ZIP_STORED)
                parts.append({"name": name, "type": part_type, "required": True, "checksum": "sha256:" + sha256_hex(data)})
        put("document.json", built.document_json, zipfile.ZIP_DEFLATED)
        parts.insert(0, {
            "name": "document.json",
            "type": "application/json",
            "required": True,
            "checksum": "sha256:" + sha256_hex(built.document_json),
        })
        manifest = {
            "format": "typen",
            "formatVersion": built.format_version,
            "appVersion": "typen_testdoc",
            "displayName": built.name,
            "createdAt": FIXED_TIMESTAMP,
            "modifiedAt": FIXED_TIMESTAMP,
            "parts": parts,
        }
        put("manifest.json", json.dumps(manifest, ensure_ascii=False, separators=(",", ":")).encode("utf-8"),
            zipfile.ZIP_DEFLATED)
    return out.getvalue()


def finish(name: str, ids: Ids, pages: list[dict], media: list[tuple[str, bytes]], stats: dict,
           page_entries: list[tuple[str, bytes, bytes]] | None = None, stroke_bodies: set[str] | None = None,
           format_version: str | None = None) -> Built:
    """page_entries 가 있으면 3.0 문서다(stroke_bodies = 레코드를 쓴 원본 키 전부). format_version 을 주면 그 판(획 · 이미지 없는 4.1)."""
    document = {"id": ids.new(), "pages": pages, "metadata": None}
    self_check(document, {key for key, _ in media}, stroke_bodies if page_entries is not None else None)
    has_formula = any("formula" in r for p in pages for para in p["flow"]["paragraphs"] for r in para["runs"])
    if has_formula and format_version != FORMAT_V41:
        raise SelfCheckError("수식 run 은 4.1 문서에만 있다")
    document_json = json.dumps(document, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    if format_version is not None:
        if page_entries is not None or media:
            raise SelfCheckError(f"{format_version} 문서는 이 생성기에서 획 · 이미지를 싣지 않는다")
        return Built(name, document_json, media, stats, format_version)
    if page_entries is None:
        return Built(name, document_json, media, stats)
    return Built(name, document_json, media, stats, FORMAT_V30, page_entries)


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


def mixed_paragraph_text(rng: random.Random, min_chars: int) -> str:
    """혼합 문장 풀에서 min_chars 자 이상이 될 때까지 고른다."""
    text = ""
    while len(text) < min_chars:
        text += rng.choice(FRAME_SENTENCES)
    return text.rstrip()


def frame_heading(page_number: int) -> str:
    return f"프레임 측정 시험 문서 — {page_number} 쪽"


def frame_rect(ids: Ids) -> dict:
    """1 쪽 사각형 — 중심 (페이지 0.5, 0.45), 본문 폭 50 % × 높이 20 %."""
    cx = PAGE_WIDTH // 2
    return rect_shape(ids, cx - FRAME_RECT_WIDTH // 2, FRAME_RECT_CENTER_Y - FRAME_RECT_HEIGHT // 2,
                      cx + FRAME_RECT_WIDTH // 2, FRAME_RECT_CENTER_Y + FRAME_RECT_HEIGHT // 2)


def build_frame_mixed(rng_seed: int, page_count: int = FRAME_PAGES) -> Built:
    rng = random.Random(rng_seed * 1000 + 4)
    ids = Ids(rng)
    clock = [TIMESTAMP_START]
    pages = []
    media = []
    for number in range(1, page_count + 1):
        paragraphs = [text_paragraph(ids, frame_heading(number), RUN_FONT_SIZE)]
        paragraphs += [text_paragraph(ids, mixed_paragraph_text(rng, FRAME_PARAGRAPH_MIN_CHARS), RUN_FONT_SIZE)
                       for _ in range(FRAME_PARAGRAPHS_PER_PAGE - 1)]
        overlays = []
        if number == 1:
            overlays.append(frame_rect(ids))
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


def frame_bundle_image(ids: Ids, reference_key: str, pixel_w: int, pixel_h: int) -> dict:
    """묶음 문서의 사진 — 획 띠 위 끝에서 본문 오른쪽 변에 붙여, 본문 폭 25 % 너비 · 원본 비율로 둔다."""
    width = FRAME_BUNDLE_IMAGE_WIDTH
    height = width * pixel_h // pixel_w
    right = CONTENT_LEFT + CONTENT_WIDTH
    return {
        "type": "image",
        "id": ids.new(),
        "bounds": {"left": right - width, "top": FRAME_STROKE_TOP, "right": right, "bottom": FRAME_STROKE_TOP + height},
        "zOrder": 0,
        "referenceKey": reference_key,
        "mimeType": "image/jpeg",
        "transform": {"offsetX": 0, "offsetY": 0, "rotation": 0.0, "scaleX": 1.0, "scaleY": 1.0},
        "style": {"border": None, "crop": None},
    }


def build_frame_bundle(rng_seed: int) -> Built:
    """큰 묶음 끌기 시험 문서 — 1 쪽에 사각형 · 획 120 · 사진, 2 쪽은 첫 단락만(배치는 머리 docstring)."""
    rng = random.Random(rng_seed * 1000 + 10)
    ids = Ids(rng)
    clock = [TIMESTAMP_START]
    w, h = FRAME_IMAGE_SIZE
    key = f"media/img-{ids.new()}.jpg"
    media = [(key, synthetic_photo(w, h, seed=rng.getrandbits(32), noise_sigma=FRAME_NOISE_SIGMA,
                                   label=f"frame-bundle p1  {w} x {h}"))]
    overlays = [frame_rect(ids), frame_bundle_image(ids, key, w, h)]
    overlays += handwriting_page_strokes(rng, ids, clock, FRAME_BUNDLE_STROKES,
                                         top=FRAME_STROKE_TOP, height=FRAME_STROKE_HEIGHT)
    pages = [page(ids, overlays, [text_paragraph(ids, "프레임 측정 묶음 시험 문서 — 1 쪽", RUN_FONT_SIZE)])]
    pages += [page(ids, [], [text_paragraph(ids, f"프레임 측정 묶음 시험 문서 — {n} 쪽", RUN_FONT_SIZE)])
              for n in range(2, FRAME_BUNDLE_PAGES + 1)]
    stats = {"pages": FRAME_BUNDLE_PAGES, "shapes": 1, "images": 1, "strokes": FRAME_BUNDLE_STROKES}
    return finish("frame-bundle", ids, pages, media, stats)


def scale_paragraphs(rng: random.Random, ids: Ids, page_number: int) -> list[dict]:
    """머리 단락 1 + 문장 단락 9 — 문장 단락은 SCALE_PARAGRAPH_MIN_CHARS 자 이상이 될 때까지 문장을 쌓는다(한두 줄)."""
    paragraphs = [text_paragraph(ids, f"메모리 측정 시험 문서 — {page_number} 쪽", RUN_FONT_SIZE)]
    paragraphs += [text_paragraph(ids, mixed_paragraph_text(rng, SCALE_PARAGRAPH_MIN_CHARS), RUN_FONT_SIZE)
                   for _ in range(SCALE_PARAGRAPHS_PER_PAGE - 1)]
    return paragraphs


def build_scale_text(rng_seed: int, page_count: int = SCALE_PAGES) -> Built:
    rng = random.Random(rng_seed * 1000 + 5)
    ids = Ids(rng)
    pages = [page(ids, [], scale_paragraphs(rng, ids, number)) for number in range(1, page_count + 1)]
    chars = sum(len(r["text"]) for p in pages for para in p["flow"]["paragraphs"] for r in para["runs"])
    stats = {"pages": page_count, "paragraphs": page_count * SCALE_PARAGRAPHS_PER_PAGE, "chars": chars}
    return finish("scale-text", ids, pages, [], stats)


def build_scale_handwriting(rng_seed: int, page_count: int = SCALE_PAGES,
                            strokes_per_page: int = SCALE_STROKES_PER_PAGE) -> Built:
    """3.0 — 페이지마다 획을 만들고 바로 원본 · LOD 레코드로 부호화해 점 dict 를 페이지 단위로만 쥔다."""
    rng = random.Random(rng_seed * 1000 + 6)
    ids = Ids(rng)
    clock = [TIMESTAMP_START]
    pages = []
    page_entries = []
    bodies: set[str] = set()
    points = lod_points = 0
    for _ in range(page_count):
        heads = []
        body_records = []
        lod_records = []
        for stroke_json in handwriting_page_strokes(rng, ids, clock, strokes_per_page):
            head, key, body_payload, lod_payload, lod_count = to_v3_stroke(ids, stroke_json)
            heads.append(head)
            body_records.append((key, body_payload))
            lod_records.append((key, lod_payload))
            bodies.add(key)
            points += len(stroke_json["points"])
            lod_points += lod_count
        p = page(ids, heads)
        pages.append(p)
        page_entries.append((p["id"], record_entry(STROKE_BODY_MAGIC, body_records),
                             record_entry(STROKE_LOD_MAGIC, lod_records)))
    stats = {"pages": page_count, "strokes": len(bodies), "points": points, "lodPoints": lod_points,
             "bodyEntryBytes": sum(len(b) for _, b, _ in page_entries),
             "lodEntryBytes": sum(len(lod) for _, _, lod in page_entries),
             "maxEntryBytes": max((max(len(b), len(lod)) for _, b, lod in page_entries), default=0)}
    built = finish("scale-handwriting", ids, pages, [], stats, page_entries, bodies)
    built.stats["documentJsonBytes"] = len(built.document_json)
    return built


def build_scale_mixed(rng_seed: int, page_count: int = SCALE_MIXED_PAGES) -> Built:
    rng = random.Random(rng_seed * 1000 + 7)
    ids = Ids(rng)
    clock = [TIMESTAMP_START]
    pages = []
    media = []
    for number in range(1, page_count + 1):
        paragraphs = scale_paragraphs(rng, ids, number)
        overlays = []
        if number == 1:
            overlays.append(frame_rect(ids))
        if number % SCALE_MIXED_IMAGE_EVERY == 0:
            w, h = FRAME_IMAGE_SIZE
            key = f"media/img-{ids.new()}.jpg"
            media.append((key, synthetic_photo(w, h, seed=rng.getrandbits(32), noise_sigma=FRAME_NOISE_SIGMA,
                                               label=f"scale-mixed p{number}  {w} x {h}")))
            overlays.append(image_element(ids, key, w, h, None))
        overlays += handwriting_page_strokes(rng, ids, clock, FRAME_STROKES_PER_PAGE,
                                             top=FRAME_STROKE_TOP, height=FRAME_STROKE_HEIGHT)
        pages.append(page(ids, overlays, paragraphs))
    stats = {"pages": page_count, "paragraphs": page_count * SCALE_PARAGRAPHS_PER_PAGE, "shapes": 1,
             "images": len(media), "strokes": page_count * FRAME_STROKES_PER_PAGE}
    return finish("scale-mixed", ids, pages, media, stats)


NOISE_SIGMA = 6.0  # 4000 × 3000 품질 90 에서 장당 약 3.2 MB 가 되는 잡음 세기(목표 장당 2.5 ~ 4 MB)
MEM_IMAGE_SPECS = [(4000, 3000, None)] * 40
VISUAL_IMAGE_SPECS = [
    (2100, 1400, None),
    (4000, 3000, None),
    (5000, 3000, {"left": 0.25, "top": 0.25, "right": 0.75, "bottom": 0.75}),
    (8000, 6000, None),
]


def build_formula_inline(rng_seed: int) -> Built:
    """4.1 — 인라인 수식 실기기 검증 문서(머리 주석). 수식 소스는 고정 목록에서 차례로 돌려 쓰고, rng 는 id · 혼합 문장만 정한다."""
    rng = random.Random(rng_seed * 1000 + 8)
    ids = Ids(rng)
    size = RUN_FONT_SIZE
    sources = FORMULA_SOURCES
    paragraphs = [
        mixed_paragraph(ids, ["인라인 수식 시험 문서"], size),
        mixed_paragraph(ids, ["원의 넓이는 ", (sources[0],), " 이고 둘레는 ", (sources[1],), " 이다."], size),
        mixed_paragraph(ids, [part for k in range(1, 25) for part in (f"항 {k}: ", (sources[2],), ", ")] + ["끝."], size),
        mixed_paragraph(ids, [mixed_paragraph_text(rng, 60), " 빗변은 ", (sources[3],), " 이고 합은 ", (sources[4],),
                              " 이다. ", mixed_paragraph_text(rng, 120)], size, alignment="JUSTIFY"),
        mixed_paragraph(ids, ["오류 수식 ", (FORMULA_ERROR_SOURCES[0],), " 와 ", (FORMULA_ERROR_SOURCES[1],),
                              " 는 자리 표지로 그린다."], size),
        mixed_paragraph(ids, ["넓은 수식: ", (" + ".join(f"a_{k}" for k in range(1, FORMULA_WIDE_TERMS + 1)),), " 끝."],
                        size),
        mixed_paragraph(ids, [f"글자 {FORMULA_CHAR} 는 텍스트 run 안의 개체 대체 문자다."], size),
        mixed_paragraph(ids, ["큰 글자 ", (sources[5],), " 와 ", (sources[6],)], FORMULA_LARGE_FONT_SIZE),
    ]
    for k in range(FORMULA_PAGE_FILL_PARAGRAPHS):
        paragraphs.append(mixed_paragraph(ids, [f"채움 {k + 1}: ", (sources[k % len(sources)],), " ",
                                               mixed_paragraph_text(rng, 50), " ", (sources[(k + 3) % len(sources)],)],
                                          size))
    formulas = sum("formula" in r for para in paragraphs for r in para["runs"])
    stats = {"pages": 1, "paragraphs": len(paragraphs), "formulas": formulas}
    return finish("formula-inline", ids, [page(ids, [], paragraphs)], [], stats, format_version=FORMAT_V41)


def build_formula_block(rng_seed: int) -> Built:
    """4.1 — 블록 수식 실기기 검증 문서(머리 주석). 소스 · 배치는 고정이고, rng 는 id 만 정한다."""
    rng = random.Random(rng_seed * 1000 + 9)
    ids = Ids(rng)
    size = RUN_FONT_SIZE
    sum_source, lim_source, frac_source, integral_source = FORMULA_BLOCK_SOURCES
    wide_source = " + ".join(f"a_{k}" for k in range(1, FORMULA_WIDE_TERMS + 1))
    paragraphs = [
        mixed_paragraph(ids, ["블록 수식 시험 문서"], size),
        mixed_paragraph(ids, ["1 부터 n 까지의 합은 다음과 같다."], size),
        block_formula_paragraph(ids, sum_source, size),
        mixed_paragraph(ids, ["극한은 display 형식에서 아래첨자가 lim 아래로 간다."], size),
        block_formula_paragraph(ids, lim_source, size),
        mixed_paragraph(ids, ["인라인 ", (frac_source,), " 과 블록 수식의 분수 크기 비교:"], size),
        block_formula_paragraph(ids, frac_source, size),
        block_formula_paragraph(ids, integral_source, size),
        mixed_paragraph(ids, ["본문보다 넓은 블록 수식:"], size),
        block_formula_paragraph(ids, wide_source, size),
    ]
    for k in range(FORMULA_BLOCK_FILL_PARAGRAPHS):
        paragraphs.append(mixed_paragraph(ids, [f"채움 단락 {k + 1}"], size))
    paragraphs.append(block_formula_paragraph(ids, sum_source, size))
    paragraphs.append(mixed_paragraph(ids, ["끝 단락 — 블록 수식 뒤 본문."], size))
    blocks = sum(1 for para in paragraphs if para["runs"][0].get("formula", {}).get("display") == "BLOCK")
    stats = {"pages": 1, "paragraphs": len(paragraphs), "blockFormulas": blocks}
    return finish("formula-block", ids, [page(ids, [], paragraphs)], [], stats, format_version=FORMAT_V41)


def build_set(name: str, rng_seed: int) -> list[Built]:
    if name == "memory":
        return build_all(rng_seed)
    if name == "scale":
        return [build_scale_text(rng_seed), build_scale_handwriting(rng_seed), build_scale_mixed(rng_seed)]
    if name == "formula":
        return [build_formula_inline(rng_seed), build_formula_block(rng_seed)]
    return [build_frame_mixed(rng_seed), build_frame_bundle(rng_seed)]


def build_all(rng_seed: int) -> list[Built]:
    return [
        build_handwriting(rng_seed),
        build_images("mem-images", rng_seed, MEM_IMAGE_SPECS, NOISE_SIGMA),
        build_images("visual-images", rng_seed, VISUAL_IMAGE_SPECS, NOISE_SIGMA),
    ]


def write(built: Built, out_dir: str) -> dict:
    data = container_bytes(built)
    path = os.path.join(out_dir, built.name + ".typen")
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
        check(manifest["formatVersion"] == FORMAT_V27 and manifest["format"] == "typen", "manifest 머리")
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

    # 묶음 끌기 시험 문서 — 결정론 · 통계 · 배치 제약
    bundle = build_frame_bundle(346)
    check(build_frame_bundle(346).document_json == bundle.document_json, "묶음 문서: 같은 씨앗의 document.json 이 다르다")
    bundle_doc = json.loads(bundle.document_json)
    check(len(bundle_doc["pages"]) == 2 and bundle_doc["pages"][1]["overlays"] == [], "묶음 문서 쪽 수 · 2 쪽 overlay")
    b_first = bundle_doc["pages"][0]["overlays"]
    b_strokes = [e for e in b_first if e["type"] == "stroke"]
    b_shapes = [e for e in b_first if e["type"] == "shape"]
    b_images = [e for e in b_first if e["type"] == "image"]
    check(len(b_strokes) == 120 and len(b_shapes) == 1 and len(b_images) == 1, "묶음 문서 획 · 도형 · 이미지 수")
    check(b_shapes[0]["bounds"] == {"left": 2610000, "top": 4030200, "right": 4950000, "bottom": 5592600},
          f"묶음 문서 사각형: {b_shapes[0]['bounds']}")
    check(b_images[0]["bounds"] == {"left": 4950000, "top": 6127200, "right": 6120000, "bottom": 7004700},
          f"묶음 문서 사진: {b_images[0]['bounds']}")
    # ① · ③ 모든 element 가 본문 영역 x [1,440,000, 6,120,000] 안
    check(all(1_440_000 <= e["bounds"]["left"] and e["bounds"]["right"] <= 6_120_000 for e in b_first),
          "묶음 문서 element 가 본문 영역 밖에 있다")
    # ② 사각형(y 4,030,200 ~ 5,592,600)과 획 띠 · 사진(y ≥ 6,127,200)이 겹치지 않는다
    check(all(e["bounds"]["top"] >= 6_127_200 for e in b_strokes + b_images), "묶음 문서 획 · 사진이 사각형 쪽으로 올라왔다")
    check(all(6_127_200 <= pt["y"] < 9_252_000 for e in b_strokes for pt in e["points"]), "묶음 문서 획이 본문 아래쪽 40 % 밖에 있다")
    bundle_bytes = len(container_bytes(bundle))
    check(bundle_bytes <= FRAME_MAX_BYTES, f"묶음 문서 크기 {bundle_bytes} B > {FRAME_MAX_BYTES} B")

    run_v3_self_test(check)
    run_formula_self_test(check)
    run_formula_block_self_test(check)
    print("self-test: OK")
    return 0


def run_v3_self_test(check) -> None:
    """3.0 레코드 부호 · LOD 이식 · 컨테이너 · 기존 산출 무변경 · 규모 문서. 오라클은 손으로 얻은 독립 리터럴이다."""
    # T1 varint
    for value, expected in ((0, b"\x00"), (127, b"\x7f"), (128, b"\x80\x01"), (300, b"\xac\x02")):
        check(varint(value) == expected, f"T1 varint({value}) = {varint(value).hex()}")
    # T2 zigzag
    for value, expected in ((0, 0), (-1, 1), (1, 2), (-2, 3), (2147483647, 4294967294)):
        check(zigzag(value) == expected, f"T2 zigzag({value}) = {zigzag(value)}")

    # T3 LOD 솎기 — 손으로 계산한 입력
    def lod_xy(points: list[tuple[int, int]]) -> list[tuple[int, int]]:
        return [(x, y) for x, y, _ in stroke_lod([(x, y, 0.5, 0) for x, y in points])]
    line = [(0, 0), (1000, 0), (2000, 0), (3000, 0), (4000, 0)]
    check(lod_xy(line) == [(0, 0), (4000, 0)], f"T3 일직선: {lod_xy(line)}")
    bent = [(0, 0), (5000, 2000), (10000, 0)]
    check(lod_xy(bent) == bent, f"T3 꺾임 2,000: {lod_xy(bent)}")
    shallow = [(0, 0), (5000, 1000), (10000, 0)]
    check(lod_xy(shallow) == [(0, 0), (10000, 0)], f"T3 꺾임 1,000: {lod_xy(shallow)}")
    # 같은 거리(2,000)의 두 점 — 앞 점을 고르고, 뒤 구간에서 뒤 점은 선분 (3000,2000)–(10000,0) 에서 약 1,099 라 버린다
    tie = [(0, 0), (3000, 2000), (7000, 2000), (10000, 0)]
    check(lod_xy(tie) == [(0, 0), (3000, 2000), (10000, 0)], f"T3 같은 거리: {lod_xy(tie)}")

    # T4 필압 양자화 — 0.7 · 0.9 는 f32 필압을 f64 로 곱한 잘못된 이식(178 · 229)을 가르는 leg
    for pressure, expected in ((0.5, 128), (0.3, 77), (0.7, 179), (0.9, 230)):
        check(quantize_pressure(pressure) == expected, f"T4 필압 {pressure} → {quantize_pressure(pressure)}")

    # T8 레코드 바이트 — 형식 Spec §17 문면에서 손으로 부호화한 리터럴
    check(record_entry(b"DNSB", [("k", b"\x01")]) == b"DNSB\x01\x01\x01k\x01\x01", "T8 항목 틀")
    payload = stroke_body_payload([(0, 0, 0.5, 1000), (10, -3, 0.25, 1008)])
    check(payload == bytes.fromhex("0200003f000000d00f14053e80000010"), f"T8 원본 payload: {payload.hex()}")

    # T5 3.0 컨테이너
    small = build_scale_handwriting(346, page_count=3, strokes_per_page=5)
    data = container_bytes(small)
    with zipfile.ZipFile(io.BytesIO(data)) as zf:
        infos = zf.infolist()
        names = [i.filename for i in infos]
        check(names[0] == "mimetype" and names[-2:] == ["document.json", "manifest.json"], f"T5 항목 순서: {names}")
        page_names = names[1:-2]
        check(len(page_names) == 6, f"T5 페이지 항목 수: {page_names}")
        for i in range(0, 6, 2):
            check(page_names[i].endswith("/strokes") and page_names[i + 1] == page_names[i][:-len("strokes")] + "lod",
                  f"T5 페이지 항목 쌍: {page_names[i:i + 2]}")
        for info in infos:
            expected = zipfile.ZIP_DEFLATED if info.filename.endswith(".json") else zipfile.ZIP_STORED
            check(info.compress_type == expected, f"T5 압축 방식: {info.filename}")
        manifest = json.loads(zf.read("manifest.json"))
        check(manifest["formatVersion"] == FORMAT_V30, "T5 formatVersion")
        check({p["name"] for p in manifest["parts"]} == set(names[1:-1]), "T5 parts 이름")
        for part in manifest["parts"]:
            check(part["checksum"] == "sha256:" + sha256_hex(zf.read(part["name"])), f"T5 체크섬: {part['name']}")
            check(part["required"] is True, f"T5 required: {part['name']}")
        document = json.loads(zf.read("document.json"))
        heads = [e for p in document["pages"] for e in p["overlays"]]
        check(len(heads) == 15 and all("points" not in e and e["body"].startswith("stroke-") for e in heads),
              "T5 획 머리")
        check(len({e["body"] for e in heads}) == 15, "T5 body 유일")
        for p in document["pages"]:
            for name, magic in (("strokes", STROKE_BODY_MAGIC), ("lod", STROKE_LOD_MAGIC)):
                entry = zf.read(f"pages/{p['id']}/{name}")
                check(entry[:4] == magic and entry[4] == RECORD_CODEC_VERSION, f"T5 매직 · 판: {p['id']}/{name}")
                check(entry[5] == 5, f"T5 레코드 수: {p['id']}/{name}")
                pos = 6
                keys = []
                for _ in range(5):
                    key_len = entry[pos]
                    keys.append(entry[pos + 1:pos + 1 + key_len].decode("utf-8"))
                    pos += 1 + key_len
                    payload_len, shift = 0, 0
                    while True:
                        byte = entry[pos]
                        pos += 1
                        payload_len |= (byte & 0x7F) << shift
                        shift += 7
                        if not byte & 0x80:
                            break
                    pos += payload_len
                check(pos == len(entry), f"T5 항목 끝 남는 바이트: {p['id']}/{name}")
                check(keys == [e["body"] for e in p["overlays"]], f"T5 레코드 key 순서: {p['id']}/{name}")
    check(build_scale_handwriting(346, page_count=3, strokes_per_page=5).document_json == small.document_json,
          "T5 같은 씨앗의 document.json 이 다르다")

    # T6 기존 산출 무변경 — 커밋된 프레임 측정 fixture 안 document.json 과 대조
    fixture = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "benchmark", "src", "main", "assets",
                           "fixtures", "frame-mixed.typen")
    with zipfile.ZipFile(fixture) as zf:
        fixture_json = zf.read("document.json")
    check(sha256_hex(build_frame_mixed(346).document_json) == sha256_hex(fixture_json),
          "T6 프레임 문서의 document.json 이 커밋된 fixture 와 다르다 — 회귀이거나, 획 좌표가 libm 에 따라 끝자리가 어긋나는 "
          "다른 호스트에서 실행한 것이다")
    with zipfile.ZipFile(fixture.replace("frame-mixed.typen", "frame-bundle.typen")) as zf:
        bundle_fixture_json = zf.read("document.json")
    check(sha256_hex(build_frame_bundle(346).document_json) == sha256_hex(bundle_fixture_json),
          "T6 묶음 문서의 document.json 이 커밋된 fixture 와 다르다 — 회귀이거나 다른 호스트에서 실행한 것이다")

    # T7 규모
    text = build_scale_text(346)
    text_doc = json.loads(text.document_json)
    check(len(text_doc["pages"]) == SCALE_PAGES, "T7 텍스트 쪽 수")
    check(sum(len(p["flow"]["paragraphs"]) for p in text_doc["pages"]) == 10_000, "T7 텍스트 단락 수")
    check(text_doc["pages"][0]["flow"]["paragraphs"][0]["runs"][0]["text"] == "메모리 측정 시험 문서 — 1 쪽", "T7 머리 단락")
    check(all(p["overlays"] == [] for p in text_doc["pages"]), "T7 텍스트 문서에 overlay 가 있다")
    hand = json.loads(small.document_json)  # 쪽당 획 수만 — 전체 규모는 실행 출력 stats
    check(all(len(p["overlays"]) == 5 for p in hand["pages"]), "T7 손글씨 축소판 쪽당 획 수")
    check(sum(len(p["overlays"]) for p in json.loads(build_scale_handwriting(346, page_count=1).document_json)["pages"])
          == 100, "T7 손글씨 쪽당 획 100")
    mixed = build_scale_mixed(346)
    mixed_doc = json.loads(mixed.document_json)
    check(len(mixed_doc["pages"]) == SCALE_MIXED_PAGES and len(mixed.media) == 10, "T7 혼합 쪽 수 · 사진 수")
    check([n for n, p in enumerate(mixed_doc["pages"], 1) if any(e["type"] == "image" for e in p["overlays"])]
          == list(range(10, 101, 10)), "T7 혼합 사진 쪽")
    check(all(len(p["flow"]["paragraphs"]) == 10 for p in mixed_doc["pages"]), "T7 혼합 쪽당 단락 수")


def run_formula_self_test(check) -> None:
    """4.1 인라인 수식 문서 — 판 · run 형상 · 배치 항목 · 자기 검사의 거부. 오라클은 손으로 센 리터럴이다."""
    built = build_formula_inline(346)
    check(build_formula_inline(346).document_json == built.document_json, "수식 문서: 같은 씨앗의 document.json 이 다르다")
    data = container_bytes(built)
    with zipfile.ZipFile(io.BytesIO(data)) as zf:
        check([i.filename for i in zf.infolist()] == ["mimetype", "document.json", "manifest.json"],
              f"수식 문서 항목: {zf.namelist()}")
        check(json.loads(zf.read("manifest.json"))["formatVersion"] == "4.1", "수식 문서 판")
        document = json.loads(zf.read("document.json"))
    paragraphs = document["pages"][0]["flow"]["paragraphs"]
    runs = [r for para in paragraphs for r in para["runs"]]
    formulas = [r for r in runs if "formula" in r]
    # 2 (원) + 24 (줄바꿈) + 2 (양쪽 정렬) + 2 (오류) + 1 (넓은) + 2 (큰 글자) + 40 × 2 (채움) = 113
    check(len(formulas) == 113, f"수식 run 수: {len(formulas)}")
    check(len(paragraphs) == 48, f"수식 문서 단락 수: {len(paragraphs)}")
    check(formulas[0] == {"id": formulas[0]["id"], "text": "\ufffc", "format": run_format(24),
                          "formula": {"source": "pi r^2", "display": "INLINE", "layout": None}},
          f"첫 수식 run 형상: {formulas[0]}")
    check(paragraphs[3]["format"]["alignment"] == "JUSTIFY", "양쪽 정렬 단락")
    check([r["formula"]["source"] for r in paragraphs[4]["runs"] if "formula" in r] == ["frac(a,", "undefinedfn(x)"],
          "오류 수식 단락")
    check(paragraphs[5]["runs"][1]["formula"]["source"].endswith("+ a_40"), "넓은 수식")
    text_ffc = [r for r in paragraphs[6]["runs"] if "\ufffc" in r["text"]]
    check(len(text_ffc) == 1 and "formula" not in text_ffc[0], "텍스트 run 안 U+FFFC")
    check({r["format"]["fontSize"] for r in paragraphs[7]["runs"]} == {40}, "큰 글자 단락")
    check(all(r["formula"]["layout"] is None for r in formulas), "결과 있는 수식 run")

    # 자기 검사가 실제로 거부하는지 — 수식 run 의 텍스트 · 판
    broken = json.loads(built.document_json)
    broken["pages"][0]["flow"]["paragraphs"][1]["runs"][1]["text"] = "x"
    try:
        self_check(broken, set())
        raise SelfCheckError("수식 run 의 텍스트 위반을 거부하지 않았다")
    except SelfCheckError as e:
        check("대체 문자" in str(e), str(e))
    try:
        finish("x", Ids(random.Random(1)), json.loads(built.document_json)["pages"], [], {})
        raise SelfCheckError("판 없는 수식 문서를 거부하지 않았다")
    except SelfCheckError as e:
        check("4.1" in str(e), str(e))


def run_formula_block_self_test(check) -> None:
    """4.1 블록 수식 문서 — 판 · 단락 배치 · 블록 수식 문단 형상 · 자기 검사의 I-PA4 거부. 오라클은 손으로 센 리터럴이다."""
    built = build_formula_block(346)
    check(build_formula_block(346).document_json == built.document_json, "블록 수식 문서: 같은 씨앗의 document.json 이 다르다")
    with zipfile.ZipFile(io.BytesIO(container_bytes(built))) as zf:
        check([i.filename for i in zf.infolist()] == ["mimetype", "document.json", "manifest.json"],
              f"블록 수식 문서 항목: {zf.namelist()}")
        check(json.loads(zf.read("manifest.json"))["formatVersion"] == "4.1", "블록 수식 문서 판")
        document = json.loads(zf.read("document.json"))
    paragraphs = document["pages"][0]["flow"]["paragraphs"]
    # 머리 1 + 설명 · 블록 10 + 채움 15 + 끝 블록 1 + 끝 단락 1 = 27
    check(len(paragraphs) == 27, f"블록 수식 문서 단락 수: {len(paragraphs)}")
    block_indices = [i for i, para in enumerate(paragraphs)
                     if any(r.get("formula", {}).get("display") == "BLOCK" for r in para["runs"])]
    check(block_indices == [2, 4, 6, 7, 9, 25], f"블록 수식 문단 자리: {block_indices}")
    for i in block_indices:
        para = paragraphs[i]
        check(len(para["runs"]) == 1, f"블록 수식 문단 {i} 의 run 수: {len(para['runs'])}")
        check(para["format"]["alignment"] == "CENTER" and para["format"]["firstLineIndent"] == 0,
              f"블록 수식 문단 {i} 서식: {para['format']}")
    first = paragraphs[2]["runs"][0]
    check(first == {"id": first["id"], "text": "\ufffc", "format": run_format(24),
                    "formula": {"source": "sum_(i=1)^n i = frac(n(n+1), 2)", "display": "BLOCK", "layout": None}},
          f"첫 블록 수식 run 형상: {first}")
    check(paragraphs[9]["runs"][0]["formula"]["source"].endswith("+ a_40"), "넓은 블록 수식")
    inline = [r for r in paragraphs[5]["runs"] if "formula" in r]
    check(len(inline) == 1 and inline[0]["formula"] == {"source": "frac(a, b)", "display": "INLINE", "layout": None},
          "인라인 대조 단락")
    formulas = [r for para in paragraphs for r in para["runs"] if "formula" in r]
    check(all(r["formula"]["layout"] is None for r in formulas), "결과 있는 수식 run")

    # 자기 검사가 블록 수식 단락에 다른 run 이 섞인 문서를 거부하는지
    broken = json.loads(built.document_json)
    broken["pages"][0]["flow"]["paragraphs"][2]["runs"].append(
        {"id": "00000000-0000-4000-8000-000000000000", "text": "a", "format": run_format(24)})
    try:
        self_check(broken, set())
        raise SelfCheckError("블록 수식 단락에 섞인 run 을 거부하지 않았다")
    except SelfCheckError as e:
        check("I-PA4" in str(e), str(e))


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description="측정 · 검증용 합성 .typen 생성기 (메모리 · 프레임 시간 · 수식)")
    parser.add_argument("--out", help="출력 디렉터리")
    parser.add_argument("--set", choices=["memory", "frame", "scale", "formula"], default="memory", help="문서 묶음 (기본 memory)")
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
