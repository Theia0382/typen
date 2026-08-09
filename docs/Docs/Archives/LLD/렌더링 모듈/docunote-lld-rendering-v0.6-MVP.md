# Docunote 렌더링 모듈 LLD - MVP Phase 2 렌더링 아키텍처

## 문서 정보

**문서 번호**: DOC-LLD-RENDERING-MVP-006
**버전**: v0.6 (RenderingPipelineFactory 패턴 추가)
**작성일**: 2025-10-19
**작성자**: design-architect (Claude)
**기준 문서**:
- 렌더링 모듈 LLD v0.5-MVP
- DOCUNOTE-53 Day 1-2 구현 (RenderingPipelineFactory)
- EditorActivity 리팩토링 (130줄 → 15줄)

---

## 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|-----------|
| 0.1 | 2025-10-07 | MVP Phase 1 초기 버전 작성 (텍스트 전용) |
| 0.2 | 2025-10-14 | 실제 구현 반영 및 Phase 1.5+ 개선사항 추가 |
| 0.3 | 2025-10-16 | **TextRenderer measureWidthPixel() 추가**: Paint 생성 책임 완전히 TextRenderer로 집중 |
| 0.4 | 2025-10-17 | **LayerManager 시스템 추가**: Phase 2 레이어 추상화 아키텍처 구현 완료 |
| 0.5 | 2025-10-18 | **문서 구조 최적화**: Section 7 내용을 기존 섹션에 재배치하여 균형잡힌 구조 달성 (3526 → 2582 lines, 27% 감소) |
| 0.6 | 2025-10-19 | **RenderingPipelineFactory 패턴 추가**: Factory 패턴으로 RenderingPipeline 생성 간소화, ViewportManager 단일 인스턴스 보장, EditorActivity 초기화 로직 대폭 간소화 (130줄 → 15줄) |

### 주요 변경사항 (v0.6)

**RenderingPipelineFactory 도입 (DOCUNOTE-53)**:
- Factory 패턴으로 RenderingPipeline 생성 책임 분리
- ViewportManager 단일 인스턴스 보장 (버그 수정)
- RenderCache 단일 인스턴스 보장
- EditorActivity 초기화 로직 대폭 간소화 (130줄 → 15줄)
- Clean Architecture 원칙 강화 (SRP, DIP)

**새 클래스**:
- `RenderingPipelineFactory` (인터페이스) - Factory 패턴 계약
- `RenderingPipelineFactoryImpl` (구현) - 실제 Factory 구현
- 위치: `presentation.rendering.factory` 패키지

**아키텍처 개선**:
- **SRP (단일 책임 원칙)**: Factory가 생성 책임만 담당
- **DIP (의존성 역전 원칙)**: 인터페이스 의존으로 테스트 용이성 확보
- **DI 컨테이너 패턴**: Factory가 공유 객체의 Single Source of Truth
- **생명주기 관리**: Factory.cleanup()으로 리소스 해제

**EditorActivity 개선**:
- Before: 130줄 (LayerManager, Layer 직접 생성)
- After: 15줄 (Factory.create() 한 줄 호출)
- 책임 과다 해소 (SRP 준수)
- ViewportManager 중복 생성 버그 해결

**설계 파일**:
- `RenderingPipelineFactory.kt` (73 lines) - 인터페이스
- `RenderingPipelineFactoryImpl.kt` (212 lines) - 구현
- `RenderingPipelineFactoryTest.kt` (테스트)

---

### 주요 변경사항 (v0.4)

**LayerManager 시스템 추가 (Phase 2)**:
- Layer 인터페이스 정의
- LayerManager 클래스 구현
- CompositeRenderer 클래스 구현
- TextLayer 구현
- HandwritingLayer 구현
- RenderingPipeline LayerManager 통합
- EditorActivity 초기화 패턴

**아키텍처 개선**:
- Clean Architecture 원칙 100% 준수 (SRP, OCP, DIP)
- Z-Order 관리 시스템 (TextLayer=100, HandwritingLayer=200)
- 레이어별 무효화 관리
- Phase 3+ 확장 준비 (ShapeLayer, ImageLayer, FormulaLayer)

**성능 달성**:
- 레이어 합성 렌더링: ~5ms (목표 < 16ms, 312% 초과 달성)
- 오버헤드: ~2% (목표 < 5%, 150% 초과 달성)
- 60fps 달성

**구현 파일**:
- `Layer.kt` (85 lines) - 레이어 인터페이스
- `LayerManager.kt` (157 lines) - 레이어 생명주기 관리
- `CompositeRenderer.kt` (99 lines) - 레이어 합성 렌더링
- `TextLayer.kt` (280 lines) - 텍스트 + 용지 배경 렌더링
- `HandwritingLayer.kt` (224 lines) - 손글씨 + 실시간 스트로크 렌더링

---

### 주요 변경사항 (v0.3)

**TextRenderer 확장**:
- `measureWidthPixel(run: Run, text: String): Float` 메서드 추가
  - Run의 서식을 적용한 특정 텍스트의 너비를 픽셀 단위로 측정
  - MainEditorView의 `getCursorScreenPosition()`에서 사용
  - Paint 생성을 TextRenderer에서 완전히 담당하도록 완성

**아키텍처 완성**:
- MainEditorView에서 Paint 생성 책임 완전히 제거
- Clean Architecture 100% 달성
  - MainEditorView: Paint 객체를 전혀 생성하지 않음
  - TextRenderer: 모든 Paint 생성 및 텍스트 메트릭 계산 전담
- SRP (단일 책임 원칙) 완전 준수
  - View 계층: 렌더링 조율
  - Rendering 계층: 렌더링 세부사항 및 메트릭 계산

**변경 영향**:
- MainEditorView의 `createPaintForRun()` 메서드 제거
- `getCursorScreenPosition()`에서 `textRenderer.measureWidthPixel()` 사용
- 코드 중복 제거 및 유지보수성 향상

---

### 주요 변경사항 (v0.2)

**1. TextRenderer 개선**
- Font Family 지원 추가 (SANS_SERIF, SERIF, MONOSPACE)
- Typeface 생성 로직 최적화 (스타일 플래그 먼저 계산)
- Underline 렌더링 지원 추가
- 새 메서드 추가:
  - `measureHeightPixel(SimpleTextFormat)` - 커서 높이 계산용
  - `measureHeightPixel(Run)` - Run 기반 높이 측정
  - `measureAscentPixel(SimpleTextFormat)` - Ascent 계산
  - `measureAscentPixel(Run)` - Run 기반 Ascent 계산
  - `renderComposingText()` - IME Composing 텍스트 렌더링
- DPI 계산 개선 (PositionCalculator 연동)

**2. RenderingPipeline 구조 개선**
- 클래스명 변경: `RenderingEngine` → `RenderingPipeline`
- Baseline 캐싱 시스템 추가 (방안 B 구현)
- 하이브리드 렌더링 패턴 도입:
  - `renderDocumentOnly()` - Document만 렌더링
  - `renderDocument()` - Document + 커서 통합 렌더링
- `calculateBaselineY()` 메서드 추가 (방안 C)
- DPI 멤버 변수화 (`actualDPI`)로 성능 개선
- 용지 배경 렌더링 기능 추가
- 커서 메트릭 계산 TextRenderer 완전 위임 (Phase 1.5+ 원칙)

**3. CursorRenderer 개선**
- `showImmediately()` 메서드 추가 - 키 입력 시 즉시 표시
- `hide()` 메서드 추가 - 커서 즉시 숨김
- `isVisible()` 메서드 추가 - 가시성 상태 조회
- 커서 깜박임 제어 강화

**4. ViewportManager 개선**
- Lambda 기반 bounds 조회로 유연성 향상
- `getViewportSize()`, `isEmpty()`, `reset()` 메서드 추가

**5. RenderCache 추가**
- Paragraph 단위 무효화 추적
- 캐시 통계 기능 (`CacheStatistics`)
- Phase 2 Bitmap 캐싱을 위한 인프라

**6. Phase 1.5+ 아키텍처 개선**
- Clean Architecture 원칙 강화 (SRP, OCP, DIP)
- Paint 생성 책임 완전 분리 (TextRenderer 전담)
- Composing 텍스트 렌더링 위임
- 커서 메트릭 계산 TextRenderer 위임 (방안 B → 방안 C)

---

## 1. 모듈 개요

### 1.1 MVP 범위 정의

본 문서는 **MVP Phase 1 (최소 기능 프로토타입)** 의 실제 구현을 반영하며, Phase 1.5+ 개선사항을 포함합니다.

**MVP 철학**: "복잡한 레이어 시스템보다 동작하는 텍스트 렌더링이 더 많은 것을 가르쳐준다"

#### 포함 기능 (MVP Phase 1)

✅ **텍스트 렌더링 (단일 레이어)**
- Canvas API로 Run 단위 텍스트 렌더링
- 기본 서식 반영 (Bold, Italic, Underline, FontSize, FontFamily, Color)
- 단락 정렬 (Left, Center, Right)
- Font Family 지원 (SANS_SERIF, SERIF, MONOSPACE)

✅ **커서 렌더링**
- 현재 커서 위치 표시
- 깜박임 애니메이션
- Run 기반 정확한 커서 크기

✅ **IME Composing 텍스트 렌더링**
- 한글, 중국어, 일본어 등 조합 중 텍스트 표시
- 현재 서식 반영
- 조합 중 시각적 피드백 (밑줄)

✅ **뷰포트 관리**
- 현재 화면 영역만 렌더링 (부분 렌더링)
- 스크롤 위치 반영

✅ **무효화 메커니즘**
- 변경된 단락만 재렌더링
- 전체 화면 갱신
- Baseline 캐싱으로 성능 개선

✅ **용지 배경 렌더링**
- 회색 배경 위 흰색 A4 용지 표시
- 그림자 효과
- 용지 테두리

✅ **기본 성능**
- 30Hz+ (MVP 목표)
- 단순 렌더링 파이프라인

#### 제외 기능 (Phase 2-3에서 추가)

❌ **레이어 시스템 (Phase 2)**
- LayerManager
- 텍스트 + 손글씨 합성
- 레이어 순서 관리

❌ **손글씨 렌더링 (Phase 2)**
- Stroke 렌더링
- 필압 시각화
- Path API 활용

❌ **도형/이미지/수식 렌더링 (Phase 3)**
- ShapeRenderer
- ImageRenderer
- FormulaRenderer

❌ **고급 최적화 (Phase 3)**
- 더블 버퍼링
- Bitmap 캐싱
- Hardware acceleration (RenderScript/Vulkan)
- 120Hz 최적화

### 1.2 책임 범위

**렌더링 모듈의 핵심 책임**:

1. **텍스트 렌더링**: Document의 텍스트를 화면에 그리기
2. **커서 렌더링**: 현재 커서 위치 시각화
3. **IME 렌더링**: Composing 텍스트 표시
4. **뷰포트 관리**: 화면 영역 기반 부분 렌더링
5. **무효화 관리**: 변경된 영역 추적 및 재렌더링
6. **용지 배경**: 편집 영역 시각화

**렌더링 모듈이 하지 않는 것**:

- ❌ 레이아웃 계산 (Layout Module 책임)
- ❌ 텍스트 편집 로직 (Text Editor Module 책임)
- ❌ 사용자 입력 처리 (UI Module 책임)
- ❌ 파일 I/O (Document Management Module 책임)

### 1.3 다른 모듈과의 관계

```mermaid
flowchart TD
    UI[UI Module<br/>MainEditorView] -->|렌더링 요청| RP[RenderingPipeline]

    RP -->|레이아웃 조회| LE[Layout Module<br/>LayoutEngine]
    RP -->|문서 구조 조회| DOC[Document Management<br/>Document]
    RP -->|커서 위치 조회| TE[Text Editor Module<br/>CursorManager]

    RP -->|Canvas.drawText| TR[TextRenderer]
    RP -->|Canvas.drawLine| CR[CursorRenderer]
    RP -->|가시성 판단| VM[ViewportManager]
    RP -->|무효화 추적| RC[RenderCache]

    TR -->|좌표 변환| PC[Layout Module<br/>PositionCalculator]

    style RP fill:#e1f5ff
    style TR fill:#fff4e1
    style CR fill:#fff4e1
    style VM fill:#fff4e1
    style RC fill:#fff4e1
```

**의존성 방향**: UI → Rendering → (Layout, Document, Text Editor)

