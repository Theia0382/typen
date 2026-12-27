//! 수식 조판과 결과 레코드 v1.
//!
//! [`typeset`] 이 수식 하나를 컴파일해 Frame 트리를 엔진과 무관한 [`Layout`] 으로 옮기고, 그것을 레코드 v1 바이트로
//! 직렬화한다. 레코드는 little-endian 이고 좌표 · 길이는 pt(아래가 +y)다. 최상위 항목의 원점은 수식의 왼쪽
//! baseline 점, 남은 그룹 안의 항목은 그 그룹의 좌표계 기준이다.
//!
//! ```text
//! magic "DNFR" · version u16 = 1 · status u8 (0 성공 / 1 소스 오류 / 2 엔진 패닉)
//! status 0: advance f64 · ascent f64 · descent f64 · item 수 u32 · item*
//!   item 태그 u8:
//!     1 글리프 묶음: font u8 · size f64 · paint · 글리프 수 u32 · (id u16 · x f64 · y f64)*
//!     2 도형: x f64 · y f64 · geometry · fill 있음 u8 (· paint) · fill rule u8 · stroke 있음 u8
//!             (· paint · 두께 f64 · cap u8 · join u8 · miter f64 · dash 수 u32 · dash f64* · phase f64)
//!     3 그룹: transform 6 × f64 (sx ky kx sy tx ty) · clip 있음 u8 (· geometry) · item 수 u32 · item*
//!   geometry: 태그 u8 — 1 선(dx dy) / 2 사각형(w h) / 3 곡선(명령 수 u32 · (op u8 · 점 f64 쌍*)*)
//!             op — 1 이동(점 1) · 2 직선(점 1) · 3 3차 베지어(점 3) · 4 닫기(점 0)
//!   paint: u8 0 기본(렌더 시점 글자 색) / 1 단색 + ARGB u32
//! status 1: 진단 수 u32 · (메시지 · 시작 u32 · 끝 u32)* — 사용자 소스의 UTF-16 반열린 구간, 소스 밖이면 둘 다 u32::MAX
//! status 2: 메시지
//! 문자열: 바이트 수 u32 · UTF-8
//! ```

use typst::WorldExt;
use typst::diag::SourceDiagnostic;
use typst::layout::{Frame, FrameItem, Transform};
use typst::text::TextItem;
use typst::visualize::{CurveItem, FillRule, FixedStroke, Geometry, LineCap, LineJoin, Paint};
use typst_layout::PagedDocument;

use crate::world::FormulaWorld;
use crate::wrap::{Display, MARKER_FILL, wrap};

pub const MAGIC: &[u8; 4] = b"DNFR";
pub const VERSION: u16 = 1;
pub const STATUS_OK: u8 = 0;
pub const STATUS_SOURCE_ERROR: u8 = 1;
pub const STATUS_ENGINE_PANIC: u8 = 2;

/// 조판 뒤 엔진 메모이제이션 캐시에서 이 회수만큼 쓰이지 않은 항목을 버린다 — 앱 수명 동안 캐시가 자라지 않게 한다.
const EVICT_MAX_AGE: usize = 10;

/// 조판 결과 — 엔진과 무관한 값.
#[derive(Clone, Debug, PartialEq)]
pub struct Layout {
    pub advance: f64,
    pub ascent: f64,
    pub descent: f64,
    pub items: Vec<Item>,
}

