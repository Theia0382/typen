# Docunote 렌더링 모듈 LLD - MVP Phase 1

## 문서 정보

**문서 번호**: DOC-LLD-RENDERING-MVP-001
**버전**: v0.1 (MVP Phase 1 간소화 버전)
**작성일**: 2025-10-07
**작성자**: design-architect (Claude)
**기준 문서**:
- HLD 0.11 (섹션 3.2.8, 8.1.8)
- MVP 로드맵 v0.1 (섹션 3.2.4)
- 레이아웃 모듈 LLD v0.1-MVP
- 문서 관리 모듈 LLD v0.1-MVP
- 텍스트 편집 모듈 LLD 0.5

---

## 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|-----------|
| 0.1 | 2025-10-07 | MVP Phase 1 초기 버전 작성 (텍스트 전용) |

---

## 1. 모듈 개요

### 1.1 MVP 범위 정의

본 문서는 **MVP Phase 1 (최소 기능 프로토타입)** 에 필요한 렌더링 모듈의 간소화된 설계를 다룹니다.

**MVP 철학**: "복잡한 레이어 시스템보다 동작하는 텍스트 렌더링이 더 많은 것을 가르쳐준다"

#### 포함 기능 (MVP Phase 1)

✅ **텍스트 렌더링 (단일 레이어)**
- Canvas API로 Run 단위 텍스트 렌더링
- 기본 서식 반영 (Bold, Italic, FontSize, FontFamily)
- 단락 정렬 (Left, Center, Right)

✅ **커서 렌더링**
- 현재 커서 위치 표시
- 깜박임 애니메이션

✅ **뷰포트 관리**
- 현재 화면 영역만 렌더링 (부분 렌더링)
- 스크롤 위치 반영

✅ **무효화 메커니즘**
- 변경된 단락만 재렌더링
- 전체 화면 갱신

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
3. **뷰포트 관리**: 화면 영역 기반 부분 렌더링
4. **무효화 관리**: 변경된 영역 추적 및 재렌더링

**렌더링 모듈이 하지 않는 것**:

- ❌ 레이아웃 계산 (Layout Module 책임)
- ❌ 텍스트 편집 로직 (Text Editor Module 책임)
- ❌ 사용자 입력 처리 (UI Module 책임)
- ❌ 파일 I/O (Document Management Module 책임)

### 1.3 다른 모듈과의 관계

```mermaid
flowchart TD
    UI[UI Module<br/>MainEditorView] -->|렌더링 요청| RE[Rendering Engine]

    RE -->|레이아웃 조회| LE[Layout Module<br/>LayoutEngine]
    RE -->|문서 구조 조회| DOC[Document Management<br/>Document]
    RE -->|커서 위치 조회| TE[Text Editor Module<br/>CursorManager]

    RE -->|Canvas.drawText| TR[TextRenderer]
    RE -->|Canvas.drawLine| CR[CursorRenderer]

    TR -->|좌표 변환| PC[Layout Module<br/>PositionCalculator]

    style RE fill:#e1f5ff
    style TR fill:#fff4e1
    style CR fill:#fff4e1
```

**의존성 방향**: UI → Rendering → (Layout, Document, Text Editor)

### 1.4 확장 계획

**Phase 2에서 추가될 기능**:
- LayerManager 도입 (텍스트 레이어 + 손글씨 레이어)
- HandwritingRenderer 추가
- 레이어 합성 파이프라인
- 60Hz 성능 목표

**Phase 3에서 추가될 기능**:
- ShapeRenderer, ImageRenderer, FormulaRenderer
- 더블 버퍼링 및 Bitmap 캐싱
- Hardware acceleration
- 120Hz 최적화

---

## 2. 클래스 다이어그램

### 2.1 전체 구조

```mermaid
classDiagram
    class RenderingEngine {
        -layoutEngine: LayoutEngine
        -positionCalculator: PositionCalculator
        -textRenderer: TextRenderer
        -cursorRenderer: CursorRenderer
        -viewportManager: ViewportManager
        -invalidatedParagraphs: MutableSet~String~
        +renderDocument(canvas: Canvas, document: Document)
        +renderParagraph(canvas: Canvas, paragraph: Paragraph)
        +renderCursor(canvas: Canvas, cursorPosition: DocumentPosition)
        +invalidate(paragraph: Paragraph)
        +invalidateAll()
        +updateViewport(viewport: Rect)
    }

    class TextRenderer {
        -positionCalculator: PositionCalculator
        +renderRun(canvas: Canvas, run: Run, x: Float, y: Float)
        -createPaint(format: TextFormat): Paint
        +measureText(run: Run): SizeEMU
    }

    class CursorRenderer {
        -blinkAnimator: ValueAnimator?
        -cursorVisible: Boolean
        +render(canvas: Canvas, x: Float, y: Float, height: Float)
        +startBlink()
        +stopBlink()
        -createCursorPaint(): Paint
    }

    class ViewportManager {
        -currentViewport: Rect
        +setViewport(viewport: Rect)
        +getViewport(): Rect
        +isVisible(bounds: RectEMU): Boolean
        +getVisibleParagraphs(document: Document): List~Paragraph~
    }

    class RenderingViewModel {
        -renderingEngine: RenderingEngine
        -document: Document
        -cursorPosition: DocumentPosition
        +requestRender()
        +invalidateParagraph(paragraph: Paragraph)
        +updateViewport(viewport: Rect)
    }

    class SizeEMU {
        +width: Int
        +height: Int
    }

    RenderingEngine --> TextRenderer
    RenderingEngine --> CursorRenderer
    RenderingEngine --> ViewportManager
    RenderingEngine --> LayoutEngine
    RenderingEngine --> PositionCalculator

    TextRenderer --> PositionCalculator

    RenderingViewModel --> RenderingEngine
```

### 2.2 주요 클래스 관계

**RenderingEngine**:
- 단일 책임: 텍스트 + 커서 렌더링 조정
- 상태: invalidatedParagraphs (변경된 단락 추적)
- 의존성: TextRenderer, CursorRenderer, ViewportManager, LayoutEngine

**TextRenderer**:
- 단일 책임: Run 단위 텍스트 Canvas 렌더링
- 상태: 없음 (Pure function style)
- 의존성: PositionCalculator (좌표 변환)

**CursorRenderer**:
- 단일 책임: 커서 렌더링 및 깜박임 애니메이션
- 상태: cursorVisible (깜박임 상태)
- 의존성: Android ValueAnimator

**ViewportManager**:
- 단일 책임: 화면 영역 관리 및 가시성 판단
- 상태: currentViewport
- 의존성: LayoutEngine (Paragraph bounds 조회)