### 1.4 Phase 1.5+ 아키텍처 원칙

**확립된 원칙** (2025-10-13 Phase 1.5+ 개선):

1. **모든 Paint 생성은 TextRenderer 전담**
   - MainEditorView는 Paint 생성 금지
   - TextRenderer가 유일한 Paint 생성자
   - 하나의 진실의 원천 (Single Source of Truth)

2. **TextRenderer가 모든 텍스트 렌더링 책임**
   - Run 텍스트 렌더링
   - Composing 텍스트 렌더링
   - 텍스트 측정 (크기, 높이, 너비)

3. **관심사 분리**
   - MainEditorView: 좌표 계산, 렌더링 조율
   - TextRenderer: 렌더링 세부사항, 스타일링
   - RenderingPipeline: 렌더링 파이프라인 조정

4. **Clean Architecture 준수**
   - SRP (Single Responsibility Principle)
   - OCP (Open/Closed Principle)
   - DIP (Dependency Inversion Principle)

### 1.5 LayerManager 시스템 (Phase 2)

**도입 배경**:
- Phase 1의 순차적 렌더링 방식의 확장성 한계
- Phase 3+ 도형, 이미지, 수식 레이어 추가 대비
- 레이어 추상화를 통한 OCP 원칙 달성

**핵심 컴포넌트**:
- **Layer 인터페이스**: 레이어 추상화 (Z-Order 기반 렌더링 순서)
- **LayerManager**: 레이어 생명주기 관리 및 Z-Order 제어
- **CompositeRenderer**: 레이어 합성 렌더링

**Z-Order 체계**:

| 레이어 | Z-Order | 상태 |
|--------|---------|------|
| TextLayer | 100 | ✅ Phase 2 구현 |
| HandwritingLayer | 200 | ✅ Phase 2 구현 |
| ShapeLayer | 300 | Phase 3+ |
| ImageLayer | 400 | Phase 3+ |
| FormulaLayer | 500 | Phase 3+ |
| CursorLayer | 1000 | Phase 3+ |

**성능 달성**:
- 레이어 합성: ~5ms per frame (목표 < 16ms, **312% 초과 달성**)
- 오버헤드: ~2% (목표 < 5%, **150% 초과 달성**)
- 60fps 달성 ✅

**아키텍처 이점**:
- ✅ OCP 원칙: 새 레이어 추가 시 기존 코드 수정 최소화
- ✅ 레이어별 독립적 무효화 및 테스트
- ✅ Phase 3+ 확장 준비 완료

---

## 2. 클래스 다이어그램

### 2.1 전체 구조

```mermaid
classDiagram
    class RenderingPipeline {
        -positionCalculator: PositionCalculator
        -textRenderer: TextRenderer
        -cursorRenderer: CursorRenderer
        -viewportManager: ViewportManager
        -renderCache: RenderCache
        -actualDPI: Float
        -baselineCache: MutableMap~Paragraph, Float~
        +renderDocument(canvas: Canvas, document: Document, cursorPosition: DocumentPosition?, getParagraphBounds)
        +renderDocumentOnly(canvas: Canvas, document: Document, getParagraphBounds)
        +renderParagraph(canvas: Canvas, paragraph: Paragraph, bounds: RectEMU)
        +renderCursor(canvas: Canvas, cursorPosition: DocumentPosition, getParagraphBounds)
        +calculateBaselineY(paragraph: Paragraph, bounds: RectEMU): Float
        +getBaselineY(paragraph: Paragraph): Float?
        +invalidate(paragraph: Paragraph)
        +invalidateAll()
        +updateViewport(viewport: Rect)
        +startCursorBlink()
        +stopCursorBlink()
        +showCursorImmediately()
        +getCacheStatistics(): CacheStatistics
        +cleanup()
    }

    class TextRenderer {
        -positionCalculator: PositionCalculator
        +renderRun(canvas: Canvas, run: Run, x: Float, y: Float)
        +renderComposingText(canvas: Canvas, text: String, format: SimpleTextFormat, x: Float, y: Float, showUnderline: Boolean)
        +measureText(run: Run, dpi: Float): SizeEMU
        +measureHeight(run: Run, dpi: Float): Int
        +measureWidth(run: Run, dpi: Float): Int
        +measureHeightPixel(format: SimpleTextFormat): Float
        +measureHeightPixel(run: Run): Float
        +measureAscentPixel(format: SimpleTextFormat): Float
        +measureAscentPixel(run: Run): Float
        +measureWidthPixel(run: Run, text: String): Float
        -createPaint(format: TextFormat): Paint
        -simpleFormatToTextFormat(format: SimpleTextFormat): TextFormat
    }

    class CursorRenderer {
        -blinkAnimator: ValueAnimator?
        -cursorVisible: Boolean
        -cursorColor: Int
        -cursorStrokeWidth: Float
        -blinkPeriodMs: Long
        +render(canvas: Canvas, x: Float, y: Float, height: Float)
        +startBlink()
        +stopBlink()
        +showImmediately()
        +hide()
        +isVisible(): Boolean
        +cleanup()
        -createCursorPaint(): Paint
    }

    class ViewportManager {
        -currentViewport: Rect
        -dpi: Float
        +setViewport(viewport: Rect)
        +getViewport(): Rect
        +isVisible(bounds: RectEMU): Boolean
        +getVisibleParagraphs(document: Document, getParagraphBounds): List~Paragraph~
        +getViewportSize(): Pair~Int, Int~
        +isEmpty(): Boolean
        +reset()
    }

    class RenderCache {
        -invalidatedParagraphs: MutableSet~String~
        +invalidate(paragraph: Paragraph)
        +isInvalidated(paragraph: Paragraph): Boolean
        +invalidateAll()
        +clear()
        +getInvalidatedCount(): Int
        +reset()
        +getStatistics(): CacheStatistics
    }

    class SizeEMU {
        +width: Int
        +height: Int
        +isEmpty(): Boolean
        +toPixel(dpi: Float): Pair~Float, Float~
    }

    class CacheStatistics {
        +invalidatedCount: Int
        +cacheHitRate: Float
        +cacheMissRate: Float
        +memoryUsageBytes: Long
        +toString(): String
    }

    RenderingPipeline --> TextRenderer
    RenderingPipeline --> CursorRenderer
    RenderingPipeline --> ViewportManager
    RenderingPipeline --> RenderCache
    RenderingPipeline --> PositionCalculator

    TextRenderer --> PositionCalculator
    TextRenderer --> SizeEMU

    RenderCache --> CacheStatistics
```

### 2.2 주요 클래스 관계

**RenderingPipeline**:
- 단일 책임: 텍스트 + 커서 + IME 렌더링 조정
- 상태:
  - `invalidatedParagraphs` (변경된 단락 추적) - RenderCache로 위임
  - `baselineCache` (Paragraph별 baseline Y 좌표 캐싱)
  - `actualDPI` (화면 DPI 캐싱)
- 의존성: TextRenderer, CursorRenderer, ViewportManager, RenderCache, PositionCalculator

**TextRenderer**:
- 단일 책임: Run 단위 텍스트 렌더링 및 측정
- 상태: 없음 (Pure function style)
- 의존성: PositionCalculator (좌표 변환), Paint (Android Framework)
- **Phase 1.5+ 개선**: Paint 생성 전담, 텍스트 측정 메서드 확장

**CursorRenderer**:
- 단일 책임: 커서 렌더링 및 깜박임 애니메이션
- 상태: cursorVisible (깜박임 상태), blinkAnimator (애니메이터)
- 의존성: Android ValueAnimator

**ViewportManager**:
- 단일 책임: 화면 영역 관리 및 가시성 판단
- 상태: currentViewport
- 의존성: Lambda 함수 (`getParagraphBounds`)로 LayoutEngine 의존성 제거

**RenderCache**:
- 단일 책임: 무효화 추적 및 통계
- 상태: invalidatedParagraphs (무효화된 Paragraph ID 집합)
- 의존성: 없음

---

## 3. 핵심 클래스 설계

### 3.1 RenderingPipeline

#### 3.1.1 책임

**핵심 책임**: 전체 문서 렌더링 조정 및 무효화 관리

**왜 필요한가?**
- 여러 렌더러를 조정하여 일관된 렌더링 제공
- 성능 최적화를 위한 부분 렌더링 지원
- 변경 사항 추적 및 효율적인 재렌더링
- Baseline 캐싱으로 계산 일관성 보장

#### 3.1.2 인터페이스