#[derive(Clone, Debug, PartialEq)]
pub enum Item {
    /// font 는 World 에 등록한 순번(0 수식 폰트 · 1 한글 본문 폰트). 글리프는 (ID, x, y) — 각 글리프의 원점.
    Glyphs { font: u8, size: f64, paint: PaintRec, glyphs: Vec<(u16, f64, f64)> },
    /// (x, y) 는 도형 원점 — 선 · 곡선의 점과 사각형의 왼쪽 위가 이 원점 기준이다.
    Shape { x: f64, y: f64, geometry: Geom, fill: Option<PaintRec>, fill_rule: u8, stroke: Option<StrokeRec> },
    /// transform 의 tx · ty 는 부모 좌표계에서의 그룹 위치를 합친 값이다.
    Group { transform: [f64; 6], clip: Option<Geom>, items: Vec<Item> },
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum PaintRec {
    /// 소스가 색을 정하지 않음 — 렌더 시점 글자 색.
    Default,
    /// 소스가 정한 단색(ARGB).
    Solid(u32),
}

#[derive(Clone, Debug, PartialEq)]
pub enum Geom {
    Line { dx: f64, dy: f64 },
    Rect { w: f64, h: f64 },
    Curve(Vec<CurveOp>),
}

#[derive(Clone, Debug, PartialEq)]
pub enum CurveOp {
    Move(f64, f64),
    Line(f64, f64),
    Cubic(f64, f64, f64, f64, f64, f64),
    Close,
}

#[derive(Clone, Debug, PartialEq)]
pub struct StrokeRec {
    pub paint: PaintRec,
    pub thickness: f64,
    pub cap: u8,
    pub join: u8,
    pub miter: f64,
    pub dash: Vec<f64>,
    pub phase: f64,
}

/// 소스 진단 — 메시지와 사용자 소스의 UTF-16 반열린 구간(소스 밖이면 `None`).
#[derive(Clone, Debug, PartialEq)]
pub struct Diagnostic {
    pub message: String,
    pub range: Option<(u32, u32)>,
}

/// 수식 하나를 조판해 레코드 v1 을 돌려준다. 패닉은 잡지 않는다 — 진입점이 잡는다.
pub fn typeset(world: &mut FormulaWorld, source: &str, display: Display, size_pt: f64) -> Vec<u8> {
    if !(size_pt.is_finite() && size_pt > 0.0) {
        return source_error_record(&[Diagnostic { message: format!("invalid font size: {size_pt}"), range: None }]);
    }
    let wrapped = wrap(source, display, size_pt);
    world.set_main(wrapped.document);
    let output = typst::compile::<PagedDocument>(&*world).output;
    let record = match output {
        Err(errors) => {
            let diagnostics: Vec<Diagnostic> = errors
                .iter()
                .map(|d| diagnostic(world, d, source, wrapped.source_start))
                .collect();
            source_error_record(&diagnostics)
        }
        Ok(document) => match layout_of(world, &document) {
            Ok(layout) => layout_record(&layout),
            Err(message) => source_error_record(&[Diagnostic { message, range: None }]),
        },
    };
    comemo::evict(EVICT_MAX_AGE);
    record
}

fn diagnostic(world: &FormulaWorld, d: &SourceDiagnostic, source: &str, source_start: usize) -> Diagnostic {
    let range = world.range(d.span).and_then(|r| {
        let end_of_source = source_start + source.len();
        if r.start < source_start || r.end > end_of_source || r.start > r.end {
            return None;
        }
        Some((utf16_offset(source, r.start - source_start), utf16_offset(source, r.end - source_start)))
    });
    Diagnostic { message: d.message.to_string(), range }
}

/// UTF-8 바이트 위치를 UTF-16 위치로 — 글자 중간이면 그 글자의 시작으로 내린다.
fn utf16_offset(source: &str, byte: usize) -> u32 {
    let mut b = byte.min(source.len());
    while !source.is_char_boundary(b) {
        b -= 1;
    }
    source[..b].encode_utf16().count() as u32
}

/// 페이지 하나 · box 그룹 하나만 있는 문서에서 조판 결과를 꺼낸다.
pub fn layout_of(world: &FormulaWorld, document: &PagedDocument) -> Result<Layout, String> {
    let outside = || "unsupported content in formula: content outside the formula".to_string();
    let [page] = document.pages() else { return Err(outside()) };
    let mut drawn = page.frame.items().filter(|(_, item)| !matches!(item, FrameItem::Tag(_)));
    let (Some((_, FrameItem::Group(group))), None) = (drawn.next(), drawn.next()) else { return Err(outside()) };
    if group.transform != Transform::identity() || group.clip.is_some() {
        return Err(outside());
    }
    let frame = &group.frame;
    let baseline = frame.baseline().to_pt();
    Ok(Layout {
        advance: frame.width().to_pt(),
        ascent: baseline,
        descent: frame.height().to_pt() - baseline,
        items: collect(world, frame, 0.0, -baseline)?,
    })
}

/// 프레임 항목을 (ox, oy) 만큼 옮겨 모은다. 항등 변환 · clip 없는 그룹은 펼친다.
fn collect(world: &FormulaWorld, frame: &Frame, ox: f64, oy: f64) -> Result<Vec<Item>, String> {
    let mut items = Vec::new();
    for (pos, item) in frame.items() {
        let x = ox + pos.x.to_pt();
        let y = oy + pos.y.to_pt();
        match item {
            FrameItem::Group(group) => {
                if group.transform == Transform::identity() && group.clip.is_none() {
                    items.extend(collect(world, &group.frame, x, y)?);
                } else {
                    let t = group.transform;
                    items.push(Item::Group {
                        transform: [t.sx.get(), t.ky.get(), t.kx.get(), t.sy.get(), t.tx.to_pt() + x, t.ty.to_pt() + y],
                        clip: group.clip.as_ref().map(curve_geom),
                        items: collect(world, &group.frame, 0.0, 0.0)?,
                    });
                }
            }
            FrameItem::Text(text) => items.push(glyph_item(world, text, x, y)?),
            FrameItem::Shape(shape, _) => items.push(Item::Shape {
                x,
                y,
                geometry: match &shape.geometry {
                    Geometry::Line(p) => Geom::Line { dx: p.x.to_pt(), dy: p.y.to_pt() },
                    Geometry::Rect(size) => Geom::Rect { w: size.x.to_pt(), h: size.y.to_pt() },
                    Geometry::Curve(curve) => curve_geom(curve),
                },
                fill: shape.fill.as_ref().map(paint_rec).transpose()?,
                fill_rule: match shape.fill_rule {
                    FillRule::NonZero => 0,
                    FillRule::EvenOdd => 1,
                },
                stroke: shape.stroke.as_ref().map(stroke_rec).transpose()?,
            }),
            FrameItem::Image(..) => return Err("unsupported content in formula: image".to_string()),
            FrameItem::Link(..) | FrameItem::Tag(_) => {}
        }
    }
    Ok(items)
}

fn glyph_item(world: &FormulaWorld, text: &TextItem, x: f64, y: f64) -> Result<Item, String> {
    if text.stroke.is_some() {
        return Err("unsupported content in formula: text stroke".to_string());
    }
    let font = world
        .font_slot(text.font.font())
        .ok_or_else(|| "unsupported content in formula: unregistered font".to_string())?;
    let size = text.size.to_pt();
    let ems: Vec<(u16, f64, f64, f64, f64)> = text
        .glyphs
        .iter()
        .map(|g| (g.id, g.x_advance.get(), g.y_advance.get(), g.x_offset.get(), g.y_offset.get()))
        .collect();
    Ok(Item::Glyphs { font, size, paint: paint_rec(&text.fill)?, glyphs: glyph_origins(x, y, size, &ems) })
}

/// 글리프 묶음 안 각 글리프의 원점(pt). 입력은 (ID, x_advance, y_advance, x_offset, y_offset) — Em 이고
/// y 쪽은 위가 + 다. 출력 y 는 아래가 + 다.
pub fn glyph_origins(x: f64, y: f64, size: f64, glyphs: &[(u16, f64, f64, f64, f64)]) -> Vec<(u16, f64, f64)> {
    let (mut cx, mut cy) = (0.0, 0.0);
    glyphs
        .iter()
        .map(|&(id, x_advance, y_advance, x_offset, y_offset)| {
            let origin = (id, x + (cx + x_offset) * size, y - (cy + y_offset) * size);
            cx += x_advance;
            cy += y_advance;
            origin
        })
        .collect()
}

fn curve_geom(curve: &typst::visualize::Curve) -> Geom {
    Geom::Curve(
        curve
            .0
            .iter()
            .map(|op| match op {
                CurveItem::Move(p) => CurveOp::Move(p.x.to_pt(), p.y.to_pt()),
                CurveItem::Line(p) => CurveOp::Line(p.x.to_pt(), p.y.to_pt()),
                CurveItem::Cubic(a, b, c) => {
                    CurveOp::Cubic(a.x.to_pt(), a.y.to_pt(), b.x.to_pt(), b.y.to_pt(), c.x.to_pt(), c.y.to_pt())
                }
                CurveItem::Close => CurveOp::Close,
            })
            .collect(),
    )
}

/// 칠 판정 — 표지 색이면 기본, 그 밖의 단색은 ARGB, 단색이 아니면 지원하지 않음.
pub fn paint_rec(paint: &Paint) -> Result<PaintRec, String> {
    match paint {
        Paint::Solid(color) => {
            let rgb = color.to_rgb();
            let byte = |v: f32| (v * 255.0).round().clamp(0.0, 255.0) as u8;
            let (r, g, b, a) = (byte(rgb.red), byte(rgb.green), byte(rgb.blue), byte(rgb.alpha));
            if [r, g, b] == MARKER_FILL && a == 255 {
                Ok(PaintRec::Default)
            } else {
                Ok(PaintRec::Solid(u32::from_be_bytes([a, r, g, b])))
            }
        }
        Paint::Gradient(_) | Paint::Tiling(_) => Err("unsupported paint: gradient or tiling".to_string()),
    }
}

fn stroke_rec(stroke: &FixedStroke) -> Result<StrokeRec, String> {
    let (dash, phase) = match &stroke.dash {
        Some(pattern) => (pattern.array.iter().map(|d| d.to_pt()).collect(), pattern.phase.to_pt()),
        None => (Vec::new(), 0.0),
    };
    Ok(StrokeRec {
        paint: paint_rec(&stroke.paint)?,
        thickness: stroke.thickness.to_pt(),
        cap: match stroke.cap {
            LineCap::Butt => 0,
            LineCap::Round => 1,
            LineCap::Square => 2,
        },
        join: match stroke.join {
            LineJoin::Miter => 0,
            LineJoin::Round => 1,
            LineJoin::Bevel => 2,
        },
        miter: stroke.miter_limit.get(),
        dash,
        phase,
    })
}

// ── 직렬화 ──────────────────────────────────────────────────────────────────────────────────────────

struct Writer(Vec<u8>);

impl Writer {
    fn new(status: u8) -> Self {
        let mut w = Writer(Vec::new());
        w.0.extend_from_slice(MAGIC);
        w.u16(VERSION);
        w.u8(status);
        w
    }
    fn u8(&mut self, v: u8) {
        self.0.push(v);
    }
    fn u16(&mut self, v: u16) {
        self.0.extend_from_slice(&v.to_le_bytes());
    }
    fn u32(&mut self, v: u32) {
        self.0.extend_from_slice(&v.to_le_bytes());
    }
    fn f64(&mut self, v: f64) {
        self.0.extend_from_slice(&v.to_le_bytes());
    }
    fn str(&mut self, s: &str) {
        self.u32(s.len() as u32);
        self.0.extend_from_slice(s.as_bytes());
    }
    fn paint(&mut self, p: PaintRec) {
        match p {
            PaintRec::Default => self.u8(0),
            PaintRec::Solid(argb) => {
                self.u8(1);
                self.u32(argb);
            }
        }
    }
    fn geom(&mut self, g: &Geom) {
        match g {
            Geom::Line { dx, dy } => {
                self.u8(1);
                self.f64(*dx);
                self.f64(*dy);
            }
            Geom::Rect { w, h } => {
                self.u8(2);
                self.f64(*w);
                self.f64(*h);
            }
            Geom::Curve(ops) => {
                self.u8(3);
                self.u32(ops.len() as u32);
                for op in ops {
                    match *op {
                        CurveOp::Move(x, y) => {
                            self.u8(1);
                            self.f64(x);
                            self.f64(y);
                        }
                        CurveOp::Line(x, y) => {
                            self.u8(2);
                            self.f64(x);
                            self.f64(y);
                        }
                        CurveOp::Cubic(x1, y1, x2, y2, x3, y3) => {
                            self.u8(3);
                            for v in [x1, y1, x2, y2, x3, y3] {
                                self.f64(v);
                            }
                        }
                        CurveOp::Close => self.u8(4),
                    }
                }
            }
        }
    }
    fn items(&mut self, items: &[Item]) {
        self.u32(items.len() as u32);
        for item in items {
            match item {
                Item::Glyphs { font, size, paint, glyphs } => {
                    self.u8(1);
                    self.u8(*font);
                    self.f64(*size);
                    self.paint(*paint);
                    self.u32(glyphs.len() as u32);
                    for &(id, x, y) in glyphs {
                        self.u16(id);
                        self.f64(x);
                        self.f64(y);
                    }
                }
                Item::Shape { x, y, geometry, fill, fill_rule, stroke } => {
                    self.u8(2);
                    self.f64(*x);
                    self.f64(*y);
                    self.geom(geometry);
                    match fill {
                        Some(p) => {
                            self.u8(1);
                            self.paint(*p);
                        }
                        None => self.u8(0),
                    }
                    self.u8(*fill_rule);
                    match stroke {
                        Some(s) => {
                            self.u8(1);
                            self.paint(s.paint);
                            self.f64(s.thickness);
                            self.u8(s.cap);
                            self.u8(s.join);
                            self.f64(s.miter);
                            self.u32(s.dash.len() as u32);
                            for d in &s.dash {
                                self.f64(*d);
                            }
                            self.f64(s.phase);
                        }
                        None => self.u8(0),
                    }
                }
                Item::Group { transform, clip, items } => {
                    self.u8(3);
                    for v in transform {
                        self.f64(*v);
                    }
                    match clip {
                        Some(g) => {
                            self.u8(1);
                            self.geom(g);
                        }
                        None => self.u8(0),
                    }
                    self.items(items);
                }
            }
        }
    }
}

/// 성공 레코드.
pub fn layout_record(layout: &Layout) -> Vec<u8> {
    let mut w = Writer::new(STATUS_OK);
    w.f64(layout.advance);
    w.f64(layout.ascent);
    w.f64(layout.descent);
    w.items(&layout.items);
    w.0
}

/// 소스 오류 레코드.
pub fn source_error_record(diagnostics: &[Diagnostic]) -> Vec<u8> {
    let mut w = Writer::new(STATUS_SOURCE_ERROR);
    w.u32(diagnostics.len() as u32);
    for d in diagnostics {
        w.str(&d.message);
        let (start, end) = d.range.unwrap_or((u32::MAX, u32::MAX));
        w.u32(start);
        w.u32(end);
    }
    w.0
}

/// 엔진 패닉 레코드.
pub fn panic_record(message: &str) -> Vec<u8> {
    let mut w = Writer::new(STATUS_ENGINE_PANIC);
    w.str(message);
    w.0
}

#[cfg(test)]
mod tests {
    use super::*;