---

## 3. 핵심 클래스 설계

### 3.1 RenderingEngine

#### 3.1.1 책임

**핵심 책임**: 전체 문서 렌더링 조정 및 무효화 관리

**왜 필요한가?**
- 여러 렌더러를 조정하여 일관된 렌더링 제공
- 성능 최적화를 위한 부분 렌더링 지원
- 변경 사항 추적 및 효율적인 재렌더링

#### 3.1.2 인터페이스

```kotlin
/**
 * 렌더링 엔진 (MVP Phase 1: 텍스트 전용)
 *
 * 책임:
 * - 전체 문서 렌더링 조정
 * - 무효화 관리 (변경된 Paragraph 추적)
 * - 뷰포트 기반 부분 렌더링
 *
 * MVP 간소화:
 * - 단일 레이어 (텍스트만)
 * - LayerManager 없음
 * - 단순 무효화 (전체 vs Paragraph 단위)
 *
 * Phase 2 확장:
 * - LayerManager 도입
 * - 손글씨 레이어 추가
 * - 레이어별 무효화
 */
class RenderingEngine(
    private val layoutEngine: LayoutEngine,
    private val positionCalculator: PositionCalculator,
    private val textRenderer: TextRenderer = TextRenderer(positionCalculator),
    private val cursorRenderer: CursorRenderer = CursorRenderer(),
    private val viewportManager: ViewportManager = ViewportManager(layoutEngine)
) {
    // 무효화된 Paragraph ID 집합
    private val invalidatedParagraphs: MutableSet<String> = mutableSetOf()

    /**
     * 전체 문서 렌더링
     *
     * @param canvas Android Canvas 객체
     * @param document 렌더링할 문서
     *
     * 플로우:
     * 1. ViewportManager로 가시 영역 Paragraph 조회
     * 2. 각 Paragraph 렌더링 (무효화된 것 또는 전체)
     * 3. 커서 렌더링
     *
     * MVP 간소화:
     * - 모든 가시 Paragraph 렌더링 (선택적 렌더링 없음)
     * - 단순 순차 렌더링 (병렬 처리 없음)
     */
    fun renderDocument(
        canvas: Canvas,
        document: Document,
        cursorPosition: DocumentPosition? = null
    ) {
        // 1. 가시 영역 Paragraph 조회
        val visibleParagraphs = viewportManager.getVisibleParagraphs(document)

        // 2. 각 Paragraph 렌더링
        visibleParagraphs.forEach { paragraph ->
            // MVP: 모든 Paragraph 렌더링 (무효화 무시)
            // Phase 2+: if (invalidatedParagraphs.contains(paragraph.id))
            renderParagraph(canvas, paragraph)
        }

        // 3. 커서 렌더링
        cursorPosition?.let { position ->
            renderCursor(canvas, position)
        }

        // 4. 무효화 목록 초기화
        invalidatedParagraphs.clear()
    }

    /**
     * 단일 Paragraph 렌더링
     *
     * @param canvas Android Canvas 객체
     * @param paragraph 렌더링할 Paragraph
     *
     * 플로우:
     * 1. LayoutEngine에서 Paragraph bounds 조회
     * 2. bounds → 화면 좌표 변환
     * 3. 각 Run 렌더링
     */
    fun renderParagraph(canvas: Canvas, paragraph: Paragraph) {
        // 1. Paragraph 경계 조회
        val bounds = layoutEngine.getParagraphBounds(paragraph)

        if (bounds.isEmpty()) {
            return  // 레이아웃 미계산 시 스킵
        }

        // 2. 화면 좌표로 변환
        val topLeft = positionCalculator.documentToScreenPixel(bounds.left, bounds.top)

        // 3. Run별 렌더링
        var currentX = topLeft.x
        val baselineY = topLeft.y

        paragraph.runs.forEach { run ->
            textRenderer.renderRun(canvas, run, currentX, baselineY)

            // 다음 Run 위치 계산
            val runSize = textRenderer.measureText(run)
            val runWidthPixel = CoordinateSystem.emuToPixel(
                runSize.width,
                canvas.density.toFloat()
            )
            currentX += runWidthPixel
        }
    }

    /**
     * 커서 렌더링
     *
     * @param canvas Android Canvas 객체
     * @param cursorPosition 커서 위치
     *
     * 플로우:
     * 1. Paragraph bounds 조회
     * 2. 커서 화면 좌표 계산
     * 3. CursorRenderer로 렌더링
     */
    fun renderCursor(canvas: Canvas, cursorPosition: DocumentPosition) {
        val paragraph = cursorPosition.paragraph
        val bounds = layoutEngine.getParagraphBounds(paragraph)

        if (bounds.isEmpty()) {
            return
        }

        // MVP: Paragraph 시작점에 커서 표시
        // Phase 2+: Run 및 offset 정확히 계산
        val topLeft = positionCalculator.documentToScreenPixel(bounds.left, bounds.top)
        val cursorHeight = CoordinateSystem.emuToPixel(bounds.height, canvas.density.toFloat())

        cursorRenderer.render(canvas, topLeft.x, topLeft.y, cursorHeight)
    }

    /**
     * 특정 Paragraph 무효화
     *
     * @param paragraph 변경된 Paragraph
     *
     * MVP: 무효화 추적만, 실제 재렌더링은 renderDocument() 호출 시
     * Phase 2+: 자동 재렌더링 트리거
     */
    fun invalidate(paragraph: Paragraph) {
        invalidatedParagraphs.add(paragraph.id)
    }

    /**
     * 전체 화면 무효화
     *
     * 용도: 스크롤, 줌, 전체 문서 변경 시
     */
    fun invalidateAll() {
        invalidatedParagraphs.clear()
        // MVP: 다음 renderDocument() 호출 시 전체 렌더링
    }

    /**
     * 뷰포트 업데이트
     *
     * @param viewport 새로운 화면 영역 (픽셀 좌표)
     *
     * 용도: 스크롤 시 호출
     */
    fun updateViewport(viewport: Rect) {
        viewportManager.setViewport(viewport)
        invalidateAll()  // 뷰포트 변경 시 전체 재렌더링
    }
}

/**
 * Canvas 확장 프로퍼티 (DPI 조회 편의성)
 */
private val Canvas.density: Int
    get() = this.density.toInt()  // DisplayMetrics에서 가져옴 (실제 구현 시)
```

---

### 3.2 TextRenderer

#### 3.2.1 책임

**핵심 책임**: Run 단위 텍스트를 Canvas에 렌더링