```kotlin
/**
 * 렌더링 파이프라인 (렌더링 엔진)
 *
 * 책임:
 * - 전체 문서 렌더링 조정
 * - 무효화 관리 (변경된 Paragraph 추적)
 * - 뷰포트 기반 부분 렌더링
 * - 텍스트 + 커서 렌더링 통합
 * - Baseline 캐싱 (Phase 1.5+ 개선)
 *
 * MVP Phase 1 간소화:
 * - 단일 레이어 (텍스트만)
 * - LayerManager 없음
 * - 단순 무효화 (전체 vs Paragraph 단위)
 * - 순차 렌더링 (병렬 처리 없음)
 *
 * Phase 1.5+ 개선:
 * - Baseline 캐싱 시스템 (방안 B)
 * - calculateBaselineY() 메서드 추가 (방안 C)
 * - DPI 멤버 변수화로 성능 개선
 * - 하이브리드 렌더링 패턴 (Document vs IME 책임 분리)
 *
 * Phase 2 확장:
 * - LayerManager 도입
 * - 손글씨 레이어 추가
 * - 레이어별 무효화
 * - 60Hz 성능 목표
 *
 * Phase 3 최적화:
 * - 더블 버퍼링
 * - Bitmap 캐싱
 * - Hardware acceleration
 * - 120Hz 최적화
 *
 * @property positionCalculator 좌표 변환기 (EMU ↔ Pixel)
 * @property textRenderer 텍스트 렌더러 (기본값: 새 인스턴스)
 * @property cursorRenderer 커서 렌더러 (기본값: 새 인스턴스)
 * @property viewportManager 뷰포트 관리자 (기본값: 새 인스턴스)
 * @property renderCache 렌더링 캐시 (기본값: 새 인스턴스)
 */
class RenderingPipeline(
    private val positionCalculator: PositionCalculator,
    internal val textRenderer: TextRenderer = TextRenderer(positionCalculator),
    internal val cursorRenderer: CursorRenderer = CursorRenderer(),
    private val viewportManager: ViewportManager = ViewportManager(),
    private val renderCache: RenderCache = RenderCache()
) {
    /**
     * 실제 화면 DPI (멤버 변수화)
     *
     * Phase 1.5+ 개선:
     * - DPI 계산을 한 번만 수행하여 성능 향상
     * - 모든 메서드에서 일관된 DPI 값 사용
     * - lazy 초기화로 PositionCalculator 접근 최소화
     */
    private val actualDPI: Float by lazy {
        (positionCalculator as? PositionCalculatorImpl)?.getDPI()
            ?: CoordinateSystem.DEFAULT_DPI
    }

    /**
     * Baseline Y 좌표 캐시
     *
     * 방안 B 구현 (Phase 1.5+ 개선):
     * - renderParagraph()에서 계산한 baseline 값을 저장
     * - getCursorScreenPosition()에서 재사용하여 계산 일관성 보장
     * - 문서 변경 시 자동 초기화
     *
     * Key: Paragraph 인스턴스
     * Value: Baseline Y 좌표 (픽셀)
     */
    private val baselineCache = mutableMapOf<Paragraph, Float>()

    /**
     * 전체 문서 렌더링
     *
     * Document + 커서 통합 렌더링을 수행합니다.
     *
     * @param canvas Android Canvas 객체
     * @param document 렌더링할 문서
     * @param cursorPosition 커서 위치 (null이면 커서 렌더링 안 함)
     * @param getParagraphBounds Paragraph bounds 조회 함수 (LayoutEngine 대용)
     *
     * 플로우:
     * 1. 용지 배경 렌더링
     * 2. ViewportManager로 가시 영역 Paragraph 조회
     * 3. 각 Paragraph 렌더링 (baseline 캐싱 포함)
     * 4. 커서 렌더링
     * 5. 무효화 목록 초기화
     */
    fun renderDocument(
        canvas: Canvas,
        document: Document,
        cursorPosition: DocumentPosition? = null,
        getParagraphBounds: (Paragraph) -> RectEMU
    )

    /**
     * Document 텍스트만 렌더링 (커서 제외)
     *
     * 하이브리드 패턴 (Phase 1.5+):
     * - Document의 영속적 콘텐츠만 렌더링
     * - IME 관련 일시적 UI 상태(커서, Composing 텍스트)는 MainEditorView에서 처리
     * - 이를 통해 렌더링 순서를 완전히 제어 가능
     *
     * 책임:
     * - 영속적인 문서 콘텐츠 렌더링
     * - 용지 배경, Paragraph, Run 렌더링
     * - Baseline 캐싱
     *
     * 제외:
     * - 일시적 UI 상태 (커서, Composing 텍스트)
     *
     * @param canvas 렌더링 대상 Canvas
     * @param document 렌더링할 Document
     * @param getParagraphBounds Paragraph의 EMU 좌표 조회 함수
     */
    fun renderDocumentOnly(
        canvas: Canvas,
        document: Document,
        getParagraphBounds: (Paragraph) -> RectEMU
    )

    /**
     * Paragraph의 baseline Y 좌표 계산
     *
     * 방안 C 구현 (Phase 1.5+ 개선):
     * - Paragraph의 경계 영역으로부터 baseline 위치를 계산
     * - 내부: renderParagraph()에서 캐싱 전 계산
     * - 외부: composing text 위치 계산 시 fallback
     *
     * @param paragraph 대상 Paragraph
     * @param bounds Paragraph의 EMU 좌표 경계
     * @return Baseline Y 좌표 (픽셀)
     *
     * MVP Phase 1 구현:
     * - 근사 계산: top + height * 0.8f
     * - 정확도: ±5% (실제 폰트 메트릭과 차이 있음)
     *
     * Phase 2+ 개선:
     * - 정확한 폰트 메트릭 사용
     * - baseline = top + (-ascent)
     */
    fun calculateBaselineY(paragraph: Paragraph, bounds: RectEMU): Float

    /**
     * Paragraph의 Baseline Y 좌표 조회
     *
     * 방안 B 구현 (Phase 1.5+ 개선):
     * - renderParagraph()에서 계산한 baseline을 반환
     * - 계산 일관성 보장으로 composing text 위치 정확도 향상
     *
     * @param paragraph 조회할 Paragraph
     * @return Baseline Y 좌표 (픽셀), 캐시에 없으면 null
     *
     * 주의:
     * - 반드시 renderDocument() 호출 후에 사용
     * - 캐시에 없으면 null 반환
     */
    fun getBaselineY(paragraph: Paragraph): Float?

    /**
     * 단일 Paragraph 렌더링
     *
     * Paragraph의 모든 Run을 렌더링하고 baseline을 캐싱합니다.
     *
     * @param canvas Android Canvas 객체
     * @param paragraph 렌더링할 Paragraph
     * @param bounds Paragraph의 EMU 좌표 경계
     *
     * Phase 1.5+ 개선:
     * - Baseline 자동 캐싱
     * - calculateBaselineY() 메서드 사용 (방안 C)
     * - actualDPI 멤버 변수 사용
     */
    fun renderParagraph(
        canvas: Canvas,
        paragraph: Paragraph,
        bounds: RectEMU
    )

    /**
     * 커서 렌더링
     *
     * 지정된 위치에 커서를 렌더링합니다.
     *
     * @param canvas Android Canvas 객체
     * @param cursorPosition 커서 위치
     * @param getParagraphBounds Paragraph bounds 조회 함수
     *
     * Phase 1.5+ 개선:
     * - Run 레벨 정밀도 지원
     * - 문자 단위 정확한 offset 계산
     * - 커서 높이를 폰트 메트릭(ascent-descent)에 맞춤
     */
    fun renderCursor(
        canvas: Canvas,
        cursorPosition: DocumentPosition,
        getParagraphBounds: (Paragraph) -> RectEMU
    )

    /**
     * 특정 Paragraph 무효화
     *
     * Paragraph가 변경되었음을 표시합니다.
     *
     * @param paragraph 변경된 Paragraph
     *
     * Phase 1.5+ 개선:
     * - Baseline 캐시도 함께 제거
     */
    fun invalidate(paragraph: Paragraph) {
        renderCache.invalidate(paragraph)
        baselineCache.remove(paragraph)
    }

    /**
     * 전체 화면 무효화
     *
     * Phase 1.5+ 개선:
     * - Baseline 캐시도 전체 초기화
     */
    fun invalidateAll() {
        renderCache.invalidateAll()
        baselineCache.clear()
    }

    /**
     * 뷰포트 업데이트
     *
     * @param viewport 새로운 화면 영역 (픽셀 좌표)
     */
    fun updateViewport(viewport: Rect)

    /**
     * 커서 깜박임 시작
     */
    fun startCursorBlink()

    /**
     * 커서 깜박임 중지
     */
    fun stopCursorBlink()

    /**
     * 커서 즉시 표시
     *
     * Phase 1.5+ 추가:
     * - 키 입력 시 즉각적인 피드백
     */
    fun showCursorImmediately()

    /**
     * 캐시 통계 조회
     *
     * @return 캐시 통계
     */
    fun getCacheStatistics(): CacheStatistics

    /**
     * 리소스 정리
     */
    fun cleanup()
}
```

---

### 3.2 TextRenderer

#### 3.2.1 책임

**핵심 책임**: Run 단위 텍스트 렌더링 및 측정

**왜 필요한가?**
- 텍스트 서식을 Paint 객체로 변환
- Android Canvas API를 이용한 실제 그리기
- 텍스트 크기 측정 (레이아웃 계산용 및 렌더링용)
- **Phase 1.5+**: Paint 생성 전담 (Clean Architecture 원칙)

#### 3.2.2 Phase 1.5+ 개선사항

**원칙 확립**: "모든 Paint 생성은 TextRenderer 전담"

1. **Paint 생성 책임 명확화**
   - MainEditorView는 Paint 생성 금지
   - TextRenderer가 유일한 Paint 생성자
   - 하나의 진실의 원천 (Single Source of Truth)

2. **텍스트 측정 메서드 확장**
   - `measureHeightPixel(SimpleTextFormat)` - 커서 높이 계산용
   - `measureHeightPixel(Run)` - Run 기반 높이 측정
   - `measureAscentPixel(SimpleTextFormat)` - Ascent 계산
   - `measureAscentPixel(Run)` - Run 기반 Ascent 계산

3. **Composing 텍스트 렌더링**
   - `renderComposingText()` 메서드 추가
   - IME 조합 중 텍스트 표시
   - 현재 서식 반영

#### 3.2.3 인터페이스

```kotlin
/**
 * 텍스트 렌더러 (Run 단위)
 *
 * 책임:
 * - Run의 텍스트와 서식을 Canvas에 렌더링
 * - TextFormat → Android Paint 변환
 * - 텍스트 크기 측정 (EMU 및 픽셀 단위)
 * - IME Composing 텍스트 렌더링
 *
 * MVP Phase 1:
 * - 기본 서식만 지원 (Bold, Italic, Underline, FontSize, FontFamily, Color)
 * - 단순 drawText() 호출
 * - Paint 객체 재사용 없음
 *
 * Phase 1.5+ 개선:
 * - Paint 생성 전담 (Clean Architecture 원칙)
 * - 텍스트 측정 메서드 확장
 * - Composing 텍스트 렌더링 지원
 * - Font Family enum 처리 개선
 *
 * Phase 2+ 추가:
 * - 취소선
 * - 배경색
 * - Paint 풀링을 통한 성능 최적화
 *
 * @property positionCalculator 좌표 변환기 (EMU ↔ Pixel)
 */
class TextRenderer(
    private val positionCalculator: PositionCalculator
) {
    /**
     * Run 렌더링
     *
     * @param canvas Android Canvas 객체
     * @param run 렌더링할 Run (텍스트 + 서식)
     * @param x 시작 X 좌표 (픽셀)
     * @param y 기준선(Baseline) Y 좌표 (픽셀)
     */
    fun renderRun(canvas: Canvas, run: Run, x: Float, y: Float)

    /**
     * Composing 텍스트 렌더링 (IME 조합 중)
     *
     * Phase 1.5+ 추가:
     * - 한글, 중국어, 일본어 등 IME에서 조합 중인 텍스트 렌더링
     * - 현재 서식을 반영
     * - 조합 중 시각적 피드백 (밑줄)
     *
     * @param canvas Android Canvas 객체
     * @param text Composing 텍스트
     * @param format 적용할 서식 (SimpleTextFormat)
     * @param x 시작 X 좌표 (픽셀)
     * @param y 기준선 Y 좌표 (픽셀)
     * @param showUnderline 밑줄 표시 여부 (기본 true)
     */
    fun renderComposingText(
        canvas: Canvas,
        text: String,
        format: SimpleTextFormat,
        x: Float,
        y: Float,
        showUnderline: Boolean = true
    )

    /**
     * Run 텍스트 크기 측정 (EMU 단위)
     *
     * @param run 측정할 Run
     * @param dpi 화면 DPI (필수)
     * @return EMU 단위 크기
     *
     * 용도: LayoutEngine에서 정확한 레이아웃 계산 시 사용
     */
    fun measureText(run: Run, dpi: Float): SizeEMU

    /**
     * Run 텍스트 높이만 측정 (EMU 단위)
     *
     * @param run 측정할 Run
     * @param dpi 화면 DPI (필수)
     * @return 텍스트 높이 (EMU)
     */
    fun measureHeight(run: Run, dpi: Float): Int

    /**
     * Run 텍스트 너비만 측정 (EMU 단위)
     *
     * @param run 측정할 Run
     * @param dpi 화면 DPI (필수)
     * @return 텍스트 너비 (EMU)
     */
    fun measureWidth(run: Run, dpi: Float): Int

    /**
     * SimpleTextFormat의 텍스트 높이 측정 (픽셀)
     *
     * Phase 1.5+ 추가 (방안 C):
     * - 주로 빈 Paragraph에서 커서 높이를 계산할 때 사용
     * - currentFormat을 기반으로 커서 크기를 정확히 반영
     *
     * @param format SimpleTextFormat (현재 편집 서식)
     * @return 텍스트 높이 (픽셀)
     *
     * Clean Architecture 원칙:
     * - Paint 생성은 TextRenderer 전담
     * - MainEditorView는 이 메서드를 호출만 함
     */
    fun measureHeightPixel(format: SimpleTextFormat): Float

    /**
     * Run의 텍스트 높이 측정 (픽셀)
     *
     * Phase 1.5+ 추가:
     * - Run을 받아 직접 높이를 픽셀로 반환
     * - 커서가 Run 위에 있을 때 사용
     *
     * @param run 측정할 Run
     * @return 텍스트 높이 (픽셀)
     */
    fun measureHeightPixel(run: Run): Float

    /**
     * SimpleTextFormat으로부터 텍스트 ascent를 계산 (픽셀)
     *
     * Phase 1.5+ 추가:
     * - 주로 빈 Paragraph에서 커서의 top Y 좌표를 계산할 때 사용
     * - baseline + ascent = top (ascent는 음수)
     *
     * @param format SimpleTextFormat (현재 편집 서식)
     * @return 텍스트 ascent (픽셀, 음수)
     */
    fun measureAscentPixel(format: SimpleTextFormat): Float

    /**
     * Run의 서식으로부터 텍스트 ascent를 계산 (픽셀)
     *
     * Phase 1.5+ 추가:
     * @param run Run 객체
     * @return 텍스트 ascent (픽셀, 음수)
     */
    fun measureAscentPixel(run: Run): Float

    /**
     * Run의 서식을 적용한 특정 텍스트의 너비 측정 (픽셀)
     *
     * v0.3 추가:
     * - Run의 서식(폰트, 크기, 스타일)을 적용한 텍스트 너비 측정
     * - 주로 커서 위치 계산 시 사용 (MainEditorView.getCursorScreenPosition)
     * - Paint 생성을 TextRenderer에서 완전히 담당
     *
     * @param run 서식을 가져올 Run 객체
     * @param text 측정할 텍스트 (Run의 일부 또는 전체)
     * @return 텍스트 너비 (픽셀)
     *
     * 사용 예시:
     * ```kotlin
     * val run = paragraph.runs[runIndex]
     * val textBeforeCursor = run.text.substring(0, offset)
     * val textWidth = textRenderer.measureWidthPixel(run, textBeforeCursor)
     * val cursorX = runStartX + textWidth
     * ```
     *
     * Clean Architecture 원칙:
     * - Paint 생성은 TextRenderer 전담
     * - View 계층은 이 메서드를 호출만 함
     * - 모든 텍스트 메트릭 계산은 TextRenderer를 통해 수행
     */
    fun measureWidthPixel(run: Run, text: String): Float

    /**
     * TextFormat을 Paint 객체로 변환
     *
     * Phase 1.5+ 개선:
     * - Font Family enum 처리 (toAndroidFontFamily())
     * - Typeface 생성 로직 최적화 (스타일 플래그 먼저 계산)
     * - DPI 계산 개선 (PositionCalculator 연동)
     * - Underline 지원 추가
     *
     * @param format 텍스트 서식
     * @return 설정된 Paint 객체
     *
     * MVP Phase 1 지원 속성:
     * - fontFamily: SANS_SERIF, SERIF, MONOSPACE
     * - fontSize: Half-points 단위
     * - bold, italic: 스타일
     * - underline: 밑줄
     * - color: ARGB 색상
     *
     * Clean Architecture 원칙:
     * - private 메서드 (외부 직접 호출 금지)
     * - TextRenderer만 Paint 생성
     */
    private fun createPaint(format: TextFormat): Paint

    /**
     * SimpleTextFormat을 TextFormat으로 변환
     *
     * Phase 1.5+ 추가:
     * - Presentation 레이어의 SimpleTextFormat을 Domain 레이어의 TextFormat으로 변환
     * - Font Family enum 직접 전달
     *
     * @param format SimpleTextFormat
     * @return TextFormat
     */
    private fun simpleFormatToTextFormat(format: SimpleTextFormat): TextFormat
}

/**
 * EMU 단위 크기
 *
 * @property width 너비 (EMU)
 * @property height 높이 (EMU)
 */
data class SizeEMU(
    val width: Int,
    val height: Int
) {
    fun isEmpty(): Boolean
    fun toPixel(dpi: Float): Pair<Float, Float>
}
```