    /// 앱 자산 폰트 — 앱이 World 에 넘기는 것과 같은 파일.
    fn world() -> FormulaWorld {
        let fonts = concat!(env!("CARGO_MANIFEST_DIR"), "/../../../../../core/typography/src/main/assets/fonts/");
        let math = std::fs::read(format!("{fonts}NewCMMath-Book.otf")).unwrap();
        let text = std::fs::read(format!("{fonts}NotoSansKR-Regular.otf")).unwrap();
        FormulaWorld::new(math, text).unwrap()
    }

    fn layout(source: &str, display: Display, size: f64) -> Result<Layout, String> {
        let mut w = world();
        let wrapped = wrap(source, display, size);
        w.set_main(wrapped.document);
        let document = typst::compile::<PagedDocument>(&w).output.map_err(|e| e[0].message.to_string())?;
        layout_of(&w, &document)
    }

    fn glyph_runs(items: &[Item]) -> Vec<(u8, f64, PaintRec, Vec<u16>)> {
        let mut out = Vec::new();
        for item in items {
            match item {
                Item::Glyphs { font, size, paint, glyphs } => {
                    out.push((*font, *size, *paint, glyphs.iter().map(|g| g.0).collect()))
                }
                Item::Group { items, .. } => out.extend(glyph_runs(items)),
                Item::Shape { .. } => {}
            }
        }
        out
    }