**왜 필요한가?**
- 텍스트 서식을 Paint 객체로 변환
- Android Canvas API를 이용한 실제 그리기
- 텍스트 크기 측정 (레이아웃 계산용)

#### 3.2.2 인터페이스

```kotlin
/**
 * 텍스트 렌더러 (Run 단위)
 *
 * 책임:
 * - Run의 텍스트와 서식을 Canvas에 렌더링
 * - TextFormat → Paint 변환
 * - 텍스트 크기 측정
 *
 * MVP 간소화:
 * - 기본 서식만 (Bold, Italic, FontSize, FontFamily)
 * - 단순 drawText() 호출
 * - 고급 타이포그래피 제외
 *
 * Phase 2+:
 * - 밑줄, 취소선
 * - 색상, 배경색
 * - 복잡한 텍스트 정렬
 */
class TextRenderer(
    private val positionCalculator: PositionCalculator
) {
    /**
     * Run 렌더링
     *
     * @param canvas Android Canvas 객체
     * @param run 렌더링할 Run
     * @param x 시작 X 좌표 (픽셀)
     * @param y 기준선 Y 좌표 (픽셀)
     */
    fun renderRun(
        canvas: Canvas,
        run: Run,
        x: Float,
        y: Float
    ) {
        if (run.text.isEmpty()) {
            return  // 빈 텍스트는 스킵
        }

        // 1. Paint 생성 (서식 반영)
        val paint = createPaint(run.format)

        // 2. 텍스트 그리기
        canvas.drawText(run.text, x, y, paint)
    }

    /**
     * TextFormat을 Paint 객체로 변환
     *
     * @param format 텍스트 서식
     * @return 설정된 Paint 객체
     *
     * MVP: 기본 속성만 설정
     */
    private fun createPaint(format: TextFormat): Paint {
        return Paint().apply {
            // 폰트 패밀리
            typeface = Typeface.create(format.fontFamily,
                when {
                    format.bold && format.italic -> Typeface.BOLD_ITALIC
                    format.bold -> Typeface.BOLD
                    format.italic -> Typeface.ITALIC
                    else -> Typeface.NORMAL
                }
            )

            // 폰트 크기 (Half-points → Pixel 변환)
            // format.fontSize는 Half-points (220 = 11pt)
            val fontSizeInPoints = format.fontSize / 2.0f
            textSize = fontSizeInPoints  // Android는 SP/DP 단위, 여기서는 단순화

            // 색상
            color = format.color

            // 안티앨리어싱
            isAntiAlias = true

            // MVP: 밑줄은 Phase 2+
            // if (format.underline) { ... }
        }
    }

    /**
     * Run 텍스트 크기 측정
     *
     * @param run 측정할 Run
     * @return EMU 단위 크기
     *
     * 용도: LayoutEngine에서 정확한 레이아웃 계산 시 사용 (Phase 2+)
     */
    fun measureText(run: Run): SizeEMU {
        val paint = createPaint(run.format)

        // 픽셀 크기 측정
        val widthPixel = paint.measureText(run.text)
        val heightPixel = paint.fontMetrics.let {
            it.descent - it.ascent
        }

        // 픽셀 → EMU 변환 (DPI 가정: 160)
        val dpi = 160f  // MVP: 고정 DPI, Phase 3: 실제 DPI 사용
        val widthEMU = CoordinateSystem.pixelToEMU(widthPixel, dpi)
        val heightEMU = CoordinateSystem.pixelToEMU(heightPixel, dpi)

        return SizeEMU(widthEMU, heightEMU)
    }
}

/**
 * EMU 단위 크기
 */
data class SizeEMU(
    val width: Int,
    val height: Int
)
```

---

### 3.3 CursorRenderer

#### 3.3.1 책임

**핵심 책임**: 커서 렌더링 및 깜박임 애니메이션

**왜 필요한가?**
- 사용자에게 현재 입력 위치 표시
- 깜박임으로 커서가 활성화되었음을 알림

#### 3.3.2 인터페이스

```kotlin
/**
 * 커서 렌더러
 *
 * 책임:
 * - 커서 수직 라인 렌더링
 * - 깜박임 애니메이션 관리
 *
 * MVP 간소화:
 * - 단순 수직 라인
 * - 기본 깜박임 (500ms 주기)
 *
 * Phase 2+:
 * - 커서 스타일 (블록, 밑줄)
 * - 커서 색상 설정
 */
class CursorRenderer {

    // 깜박임 애니메이터
    private var blinkAnimator: ValueAnimator? = null

    // 커서 가시성 (깜박임 상태)
    private var cursorVisible: Boolean = true

    /**
     * 커서 렌더링
     *
     * @param canvas Android Canvas 객체
     * @param x 커서 X 좌표 (픽셀)
     * @param y 커서 상단 Y 좌표 (픽셀)
     * @param height 커서 높이 (픽셀)
     */
    fun render(canvas: Canvas, x: Float, y: Float, height: Float) {
        if (!cursorVisible) {
            return  // 깜박임 OFF 상태
        }

        val paint = createCursorPaint()
        canvas.drawLine(x, y, x, y + height, paint)
    }

    /**
     * 깜박임 시작
     *
     * 500ms 주기로 cursorVisible 토글
     */
    fun startBlink() {
        stopBlink()  // 기존 애니메이터 정리

        blinkAnimator = ValueAnimator.ofInt(0, 1).apply {
            duration = 500L  // 500ms 주기
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART

            addUpdateListener {
                cursorVisible = !cursorVisible
                // 실제로는 RenderingEngine에 invalidate 요청 필요
            }

            start()
        }
    }

    /**
     * 깜박임 중지
     */
    fun stopBlink() {
        blinkAnimator?.cancel()
        blinkAnimator = null
        cursorVisible = true
    }

    /**
     * 커서 Paint 생성
     */
    private fun createCursorPaint(): Paint {
        return Paint().apply {
            color = 0xFF000000.toInt()  // 검은색
            strokeWidth = 2f  // 2픽셀 두께
            style = Paint.Style.STROKE
            isAntiAlias = true
        }
    }
}
```

---

### 3.4 ViewportManager

#### 3.4.1 책임

**핵심 책임**: 화면 영역 관리 및 가시성 판단

**왜 필요한가?**
- 성능 최적화: 화면 밖 Paragraph는 렌더링 생략
- 스크롤 지원: 현재 화면 영역 추적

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
 * MVP 간소화:
 * - 단순 Rect 비교
 * - 공간 인덱싱 없음
 *
 * Phase 3:
 * - 공간 인덱싱 (R-Tree)
 * - 줌 레벨 고려
 */
