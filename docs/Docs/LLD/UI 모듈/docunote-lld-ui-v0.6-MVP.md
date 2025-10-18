# Docunote UI 모듈 LLD - MVP Phase 2 렌더링 아키텍처 완성

## 문서 정보

**문서 번호**: DOC-LLD-UI-MVP-006
**버전**: v0.6 (MVP Phase 2 - 렌더링 아키텍처 완성)
**작성일**: 2025-10-16
**작성자**: design-architect (Claude)
**기준 문서**:
- UI 모듈 LLD v0.5-MVP
- 렌더링 모듈 LLD v0.2-MVP
- 렌더링 아키텍처 완성 작업 계획 (20251016-143229)
- Phase 2 개발 계획 v1.0

---

## 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|-----------|
| 0.1 | 2025-10-07 | MVP Phase 1 초기 버전 작성 (텍스트 편집 UI만) |
| 0.2 | 2025-10-07 | HTML 프리뷰 디자인에 맞게 3단 레이아웃 반영 |
| 0.3 | 2025-10-14 | 실제 구현 반영: Font Family UI 추가, Phase 1.5+ 개선사항, SAF 저장/불러오기 |
| 0.4 | 2025-10-15 | **Phase 2 InputHandlerManager 재설계 반영**: ViewModel 이동, TextInputViewProvider 인터페이스, MVVM 완성 |
| 0.5 | 2025-10-15 | **Viewport 좌표 변환 개선**: MainEditorView에서 PositionCalculator에 viewport 상태 제공, 좌표 공간 명확화 |
| 0.6 | 2025-10-16 | **렌더링 아키텍처 완성**: MainEditorView에서 Paint 생성 책임 완전 제거, TextRenderer에 measureWidthPixel() 추가 |

## v0.6 주요 변경사항

### 렌더링 아키텍처 100% Clean Architecture 달성

**문제 상황**:
- MainEditorView에 `createPaintForRun()` 메서드 존재 (Paint 생성 중복)
- `getCursorScreenPosition()`에서 직접 Paint 생성 및 텍스트 너비 측정
- TextRenderer와 MainEditorView 간 Paint 생성 책임 중복

**해결 방안**:
1. **MainEditorView에서 Paint 생성 완전 제거**
   - `createPaintForRun()` 메서드 완전 삭제 (Line 476-495)
   - Paint 생성 책임을 TextRenderer에 100% 위임

2. **TextRenderer에 measureWidthPixel() 추가**
   - `measureWidthPixel(run: Run, text: String): Float` 메서드 신규 추가
   - Run의 서식을 적용한 텍스트 너비를 픽셀 단위로 반환
   - 내부적으로 Paint 생성 후 측정

3. **MainEditorView.getCursorScreenPosition() 수정**
   - 기존: `val paint = createPaintForRun(run)` → `val textWidth = paint.measureText(text)`
   - 변경: `val textWidth = viewModel.renderingPipeline.textRenderer.measureWidthPixel(run, text)`
   - Paint 생성 없이 TextRenderer 위임

**구현 완료 상태**:
- ✅ `createPaintForRun()` 메서드 완전 제거
- ✅ `measureWidthPixel()` 메서드 TextRenderer에 추가
- ✅ `getCursorScreenPosition()` TextRenderer 사용으로 변경
- ✅ 테스트 100% 통과 (265/265)

**설계 개선 효과**:
- **Clean Architecture 100% 달성**: MainEditorView가 Paint 객체를 전혀 생성하지 않음
- **SRP 준수**: View는 렌더링만, TextRenderer가 메트릭 계산 담당
- **중복 코드 제거**: createPaintForRun()과 TextRenderer.createPaint() 중복 해소
- **일관성 보장**: 모든 텍스트 메트릭 계산이 TextRenderer를 통해 수행

---

**(v0.5의 모든 내용은 그대로 유지됩니다. 이하 v0.6에서 추가/변경된 섹션만 기술합니다.)**

---

## v0.5 주요 변경사항

### Viewport 상태 관리 책임 추가

**문제 상황**:
- Phase 2 손글씨 기능 구현 중 좌표 불일치 문제 발견 (96px 오프셋)
- 원인: 헤더 영역(96px)과 스크롤(scrollY)을 PositionCalculator가 인식하지 못함
- 영향: HandwritingInputHandler가 스크린 좌표를 직접 전달하여 잘못된 위치에 스트로크 생성