    // 오라클: NCM Math Book head.unitsPerEm = 1000, hmtx advance — 글리프 3570(𝑥, U+1D465) 572 ·
    // 5477(첨자 크기 2) 569, MATH ScriptPercentScaleDown = 70 · SpaceAfterScript = 56 · FractionRuleThickness = 48.

    #[test]
    fn single_glyph_advance_comes_from_hmtx() {
        let l = layout("x", Display::Inline, 11.0).unwrap();
        assert!((l.advance - 572.0 * 11.0 / 1000.0).abs() < 1e-9, "advance {}", l.advance);
        assert_eq!(glyph_runs(&l.items), vec![(0, 11.0, PaintRec::Default, vec![3570])]);
        let Item::Glyphs { glyphs, .. } = &l.items[0] else { panic!() };
        assert_eq!((glyphs[0].1, glyphs[0].2), (0.0, 0.0), "글리프 원점이 수식 원점(왼쪽 baseline)");
    }

    #[test]
    fn superscript_is_scaled_by_script_percent() {
        let l = layout("x^2", Display::Inline, 11.0).unwrap();
        let runs = glyph_runs(&l.items);
        assert_eq!(runs.len(), 2);
        assert!((runs[1].1 - 11.0 * 0.70).abs() < 1e-9);
        let expected = (572.0 * 11.0 + 569.0 * 7.7 + 56.0 * 11.0) / 1000.0;
        assert!((l.advance - expected).abs() < 1e-9, "advance {} vs {}", l.advance, expected);
        let Item::Glyphs { glyphs, .. } = &l.items[1] else { panic!() };
        assert!(glyphs[0].2 < 0.0, "첨자 원점은 baseline 위(음수 y)");
    }