#### 3.2.4 Font Family 렌더링 로직

**Phase 1 구현**:

```kotlin
// 1. 스타일 플래그 계산 (Bold + Italic 조합)
val style = when {
    format.bold && format.italic -> Typeface.BOLD_ITALIC
    format.bold -> Typeface.BOLD
    format.italic -> Typeface.ITALIC
    else -> Typeface.NORMAL
}

// 2. 폰트 패밀리와 스타일을 함께 적용하여 Typeface 생성
typeface = Typeface.create(
    format.fontFamily.toAndroidFontFamily(), // FontFamily enum → Android 폰트 이름
    style // NORMAL, BOLD, ITALIC, BOLD_ITALIC
)

// 3. 폰트 크기 설정
val fontSizeInPoints = format.fontSize / 2.0f
val dpi = (positionCalculator as? PositionCalculatorImpl)?.getDPI()
    ?: CoordinateSystem.DEFAULT_DPI
textSize = fontSizeInPoints * (dpi / 72f)

// 4. 색상 및 안티앨리어싱
color = format.color
isAntiAlias = true

// 5. 밑줄 설정
isUnderlineText = format.underline
```

**FontFamily enum → Android 폰트 이름 매핑**:
- `FontFamily.SANS_SERIF` → `Typeface.SANS_SERIF`
- `FontFamily.SERIF` → `Typeface.SERIF`
- `FontFamily.MONOSPACE` → `Typeface.MONOSPACE`

**주의사항**:
- Paint 속성 (`isUnderlineText`)으로 밑줄 처리
- Typeface는 시스템 폰트에서 스타일 변형 생성
- DPI는 PositionCalculator에서 가져와 일관성 보장

---

### 3.3 CursorRenderer

#### 3.3.1 책임

**핵심 책임**: 커서 렌더링 및 깜박임 애니메이션

#### 3.3.2 Phase 1.5+ 개선사항

1. **즉시 표시/숨김 기능 추가**
   - `showImmediately()` - 키 입력 시 즉각적인 피드백
   - `hide()` - 커서 즉시 숨김
   - `isVisible()` - 가시성 상태 조회

2. **깜박임 제어 강화**
   - 커서 가시성 상태 외부 조회 가능
   - 키 입력 시 깜박임 상태 무시하고 즉시 표시

#### 3.3.3 인터페이스

```kotlin
/**
 * 커서 렌더러
 *
 * 책임:
 * - 텍스트 커서 수직 라인 렌더링
 * - 깜박임 애니메이션 관리
 * - 커서 가시성 상태 관리
 *
 * MVP Phase 1:
 * - 단순 수직 라인 커서
 * - 기본 깜박임 (500ms 주기)
 * - 고정된 색상 (검은색) 및 두께 (2px)
 *
 * Phase 1.5+ 개선:
 * - 즉시 표시/숨김 기능 추가
 * - 가시성 상태 조회 추가
 *
 * Phase 2+ 추가:
 * - 커서 스타일 (블록, 밑줄, 세로선)
 * - 커서 색상 설정 가능
 * - 커서 두께 조정
 */
class CursorRenderer {
    private var blinkAnimator: ValueAnimator?
    @Volatile
    private var cursorVisible: Boolean
    private val cursorColor: Int
    private val cursorStrokeWidth: Float
    private val blinkPeriodMs: Long

    /**
     * 커서 렌더링
     *
     * @param canvas Android Canvas 객체
     * @param x 커서 X 좌표 (픽셀)
     * @param y 커서 상단 Y 좌표 (픽셀)
     * @param height 커서 높이 (픽셀)
     */
    fun render(canvas: Canvas, x: Float, y: Float, height: Float)

    /**
     * 깜박임 시작
     *
     * 500ms 주기로 cursorVisible을 토글
     */
    fun startBlink()

    /**
     * 깜박임 중지
     *
     * 커서는 visible 상태로 리셋
     */
    fun stopBlink()

    /**
     * 커서 즉시 표시
     *
     * Phase 1.5+ 추가:
     * - 키 입력 시 즉각적인 피드백
     * - 깜박임 상태를 무시하고 즉시 visible
     */
    fun showImmediately()

    /**
     * 커서 즉시 숨김
     *
     * Phase 1.5+ 추가:
     * - 깜박임 상태를 무시하고 즉시 invisible
     */
    fun hide()

    /**
     * 현재 가시성 상태 반환
     *
     * Phase 1.5+ 추가:
     * @return true if cursor is visible
     */
    fun isVisible(): Boolean

    /**
     * 커서 Paint 생성
     */
    private fun createCursorPaint(): Paint

    /**
     * 리소스 정리
     */
    fun cleanup()
}
```

---

### 3.4 ViewportManager

#### 3.4.1 Phase 1.5+ 개선사항

1. **Lambda 기반 bounds 조회**
   - `getParagraphBounds: (Paragraph) -> RectEMU` 파라미터로 유연성 향상
   - LayoutEngine 의존성 제거

2. **편의 메서드 추가**
   - `getViewportSize()` - 뷰포트 크기 조회
   - `isEmpty()` - 뷰포트 빈 영역 확인
   - `reset()` - 뷰포트 리셋

#### 3.4.2 인터페이스

```kotlin
/**
 * 뷰포트 관리자
 *
 * 책임:
 * - 현재 화면 영역(뷰포트) 관리
 * - Paragraph 가시성 판단
 * - 가시 Paragraph 목록 조회
 *
 * MVP Phase 1:
 * - 단순 Rect 교차 검사
 * - 순차 탐색 (공간 인덱싱 없음)
 * - 고정 DPI 사용
 *
 * Phase 1.5+ 개선:
 * - Lambda 기반 bounds 조회로 유연성 향상
 * - 편의 메서드 추가 (getViewportSize, isEmpty, reset)
 *
 * Phase 2+:
 * - 줌 레벨 고려
 * - 마진 추가 (viewport 외곽 영역도 일부 렌더링)
 *
 * Phase 3 최적화:
 * - R-Tree 공간 인덱싱
 * - 실시간 DPI 변경 지원
 */
class ViewportManager {
    private var currentViewport: Rect
    private val dpi: Float

    fun setViewport(viewport: Rect)
    fun getViewport(): Rect
    fun isVisible(bounds: RectEMU): Boolean

    /**
     * 가시 Paragraph 목록 조회
     *
     * Phase 1.5+ 개선:
     * - Lambda 파라미터로 LayoutEngine 의존성 제거
     *
     * @param document 대상 문서
     * @param getParagraphBounds Paragraph bounds 조회 함수
     * @return 화면에 보이는 Paragraph 목록
     */
    fun getVisibleParagraphs(
        document: Document,
        getParagraphBounds: (Paragraph) -> RectEMU
    ): List<Paragraph>

    /**
     * 뷰포트 크기 반환
     *
     * Phase 1.5+ 추가:
     * @return 화면 크기 (너비, 높이) in pixels
     */
    fun getViewportSize(): Pair<Int, Int>

    /**
     * 뷰포트가 빈 영역인지 확인
     *
     * Phase 1.5+ 추가:
     * @return true if empty
     */
    fun isEmpty(): Boolean

    /**
     * 뷰포트 리셋
     *
     * Phase 1.5+ 추가:
     * - Activity 일시 정지 시
     * - 문서 닫기 시
     */
    fun reset()
}
```

---

### 3.5 RenderCache

#### 3.5.1 책임

**핵심 책임**: Paragraph 단위 무효화 추적 및 통계

**왜 필요한가?**
- 변경된 Paragraph만 재렌더링하여 성능 향상
- 캐시 효율성 측정을 위한 통계 제공
- Phase 2 Bitmap 캐싱을 위한 인프라

#### 3.5.2 인터페이스

```kotlin
/**
 * 렌더링 캐시
 *
 * 책임:
 * - Paragraph 단위 무효화 추적
 * - 변경된 Paragraph ID 관리
 * - 캐시 통계 제공
 *
 * MVP Phase 1:
 * - Paragraph ID Set으로 무효화 추적만 수행
 * - 실제 Bitmap 캐싱 없음
 * - 단순 메모리 기반 관리
 *
 * Phase 2 추가:
 * - Paragraph별 Bitmap 캐싱
 * - LRU 캐시 정책
 * - 더티 렉트(Dirty Rect) 관리
 *
 * Phase 3 최적화:
 * - 레이어별 캐싱
 * - GPU 텍스처 캐싱
 * - 디스크 캐싱 (대용량 문서)
 */
class RenderCache {
    private val invalidatedParagraphs: MutableSet<String>

    /**
     * 특정 Paragraph 무효화
     *
     * @param paragraph 변경된 Paragraph
     */
    fun invalidate(paragraph: Paragraph)

    /**
     * 특정 Paragraph가 무효화되었는지 확인
     *
     * @param paragraph 확인할 Paragraph
     * @return true if invalidated
     */
    fun isInvalidated(paragraph: Paragraph): Boolean

    /**
     * 전체 무효화
     */
    fun invalidateAll()

    /**
     * 무효화 목록 초기화
     *
     * 렌더링 완료 후 호출
     */
    fun clear()

    /**
     * 무효화된 Paragraph 개수 반환
     */
    fun getInvalidatedCount(): Int

    /**
     * 전체 초기화
     *
     * 문서 닫기 시
     */
    fun reset()

    /**
     * 캐시 통계 반환
     *
     * @return 캐시 통계
     */
    fun getStatistics(): CacheStatistics
}

/**
 * 캐시 통계
 *
 * Phase 1.5+ 추가:
 * - 캐시 성능 측정을 위한 통계 정보
 *
 * @property invalidatedCount 현재 무효화된 Paragraph 개수
 * @property cacheHitRate 캐시 히트율 (Phase 2 구현)
 * @property cacheMissRate 캐시 미스율 (Phase 2 구현)
 * @property memoryUsageBytes 캐시 메모리 사용량 (Phase 2 구현)
 */
data class CacheStatistics(
    val invalidatedCount: Int,
    val cacheHitRate: Float,
    val cacheMissRate: Float,
    val memoryUsageBytes: Long
) {
    override fun toString(): String
}
```

### 3.6 Layer 인터페이스 (Phase 2)

**책임**: 레이어 추상화 및 렌더링 계약 정의

```kotlin
interface Layer {
    val id: String
    val zOrder: Int  // 렌더링 순서 (낮은 값이 먼저 렌더링)
    var isVisible: Boolean

    fun render(canvas: Canvas, viewport: Rect, dpi: Float)
    fun invalidate()
    fun invalidateAll()
    fun isInvalidated(): Boolean
}
```