**해결 방안 (Solution B 적용)**:
1. **PositionCalculator Viewport 기능 추가**
   - `setViewportState(headerHeightPx, scrollY)` 메서드 추가
   - 내부적으로 Screen Space → Content Space → Document Space 3단계 변환 수행

2. **MainEditorView 책임 확장**
   - PositionCalculator에 viewport 상태 제공
   - `onDraw()` 및 `onSizeChanged()`에서 `setViewportState()` 호출

3. **좌표 공간 명확화**
   - **Screen Space**: 터치 이벤트 원시 좌표 (화면 기준)
   - **Content Space**: 뷰포트 조정 좌표 (문서 컨텐츠 기준)
   - **Document Space**: EMU 좌표 (문서 구조 기준)

**구현 완료 상태**:
- ✅ MainEditorView.onDraw()에서 setViewportState() 호출
- ✅ MainEditorView.onSizeChanged()에서 초기 viewport 설정
- ✅ 테스트 247/247 통과
- ✅ 좌표 불일치 문제 해결 확인

**설계 개선 효과**:
- MainEditorView가 viewport 상태의 단일 출처 (Single Source of Truth)
- PositionCalculator가 모든 좌표 변환 책임 수행
- InputHandler들은 뷰포트 조정 불필요
- 일관된 좌표 변환 보장

---

**(v0.4의 모든 내용은 그대로 유지됩니다. 이하 v0.5에서 추가/변경된 섹션만 기술합니다.)**

---

## 3. 핵심 클래스 설계 (v0.5 업데이트)

### 3.2 MainEditorView (v0.5 확장)

#### 3.2.1 책임

**v0.4 책임 (유지)**:
- Custom View 기반 문서 렌더링
- 터치 이벤트를 ViewModel로 전달
- RenderingPipeline 통합
- 스크롤 처리 (OverScroller)

**v0.5 추가 책임**:
- ✅ **Viewport 상태 관리 및 제공**: PositionCalculator에 headerHeightPx, scrollY 제공
- ✅ **매 프레임 viewport 업데이트**: onDraw()에서 setViewportState() 호출
- ✅ **좌표 공간 일관성 보장**: 모든 입력 모드에서 동일한 viewport 정보 제공

#### 3.2.2 구현 (v0.5 업데이트)

```kotlin
/**
 * 메인 편집 뷰 (MVP Phase 2 - Viewport 개선)
 *
 * 책임:
 * - 문서 렌더링 (RenderingPipeline 사용)
 * - 터치 이벤트를 ViewModel로 전달
 * - 스크롤 처리 (OverScroller)
 * - **Viewport 상태 관리 및 제공** (v0.5 추가)
 *
 * Viewport 상태:
 * - headerHeightPx: 상단 고정 UI 높이 (EditorToolbar + InputModePanel = 96px)
 * - scrollY: 현재 스크롤 오프셋
 *
 * Viewport 제공 시점:
 * - onDraw(): 매 렌더링 프레임 (scrollY 업데이트)
 * - onSizeChanged(): 뷰 크기 변경 시 (초기화)
 */
class MainEditorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    lateinit var viewModel: EditorViewModel

    // 스크롤 관리
    private val scroller = OverScroller(context)
    private var scrollY: Int = 0

    // ========================================
    // Viewport 상태 (v0.5)
    // ========================================

    companion object {
        /**
         * 헤더 영역 높이 (픽셀)
         *
         * EditorToolbar + InputModePanel 합산 높이
         * dimens.xml: header_height = 96dp
         * density 1.0 기준: 96px
         *
         * LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT (30pt)와 연관:
         * - 30pt ≈ 40px (160 DPI 기준)
         * - 96px 헤더 + 40px 오프셋 = 136px 총 여백
         */
        private const val HEADER_HEIGHT_PX = 96f
    }

    // ========================================
    // 렌더링 (v0.5 업데이트)
    // ========================================

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // ========================================
        // v0.5: Viewport 상태 업데이트 (매 프레임)
        // ========================================

        viewModel.positionCalculator.setViewportState(
            headerHeightPx = HEADER_HEIGHT_PX,
            scrollY = scrollY.toFloat()
        )

        // ========================================
        // 렌더링 파이프라인 실행
        // ========================================

        // 1. Document 렌더링 (텍스트 + 완성된 손글씨)
        viewModel.renderingPipeline.renderDocument(canvas, document) { paragraph ->
            viewModel.getParagraphBounds(paragraph)
        }

        // 2. 그리는 중인 스트로크 렌더링 (실시간)
        viewModel.strokeEngine.getCurrentStroke()?.let { stroke ->
            handwritingRenderer.renderStrokeInProgress(canvas, stroke)
        }

        // 3. 커서 렌더링 (텍스트 모드일 때만)
        if (viewModel.viewState.value.inputMode == InputMode.TextInput) {
            renderCursor(canvas)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)

        // ========================================
        // v0.5: 화면 크기 및 Viewport 상태 초기화
        // ========================================

        // 1. PositionCalculator에 화면 크기 설정
        viewModel.positionCalculator.setScreenSize(w.toFloat(), h.toFloat())

        // 2. Viewport 상태 초기화
        viewModel.positionCalculator.setViewportState(
            headerHeightPx = HEADER_HEIGHT_PX,
            scrollY = scrollY.toFloat()
        )

        // 3. 스크롤 범위 재계산
        updateScrollRange()
    }

    // ========================================
    // 터치 이벤트 처리 (v0.4 유지)
    // ========================================

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // v0.5: 좌표 조정 불필요 - PositionCalculator가 viewport 변환 수행
        return viewModel.handleTouchEvent(event) || super.onTouchEvent(event)
    }

    // ========================================
    // 스크롤 처리 (v0.4 유지, v0.5 주석 추가)
    // ========================================

    private fun updateScrollRange() {
        // 문서 전체 높이 가져오기
        val documentHeightEMU = viewModel.layoutEngine.getDocumentHeight()
        val dpi = viewModel.positionCalculator.getDPI()
        val documentHeightPx = CoordinateSystem.emuToPixel(documentHeightEMU, dpi)

        // 스크롤 가능 범위 계산
        val viewportHeight = height - HEADER_HEIGHT_PX
        maxScrollY = max(0, (documentHeightPx - viewportHeight).toInt())
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollY = scroller.currY.coerceIn(0, maxScrollY)
            invalidate()
        }
    }

    // ========================================
    // 커서 렌더링 (v0.4 유지)
    // ========================================

    private fun renderCursor(canvas: Canvas) {
        // 커서 렌더링 로직 (변경 없음)
        // ...
    }
}
```