    #[test]
    fn fraction_rule_thickness_comes_from_math_table() {
        let l = layout("frac(a, b)", Display::Inline, 11.0).unwrap();
        let rules: Vec<f64> = l
            .items
            .iter()
            .filter_map(|i| match i {
                Item::Shape { geometry: Geom::Line { .. }, stroke: Some(s), .. } => Some(s.thickness),
                _ => None,
            })
            .collect();
        assert_eq!(rules.len(), 1);
        assert!((rules[0] - 48.0 * 11.0 / 1000.0).abs() < 1e-9);
        assert!(l.descent > 0.0, "분모는 baseline 아래");
        let Some(Item::Shape { y, geometry: Geom::Line { dy, .. }, stroke: Some(stroke), .. }) =
            l.items.iter().find(|i| matches!(i, Item::Shape { .. }))
        else {
            panic!("분수선 도형이 없다")
        };
        // 분수선은 수식 축(AxisHeight 250) 높이 — 도형 원점이 baseline 원점 기준으로 옮겨졌다
        assert!((y - (-250.0 * 11.0 / 1000.0)).abs() < 1e-9, "분수선 y {y}");
        assert_eq!(*dy, 0.0);
        assert_eq!(stroke.paint, PaintRec::Default, "색을 정하지 않은 분수선은 렌더 시점 글자 색");
    }

    // 오라클: 글리프 경계 상자(CFF, `ttf-parser` `glyph_bounding_box`) — 3570(𝑥) (29, −11, 527, 442) ·
    // 3571(𝑦, U+1D466) (29, −205, 490, 442). 감싸기의 `bounds` 가장자리로 ascent 는 yMax, descent 는 −yMin 이다.