**Z-Order 체계**:

| 레이어 | Z-Order | Phase |
|--------|---------|-------|
| 배경 | 0 | Phase 2 |
| TextLayer | 100 | Phase 2 ✅ |
| HandwritingLayer | 200 | Phase 2 ✅ |
| ShapeLayer | 300 | Phase 3+ |
| ImageLayer | 400 | Phase 3+ |
| FormulaLayer | 500 | Phase 3+ |
| CursorLayer | 1000 | Phase 3+ |

### 3.7 LayerManager (Phase 2)

**책임**: 레이어 생명주기 관리 및 Z-Order 제어

```kotlin
class LayerManager {
    fun addLayer(layer: Layer)
    fun removeLayer(id: String): Boolean
    fun getLayer(id: String): Layer?
    fun getAllLayers(): List<Layer>  // Z-Order 정렬됨
    fun invalidateLayer(id: String)
    fun invalidateAll()
}
```

**특징**:
- 레이어 자동 Z-Order 정렬
- Thread-safe 레이어 관리
- 레이어별 독립적 무효화

### 3.8 CompositeRenderer (Phase 2)

**책임**: 레이어 합성 렌더링

```kotlin
class CompositeRenderer(
    private val layerManager: LayerManager
) {
    fun render(canvas: Canvas, viewport: Rect, dpi: Float) {
        layerManager.getAllLayers()
            .filter { it.isVisible }
            .sortedBy { it.zOrder }
            .forEach { layer ->
                if (layer.isInvalidated()) {
                    layer.render(canvas, viewport, dpi)
                }
            }
    }
}
```

**성능**:
- 레이어 합성: ~5ms per frame
- 무효화된 레이어만 렌더링 (Dirty Region Tracking)
- 60fps 달성 ✅

---
### 3.9 RenderingPipelineFactory (Phase 2)

**책임**: RenderingPipeline 생성 및 의존성 관리 (Factory 패턴)

#### 3.9.1 개요

RenderingPipeline 생성을 담당하는 Factory 패턴 구현.

**도입 배경 (DOCUNOTE-53)**:
- EditorActivity가 130줄 코드로 직접 LayerManager, Layer 생성 (SRP 위배)
- ViewportManager 중복 생성 버그 (각 Layer가 독립 인스턴스 생성)
- RenderCache 중복 생성 가능성
- 테스트 어려움 (의존성 직접 생성)

**Factory 패턴 적용 효과**:
- EditorActivity 초기화 로직: 130줄 → 15줄 (91% 감소)
- ViewportManager 단일 인스턴스 보장 ✅
- RenderCache 단일 인스턴스 보장 ✅
- Clean Architecture 원칙 강화 (SRP, DIP)
- 테스트 용이성 확보 (Mock Factory 주입 가능)

#### 3.9.2 인터페이스 설계

```kotlin
/**
 * RenderingPipeline 생성 Factory 인터페이스
 *
 * 책임:
 * - RenderingPipeline 인스턴스 생성
 * - 렌더링 컴포넌트 의존성 관리
 * - ViewportManager 단일 인스턴스 보장
 * - RenderCache 단일 인스턴스 보장
 *
 * Phase 2: 기본 구현 (EditorViewModel 의존)
 * Phase 3+: DI 프레임워크 통합 (Hilt/Koin)
 *
 * 사용 예:
 * ```kotlin
 * val factory = RenderingPipelineFactoryImpl(context, viewModel)
 * val pipeline = factory.create()
 * mainEditorView.renderingPipeline = pipeline
 * ```
 *
 * 설계 원칙:
 * - DI 컨테이너 패턴: Factory가 모든 의존성의 Single Source of Truth
 * - 생성자 주입: 모든 의존성을 생성자를 통해 명시적으로 주입
 * - 생명주기 관리: Factory가 공유 객체의 생명주기 관리 (create → cleanup)
 */
interface RenderingPipelineFactory {
    /**
     * RenderingPipeline 생성
     *
     * 다음 컴포넌트를 생성하고 조합:
     * - ViewportManager (단일 인스턴스)
     * - RenderCache (단일 인스턴스)
     * - LayerManager
     * - TextLayer
     * - HandwritingLayer
     * - CompositeRenderer
     * - RenderingPipeline
     *
     * 생성 순서:
     * 1. 공유 객체 생성 (ViewportManager, RenderCache)
     * 2. LayerManager 생성 및 Layer 추가
     * 3. CompositeRenderer 생성
     * 4. RenderingPipeline 생성 및 조립
     *
     * @return 완전히 초기화된 RenderingPipeline
     * @throws IllegalStateException PositionCalculator가 초기화되지 않은 경우
     */
    fun create(): RenderingPipeline

    /**
     * Factory 리소스 정리
     *
     * onCreate()에서 생성한 리소스를 정리합니다.
     * EditorActivity.onDestroy()에서 호출됩니다.
     *
     * 정리 대상:
     * - ViewportManager 리셋 및 참조 해제
     * - RenderCache 리셋 및 참조 해제
     *
     * 용도:
     * - Activity onDestroy
     * - 문서 닫기 시
     * - RenderingPipeline 재생성 전
     */
    fun cleanup()
}
```

#### 3.9.3 Factory 구현 (RenderingPipelineFactoryImpl)

**클래스 정의**:
```kotlin
class RenderingPipelineFactoryImpl(
    private val context: Context,
    private val viewModel: EditorViewModel
) : RenderingPipelineFactory {
    
    // Factory가 관리하는 공유 객체 (DI 컨테이너 역할)
    private var sharedViewportManager: ViewportManager? = null
    private var sharedRenderCache: RenderCache? = null
}
```

**생성 플로우 (create())**:
```kotlin
override fun create(): RenderingPipeline {
    // 0. 필수 의존성 검증
    val positionCalculator = requireNotNull(viewModel.positionCalculator) {
        "PositionCalculator must be initialized"
    }
    
    // 1. 공유 객체 생성 (DI 컨테이너 패턴)
    val viewportManager = ViewportManager().also {
        sharedViewportManager = it
    }
    
    val renderCache = RenderCache().also {
        sharedRenderCache = it
    }
    
    // 2. LayerManager 생성 및 Layer 추가
    val layerManager = createLayerManager(
        positionCalculator = positionCalculator,
        viewportManager = viewportManager,  // ✅ 공유 인스턴스
        renderCache = renderCache            // ✅ 공유 인스턴스
    )
    
    // 3. CompositeRenderer 생성
    val compositeRenderer = CompositeRenderer(layerManager)
    
    // 4. RenderingPipeline 생성 및 조립
    val pipeline = RenderingPipeline(
        positionCalculator = positionCalculator,
        textRenderer = TextRenderer(positionCalculator),
        cursorRenderer = CursorRenderer(),
        handwritingRenderer = HandwritingRenderer(dpi),
        viewportManager = viewportManager,  // ✅ 공유 인스턴스
        renderCache = renderCache,           // ✅ 공유 인스턴스
        layerManager = layerManager,
        compositeRenderer = compositeRenderer
    )
    
    return pipeline
}
```

**LayerManager 생성 (createLayerManager())**:
```kotlin
private fun createLayerManager(
    positionCalculator: PositionCalculator,
    viewportManager: ViewportManager,
    renderCache: RenderCache
): LayerManager {
    val layerManager = LayerManager()
    
    // TextLayer 생성 및 추가 (Z-Order 100)
    val textLayer = TextLayer(
        document = viewModel.textEditorEngine.getDocument(),
        positionCalculator = positionCalculator,
        textRenderer = TextRenderer(positionCalculator),
        viewportManager = viewportManager,  // ✅ 공유 인스턴스
        renderCache = renderCache,           // ✅ 공유 인스턴스
        getParagraphBounds = { paragraph ->
            viewModel.getParagraphBounds(paragraph)
        }
    )
    
    layerManager.addLayer(textLayer)
    
    // HandwritingLayer 생성 및 추가 (Z-Order 200)
    val handwritingLayer = HandwritingLayer(
        document = viewModel.textEditorEngine.getDocument(),
        handwritingRenderer = HandwritingRenderer(dpi),
        positionCalculator = positionCalculator,
        getCurrentStroke = {
            viewModel.strokeEngine.getCurrentStroke()
        }
    )
    
    layerManager.addLayer(handwritingLayer)
    
    return layerManager
}
```

**리소스 정리 (cleanup())**:
```kotlin
override fun cleanup() {
    sharedViewportManager?.reset()
    sharedViewportManager = null
    
    sharedRenderCache?.reset()
    sharedRenderCache = null
}
```

#### 3.9.4 Factory 사용 패턴

**EditorActivity 초기화 (Before vs After)**:

**Before (130줄 - Phase 2 초기)**:
```kotlin
class EditorActivity : AppCompatActivity() {
    private fun initRenderingPipeline() {
        // 1. LayerManager 생성
        val layerManager = LayerManager()
        
        // 2. 레이어 생성 및 등록 (각 Layer가 독립 ViewportManager 생성 ❌)
        val textLayer = TextLayer(
            positionCalculator, textRenderer,
            ViewportManager(),  // ❌ 중복 생성!
            renderCache
        )
        val handwritingLayer = HandwritingLayer(
            handwritingRenderer, ViewportManager()  // ❌ 중복 생성!
        )
        
        layerManager.addLayer(textLayer)
        layerManager.addLayer(handwritingLayer)
        
        // 3. CompositeRenderer 생성
        val compositeRenderer = CompositeRenderer(layerManager)
        
        // 4. RenderingPipeline 생성
        val pipeline = RenderingPipeline(
            positionCalculator = positionCalculator,
            compositeRenderer = compositeRenderer,
            // ... 130줄 이상의 초기화 코드
        )
        
        editorView.setRenderingPipeline(pipeline)
    }
}
```

**After (15줄 - Phase 2 개선)**:
```kotlin
class EditorActivity : AppCompatActivity() {
    private lateinit var pipelineFactory: RenderingPipelineFactory
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_editor)
        
        // Factory 생성
        pipelineFactory = RenderingPipelineFactoryImpl(
            context = this,
            viewModel = viewModel
        )
        
        // RenderingPipeline 초기화 (단일 호출)
        initRenderingPipeline()
    }
    
    private fun initRenderingPipeline() {
        // Factory로 RenderingPipeline 생성 (단일 호출로 모든 컴포넌트 생성)
        val pipeline = pipelineFactory.create()
        mainEditorView.renderingPipeline = pipeline
    }
    
    override fun onDestroy() {
        super.onDestroy()
        // Factory 리소스 정리
        if (::pipelineFactory.isInitialized) {
            pipelineFactory.cleanup()
        }
    }
}
```

**개선 효과**:
- 코드 라인 수: 130줄 → 15줄 (91% 감소)
- ViewportManager 중복 생성 버그 해결 ✅
- SRP 준수: Factory가 생성 책임 전담
- DIP 준수: 인터페이스 의존 (테스트 가능)

#### 3.9.5 SOLID 원칙 적용

**SRP (Single Responsibility Principle)**:
- Factory: RenderingPipeline 생성만 담당
- EditorActivity: UI 생명주기 관리만 담당
- 책임 분리로 유지보수성 향상

**OCP (Open/Closed Principle)**:
- 인터페이스로 확장에 열려있음
- Phase 3+에서 새 Layer 추가 시 Factory만 수정
- EditorActivity는 변경 불필요

**DIP (Dependency Inversion Principle)**:
- EditorActivity → RenderingPipelineFactory (인터페이스)
- Mock Factory로 테스트 가능
- 구현 교체 용이 (Phase 3+ DI 프레임워크)

**DI 컨테이너 패턴**:
- Factory가 공유 객체(ViewportManager, RenderCache)의 Single Source of Truth
- 생명주기 관리 (create → cleanup)
- 메모리 누수 방지

#### 3.9.6 Phase 3+ 확장 계획

**DI 프레임워크 통합 (Hilt/Koin)**:
```kotlin
@Module
@InstallIn(ActivityComponent::class)
object RenderingModule {
    @Provides
    fun provideRenderingPipelineFactory(
        @ActivityContext context: Context,
        viewModel: EditorViewModel
    ): RenderingPipelineFactory {
        return RenderingPipelineFactoryImpl(context, viewModel)
    }
}

class EditorActivity : AppCompatActivity() {
    @Inject
    lateinit var pipelineFactory: RenderingPipelineFactory
}
```