class ViewportManager(
    private val layoutEngine: LayoutEngine
) {
    // 현재 화면 영역 (픽셀 좌표)
    private var currentViewport: Rect = Rect(0, 0, 0, 0)

    /**
     * 뷰포트 설정
     *
     * @param viewport 화면 영역 (픽셀 좌표)
     *
     * 용도: 스크롤 시 호출
     */
    fun setViewport(viewport: Rect) {
        currentViewport = viewport
    }

    /**
     * 현재 뷰포트 조회
     */
    fun getViewport(): Rect = currentViewport

    /**
     * 특정 영역이 화면에 보이는지 확인
     *
     * @param bounds EMU 좌표계 경계
     * @return 가시 여부
     *
     * MVP: 단순 교차 검사
     */
    fun isVisible(bounds: RectEMU): Boolean {
        // EMU → Pixel 변환 (간소화: DPI 160 가정)
        val dpi = 160f
        val left = CoordinateSystem.emuToPixel(bounds.left, dpi)
        val top = CoordinateSystem.emuToPixel(bounds.top, dpi)
        val right = CoordinateSystem.emuToPixel(bounds.right, dpi)
        val bottom = CoordinateSystem.emuToPixel(bounds.bottom, dpi)

        val boundsPixel = RectF(left, top, right, bottom)

        // 뷰포트와 교차 여부
        return currentViewport.intersects(
            boundsPixel.left.toInt(),
            boundsPixel.top.toInt(),
            boundsPixel.right.toInt(),
            boundsPixel.bottom.toInt()
        )
    }

    /**
     * 가시 Paragraph 목록 조회
     *
     * @param document 문서
     * @return 화면에 보이는 Paragraph 목록
     *
     * MVP: 순차 탐색
     * Phase 3: 공간 인덱싱으로 최적화
     */
    fun getVisibleParagraphs(document: Document): List<Paragraph> {
        val visibleParagraphs = mutableListOf<Paragraph>()

        for (section in document.sections) {
            for (paragraph in section.paragraphs) {
                val bounds = layoutEngine.getParagraphBounds(paragraph)

                if (bounds.isEmpty()) {
                    continue  // 레이아웃 미계산
                }

                if (isVisible(bounds)) {
                    visibleParagraphs.add(paragraph)
                }
            }
        }

        return visibleParagraphs
    }
}
```

---

## 4. 렌더링 파이프라인

### 4.1 전체 문서 렌더링 플로우

```mermaid
flowchart TD
    A[MainEditorView.onDraw] --> B[RenderingEngine.renderDocument]
    B --> C[ViewportManager.getVisibleParagraphs]
    C --> D{각 Paragraph}
    D --> E[LayoutEngine.getParagraphBounds]
    E --> F[PositionCalculator.documentToScreenPixel]
    F --> G{Paragraph 내 각 Run}
    G --> H[TextRenderer.renderRun]
    H --> I[TextRenderer.createPaint]
    I --> J[Canvas.drawText]
    G --> K[다음 Run]
    K --> G
    D --> L[다음 Paragraph]
    L --> D
    B --> M[RenderingEngine.renderCursor]
    M --> N[CursorRenderer.render]
    N --> O[Canvas.drawLine]
    M --> P[완료]
```

**단계별 설명**:

1. **View.onDraw() 호출**: Android 프레임워크가 렌더링 요청
2. **가시 Paragraph 조회**: ViewportManager가 화면 영역 기반 필터링
3. **Paragraph 순회**: 각 Paragraph의 bounds 조회
4. **좌표 변환**: EMU → Pixel 변환
5. **Run 렌더링**: 각 Run의 텍스트와 서식 적용
6. **Paint 생성**: TextFormat → Android Paint 변환
7. **Canvas 그리기**: 실제 drawText() 호출
8. **커서 렌더링**: 현재 커서 위치 표시

**성능 고려사항**:
- **MVP**: 모든 가시 Paragraph 매번 렌더링 (단순)
- **Phase 2**: 무효화된 Paragraph만 재렌더링
- **Phase 3**: Bitmap 캐싱, 더블 버퍼링

---

### 4.2 무효화 및 재렌더링 플로우

```mermaid
flowchart TD
    A[TextEditorEngine.insertText] --> B[TextEditorEngine.notifyTextChanged]
    B --> C[RenderingEngine.invalidate<br/>paragraph]
    C --> D[invalidatedParagraphs.add]

    E[MainEditorView.invalidate] --> F[Android View.invalidate]
    F --> G[onDraw 스케줄링]

    G --> H[RenderingEngine.renderDocument]
    H --> I{Paragraph 가시?}
    I -->|Yes| J[renderParagraph]
    I -->|No| K[스킵]

    J --> L[invalidatedParagraphs.clear]

    style C fill:#ffe1e1
    style H fill:#e1f5ff
```

**무효화 전략**:

**MVP Phase 1**:
- 변경된 Paragraph ID만 추적
- 실제 렌더링 시 모든 가시 Paragraph 렌더링 (무효화 무시)
- 간단하지만 비효율적

**Phase 2 개선**:
- 무효화된 Paragraph만 재렌더링
- 나머지는 캐시된 Bitmap 사용
- 더티 렉트(Dirty Rect) 기반 부분 업데이트

**Phase 3 최적화**:
- 레이어별 무효화
- GPU 가속 활용
- 120Hz 최적화

---

## 5. 상호작용 다이어그램

### 5.1 초기 렌더링 시퀀스

```mermaid
sequenceDiagram
    participant V as MainEditorView
    participant RE as RenderingEngine
    participant VM as ViewportManager
    participant LE as LayoutEngine
    participant TR as TextRenderer
    participant PC as PositionCalculator
    participant C as Canvas

    V->>RE: renderDocument(canvas, document)
    RE->>VM: getVisibleParagraphs(document)
    VM->>LE: getParagraphBounds(paragraph1)
    LE-->>VM: RectEMU(...)
    VM-->>RE: List<Paragraph>

    loop 각 Paragraph
        RE->>LE: getParagraphBounds(paragraph)
        LE-->>RE: bounds (EMU)
        RE->>PC: documentToScreenPixel(bounds.left, bounds.top)
        PC-->>RE: ScreenCoordinate(x, y)

        loop 각 Run
            RE->>TR: renderRun(canvas, run, x, y)
            TR->>TR: createPaint(run.format)
            TR->>C: drawText(run.text, x, y, paint)
        end
    end

    RE->>RE: renderCursor(canvas, cursorPosition)
    RE->>PC: documentToScreenPixel(cursor EMU)
    PC-->>RE: cursor screen position
    RE->>C: drawLine(cursor)