    #[test]
    fn ink_extents_come_from_glyph_bounding_boxes() {
        let x = layout("x", Display::Inline, 11.0).unwrap();
        assert!((x.ascent - 442.0 * 11.0 / 1000.0).abs() < 1e-9, "x ascent {}", x.ascent);
        assert!((x.descent - 11.0 * 11.0 / 1000.0).abs() < 1e-9, "x descent {}", x.descent);
        let y = layout("y", Display::Inline, 11.0).unwrap();
        assert!((y.ascent - 442.0 * 11.0 / 1000.0).abs() < 1e-9, "y ascent {}", y.ascent);
        assert!((y.descent - 205.0 * 11.0 / 1000.0).abs() < 1e-9, "y descent {}", y.descent);
    }

    #[test]
    fn kept_group_maps_its_items_to_where_the_flattened_group_puts_them() {
        // 같은 내용을 clip 없는 box(펼쳐짐)와 clip 있는 box(그룹으로 남음)로 감싼다 — 남은 그룹의 변환(tx · ty 에 그룹
        // 위치를 합친 것)으로 옮긴 글리프 원점은 펼친 쪽의 글리프 원점과 같아야 한다
        let flat = layout("a + #box[$x^2$]", Display::Inline, 11.0).unwrap();
        let kept = layout("a + #box(clip: true)[$x^2$]", Display::Inline, 11.0).unwrap();
        let flat_origins: Vec<(f64, f64)> = flat.items[2..]
            .iter()
            .flat_map(|i| match i {
                Item::Glyphs { glyphs, .. } => glyphs.iter().map(|g| (g.1, g.2)).collect::<Vec<_>>(),
                _ => panic!("펼친 쪽에 글리프 묶음이 아닌 항목 {i:?}"),
            })
            .collect();
        let Some(Item::Group { transform: [sx, ky, kx, sy, tx, ty], clip: Some(Geom::Curve(_)), items }) = kept.items.get(2)
        else {
            panic!("clip 그룹이 남지 않았다 {:?}", kept.items)
        };
        let kept_origins: Vec<(f64, f64)> = items
            .iter()
            .flat_map(|i| match i {
                Item::Glyphs { glyphs, .. } => glyphs.iter().map(|g| (g.1, g.2)).collect::<Vec<_>>(),
                _ => panic!("그룹 안에 글리프 묶음이 아닌 항목 {i:?}"),
            })
            .map(|(x, y)| (sx * x + kx * y + tx, ky * x + sy * y + ty))
            .collect();
        assert_eq!(flat_origins.len(), 2);
        assert!(flat_origins[1].1 < 0.0, "첨자가 baseline 위에 있어 y 합침이 드러난다");
        assert_eq!(kept_origins.len(), flat_origins.len());
        for (k, f) in kept_origins.iter().zip(&flat_origins) {
            assert!((k.0 - f.0).abs() < 1e-9 && (k.1 - f.1).abs() < 1e-9, "{k:?} vs {f:?}");
        }
    }

    #[test]
    fn block_display_keeps_fraction_at_full_size() {
        let inline = glyph_runs(&layout("frac(a, b)", Display::Inline, 11.0).unwrap().items);
        let block = glyph_runs(&layout("frac(a, b)", Display::Block, 11.0).unwrap().items);
        assert!((inline[0].1 - 7.7).abs() < 1e-9);
        assert!((block[0].1 - 11.0).abs() < 1e-9);
    }

    #[test]
    fn hangul_uses_the_text_font_slot() {
        let runs = glyph_runs(&layout("x \"한글\" y", Display::Inline, 11.0).unwrap().items);
        assert_eq!(runs.iter().map(|r| r.0).collect::<Vec<_>>(), vec![0, 1, 0]);
    }

    #[test]
    fn source_colors_are_kept_and_unset_colors_are_default() {
        let runs = glyph_runs(&layout("#text(fill: red)[$x$] + #text(fill: black)[$y$] + z", Display::Inline, 11.0).unwrap().items);
        let paints: Vec<PaintRec> = runs.iter().map(|r| r.2).collect();
        // typst red = #ff4136, black = #000000
        assert_eq!(paints[0], PaintRec::Solid(0xFFFF4136));
        assert!(paints.contains(&PaintRec::Solid(0xFF000000)));
        assert_eq!(*paints.last().unwrap(), PaintRec::Default);

        // `#` 코드 도형 함수가 색을 정하지 않으면 typst 기본 선(검정)을 받아 표지 색이 되지 않는다
        let l = layout("x + #line(length: 5pt)", Display::Inline, 11.0).unwrap();
        let strokes: Vec<PaintRec> = l
            .items
            .iter()
            .filter_map(|i| match i {
                Item::Shape { stroke: Some(s), .. } => Some(s.paint),
                _ => None,
            })
            .collect();
        assert_eq!(strokes, vec![PaintRec::Solid(0xFF000000)]);
    }