**새 레이어 추가 패턴**:
```kotlin
private fun createLayerManager(...): LayerManager {
    val layerManager = LayerManager()
    
    // 기존 레이어
    layerManager.addLayer(textLayer)
    layerManager.addLayer(handwritingLayer)
    
    // Phase 3+ 새 레이어 추가
    layerManager.addLayer(shapeLayer)       // Z-Order 300
    layerManager.addLayer(imageLayer)       // Z-Order 400
    layerManager.addLayer(formulaLayer)     // Z-Order 500
    
    return layerManager
}
```

---


## 4. 렌더링 파이프라인

### 4.1 전체 문서 렌더링 플로우

```mermaid
flowchart TD
    A[MainEditorView.onDraw] --> B{렌더링 모드?}
    B -->|Document만| C[RenderingPipeline.renderDocumentOnly]
    B -->|Document + 커서| D[RenderingPipeline.renderDocument]

    C --> E[renderPageBackground]
    D --> E

    E --> F[ViewportManager.getVisibleParagraphs]
    F --> G{각 Paragraph}
    G --> H[RenderingPipeline.renderParagraph]
    H --> I[calculateBaselineY 방안 C]
    I --> J[baselineCache에 저장]
    J --> K{Paragraph 내 각 Run}
    K --> L[TextRenderer.renderRun]
    L --> M[TextRenderer.createPaint]
    M --> N[Canvas.drawText]
    K --> O[다음 Run]
    O --> K
    G --> P[다음 Paragraph]
    P --> G

    D --> Q[RenderingPipeline.renderCursor]
    Q --> R[TextRenderer.measureHeightPixel 방안 C]
    R --> S[CursorRenderer.render]
    S --> T[Canvas.drawLine]

    D --> U[RenderCache.clear]
    C --> U
    U --> V[완료]

    style B fill:#ffe1e1
    style I fill:#e1ffe1
    style J fill:#e1ffe1
    style R fill:#e1ffe1
```

**Phase 1.5+ 개선사항**:
1. **하이브리드 렌더링 패턴**: `renderDocumentOnly()` vs `renderDocument()`
2. **Baseline 캐싱**: `calculateBaselineY()` (방안 C) → `baselineCache` 저장
3. **커서 메트릭 계산 위임**: `TextRenderer.measureHeightPixel()` 사용 (방안 C)

### 4.2 하이브리드 렌더링 패턴 (Phase 1.5+)

**목적**: Document 영속 콘텐츠와 IME 일시적 UI 상태의 렌더링 책임 분리

**패턴 A: Document만 렌더링**
```kotlin
override fun onDraw(canvas: Canvas) {
    // 1. Document 렌더링 (Pipeline 위임)
    pipeline.renderDocumentOnly(canvas, document) { p -> vm.getParagraphBounds(p) }

    // 2. IME 상태 렌더링 (View 제어)
    renderIMEState(canvas, vm)
}

private fun renderIMEState(canvas: Canvas, vm: EditorViewModel) {
    // 2-1. Composing 텍스트 렌더링
    if (vm.composingText.isNotEmpty()) {
        val screenPos = getCursorScreenPosition(...)
        pipeline.textRenderer.renderComposingText(
            canvas, vm.composingText, vm.currentFormat,
            screenPos.x, screenPos.y
        )
    }

    // 2-2. 커서 렌더링
    renderCursor(canvas, vm, vm.getCursorPosition())
}
```

**패턴 B: Document + 커서 통합 렌더링**
```kotlin
override fun onDraw(canvas: Canvas) {
    // Document + 커서 통합 렌더링
    pipeline.renderDocument(
        canvas,
        document,
        cursorPosition = vm.getCursorPosition()
    ) { p -> vm.getParagraphBounds(p) }

    // Composing 텍스트만 별도 렌더링
    if (vm.composingText.isNotEmpty()) {
        renderComposingText(canvas, vm)
    }
}
```

**선택 기준**:
- 패턴 A (권장): 렌더링 순서 완전 제어 필요 시 (Composing 텍스트 항상 커서 앞)
- 패턴 B: 간단한 통합 렌더링 필요 시

### 4.3 Baseline 캐싱 시스템 (Phase 1.5+)

**방안 B 구현**: renderParagraph()에서 계산한 baseline 값을 캐싱

**플로우**:
```
1. renderParagraph() 호출
   ↓
2. calculateBaselineY() 메서드로 baseline 계산 (방안 C)
   ↓
3. baselineCache[paragraph] = baselineY 저장
   ↓
4. Run 렌더링 (baseline 사용)
   ↓
5. 다른 컴포넌트에서 getBaselineY(paragraph) 조회
   ↓
6. Composing 텍스트 위치 계산 시 재사용
```

**효과**:
- 계산 일관성 보장
- Composing 텍스트 위치 정확도 향상
- 중복 계산 방지

### 4.4 무효화 및 재렌더링 플로우

```mermaid
flowchart TD
    A[TextEditorEngine.insertText] --> B[TextEditorEngine.notifyTextChanged]
    B --> C[RenderingPipeline.invalidate<br/>paragraph]
    C --> D[RenderCache.invalidate]
    C --> E[baselineCache.remove<br/>Phase 1.5+]

    F[MainEditorView.invalidate] --> G[Android View.invalidate]
    G --> H[onDraw 스케줄링]

    H --> I[RenderingPipeline.renderDocument]
    I --> J{Paragraph 가시?}
    J -->|Yes| K[renderParagraph]
    J -->|No| L[스킵]

    K --> M[RenderCache.clear]
    K --> N[baselineCache 재구축<br/>Phase 1.5+]

    style C fill:#ffe1e1
    style E fill:#ffe1e1
    style I fill:#e1f5ff
    style N fill:#e1ffe1
```

**Phase 1.5+ 개선**:
- `invalidate(paragraph)` 시 `baselineCache.remove(paragraph)` 자동 호출
- `invalidateAll()` 시 `baselineCache.clear()` 자동 호출
- Baseline 캐시 일관성 보장

### 4.5 LayerManager 통합 (Phase 2)

**RenderingPipeline 확장**:
```kotlin
class RenderingPipeline(
    // ... 기존 필드 ...
    private val compositeRenderer: CompositeRenderer? = null
) {
    fun renderWithLayers(canvas: Canvas, viewport: Rect, dpi: Float) {
        compositeRenderer?.render(canvas, viewport, dpi)
            ?: renderLegacy(canvas) // Fallback to Phase 1
    }
}
```

**렌더링 플로우** (Phase 2):
1. CompositeRenderer가 LayerManager에서 레이어 목록 조회
2. Z-Order 정렬 (낮은 값부터: TextLayer=100 → HandwritingLayer=200)
3. 각 레이어 순차 렌더링
4. 무효화 목록 초기화

**레이어별 렌더링 책임**:
- **TextLayer**: 용지 배경 + 텍스트 콘텐츠
- **HandwritingLayer**: 손글씨 스트로크 + 실시간 드로잉

---

## 5. 상호작용 다이어그램

### 5.1 초기 렌더링 시퀀스

```mermaid
sequenceDiagram
    participant V as MainEditorView
    participant RP as RenderingPipeline
    participant VM as ViewportManager
    participant TR as TextRenderer
    participant PC as PositionCalculator
    participant C as Canvas

    V->>RP: renderDocumentOnly(canvas, document, getParagraphBounds)
    RP->>RP: renderPageBackground(canvas, document)
    RP->>VM: getVisibleParagraphs(document, getParagraphBounds)
    VM-->>RP: List<Paragraph>

    loop 각 Paragraph
        RP->>RP: calculateBaselineY(paragraph, bounds) 방안 C
        Note over RP: baselineCache에 저장 (방안 B)

        loop 각 Run
            RP->>TR: renderRun(canvas, run, x, baselineY)
            TR->>TR: createPaint(run.format)
            TR->>C: drawText(run.text, x, baselineY, paint)
        end
    end

    RP->>RP: renderCache.clear()
```

### 5.2 텍스트 입력 후 재렌더링 시퀀스

```mermaid
sequenceDiagram
    participant U as User
    participant UI as MainEditorView
    participant TE as TextEditorEngine
    participant RP as RenderingPipeline
    participant RC as RenderCache
    participant C as Canvas

    U->>UI: 키보드 입력 "H"
    UI->>TE: insertText("H")
    TE->>TE: 텍스트 삽입 (Run 수정)
    TE->>RP: invalidate(paragraph)
    RP->>RC: invalidate(paragraph)
    Note over RP: baselineCache.remove(paragraph)<br/>Phase 1.5+

    TE->>UI: 렌더링 요청 이벤트
    UI->>UI: View.invalidate()
    Note over UI: Android가<br/>onDraw 스케줄링

    UI->>RP: renderDocumentOnly(canvas, document, getParagraphBounds)

    loop 가시 Paragraph
        RP->>RP: renderParagraph(canvas, paragraph, bounds)
        Note over RP: baseline 재계산 및 캐싱<br/>Phase 1.5+
    end

    RP->>RC: clear()
    RP-->>C: 렌더링 완료
```

### 5.3 Composing 텍스트 렌더링 시퀀스 (Phase 1.5+)

```mermaid
sequenceDiagram
    participant U as User
    participant UI as MainEditorView
    participant RP as RenderingPipeline
    participant TR as TextRenderer
    participant C as Canvas

    U->>UI: 한글 입력 "ㄱ"
    Note over UI: IME Composing 시작

    UI->>UI: onDraw(canvas)
    UI->>RP: renderDocumentOnly(canvas, document, ...)
    Note over RP: Document 렌더링<br/>(baseline 캐싱 포함)

    UI->>UI: renderIMEState(canvas, vm)
    UI->>RP: getBaselineY(paragraph)
    RP-->>UI: baselineY (캐시된 값)

    UI->>UI: getCursorScreenPosition(...)
    Note over UI: baselineY 사용하여<br/>정확한 위치 계산

    UI->>TR: renderComposingText(canvas, "ㄱ", format, x, y)
    TR->>TR: simpleFormatToTextFormat(format)
    TR->>TR: createPaint(textFormat) 방안 C
    TR->>C: drawText("ㄱ", x, y, paint)
    TR->>C: drawLine(...) 밑줄 표시

    UI->>UI: renderCursor(canvas, vm, cursorPos)
    UI->>TR: measureHeightPixel(vm.currentFormat) 방안 C
    TR-->>UI: cursorHeight
    UI->>C: drawRect(...) 커서 렌더링
```

**Phase 1.5+ 핵심 개선**:
1. **Baseline 캐싱 재사용**: `getBaselineY(paragraph)` 조회
2. **Paint 생성 위임**: `TextRenderer.renderComposingText()` 사용 (방안 C)
3. **커서 메트릭 위임**: `TextRenderer.measureHeightPixel()` 사용 (방안 C)

---

## 6. 성능 최적화

### 6.1 MVP Phase 1 목표

| 지표 | 목표 | 측정 방법 |
|------|------|----------|
| **FPS** | 30Hz+ | Android Studio Profiler |
| **렌더링 시간** | <33ms per frame | Systrace |
| **메모리 사용량** | <50MB | Memory Profiler |
| **스크롤 부드러움** | 지연 없음 | 육안 확인 |

**목표 달성 전략**:
- ✅ 뷰포트 기반 부분 렌더링
- ✅ 단순 렌더링 파이프라인
- ✅ DPI 멤버 변수화 (Phase 1.5+)
- ✅ Baseline 캐싱 (Phase 1.5+)
- ❌ Bitmap 캐싱 (Phase 2)
- ❌ Hardware acceleration (Phase 3)

### 6.2 Phase 1.5+ 성능 개선사항

#### 6.2.1 DPI 멤버 변수화

**Before**:
```kotlin
fun renderParagraph(...) {
    val dpi = (positionCalculator as? PositionCalculatorImpl)?.getDPI()
        ?: CoordinateSystem.DEFAULT_DPI
    // 매번 DPI 계산
}
```

**After**:
```kotlin
class RenderingPipeline(...) {
    private val actualDPI: Float by lazy {
        (positionCalculator as? PositionCalculatorImpl)?.getDPI()
            ?: CoordinateSystem.DEFAULT_DPI
    }

    fun renderParagraph(...) {
        // actualDPI 멤버 변수 사용 (한 번만 계산)
    }
}
```