```

---

### 5.2 텍스트 입력 후 재렌더링 시퀀스

```mermaid
sequenceDiagram
    participant U as User
    participant UI as MainEditorView
    participant TE as TextEditorEngine
    participant RE as RenderingEngine
    participant C as Canvas

    U->>UI: 키보드 입력 "H"
    UI->>TE: insertText("H")
    TE->>TE: 텍스트 삽입 (Run 수정)
    TE->>RE: invalidate(paragraph)
    Note over RE: invalidatedParagraphs<br/>에 추가

    TE->>UI: 렌더링 요청 이벤트
    UI->>UI: View.invalidate()
    Note over UI: Android가<br/>onDraw 스케줄링

    UI->>RE: renderDocument(canvas, document)

    loop 가시 Paragraph
        alt Paragraph 무효화됨
            RE->>RE: renderParagraph(canvas, paragraph)
            Note over RE: MVP: 실제로는<br/>모든 Paragraph 렌더링
        end
    end

    RE->>RE: invalidatedParagraphs.clear()
    RE->>C: 렌더링 완료
```

---

## 6. ViewModel 통합

### 6.1 RenderingViewModel

```kotlin
/**
 * 렌더링 ViewModel
 *
 * 책임:
 * - UI와 렌더링 엔진 연결
 * - 렌더링 이벤트 관리
 * - 뷰포트 상태 유지
 *
 * MVP 간소화:
 * - 기본 이벤트만
 * - 단순 상태 관리
 */
class RenderingViewModel(
    private val renderingEngine: RenderingEngine,
    private val document: Document
) : ViewModel() {

    // 렌더링 요청 이벤트
    private val _renderRequestEvent = MutableLiveData<Unit>()
    val renderRequestEvent: LiveData<Unit> = _renderRequestEvent

    // 현재 커서 위치
    private val _cursorPosition = MutableLiveData<DocumentPosition?>()
    val cursorPosition: LiveData<DocumentPosition?> = _cursorPosition

    /**
     * 렌더링 요청
     *
     * 용도: TextEditorEngine이 변경 후 호출
     */
    fun requestRender() {
        _renderRequestEvent.value = Unit
    }

    /**
     * Paragraph 무효화
     *
     * @param paragraph 변경된 Paragraph
     */
    fun invalidateParagraph(paragraph: Paragraph) {
        renderingEngine.invalidate(paragraph)
        requestRender()
    }

    /**
     * 전체 화면 무효화
     */
    fun invalidateAll() {
        renderingEngine.invalidateAll()
        requestRender()
    }

    /**
     * 뷰포트 업데이트
     *
     * @param viewport 새로운 화면 영역
     */
    fun updateViewport(viewport: Rect) {
        renderingEngine.updateViewport(viewport)
        requestRender()
    }

    /**
     * 커서 위치 업데이트
     *
     * @param position 새로운 커서 위치
     */
    fun updateCursorPosition(position: DocumentPosition) {
        _cursorPosition.value = position
        requestRender()
    }
}
```

---

### 6.2 MainEditorView 통합

```kotlin
/**
 * 메인 편집 View (MVP 간소화)
 *
 * 책임:
 * - Canvas 기반 렌더링
 * - RenderingViewModel 연동
 * - 렌더링 요청 수신
 */
class MainEditorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private lateinit var renderingEngine: RenderingEngine
    private lateinit var document: Document
    private var cursorPosition: DocumentPosition? = null

    /**
     * ViewModel 설정
     */
    fun setViewModel(viewModel: RenderingViewModel) {
        // 렌더링 요청 이벤트 구독
        viewModel.renderRequestEvent.observe(lifecycleOwner) {
            invalidate()  // Android View 무효화
        }

        // 커서 위치 업데이트 구독
        viewModel.cursorPosition.observe(lifecycleOwner) { position ->
            cursorPosition = position
            invalidate()
        }
    }

    /**
     * onDraw 콜백 (Android 프레임워크 호출)
     */
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // 배경 그리기
        canvas.drawColor(Color.WHITE)

        // 문서 렌더링
        renderingEngine.renderDocument(canvas, document, cursorPosition)
    }

    /**
     * onSizeChanged 콜백 (화면 크기 변경 시)
     */
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)

        // 뷰포트 업데이트
        val viewport = Rect(0, 0, w, h)
        renderingEngine.updateViewport(viewport)
    }
}
```

---

## 7. 성능 최적화

### 7.1 MVP Phase 1 목표

| 지표 | 목표 | 측정 방법 |
|------|------|----------|
| **FPS** | 30Hz+ | Android Studio Profiler |
| **렌더링 시간** | <33ms per frame | Systrace |
| **메모리 사용량** | <50MB | Memory Profiler |
| **스크롤 부드러움** | 지연 없음 | 육안 확인 |

**목표 달성 전략**:
- ✅ 뷰포트 기반 부분 렌더링
- ✅ 단순 렌더링 파이프라인
- ❌ Bitmap 캐싱 (Phase 2)
- ❌ Hardware acceleration (Phase 3)

---

### 7.2 병목 지점 및 최적화

#### 7.2.1 Paint 객체 재사용

**문제**: Paint 객체를 매번 생성하면 GC 압력 증가

**해결책 (Phase 2)**:
```kotlin
class TextRenderer {
    // Paint 풀 사용
    private val paintPool = mutableMapOf<TextFormat, Paint>()

    private fun createPaint(format: TextFormat): Paint {
        return paintPool.getOrPut(format) {
            Paint().apply {
                // 설정...
            }
        }
    }
}
```

**MVP**: Paint 풀 없이 단순 생성 (간소화)

---

#### 7.2.2 Canvas.save()/restore() 최적화

**문제**: Canvas 상태 저장/복원은 비용이 큼

**해결책**:
```kotlin
// MVP: 단순 렌더링, save/restore 최소화
fun renderParagraph(canvas: Canvas, paragraph: Paragraph) {
    // save() 없이 절대 좌표로 렌더링
    paragraph.runs.forEach { run ->
        textRenderer.renderRun(canvas, run, x, y)
    }
}
```

**Phase 3**: Clipping 최적화 시에만 save/restore 사용

---

#### 7.2.3 측정 최적화

**문제**: `measureText()`는 비용이 높음

**해결책 (Phase 2)**:
- LayoutEngine이 사전 측정 후 캐싱
- RenderingEngine은 캐시된 측정 결과 사용

**MVP**: 단순 측정, 캐싱 없음

---

### 7.3 Phase 2-3 최적화 계획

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
   - 서식별 Paint 재사용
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

4. **벡터 타일링**
   - 화면을 타일로 분할
   - 타일별 독립 렌더링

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
            format = TextFormat(fontFamily = "Arial", fontSize = 220)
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
    fun `createPaint should apply bold format`() {
        // Given
        val format = TextFormat(bold = true)

        // When
        val paint = textRenderer.createPaint(format)

        // Then
        assertTrue(paint.typeface.isBold)
    }

    @Test
    fun `measureText should return correct dimensions`() {
        // Given
        val run = Run(text = "Test", format = TextFormat(fontSize = 220))

        // When
        val size = textRenderer.measureText(run)

        // Then
        assertTrue(size.width > 0)
        assertTrue(size.height > 0)
    }
}
```