#### 3.2.3 Viewport 상태 제공 플로우 (v0.5 신규)

**플로우 다이어그램**:

```mermaid
sequenceDiagram
    participant Android as Android System
    participant MEV as MainEditorView
    participant PC as PositionCalculator
    participant IH as InputHandler

    Note over Android,PC: 뷰 크기 변경 시

    Android->>MEV: onSizeChanged(w, h)
    MEV->>PC: setScreenSize(w, h)
    MEV->>PC: setViewportState(96px, scrollY)

    Note over Android,IH: 렌더링 프레임마다

    Android->>MEV: onDraw(canvas)
    MEV->>PC: setViewportState(96px, scrollY)
    Note over PC: viewport 상태 업데이트<br/>headerHeightPx = 96<br/>scrollY = 현재 스크롤

    MEV->>MEV: renderDocument(...)

    Note over Android,IH: 터치 이벤트 발생

    Android->>MEV: onTouchEvent(event)
    MEV->>IH: handleTouchEvent(event)
    IH->>PC: screenToDocumentEMU(x, y)
    Note over PC: viewport 변환 자동 적용<br/>Screen → Content → Document

    PC-->>IH: DocumentCoordinate (정확한 EMU 좌표)
```

#### 3.2.4 v0.4 대비 변경사항

| 항목 | v0.4 | v0.5 | 변경 이유 |
|------|------|------|----------|
| `onDraw()` | 렌더링만 | **setViewportState() 호출 추가** | 매 프레임 viewport 업데이트 |
| `onSizeChanged()` | 화면 크기 설정 | **setViewportState() 호출 추가** | 초기 viewport 설정 |
| `HEADER_HEIGHT_PX` | 암묵적 | **명시적 상수 정의** | viewport 계산 명확화 |
| 좌표 조정 | 일부 InputHandler | **PositionCalculator 집중** | 책임 중앙화 |

---

## 4. 좌표 처리 플로우 (v0.5 신규 섹션)

### 4.1 좌표 공간 정의

**3가지 좌표 공간**:

1. **Screen Space** (화면 좌표 공간)
   - **정의**: 터치 이벤트의 원시 좌표, 화면 좌상단 기준 (0, 0)
   - **범위**: (0, 0) ~ (screenWidth, screenHeight)
   - **단위**: 픽셀 (Pixel)
   - **사용처**: `MotionEvent.x`, `MotionEvent.y`
   - **특징**: 헤더 영역 및 스크롤 미고려