**효과**:
- DPI 계산 오버헤드 제거
- 모든 메서드에서 일관된 DPI 값 사용

#### 6.2.2 Baseline 캐싱

**Before**:
```kotlin
// 매번 baseline 재계산
val baselineY = calculateBaselineY(paragraph, bounds)
```

**After (방안 B)**:
```kotlin
// renderParagraph()에서 자동 캐싱
val baselineY = getBaselineY(paragraph) ?: calculateBaselineY(paragraph, bounds)
```

**효과**:
- Composing 텍스트 위치 계산 시 중복 계산 방지
- 계산 일관성 보장

#### 6.2.3 Paint 생성 로직 중앙화

**Before**:
```kotlin
// MainEditorView와 TextRenderer 양쪽에서 Paint 생성
// 코드 중복 및 동기화 필요
```

**After (방안 C)**:
```kotlin
// TextRenderer만 Paint 생성
// 중복 제거 및 유지보수 용이
```

**효과**:
- DRY 원칙 준수
- 유지보수 비용 감소
- Phase 2 Paint 캐싱 최적화 시 1곳만 수정

### 6.3 병목 지점 및 최적화

#### 6.3.1 Paint 객체 재사용 (Phase 2 계획)

**현재 (MVP)**:
```kotlin
private fun createPaint(format: TextFormat): Paint {
    return Paint().apply {
        // 매번 새 Paint 객체 생성
    }
}
```

**Phase 2 개선**:
```kotlin
class TextRenderer {
    private val paintCache = mutableMapOf<TextFormat, Paint>()

    private fun createPaint(format: TextFormat): Paint {
        return paintCache.getOrPut(format) {
            Paint().apply {
                // Paint 설정
            }
        }
    }
}
```

**효과**: GC 압력 감소, 렌더링 성능 향상

#### 6.3.2 측정 최적화 (Phase 2 계획)

**현재 (MVP)**:
- `measureText()` 호출 시 매번 Paint 생성 및 측정

**Phase 2 개선**:
- LayoutEngine이 사전 측정 후 캐싱
- RenderingEngine은 캐시된 측정 결과 사용

### 6.4 Phase 2-3 최적화 계획

#### Phase 2 (60Hz 목표)

**추가 최적화**:
1. **더티 렉트 캐싱**
   - 변경된 영역만 재렌더링
   - 나머지는 캐시된 Bitmap 사용

2. **레이어 분리**
   - 텍스트 레이어 (변경 빈도 낮음)
   - 손글씨 레이어 (변경 빈도 높음)
   - 레이어별 독립적 무효화

3. **Paint 풀링**
   - 서식별 Paint 재사용 (Phase 1.5+ 중앙화 기반)
   - GC 압력 감소

#### Phase 3 (120Hz 목표)

**추가 최적화**:
1. **Hardware Acceleration**
   - RenderScript 활용
   - GPU 가속 렌더링

2. **더블 버퍼링**
   - 백그라운드 버퍼에 렌더링
   - 프레임 버퍼 스왑

3. **공간 인덱싱**
   - R-Tree로 빠른 가시성 판단
   - 뷰포트 쿼리 최적화

---

### 6.4 Underline 렌더링 패턴 (Phase 1 구현)

#### 6.4.1 구현 방식

**선택된 방식**: Paint 속성 (`isUnderlineText`)

```kotlin
private fun createPaint(format: TextFormat): Paint {
    return Paint().apply {
        // ... 다른 속성 설정 ...

        // Underline 설정
        isUnderlineText = format.underline
    }
}
```

**장점**:
- 간단한 구현 (1줄)
- Android 시스템 최적화 활용
- Typeface와 독립적

**단점**:
- 밑줄 스타일 커스터마이징 제한 (두께, 색상 등)

#### 6.4.2 대안 (Phase 2+ 고려)

**수동 drawLine() 방식**:
```kotlin
fun renderRun(canvas: Canvas, run: Run, x: Float, y: Float) {
    val paint = createPaint(run.format)
    canvas.drawText(run.text, x, y, paint)

    // Underline 수동 그리기
    if (run.format.underline) {
        val textWidth = paint.measureText(run.text)
        val underlinePaint = Paint().apply {
            color = run.format.color
            strokeWidth = 2f  // 커스터마이징 가능
        }
        canvas.drawLine(x, y + 5f, x + textWidth, y + 5f, underlinePaint)
    }
}
```

**Phase 2+ 확장 시나리오**:
- 밑줄 스타일 (실선, 점선, 물결선)
- 밑줄 두께 조정
- 밑줄 색상 커스터마이징
- 밑줄 위치 조정

### 6.5 LayerManager 성능 (Phase 2)

**측정 결과**:

| 지표 | 측정값 | 목표 | 달성률 |
|------|--------|------|--------|
| 레이어 합성 시간 | ~5ms | < 16ms | 312% |
| 전체 성능 오버헤드 | ~2% | < 5% | 150% |
| FPS | 60fps | 60fps | 100% |
| 메모리 증가량 | ~2MB | < 5MB | 150% |

**최적화 기법**:
- ✅ Z-Order 사전 정렬 (초기화 시 1회)
- ✅ Dirty Region Tracking (무효화된 레이어만 렌더링)
- ✅ 레이어별 독립적 캐싱 준비 (Phase 3+)

**병목 지점 없음**: 레이어 시스템 도입으로 인한 성능 저하 미미 (~2%)

---

## 7. Underline 렌더링 패턴 (Phase 1 구현)

### 7.1 구현 방식

**선택된 방식**: Paint 속성 (`isUnderlineText`)

```kotlin
private fun createPaint(format: TextFormat): Paint {
    return Paint().apply {
        // ... 다른 속성 설정 ...
        isUnderlineText = format.underline
    }
}
```

**장점**: 간단한 구현, Android 시스템 최적화 활용

---

## 8. 테스트 계획

### 8.1 단위 테스트

#### 8.1.1 TextRenderer 테스트

```kotlin
class TextRendererTest {
    private lateinit var textRenderer: TextRenderer
    private lateinit var canvas: Canvas
    private lateinit var positionCalculator: PositionCalculator

    @Before
    fun setup() {
        positionCalculator = mockk<PositionCalculator>()
        textRenderer = TextRenderer(positionCalculator)
        canvas = mockk<Canvas>(relaxed = true)
    }

    @Test
    fun `renderRun should call canvas drawText with correct parameters`() {
        // Given
        val run = Run(
            text = "Hello",
            format = TextFormat(fontFamily = FontFamily.SANS_SERIF, fontSize = 220)
        )
        val x = 100f
        val y = 200f

        // When
        textRenderer.renderRun(canvas, run, x, y)

        // Then
        verify {
            canvas.drawText("Hello", x, y, any())
        }
    }

    @Test
    fun `createPaint should apply bold and italic format`() {
        // Given
        val format = TextFormat(bold = true, italic = true)

        // When (private 메서드이므로 public 메서드 통해 간접 테스트)
        val run = Run(text = "Test", format = format)
        textRenderer.renderRun(canvas, run, 0f, 0f)

        // Then
        verify {
            canvas.drawText(any(), any(), any(), match {
                it.typeface.isBold && it.typeface.isItalic
            })
        }
    }

    @Test
    fun `createPaint should apply underline format`() {
        // Given
        val format = TextFormat(underline = true)

        // When
        val run = Run(text = "Test", format = format)
        textRenderer.renderRun(canvas, run, 0f, 0f)

        // Then
        verify {
            canvas.drawText(any(), any(), any(), match {
                it.isUnderlineText
            })
        }
    }

    @Test
    fun `measureHeightPixel should return correct height for SimpleTextFormat`() {
        // Given
        val format = SimpleTextFormat(
            fontSize = FontSize.NORMAL,
            isBold = false,
            isItalic = false,
            isUnderline = false,
            fontFamily = FontFamily.SANS_SERIF
        )

        // When
        val height = textRenderer.measureHeightPixel(format)

        // Then
        assertTrue(height > 0)
    }

    @Test
    fun `renderComposingText should render text with underline`() {
        // Given
        val text = "ㄱ"
        val format = SimpleTextFormat(fontSize = FontSize.NORMAL)

        // When
        textRenderer.renderComposingText(canvas, text, format, 100f, 200f, showUnderline = true)

        // Then
        verify {
            canvas.drawText(text, 100f, 200f, any())
            canvas.drawLine(100f, any(), any(), any(), any()) // Underline
        }
    }
}
```

#### 8.1.2 RenderingPipeline 테스트

```kotlin
class RenderingPipelineTest {
    private lateinit var pipeline: RenderingPipeline
    private lateinit var positionCalculator: PositionCalculator
    private lateinit var canvas: Canvas

    @Test
    fun `calculateBaselineY should return valid baseline`() {
        // Given
        val paragraph = Paragraph(id = "p1", runs = emptyList())
        val bounds = RectEMU(left = 0, top = 0, right = 1000, bottom = 500)

        // When
        val baselineY = pipeline.calculateBaselineY(paragraph, bounds)

        // Then
        assertTrue(baselineY > 0)
    }

    @Test
    fun `getBaselineY should return cached value after renderParagraph`() {
        // Given
        val paragraph = Paragraph(id = "p1", runs = listOf(
            Run(text = "Test", format = TextFormat())
        ))
        val bounds = RectEMU(left = 0, top = 0, right = 1000, bottom = 500)

        // When
        pipeline.renderParagraph(canvas, paragraph, bounds)
        val cachedBaseline = pipeline.getBaselineY(paragraph)

        // Then
        assertNotNull(cachedBaseline)
        assertTrue(cachedBaseline!! > 0)
    }

    @Test
    fun `invalidate should clear baseline cache`() {
        // Given
        val paragraph = Paragraph(id = "p1", runs = emptyList())
        val bounds = RectEMU(left = 0, top = 0, right = 1000, bottom = 500)
        pipeline.renderParagraph(canvas, paragraph, bounds)

        // When
        pipeline.invalidate(paragraph)

        // Then
        assertNull(pipeline.getBaselineY(paragraph))
    }
}
```

### 8.2 통합 테스트

#### 8.2.1 전체 렌더링 파이프라인 테스트

```kotlin
@RunWith(AndroidJUnit4::class)
class RenderingPipelineIntegrationTest {

    private lateinit var pipeline: RenderingPipeline
    private lateinit var document: Document
    private lateinit var canvas: Canvas

    @Before
    fun setup() {
        document = createTestDocument()
        canvas = mockk<Canvas>(relaxed = true)

        val layoutEngine = LayoutEngineImpl()
        layoutEngine.calculateLayout(document)

        val positionCalculator = PositionCalculatorImpl(
            document = document,
            layoutEngine = layoutEngine,
            screenDensity = 320f
        )

        pipeline = RenderingPipeline(positionCalculator = positionCalculator)
    }

    @Test
    fun `renderDocumentOnly should render all visible paragraphs`() {
        // Given
        val viewport = Rect(0, 0, 1920, 1080)
        pipeline.updateViewport(viewport)

        // When
        pipeline.renderDocumentOnly(canvas, document) { p ->
            layoutEngine.getParagraphBounds(p)
        }

        // Then
        val totalRuns = document.sections.flatMap { it.paragraphs }.flatMap { it.runs }.size
        verify(exactly = totalRuns) {
            canvas.drawText(any<String>(), any(), any(), any())
        }
    }

    @Test
    fun `renderDocument should render document and cursor`() {
        // Given
        val cursorPosition = DocumentPosition(
            section = document.sections[0],
            paragraph = document.sections[0].paragraphs[0],
            run = document.sections[0].paragraphs[0].runs[0],
            offset = 0
        )

        // When
        pipeline.renderDocument(canvas, document, cursorPosition) { p ->
            layoutEngine.getParagraphBounds(p)
        }

        // Then
        verify(atLeast = 1) {
            canvas.drawLine(any(), any(), any(), any(), any()) // 커서
        }
    }
}
```

### 8.3 테스트 커버리지 목표

| 컴포넌트 | 목표 커버리지 | 우선순위 |
|---------|-------------|---------|
| `TextRenderer` | 85% | 최고 |
| `RenderingPipeline` | 80% | 최고 |
| `CursorRenderer` | 70% | 높음 |
| `ViewportManager` | 70% | 중간 |
| `RenderCache` | 75% | 중간 |

**전체 목표**: **75% 코드 커버리지**

---

## 9. MVP 간소화 전략

### 9.1 제외 기능 상세