---

#### 8.1.2 CursorRenderer 테스트

```kotlin
class CursorRendererTest {

    private lateinit var cursorRenderer: CursorRenderer
    private lateinit var canvas: Canvas

    @Before
    fun setup() {
        cursorRenderer = CursorRenderer()
        canvas = mockk<Canvas>(relaxed = true)
    }

    @Test
    fun `render should draw line when cursor visible`() {
        // Given
        cursorRenderer.startBlink()
        val x = 100f
        val y = 200f
        val height = 20f

        // When
        cursorRenderer.render(canvas, x, y, height)

        // Then
        verify {
            canvas.drawLine(x, y, x, y + height, any())
        }
    }

    @Test
    fun `startBlink should toggle cursor visibility`() {
        // When
        cursorRenderer.startBlink()
        Thread.sleep(600)  // >500ms

        // Then: 가시성이 토글되었음 (실제로는 LiveData 등으로 확인)
    }
}
```

---

### 8.2 통합 테스트

#### 8.2.1 전체 렌더링 파이프라인 테스트

```kotlin
@RunWith(AndroidJUnit4::class)
class RenderingPipelineIntegrationTest {

    private lateinit var renderingEngine: RenderingEngine
    private lateinit var document: Document
    private lateinit var canvas: Canvas

    @Before
    fun setup() {
        // 테스트용 Document 생성
        document = createTestDocument()

        // Mock Canvas
        canvas = mockk<Canvas>(relaxed = true)

        // 실제 구현체 사용
        val layoutEngine = LayoutEngineImpl()
        layoutEngine.calculateLayout(document)

        val positionCalculator = PositionCalculatorImpl(
            document = document,
            layoutEngine = layoutEngine,
            screenDensity = 320f
        )

        renderingEngine = RenderingEngine(
            layoutEngine = layoutEngine,
            positionCalculator = positionCalculator
        )
    }

    @Test
    fun `renderDocument should render all visible paragraphs`() {
        // Given
        val viewport = Rect(0, 0, 1920, 1080)
        renderingEngine.updateViewport(viewport)

        // When
        renderingEngine.renderDocument(canvas, document)

        // Then
        // 모든 Paragraph의 Run이 렌더링되었는지 확인
        val totalRuns = document.sections.flatMap { it.paragraphs }.flatMap { it.runs }.size
        verify(exactly = totalRuns) {
            canvas.drawText(any<String>(), any(), any(), any())
        }
    }

    @Test
    fun `renderDocument should render cursor at correct position`() {
        // Given
        val cursorPosition = DocumentPosition(
            section = document.sections[0],
            paragraph = document.sections[0].paragraphs[0],
            run = document.sections[0].paragraphs[0].runs[0],
            offset = 0
        )

        // When
        renderingEngine.renderDocument(canvas, document, cursorPosition)

        // Then
        verify(atLeast = 1) {
            canvas.drawLine(any(), any(), any(), any(), any())
        }
    }
}
```

---

### 8.3 성능 테스트

#### 8.3.1 렌더링 시간 측정

```kotlin
class RenderingPerformanceTest {

    @Test
    fun `renderDocument should complete within 33ms for 100 paragraphs`() {
        // Given
        val largeParagraphs = (1..100).map { i ->
            Paragraph(
                id = "p$i",
                runs = listOf(Run(text = "Paragraph $i content", format = TextFormat()))
            )
        }
        val document = Document(
            sections = listOf(Section(
                id = "section1",
                paragraphs = largeParagraphs
            ))
        )

        val layoutEngine = LayoutEngineImpl()
        layoutEngine.calculateLayout(document)

        val renderingEngine = RenderingEngine(
            layoutEngine = layoutEngine,
            positionCalculator = PositionCalculatorImpl(document, layoutEngine, 320f)
        )

        val canvas = mockk<Canvas>(relaxed = true)

        // When
        val startTime = System.nanoTime()
        renderingEngine.renderDocument(canvas, document)
        val endTime = System.nanoTime()

        // Then
        val durationMs = (endTime - startTime) / 1_000_000
        assertTrue("Rendering took ${durationMs}ms, expected <33ms", durationMs < 33)
    }
}
```

---

### 8.4 테스트 커버리지 목표

| 컴포넌트 | 목표 커버리지 | 우선순위 |
|---------|-------------|---------|
| `TextRenderer` | 80% | 최고 |
| `CursorRenderer` | 70% | 높음 |
| `RenderingEngine` | 75% | 최고 |
| `ViewportManager` | 70% | 중간 |
| `RenderingViewModel` | 60% | 중간 |

**전체 목표**: **70% 코드 커버리지**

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
// Phase 2: LayerManager 도입
class LayerManager {
    val textLayer: TextLayer
    val handwritingLayer: HandwritingLayer

    fun composeLayers(canvas: Canvas) {
        textLayer.render(canvas)
        handwritingLayer.render(canvas)  // 텍스트 위에 손글씨
    }
}
```

---

#### 9.1.2 더블 버퍼링 (Phase 3)

**제외 내용**:
- 백그라운드 버퍼
- 프레임 버퍼 스왑
- Vsync 동기화

**MVP 동작**:
- 직접 Canvas에 렌더링
- Android View.onDraw() 기본 동작 사용

**Phase 3 추가 계획**:
```kotlin
// Phase 3: 더블 버퍼링
class RenderingEngine {
    private val backBuffer: Bitmap
    private val backCanvas: Canvas