    #[test]
    fn unsupported_content_fails() {
        assert_eq!(
            layout("#text(fill: gradient.linear(red, blue))[$x$]", Display::Inline, 11.0).unwrap_err(),
            "unsupported paint: gradient or tiling"
        );
        assert_eq!(
            layout("#text(stroke: red)[$x$]", Display::Inline, 11.0).unwrap_err(),
            "unsupported content in formula: text stroke"
        );
        assert_eq!(
            layout(
                "#image(bytes(\"<svg xmlns=\\\"http://www.w3.org/2000/svg\\\" width=\\\"10\\\" height=\\\"10\\\"/>\"))",
                Display::Inline,
                11.0
            )
            .unwrap_err(),
            "unsupported content in formula: image"
        );
        assert_eq!(
            layout("x$) #box($y", Display::Inline, 11.0).unwrap_err(),
            "unsupported content in formula: content outside the formula"
        );
    }

    #[test]
    fn rotated_group_keeps_its_position_in_the_transform() {
        let l = layout("a + #rotate(90deg, reflow: true)[$x$]", Display::Inline, 11.0).unwrap();
        let group = l.items.iter().find_map(|i| match i {
            Item::Group { transform, .. } => Some(*transform),
            _ => None,
        });
        let t = group.expect("회전 그룹이 남는다");
        assert!(t[0].abs() < 1e-9 && (t[1] - 1.0).abs() < 1e-9, "90도 회전 선형 부분 {t:?}");
        assert!(t[4] > 572.0 * 11.0 / 1000.0, "그룹 위치(a 뒤)가 tx 에 합쳐진다 {t:?}");
    }

    #[test]
    fn glyph_origins_accumulate_advances_with_y_up_offsets() {
        // 크기 10pt, 글리프 셋: (x_adv, y_adv, x_off, y_off) em
        let origins = glyph_origins(1.0, 2.0, 10.0, &[(7, 0.5, 0.0, 0.0, 0.0), (8, 0.25, 0.1, 0.0, 0.2), (9, 0.0, 0.0, 0.05, 0.0)]);
        assert_eq!(origins[0], (7, 1.0, 2.0));
        assert!((origins[1].1 - 6.0).abs() < 1e-12 && (origins[1].2 - 0.0).abs() < 1e-12, "{:?}", origins[1]);
        assert!((origins[2].1 - 9.0).abs() < 1e-12 && (origins[2].2 - 1.0).abs() < 1e-12, "{:?}", origins[2]);
    }

    #[test]
    fn diagnostics_point_into_the_user_source() {
        let mut w = world();
        let record = typeset(&mut w, "frac(a,", Display::Inline, 11.0);
        assert_eq!(record[6], STATUS_SOURCE_ERROR);
        let count = u32::from_le_bytes(record[7..11].try_into().unwrap());
        assert!(count >= 1);
        let len = u32::from_le_bytes(record[11..15].try_into().unwrap()) as usize;
        let start = u32::from_le_bytes(record[15 + len..19 + len].try_into().unwrap());
        let end = u32::from_le_bytes(record[19 + len..23 + len].try_into().unwrap());
        assert!(start <= end && end <= 7, "{start}..{end}");
    }

    #[test]
    fn sandbox_blocks_files_and_dates() {
        let mut w = world();
        for source in ["#read(\"/etc/passwd\")", "#image(\"a.png\")", "#{ import \"@preview/foo:0.1.0\": * }", "#datetime.today()"] {
            assert_eq!(typeset(&mut w, source, Display::Inline, 11.0)[6], STATUS_SOURCE_ERROR, "{source}");
        }
    }

    #[test]
    fn utf16_offsets_count_surrogate_pairs() {
        assert_eq!(utf16_offset("𝑥a", 4), 2);
        assert_eq!(utf16_offset("한a", 3), 1);
        assert_eq!(utf16_offset("한a", 1), 0);
    }