2. **Content Space** (컨텐츠 좌표 공간)
   - **정의**: 문서 컨텐츠 영역 기준 좌표, 헤더 및 스크롤 반영
   - **변환**: `contentY = screenY + scrollY - headerHeightPx`
   - **단위**: 픽셀 (Pixel)
   - **사용처**: PositionCalculator 내부 변환 단계
   - **특징**: 뷰포트 오프셋 적용, DPI 미고려

3. **Document Space** (문서 좌표 공간)
   - **정의**: 디바이스 독립적 문서 구조 좌표, .docx 표준 준수
   - **단위**: EMU (English Metric Unit)
   - **사용처**: Document, Section, Paragraph, Run 좌표 저장
   - **특징**: DPI 독립적, 줌/스크롤 독립적

### 4.2 Viewport 변환 상세

**변환 공식**:

```
Screen Space → Content Space:
  contentX = screenX
  contentY = screenY + scrollY - headerHeightPx

Content Space → Document Space:
  emuX = pixelToEMU(contentX, dpi)
  emuY = pixelToEMU(contentY, dpi)
```

**시각적 표현**:

```
┌─────────────────────────────────────────┐
│          Screen Space (화면)            │  ← MotionEvent.x, .y
│  ┌───────────────────────────────────┐  │
│  │ 헤더 영역 (96px)                 │  │
│  │ - EditorToolbar                   │  │
│  │ - InputModePanel                  │  │
│  ├───────────────────────────────────┤  │ ← screenY = 96
│  │                                   │  │
│  │   Content Space (컨텐츠)         │  │ ← contentY = 0
│  │   ┌─────────────────────┐        │  │
│  │   │ Document Space      │        │  │ ← emuY = 0
│  │   │ (문서 구조)         │        │  │
│  │   │                     │        │  │
│  │   │  FIRST_PARAGRAPH_   │        │  │
│  │   │  OFFSET_PT (30pt)   │        │  │
│  │   │  ↓                  │        │  │
│  │   │  Paragraph 1        │        │  │
│  │   │  Paragraph 2        │        │  │
│  │   │  ...                │        │  │
│  │   └─────────────────────┘        │  │
│  │                                   │  │
│  └───────────────────────────────────┘  │
└─────────────────────────────────────────┘
         ↑
    scrollY (스크롤 오프셋)

변환 예시:
- screenY = 200, scrollY = 500, headerHeightPx = 96
- contentY = 200 + 500 - 96 = 604
- 의미: 화면 200px 위치 → 문서 604px 위치
```

### 4.3 InputHandler 좌표 처리 비교

**v0.4 (Before)**:

```kotlin
class HandwritingInputHandler {
    private fun handleTouchDown(event: MotionEvent) {
        val screenX = event.x
        val screenY = event.y

        // ❌ InputHandler가 viewport 조정 시도 (불완전)
        // 일부 Handler는 조정하고, 일부는 안 함 → 불일치

        val (docX, docY, paragraph) = screenToDocumentEMU(screenX, screenY)
        strokeEngine.startStroke(docX, docY, paragraph)
    }
}
```

**v0.5 (After)**:

```kotlin
class HandwritingInputHandler {
    private fun handleTouchDown(event: MotionEvent) {
        val screenX = event.x
        val screenY = event.y

        // ✅ Screen Space 좌표 그대로 전달
        // PositionCalculator가 내부에서 viewport 변환 수행

        val (docX, docY, paragraph) = screenToDocumentEMU(screenX, screenY)
        strokeEngine.startStroke(docX, docY, paragraph)
    }

    private fun screenToDocumentEMU(screenX: Float, screenY: Float): Triple<Int, Int, Paragraph> {
        // ✅ PositionCalculator가 viewport 변환 자동 적용
        val documentCoordinate = positionCalculator.screenToDocumentEMU(screenX, screenY)
        return Triple(documentCoordinate.x_EMU, documentCoordinate.y_EMU, documentCoordinate.paragraph)
    }
}
```

**개선 효과**:
- ✅ InputHandler들이 viewport 조정 불필요
- ✅ 모든 입력 모드에서 일관된 좌표 변환
- ✅ 좌표 변환 로직의 중앙 집중화
- ✅ 테스트 용이성 향상

---

## 5. 설계 개선 효과

### 5.1 책임 분리 명확화

**v0.4 설계**:

```
MainEditorView (화면 렌더링)
    ↓ MotionEvent
ViewModel (비즈니스 로직)
    ↓
InputHandlerManager
    ↓
HandwritingInputHandler
    ↓ 일부 viewport 조정 시도 (❌ 불완전)
PositionCalculator
```

**v0.5 설계**:

```
MainEditorView (화면 렌더링 + Viewport 상태 제공)
    ↓ setViewportState()
PositionCalculator (모든 좌표 변환 책임)
    ↑ screenToDocumentEMU()
HandwritingInputHandler (순수 입력 로직만)
```

### 5.2 아키텍처 개선 비교

| 항목 | v0.4 | v0.5 | 개선 효과 |
|------|------|------|----------|
| **Viewport 상태 출처** | 암묵적 | **MainEditorView (명시적)** | 단일 출처 원칙 |
| **좌표 변환 책임** | 분산 (InputHandler 일부 수행) | **PositionCalculator 집중** | 중앙 집중화 |
| **InputHandler 복잡도** | 높음 (viewport 조정 포함) | **낮음 (순수 입력 로직)** | 간소화 |
| **테스트 가능성** | 중간 (viewport 상태 불명확) | **높음 (명시적 설정 가능)** | 단위 테스트 용이 |
| **좌표 공간 명확성** | 암묵적 | **명시적 (3단계 정의)** | 가독성 향상 |

### 5.3 문제 해결 검증

**문제 상황 (v0.4)**:
```
사용자가 화면 (150, 250) 터치
    ↓
HandwritingInputHandler가 (150, 250) 그대로 전달
    ↓
PositionCalculator가 viewport 미인식
    ↓
잘못된 위치: 문서 (150px, 250px) ← ❌ 96px 오프셋 누락
    ↓
결과: 스트로크가 상단에 그려짐 (의도한 위치보다 위)
```

**해결 (v0.5)**:
```
사용자가 화면 (150, 250) 터치
    ↓
MainEditorView.onDraw()에서 setViewportState(96, scrollY) 호출
    ↓
HandwritingInputHandler가 (150, 250) 전달
    ↓
PositionCalculator.screenToDocumentEMU() 내부:
  1. Screen → Content: contentY = 250 + scrollY - 96
  2. Content → Document: emuY = pixelToEMU(contentY, dpi)
    ↓
정확한 위치: 문서 (150px, contentY) ← ✅ viewport 오프셋 적용
    ↓
결과: 스트로크가 정확한 위치에 그려짐
```

---

## 6. 테스트 전략 (v0.5 추가)

### 6.1 Viewport 상태 제공 테스트

**테스트 1: onDraw()에서 viewport 업데이트**

```kotlin
@Test
fun `onDraw should update viewport state every frame`() {
    // Given
    val mainEditorView = MainEditorView(context)
    mainEditorView.viewModel = viewModel
    val canvas = Canvas()

    // When
    mainEditorView.scrollY = 200
    mainEditorView.onDraw(canvas)

    // Then
    verify(positionCalculator).setViewportState(
        headerHeightPx = 96f,
        scrollY = 200f
    )
}
```

**테스트 2: onSizeChanged()에서 초기 viewport 설정**

```kotlin
@Test
fun `onSizeChanged should initialize viewport state`() {
    // Given
    val mainEditorView = MainEditorView(context)
    mainEditorView.viewModel = viewModel

    // When
    mainEditorView.onSizeChanged(1920, 1080, 0, 0)

    // Then
    verify(positionCalculator).setScreenSize(1920f, 1080f)
    verify(positionCalculator).setViewportState(
        headerHeightPx = 96f,
        scrollY = 0f
    )
}
```

### 6.2 통합 테스트

**시나리오: 스크롤 후 손글씨 입력**

```kotlin
@Test
fun `handwriting stroke should be placed correctly after scrolling`() {
    // Given
    val mainEditorView = MainEditorView(context)
    mainEditorView.viewModel = viewModel
    mainEditorView.scrollY = 500

    // When
    mainEditorView.onDraw(Canvas())  // viewport 업데이트
    val event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 150f, 250f, 0)
    mainEditorView.onTouchEvent(event)

    // Then
    val expectedContentY = 250 + 500 - 96  // 654
    val expectedEmuY = CoordinateSystem.pixelToEMU(654f, viewModel.positionCalculator.getDPI())

    val stroke = viewModel.strokeEngine.getCurrentStroke()
    assertEquals(expectedEmuY, stroke!!.points[0].y)
}
```