    fun render() {
        // 백그라운드 버퍼에 렌더링
        renderToCanvas(backCanvas)

        // 프론트 버퍼에 스왑
        frontCanvas.drawBitmap(backBuffer, 0f, 0f, null)
    }
}
```

---

#### 9.1.3 Bitmap 캐싱 (Phase 2-3)

**제외 내용**:
- Paragraph별 Bitmap 캐시
- 더티 렉트 관리
- LRU 캐시

**MVP 동작**:
- 매 프레임 전체 재렌더링
- 캐싱 없음

**Phase 2 추가 계획**:
```kotlin
// Phase 2: Paragraph 캐싱
class RenderingEngine {
    private val paragraphCache: LruCache<String, Bitmap>

    fun renderParagraph(canvas: Canvas, paragraph: Paragraph) {
        val cached = paragraphCache.get(paragraph.id)
        if (cached != null && !invalidatedParagraphs.contains(paragraph.id)) {
            canvas.drawBitmap(cached, ...)
        } else {
            // 새로 렌더링 후 캐싱
            val bitmap = renderToNewBitmap(paragraph)
            paragraphCache.put(paragraph.id, bitmap)
            canvas.drawBitmap(bitmap, ...)
        }
    }
}
```

---

### 9.2 리팩토링 예상 부분

#### 9.2.1 인터페이스 확장

**현재 (MVP)**:
```kotlin
class RenderingEngine {
    fun renderDocument(canvas: Canvas, document: Document)
    fun renderParagraph(canvas: Canvas, paragraph: Paragraph)
    fun renderCursor(canvas: Canvas, cursorPosition: DocumentPosition)
}
```

**Phase 2 확장**:
```kotlin
class RenderingEngine {
    // 기존 메서드
    fun renderDocument(canvas: Canvas, document: Document)

    // 새 메서드
    fun renderLayer(canvas: Canvas, layer: Layer)
    fun composeLayers(canvas: Canvas, layers: List<Layer>)
}
```

---

#### 9.2.2 의존성 주입 변경

**현재 (MVP)**:
```kotlin
class RenderingEngine(
    private val layoutEngine: LayoutEngine,
    private val positionCalculator: PositionCalculator,
    private val textRenderer: TextRenderer,
    private val cursorRenderer: CursorRenderer,
    private val viewportManager: ViewportManager
)
```

**Phase 2 확장**:
```kotlin
class RenderingEngine(
    private val layoutEngine: LayoutEngine,
    private val positionCalculator: PositionCalculator,
    private val layerManager: LayerManager,  // 추가
    private val viewportManager: ViewportManager
)
```

---

### 9.3 확장 우선순위

**Phase 2 (손글씨 추가)**:
1. ✅ LayerManager 도입
2. ✅ HandwritingRenderer 추가
3. ✅ 레이어 합성 파이프라인
4. ✅ 60Hz 성능 목표

**Phase 3 (전체 기능 완성)**:
1. ✅ ShapeRenderer, ImageRenderer, FormulaRenderer
2. ✅ 더블 버퍼링
3. ✅ Bitmap 캐싱
4. ✅ Hardware acceleration
5. ✅ 120Hz 최적화

---

## 10. 구현 가이드

### 10.1 구현 순서 (Day 6-8)

#### Day 6: RenderingEngine, ViewportManager

**작업 내용**:
1. **RenderingEngine 클래스 구현**
   - `renderDocument()` 메서드
   - `renderParagraph()` 메서드
   - `invalidate()` 메서드

2. **ViewportManager 클래스 구현**
   - `getVisibleParagraphs()` 메서드
   - `isVisible()` 메서드

3. **단위 테스트 작성**
   - RenderingEngine 기본 동작 테스트
   - ViewportManager 가시성 판단 테스트

**체크포인트**:
- [ ] RenderingEngine이 Document를 받아서 Canvas에 렌더링 요청 전달
- [ ] ViewportManager가 화면 영역 기반 Paragraph 필터링
- [ ] 단위 테스트 통과

---

#### Day 7: TextRenderer, CursorRenderer

**작업 내용**:
1. **TextRenderer 클래스 구현**
   - `renderRun()` 메서드
   - `createPaint()` 메서드 (서식 → Paint 변환)
   - `measureText()` 메서드

2. **CursorRenderer 클래스 구현**
   - `render()` 메서드
   - `startBlink()` / `stopBlink()` 메서드

3. **통합 테스트 작성**
   - 전체 렌더링 파이프라인 테스트
   - Canvas.drawText() 호출 검증

**체크포인트**:
- [ ] TextRenderer가 Run 텍스트를 Canvas에 그리기
- [ ] 서식(Bold, Italic, FontSize)이 올바르게 반영됨
- [ ] CursorRenderer가 깜박이는 커서 표시
- [ ] 통합 테스트 통과

---

#### Day 8: 통합 및 성능 테스트

**작업 내용**:
1. **RenderingViewModel 구현**
   - `requestRender()` 이벤트
   - `invalidateParagraph()` 메서드

2. **MainEditorView 통합**
   - `onDraw()` 콜백에서 RenderingEngine 호출
   - ViewModel 연동

3. **성능 테스트**
   - 100개 Paragraph 렌더링 시간 측정
   - 30Hz+ 달성 확인

4. **엔드투엔드 테스트**
   - 실제 디바이스에서 텍스트 입력 → 렌더링 확인

**체크포인트**:
- [ ] MainEditorView에서 Document가 화면에 표시됨
- [ ] 텍스트 입력 시 실시간 렌더링 업데이트
- [ ] 성능 목표 (30Hz+) 달성
- [ ] 커서가 올바른 위치에 깜박임

---

### 10.2 Kotlin 코드 예시

#### 10.2.1 Paint 객체 재사용 (MVP 간소화)

```kotlin
class TextRenderer(
    private val positionCalculator: PositionCalculator
) {
    // MVP: 단순 생성 (재사용 없음)
    private fun createPaint(format: TextFormat): Paint {
        return Paint().apply {
            typeface = Typeface.create(format.fontFamily,
                if (format.bold) Typeface.BOLD else Typeface.NORMAL
            )
            textSize = format.fontSize / 2.0f  // Half-points → Points
            color = format.color
            isAntiAlias = true
        }
    }
}
```

---

#### 10.2.2 Canvas.save()/restore() 사용 예시

```kotlin
// MVP: save/restore 최소화
fun renderParagraph(canvas: Canvas, paragraph: Paragraph) {
    // 절대 좌표로 렌더링 (변환 없음)
    val bounds = layoutEngine.getParagraphBounds(paragraph)
    val topLeft = positionCalculator.documentToScreenPixel(bounds.left, bounds.top)

    var currentX = topLeft.x
    paragraph.runs.forEach { run ->
        textRenderer.renderRun(canvas, run, currentX, topLeft.y)
        currentX += measureWidth(run)
    }
}