    #[test]
    fn fixed_bytes_of_small_records() {
        let layout = Layout {
            advance: 1.0,
            ascent: 0.5,
            descent: 0.25,
            items: vec![Item::Glyphs { font: 1, size: 2.0, paint: PaintRec::Solid(0xFF102030), glyphs: vec![(3, 0.0, -1.0)] }],
        };
        let mut expected = vec![b'D', b'N', b'F', b'R', 1, 0, 0];
        for v in [1.0f64, 0.5, 0.25] {
            expected.extend_from_slice(&v.to_le_bytes());
        }
        expected.extend_from_slice(&[1, 0, 0, 0, 1, 1]);
        expected.extend_from_slice(&2.0f64.to_le_bytes());
        expected.extend_from_slice(&[1, 0x30, 0x20, 0x10, 0xFF, 1, 0, 0, 0, 3, 0]);
        expected.extend_from_slice(&0.0f64.to_le_bytes());
        expected.extend_from_slice(&(-1.0f64).to_le_bytes());
        assert_eq!(layout_record(&layout), expected);

        assert_eq!(
            source_error_record(&[Diagnostic { message: "e".into(), range: None }]),
            vec![b'D', b'N', b'F', b'R', 1, 0, 1, 1, 0, 0, 0, 1, 0, 0, 0, b'e', 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF]
        );
        assert_eq!(panic_record("p"), vec![b'D', b'N', b'F', b'R', 1, 0, 2, 1, 0, 0, 0, b'p']);
    }

    #[test]
    fn fixed_bytes_of_shape_and_group_records() {
        let layout = Layout {
            advance: 0.0,
            ascent: 0.0,
            descent: 0.0,
            items: vec![
                Item::Shape {
                    x: 1.0,
                    y: -2.0,
                    geometry: Geom::Line { dx: 3.0, dy: 0.0 },
                    fill: None,
                    fill_rule: 0,
                    stroke: Some(StrokeRec {
                        paint: PaintRec::Default,
                        thickness: 0.5,
                        cap: 1,
                        join: 2,
                        miter: 4.0,
                        dash: vec![1.0, 2.0],
                        phase: 0.5,
                    }),
                },
                Item::Group {
                    transform: [1.0, 0.0, 0.0, 1.0, 2.0, 3.0],
                    clip: Some(Geom::Curve(vec![
                        CurveOp::Move(0.0, 0.0),
                        CurveOp::Line(1.0, 0.0),
                        CurveOp::Cubic(1.0, 1.0, 0.5, 1.0, 0.0, 1.0),
                        CurveOp::Close,
                    ])),
                    items: vec![Item::Shape {
                        x: 0.0,
                        y: 0.0,
                        geometry: Geom::Rect { w: 1.0, h: 2.0 },
                        fill: Some(PaintRec::Solid(0xFF102030)),
                        fill_rule: 1,
                        stroke: None,
                    }],
                },
            ],
        };
        let f = |v: f64| v.to_le_bytes().to_vec();
        let mut e = vec![b'D', b'N', b'F', b'R', 1, 0, 0];
        for v in [0.0, 0.0, 0.0] {
            e.extend(f(v));
        }
        e.extend([2, 0, 0, 0]); // 최상위 항목 2 개
        // 도형: 태그 · 원점 · 선 geometry · 채움 없음 · 채움 규칙 · 선(칠 기본 · 두께 · cap · join · miter · dash 2 개 · phase)
        e.push(2);
        e.extend(f(1.0));
        e.extend(f(-2.0));
        e.push(1);
        e.extend(f(3.0));
        e.extend(f(0.0));
        e.extend([0, 0, 1, 0]);
        e.extend(f(0.5));
        e.extend([1, 2]);
        e.extend(f(4.0));
        e.extend([2, 0, 0, 0]);
        e.extend(f(1.0));
        e.extend(f(2.0));
        e.extend(f(0.5));
        // 그룹: 태그 · 변환 6 값 · clip 있음 · 곡선(명령 4 개) · 자식 1 개
        e.push(3);
        for v in [1.0, 0.0, 0.0, 1.0, 2.0, 3.0] {
            e.extend(f(v));
        }
        e.extend([1, 3, 4, 0, 0, 0]);
        e.push(1);
        e.extend(f(0.0));
        e.extend(f(0.0));
        e.push(2);
        e.extend(f(1.0));
        e.extend(f(0.0));
        e.push(3);
        for v in [1.0, 1.0, 0.5, 1.0, 0.0, 1.0] {
            e.extend(f(v));
        }
        e.push(4);
        e.extend([1, 0, 0, 0]);
        // 자식 도형: 사각형 · 채움 단색 ARGB(LE) · 채움 규칙 짝홀 · 선 없음
        e.push(2);
        e.extend(f(0.0));
        e.extend(f(0.0));
        e.push(2);
        e.extend(f(1.0));
        e.extend(f(2.0));
        e.extend([1, 1, 0x30, 0x20, 0x10, 0xFF, 1, 0]);
        assert_eq!(layout_record(&layout), e);
    }

    #[test]
    fn same_request_gives_the_same_layout_in_a_fresh_world() {
        let a = layout("sum_(i=1)^n i", Display::Block, 11.0).unwrap();
        let b = layout("sum_(i=1)^n i", Display::Block, 11.0).unwrap();
        assert_eq!(a, b);
    }
}