---

## 7. 마이그레이션 가이드 (v0.4 → v0.5)

### 7.1 MainEditorView 수정

**Step 1: HEADER_HEIGHT_PX 상수 추가**

```kotlin
class MainEditorView {
    companion object {
        private const val HEADER_HEIGHT_PX = 96f
    }
}
```

**Step 2: onDraw()에 setViewportState() 추가**

```kotlin
override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)

    // ✅ 추가: Viewport 상태 업데이트
    viewModel.positionCalculator.setViewportState(
        headerHeightPx = HEADER_HEIGHT_PX,
        scrollY = scrollY.toFloat()
    )

    // 기존 렌더링 로직...
}
```

**Step 3: onSizeChanged()에 setViewportState() 추가**

```kotlin
override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
    super.onSizeChanged(w, h, oldw, oldh)

    viewModel.positionCalculator.setScreenSize(w.toFloat(), h.toFloat())

    // ✅ 추가: Viewport 상태 초기화
    viewModel.positionCalculator.setViewportState(
        headerHeightPx = HEADER_HEIGHT_PX,
        scrollY = scrollY.toFloat()
    )

    updateScrollRange()
}
```

### 7.2 InputHandler 정리 (선택적)

**HandwritingInputHandler** (변경 불필요):
- 이미 Screen Space 좌표를 그대로 전달하므로 수정 불필요
- PositionCalculator가 자동으로 viewport 변환 수행

**TextInputHandler** (변경 불필요):
- 텍스트 입력은 커서 위치 기반이므로 viewport 영향 없음

---

## 8. 구현 체크리스트 (v0.5)

### 8.1 MainEditorView

- [x] `HEADER_HEIGHT_PX` 상수 정의
- [x] `onDraw()`에 `setViewportState()` 호출 추가
- [x] `onSizeChanged()`에 `setViewportState()` 호출 추가
- [x] viewport 상태 주석 문서화
- [x] 통합 테스트 추가

### 8.2 PositionCalculator (레이아웃 모듈)

- [x] `setViewportState()` 메서드 구현
- [x] `screenToContentSpace()` 내부 메서드 구현
- [x] `contentToDocumentEMU()` 내부 메서드 구현
- [x] `screenToDocumentEMU()` 3단계 파이프라인 적용
- [x] 단위 테스트 추가 (viewport 변환)

---

## 9. 참고 자료

### 9.1 관련 문서

- **UI 모듈 LLD v0.4-MVP**: Phase 2 InputHandlerManager 재설계
- **레이아웃 모듈 LLD v0.3-MVP**: Viewport 좌표 변환 설계
- **HLD 0.12**: 섹션 3.2.9 (UI 모듈), 8.1.12 (인터페이스)
- **필기 좌표 불일치 문제 분석**: `Worklogs/20251015/20251015-134415-design-architect-필기좌표불일치문제분석.md`
- **필기 좌표 수정 완료**: `Worklogs/20251015/20251015-144914-docunote-android-developer-필기좌표수정완료-방안B.md`

### 9.2 실제 구현 코드

- `app/src/main/java/com/starpiece/docunote/ui/editor/`
  - `MainEditorView.kt` (v0.5: viewport 상태 제공)
  - `EditorActivity.kt` (변경 없음)
  - `EditorViewModel.kt` (변경 없음)

### 9.3 주요 커밋

- `f817cef`: Phase 2 P0 Critical 테스트 구현 완료 (265 tests) - Viewport 변환 포함
- `36fdcb7`: Phase 2 손글씨 터치 입력 문제 수정 - Viewport 변환 적용

---

## 문서 버전 정보

**최초 작성**: 2025-10-07 (v0.1)
**수정 이력**:
- 2025-10-07 (v0.2): 3단 레이아웃 반영
- 2025-10-14 (v0.3): Font Family UI 추가, SAF 저장/불러오기
- 2025-10-15 (v0.4): InputHandlerManager 재설계 (ViewModel 이동)
- 2025-10-15 (v0.5): **Viewport 좌표 변환 개선 (MainEditorView 책임 확장)**
- 2025-10-16 (v0.6): **렌더링 아키텍처 완성 (Paint 생성 책임 완전 제거)**

**다음 버전 계획**: Phase 3 시작 시 v0.7 작성 (줌 기능, 복잡한 레이아웃)

**작성자**: design-architect (Claude)
**리뷰어**: (리뷰 후 추가)
**승인자**: (승인 후 추가)

---

**문서 끝**