// Phase 3: 복잡한 변환 시에만 save/restore
fun renderWithTransform(canvas: Canvas, paragraph: Paragraph) {
    canvas.save()
    try {
        // 변환 적용
        canvas.translate(offsetX, offsetY)
        canvas.rotate(angle)

        // 렌더링
        renderParagraph(canvas, paragraph)
    } finally {
        canvas.restore()
    }
}
```

---

#### 10.2.3 EMU ↔ Pixel 변환 정확도

```kotlin
// 정확한 변환 (DPI 고려)
fun documentToScreenPixel(emuX: Int, emuY: Int): ScreenCoordinate {
    val dpi = Resources.getSystem().displayMetrics.densityDpi.toFloat()

    val pixelX = CoordinateSystem.emuToPixel(emuX, dpi)
    val pixelY = CoordinateSystem.emuToPixel(emuY, dpi)

    return ScreenCoordinate(pixelX, pixelY)
}

// 주의: Float → Int 변환 시 반올림
fun emuToPixel(emu: Int, dpi: Float): Float {
    val pixelPerEMU = dpi / CoordinateSystem.EMU_PER_INCH.toFloat()
    return emu.toFloat() * pixelPerEMU
}
```

---

### 10.3 주의사항

#### 10.3.1 Paint 객체 재사용

**문제**: Paint 생성 비용이 높음

**해결책**:
- MVP: 단순 생성 (GC 압력 허용)
- Phase 2: Paint 풀 사용

**코드**:
```kotlin
// MVP (간소화)
val paint = Paint().apply { ... }

// Phase 2 (최적화)
val paint = paintPool.getOrPut(format) { Paint().apply { ... } }
```

---

#### 10.3.2 Canvas.save()/restore() 올바른 사용

**원칙**: 최소한으로 사용

**올바른 사용**:
```kotlin
canvas.save()
try {
    // 변환 적용
    canvas.translate(...)
    renderContent(canvas)
} finally {
    canvas.restore()  // 반드시 복원
}
```

**잘못된 사용**:
```kotlin
// 매 Paragraph마다 save/restore (비효율적)
paragraphs.forEach { paragraph ->
    canvas.save()
    renderParagraph(canvas, paragraph)
    canvas.restore()
}
```

---

#### 10.3.3 EMU ↔ Pixel 변환 정확도

**주의사항**:
- Float → Int 변환 시 반올림 오류
- DPI 정확히 사용

**권장 방식**:
```kotlin
// 올바른 변환
val pixelX = CoordinateSystem.emuToPixel(emuX, actualDPI)

// 잘못된 변환
val pixelX = (emuX / 914_400.0 * 160).toInt()  // 고정 DPI 사용 금지
```

---

## 11. 부록

### 11.1 Canvas API 주요 메서드

| 메서드 | 용도 | MVP 사용 |
|--------|------|---------|
| `drawText(text, x, y, paint)` | 텍스트 그리기 | ✅ |
| `drawLine(x1, y1, x2, y2, paint)` | 선 그리기 (커서) | ✅ |
| `drawRect(rect, paint)` | 사각형 그리기 | ❌ (Phase 3: 선택 영역) |
| `drawPath(path, paint)` | 경로 그리기 (손글씨) | ❌ (Phase 2) |
| `save()` / `restore()` | Canvas 상태 저장/복원 | ❌ (Phase 3) |
| `translate(dx, dy)` | 좌표 이동 | ❌ (Phase 3) |
| `scale(sx, sy)` | 크기 조정 (줌) | ❌ (Phase 3) |

---

### 11.2 Paint 속성 설정

| 속성 | 용도 | MVP 사용 |
|------|------|---------|
| `typeface` | 폰트 패밀리, 스타일 | ✅ |
| `textSize` | 폰트 크기 | ✅ |
| `color` | 텍스트 색상 | ✅ |
| `isAntiAlias` | 안티앨리어싱 | ✅ |
| `strokeWidth` | 선 두께 (커서) | ✅ |
| `style` | FILL / STROKE | ✅ |
| `alpha` | 투명도 | ❌ (Phase 3) |
| `shader` | 그라데이션 | ❌ (Phase 3) |

---

### 11.3 용어 정의

| 용어 | 정의 |
|------|------|
| **Rendering Pipeline** | 데이터 → 화면 출력까지의 전체 과정 |
| **Canvas** | Android 2D 그래픽 API, 픽셀 단위 렌더링 |
| **Paint** | Canvas 그리기 속성 (색상, 폰트, 스타일 등) |
| **Viewport** | 화면에 보이는 영역 (가시 영역) |
| **Invalidation** | 무효화, 재렌더링 필요 표시 |
| **Dirty Rect** | 변경된 영역 (더티 렉트) |
| **Double Buffering** | 백그라운드 버퍼에 렌더링 후 스왑 |
| **Layer** | 독립적으로 렌더링되는 레이어 (텍스트, 손글씨 등) |

---

### 11.4 참고 문서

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

| 기능 | MVP Phase 1 | Phase 2 | Phase 3 (완전 버전) |
|------|-----------|---------|------------------|
| **렌더링 대상** | 텍스트만 | 텍스트 + 손글씨 | 텍스트 + 손글씨 + 도형 + 이미지 + 수식 |
| **레이어** | 단일 레이어 | 2개 레이어 (텍스트, 손글씨) | 5개 레이어 (전체) |
| **무효화** | 전체 or Paragraph 단위 | 레이어별 무효화 | 더티 렉트 무효화 |
| **캐싱** | 없음 | Paragraph Bitmap 캐싱 | 전체 레이어 캐싱 |
| **성능 목표** | 30Hz+ | 60Hz | 120Hz |
| **최적화** | 뷰포트 기반 부분 렌더링 | 더티 렉트 + 레이어 분리 | 더블 버퍼링 + GPU 가속 |

---

## 부록 C: 재작업 리스크 평가

| 항목 | 리스크 수준 | 설명 |
|------|----------|------|
| **레이어 시스템 도입** | 🟡 중간 | RenderingEngine 리팩토링 필요, LayerManager 추가 |
| **더블 버퍼링** | 🟢 낮음 | 내부 구현만 변경, 인터페이스 유지 |
| **Bitmap 캐싱** | 🟢 낮음 | 내부 최적화, 인터페이스 변경 없음 |
| **Hardware Acceleration** | 🟡 중간 | RenderScript/Vulkan 도입, 렌더링 로직 재작성 가능성 |

**전체 재작업 리스크**: 🟡 중간 (Phase 2 레이어 시스템 도입 시 일부 리팩토링 필요)

---

**문서 종료**