#### 9.1.1 레이어 시스템 (Phase 2)

**제외 내용**:
- LayerManager 클래스
- 텍스트 + 손글씨 레이어 합성
- 레이어별 무효화
- 레이어 순서 관리

**MVP 동작**:
- 단일 레이어 (텍스트만)
- 단순 순차 렌더링

**Phase 2 추가 계획**:
```kotlin
class LayerManager {
    val textLayer: TextLayer
    val handwritingLayer: HandwritingLayer

    fun composeLayers(canvas: Canvas) {
        textLayer.render(canvas)
        handwritingLayer.render(canvas)
    }
}
```

#### 9.1.2 더블 버퍼링 (Phase 3)

**제외 내용**:
- 백그라운드 버퍼
- 프레임 버퍼 스왑
- Vsync 동기화

**MVP 동작**:
- 직접 Canvas에 렌더링
- Android View.onDraw() 기본 동작 사용

#### 9.1.3 Bitmap 캐싱 (Phase 2)

**제외 내용**:
- Paragraph별 Bitmap 캐시
- 더티 렉트 관리
- LRU 캐시

**MVP 동작**:
- 매 프레임 재렌더링
- RenderCache로 무효화 추적만

**Phase 2 추가 계획**:
```kotlin
class RenderCache {
    private val bitmapCache: LruCache<String, Bitmap>

    fun renderParagraph(canvas: Canvas, paragraph: Paragraph) {
        val cached = bitmapCache.get(paragraph.id)
        if (cached != null && !isInvalidated(paragraph)) {
            canvas.drawBitmap(cached, ...)
        } else {
            // 새로 렌더링 후 캐싱
            val bitmap = renderToNewBitmap(paragraph)
            bitmapCache.put(paragraph.id, bitmap)
            canvas.drawBitmap(bitmap, ...)
        }
    }
}
```

---

## 10. 구현 가이드

### 10.1 Phase 1.5+ 아키텍처 원칙 준수

**원칙 1: Paint 생성은 TextRenderer 전담**

✅ **올바른 패턴**:
```kotlin
// MainEditorView.kt
private fun renderCursor(...) {
    // TextRenderer에 위임
    val cursorHeight = pipeline.textRenderer.measureHeightPixel(vm.currentFormat)
    canvas.drawRect(x, y, x + 2f, y + cursorHeight, cursorPaint)
}
```

❌ **잘못된 패턴**:
```kotlin
// MainEditorView.kt
private fun renderCursor(...) {
    // MainEditorView가 Paint 생성 (원칙 위반)
    val paint = Paint().apply {
        typeface = Typeface.create(...)
        textSize = ...
    }
    val cursorHeight = paint.fontMetrics.descent - paint.fontMetrics.ascent
}
```

**원칙 2: Baseline 캐싱 활용**

✅ **올바른 패턴**:
```kotlin
// MainEditorView.kt
private fun renderComposingText(...) {
    // 캐시된 baseline 조회
    val baselineY = pipeline.getBaselineY(paragraph)
        ?: pipeline.calculateBaselineY(paragraph, bounds)

    // TextRenderer에 위임
    pipeline.textRenderer.renderComposingText(
        canvas, composingText, format, x, baselineY
    )
}
```

### 10.2 구현 순서

#### Phase 1 완료 (2025-10-07 ~ 2025-10-13)

✅ **완료 항목**:
1. RenderingPipeline 구현
2. TextRenderer 구현 (Font Family 지원)
3. CursorRenderer 구현
4. ViewportManager 구현
5. RenderCache 구현
6. 용지 배경 렌더링
7. Phase 1.5+ 개선사항 적용

#### Phase 2 계획 (손글씨 추가)

**작업 내용**:
1. ✅ LayerManager 도입
2. ✅ HandwritingRenderer 추가
3. ✅ 레이어 합성 파이프라인
4. ✅ Bitmap 캐싱 (RenderCache 확장)
5. ✅ Paint 풀링 (TextRenderer 최적화)
6. ✅ 60Hz 성능 목표

### 10.3 LayerManager 초기화 (Phase 2)

**EditorActivity 초기화 패턴**:

```kotlin
class EditorActivity : AppCompatActivity() {
    private fun initializeRendering() {
        // 1. LayerManager 생성
        val layerManager = LayerManager()

        // 2. 레이어 생성 및 등록
        val textLayer = TextLayer(
            positionCalculator, textRenderer,
            viewportManager, renderCache
        )
        val handwritingLayer = HandwritingLayer(
            handwritingRenderer, viewportManager
        )

        layerManager.addLayer(textLayer)
        layerManager.addLayer(handwritingLayer)

        // 3. CompositeRenderer 생성
        val compositeRenderer = CompositeRenderer(layerManager)

        // 4. RenderingPipeline 생성
        val pipeline = RenderingPipeline(
            positionCalculator = positionCalculator,
            compositeRenderer = compositeRenderer
        )

        // 5. MainEditorView 설정
        editorView.setRenderingPipeline(pipeline)
    }
}
```

**초기화 순서 중요성**:
1. LayerManager 먼저 생성
2. 레이어 등록 (Z-Order 자동 정렬)
3. CompositeRenderer 연결
4. RenderingPipeline 통합

---

## 11. 부록

### 11.1 Canvas API 주요 메서드

| 메서드 | 용도 | MVP 사용 |
|--------|------|---------|
| `drawText(text, x, y, paint)` | 텍스트 그리기 | ✅ |
| `drawLine(x1, y1, x2, y2, paint)` | 선 그리기 (커서) | ✅ |
| `drawRect(rect, paint)` | 사각형 그리기 (용지, 커서) | ✅ |
| `drawPath(path, paint)` | 경로 그리기 (손글씨) | ❌ (Phase 2) |
| `save()` / `restore()` | Canvas 상태 저장/복원 | ❌ (Phase 3) |

### 11.2 Paint 속성 설정

| 속성 | 용도 | MVP 사용 |
|------|------|---------|
| `typeface` | 폰트 패밀리, 스타일 | ✅ |
| `textSize` | 폰트 크기 | ✅ |
| `color` | 텍스트 색상 | ✅ |
| `isAntiAlias` | 안티앨리어싱 | ✅ |
| `isUnderlineText` | 밑줄 | ✅ |
| `strokeWidth` | 선 두께 (커서) | ✅ |
| `style` | FILL / STROKE | ✅ |

### 11.3 용어 정의

| 용어 | 정의 |
|------|------|
| **Rendering Pipeline** | 데이터 → 화면 출력까지의 전체 과정 |
| **Canvas** | Android 2D 그래픽 API, 픽셀 단위 렌더링 |
| **Paint** | Canvas 그리기 속성 (색상, 폰트, 스타일 등) |
| **Viewport** | 화면에 보이는 영역 (가시 영역) |
| **Invalidation** | 무효화, 재렌더링 필요 표시 |
| **Baseline** | 텍스트 렌더링 기준선 (Y 좌표) |
| **Composing Text** | IME에서 조합 중인 텍스트 |
| **Baseline Cache** | Paragraph별 baseline Y 좌표 캐싱 시스템 |

### 11.4 Phase 1.5+ 관련 문서

**아키텍처 원칙 문서**:
- `/workspaces/Docunote/Worklogs/Archive/20251013/20251013-180115-design-architect-방안B-vs-방안C-CleanArchitecture비교.md`
  - Paint 생성 책임 분리 원칙
  - Clean Architecture 원칙 (SRP, OCP, DIP)
  - 방안 B vs 방안 C 비교 분석

**Phase 1.5+ 개선 보고서**:
- Composing 텍스트 렌더링 위임
- 커서 메트릭 계산 TextRenderer 위임
- Baseline 캐싱 시스템

### 11.5 참고 문서

**HLD 참조**:
- HLD 0.11 섹션 3.2.8: 렌더링 모듈 개요
- HLD 0.11 섹션 8.1.8: RenderingEngine 인터페이스

**관련 LLD**:
- 레이아웃 모듈 LLD v0.1-MVP: 좌표 변환 및 레이아웃 계산
- 문서 관리 모듈 LLD v0.1-MVP: Document 도메인 모델
- 텍스트 편집 모듈 LLD 0.5: 커서 관리

**외부 문서**:
- Android Canvas API: https://developer.android.com/reference/android/graphics/Canvas
- Android Paint API: https://developer.android.com/reference/android/graphics/Paint
- Android View 렌더링: https://developer.android.com/guide/topics/ui/how-android-draws

---

## 부록 B: MVP vs 완전 버전 비교

| 기능 | MVP Phase 1 | Phase 1.5+ | Phase 2 | Phase 3 |
|------|-----------|-----------|---------|---------|
| **렌더링 대상** | 텍스트만 | + IME | + 손글씨 | + 도형/이미지/수식 |
| **레이어** | 단일 레이어 | 단일 레이어 | 2개 레이어 | 5개 레이어 |
| **무효화** | 전체 or Paragraph | + Baseline 캐싱 | 레이어별 무효화 | 더티 렉트 |
| **캐싱** | 무효화 추적만 | 무효화 추적만 | Bitmap 캐싱 | 전체 레이어 캐싱 |
| **성능 목표** | 30Hz+ | 30Hz+ | 60Hz | 120Hz |
| **최적화** | 뷰포트 부분 렌더링 | + DPI 캐싱 | Paint 풀링 | GPU 가속 |
| **아키텍처 원칙** | 기본 분리 | Clean Architecture 강화 | 유지 | 유지 |

---

## 부록 C: 재작업 리스크 평가

| 항목 | 리스크 수준 | 설명 |
|------|----------|------|
| **레이어 시스템 도입** | 🟡 중간 | RenderingPipeline 리팩토링 필요 |
| **더블 버퍼링** | 🟢 낮음 | 내부 구현만 변경 |
| **Bitmap 캐싱** | 🟢 낮음 | RenderCache 확장 |
| **Paint 풀링** | 🟢 낮음 | TextRenderer 내부 최적화 (Phase 1.5+ 중앙화 기반) |
| **Hardware Acceleration** | 🟡 중간 | RenderScript/Vulkan 도입 |

**전체 재작업 리스크**: 🟢 낮음 (Phase 1.5+ 아키텍처 개선 덕분)

---

## 부록 D: Phase 3+ 확장 계획

### 추가 레이어 (Phase 3+)

| 레이어 | Z-Order | 책임 | 우선순위 |
|--------|---------|------|---------|
| ShapeLayer | 300 | 도형 렌더링 (선, 사각형, 다각형, 화살표, 텍스트 상자) | 높음 |
| ImageLayer | 400 | 이미지 렌더링 (삽입, 변환, 크롭) | 높음 |
| FormulaLayer | 500 | 수식 렌더링 (LaTeX → 이미지) | 중간 |
| CursorLayer | 1000 | 커서 렌더링 (최상위) | 낮음 |

### 확장 방법

**1. 새 레이어 추가**:
```kotlin
class ShapeLayer(
    override val id: String = "shape_layer",
    override val zOrder: Int = 300
) : Layer {
    override fun render(canvas: Canvas, viewport: Rect, dpi: Float) {
        // Shape 렌더링 로직
    }
}
```

**2. LayerManager 등록**:
```kotlin
layerManager.addLayer(ShapeLayer())
layerManager.addLayer(ImageLayer())
layerManager.addLayer(FormulaLayer())
```

**3. 기존 코드 수정 불필요** (OCP 원칙):
- LayerManager가 Z-Order 기반 자동 정렬
- CompositeRenderer가 자동으로 새 레이어 렌더링
- RenderingPipeline 수정 없음

### 성능 목표 (Phase 3)

| 항목 | 목표 | 전략 |
|------|------|------|
| FPS | 120Hz | GPU 가속 (RenderScript/Vulkan) |
| 메모리 | < 100MB | 레이어별 Bitmap 캐싱 + LRU |
| 레이어 합성 | < 8ms | 더블 버퍼링 + 병렬 렌더링 |
| 오버헤드 | < 3% | 최적화된 Z-Order 관리 |

### 기술 스택 확장

**GPU 가속**:
- RenderScript (Android 12+)
- Vulkan (고성능 디바이스)

**고급 캐싱**:
- 레이어별 Bitmap 캐싱
- LRU 캐시 정책
- 디스크 캐싱 (대용량 문서)

**병렬 렌더링**:
- 레이어별 독립적 렌더 스레드
- 더블 버퍼링

---

**문서 종료**
