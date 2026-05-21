package com.starpiece.docunote.domain.handwriting

import com.starpiece.docunote.createSimpleDocument
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * 손글씨 모듈 통합 테스트 픽스처 — v2 Page-First Domain Model 정합.
 *
 * # DOCUNOTE-178 Stage 1 — helper UPDATE 재설계 (UDQ-11 = A)
 *
 * v1 mutable 패턴 (`Section()` + `document.addSection(section)`) 은 v2 에서 폐기되었습니다.
 * 본 파일은 v2 immutable 구조 ([Document] → [PermanentPage] → TextFlow → Paragraph → Run +
 * Page overlays 안 [StrokeElement]) 로 재설계되었습니다.
 *
 * ## v1 → v2 매핑 (Planning §5)
 *
 * | v1 helper | v2 helper |
 * |-----------|-----------|
 * | `createEmptyDocument()` — Section() + addSection | `createEmptyDocument()` — [createSimpleDocument]("") wrap |
 * | `createDocumentWithParagraphs(count: Int)` — Section + addParagraph(*) | `createDocumentWithParagraphs(count: Int)` — [createSimpleDocument] + 추가 paragraph (v2 path 깊어짐) |
 * | `createDrawingElement(strokeCount)` — DrawingElement (폐기) | `createStrokeElement(...)` — [StrokeElement] (PageElement sealed 자식 1/3) |
 * | (없음) | `createTestDocumentWithStroke(text, strokeCount)` — v2 신설 (overlays 포함 single page) |
 *
 * ## 보존 정책
 *
 * - `DEFAULT_DPI`, `DEFAULT_SCREEN_DENSITY`, `DEFAULT_PEN_CONFIG`, `PRESSURE_PEN_CONFIG`,
 *   `HIGHLIGHTER_CONFIG` 상수와 좌표 시퀀스 (`SAMPLE_SCREEN_COORDINATES`,
 *   `ZIGZAG_SCREEN_COORDINATES`, `PRESSURE_VARYING_COORDINATES`) 는 v2 와 무관하므로 그대로 보존.
 *
 * @see com.starpiece.docunote.domain.handwriting.HandwritingTestUtils
 * @see com.starpiece.docunote.createSimpleDocument
 */
object HandwritingTestFixtures {

    /**
     * 기본 DPI (Android 기본값)
     */
    const val DEFAULT_DPI = 160f

    /**
     * 기본 화면 밀도 (2.5x = 400 DPI)
     */
    const val DEFAULT_SCREEN_DENSITY = 2.5f

    /**
     * 기본 펜 설정 (일반 펜, 검정색, 2.0pt)
     */
    val DEFAULT_PEN_CONFIG = PenConfig(
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 2.0f,
        minWidth = 1.0f,
        maxWidth = 3.0f,
        alpha = 255
    )

    /**
     * 압력 펜 설정 (검정색, 2.0pt, 가변 굵기)
     */
    val PRESSURE_PEN_CONFIG = PenConfig(
        penType = PenType.PRESSURE_PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 2.0f,
        minWidth = 1.0f,
        maxWidth = 3.0f,
        alpha = 255
    )

    /**
     * 형광펜 설정 (노란색, 10.0pt, 반투명)
     */
    val HIGHLIGHTER_CONFIG = PenConfig(
        penType = PenType.HIGHLIGHTER,
        color = 0xFFFFFF00.toInt(),
        baseWidth = 10.0f,
        minWidth = 10.0f,
        maxWidth = 10.0f,
        alpha = 128
    )

    /**
     * 테스트용 빈 [Document] 생성 (v2 정합).
     *
     * 구조: [Document] → 단일 [PermanentPage] → TextFlow → 단일 빈 Paragraph → 빈 Run.
     * [createSimpleDocument]("") 가 보장하는 단일 PermanentPage 구조를 재사용합니다.
     *
     * @return v2 [Document] 인스턴스 (빈 문자열 Run 1 보유)
     */
    fun createEmptyDocument(): Document = createSimpleDocument("")

    /**
     * 테스트용 [Document] 생성 (여러 Paragraph 포함, v2 정합).
     *
     * v1 에서는 단일 [com.starpiece.docunote.domain.document.model.Section] 안에 여러 Paragraph
     * 를 보유했습니다. v2 에서는 단일 [PermanentPage] 의 [com.starpiece.docunote.domain.document.model.TextFlow]
     * 안 다중 Paragraph 가 동등 구조입니다.
     *
     * @param paragraphCount Paragraph 개수 (>= 1)
     * @return v2 [Document] 인스턴스 (PermanentPage 1 + Paragraph N + Run N)
     */
    fun createDocumentWithParagraphs(paragraphCount: Int): Document {
        require(paragraphCount >= 1) { "paragraphCount must be >= 1: $paragraphCount" }
        // createDocumentWithParagraphs 글로벌 helper (vararg) 를 동등하게 사용.
        return com.starpiece.docunote.createDocumentWithParagraphs(
            *Array(paragraphCount) { index -> "Paragraph ${index + 1}" }
        )
    }

    /**
     * 테스트용 [StrokeElement] 생성 — v2 [com.starpiece.docunote.domain.document.model.PageElement]
     * sealed 자식 1/3 (Stroke 클래스 폐기, D4 결정 정합).
     *
     * v1 의 `DrawingElement` 는 폐기되었으며, v2 의 [StrokeElement] 가 손글씨 점 sequence 를
     * inline 으로 보유합니다 (`points: List<StrokePoint>`).
     *
     * @param strokeCount 사용되지 않음 (v1 호환 시그니처 — DrawingElement 가 다중 stroke 보유 패턴이었음).
     *                    v2 는 [StrokeElement] 당 단일 점 sequence — 다중 stroke 가 필요하면 호출 측에서
     *                    여러 [StrokeElement] 를 [PermanentPage.overlays] 에 추가.
     * @param pointCount 단일 stroke 의 점 개수 (>= 2 — invariant I-PE1: bounds.width > 0 / height > 0 자연 만족 위해)
     * @param startX 시작 X 좌표 (EMU)
     * @param startY 시작 Y 좌표 (EMU)
     * @param penType 펜 타입 (default [PenType.PEN])
     * @return 단일 [StrokeElement] (overlays 에 추가할 수 있는 PageElement 자식)
     */
    fun createStrokeElement(
        strokeCount: Int = 1,
        pointCount: Int = 5,
        startX: Int = 1_000_000,
        startY: Int = 2_000_000,
        penType: PenType = PenType.PEN
    ): StrokeElement {
        require(strokeCount >= 1) { "strokeCount must be >= 1 (v2 StrokeElement is single stroke): $strokeCount" }
        require(pointCount >= 2) { "pointCount must be >= 2 (invariant I-PE1): $pointCount" }
        val points = HandwritingTestUtils.createStrokePointSequence(
            pointCount = pointCount,
            startX = startX,
            startY = startY
        )
        val xs = points.map { it.x }
        val ys = points.map { it.y }
        // NOTE: StrokePoint.x/y(Int) → RectEMU(Long) cascade로 .toLong() 변환 (164 영역에서 자연 해소).
        return StrokeElement(
            id = ElementId.generate(),
            bounds = RectEMU(
                left = xs.min().toLong(),
                top = ys.min().toLong(),
                right = (xs.max() + 1).toLong(),    // I-PE1: width > 0 보장
                bottom = (ys.max() + 1).toLong()
            ),
            zOrder = 0,
            penType = penType,
            color = 0xFF000000.toInt(),
            baseWidth = 2.0f,
            points = points
        )
    }

    /**
     * 텍스트 + [StrokeElement] overlay 를 보유하는 [Document] 생성 — v2 신설.
     *
     * 구조: [Document] → 단일 [PermanentPage] (text Run + overlays 에 [StrokeElement] N 개).
     *
     * @param text 단일 paragraph 의 Run 텍스트
     * @param strokeCount overlays 에 추가할 [StrokeElement] 개수 (>= 1)
     * @return v2 [Document] (overlays 에 [StrokeElement] N 개 보유)
     */
    fun createTestDocumentWithStroke(text: String, strokeCount: Int = 1): Document {
        require(strokeCount >= 1) { "strokeCount must be >= 1: $strokeCount" }
        val base = createSimpleDocument(text)
        val basePage = base.pages.first() as PermanentPage
        val strokeElements: List<StrokeElement> = (0 until strokeCount).map { index ->
            createStrokeElement(
                strokeCount = 1,
                pointCount = 5,
                startX = 1_000_000 + index * 500_000,
                startY = 2_000_000 + index * 500_000
            )
        }
        val pageWithStrokes = PermanentPage(
            id = basePage.id,
            pageSettings = basePage.pageSettings,
            overlays = strokeElements,
            flow = basePage.flow,
            ephemeralPageIds = basePage.ephemeralPageIds
        )
        // Document 는 data class 가 아니므로 (Domain Model v2 정합) ctor 로 새 인스턴스 생성.
        return Document(
            id = base.id,
            pages = listOf(pageWithStrokes),
            metadata = base.metadata
        )
    }

    /**
     * 샘플 좌표 시퀀스 (화면 좌표, 픽셀 단위)
     *
     * 간단한 대각선 선을 그리는 좌표 시퀀스입니다.
     */
    val SAMPLE_SCREEN_COORDINATES = listOf(
        Triple(100f, 100f, 0.8f),
        Triple(150f, 150f, 0.9f),
        Triple(200f, 200f, 0.85f),
        Triple(250f, 250f, 0.9f),
        Triple(300f, 300f, 0.8f)
    )

    /**
     * 복잡한 스트로크 시퀀스 (지그재그 패턴)
     */
    val ZIGZAG_SCREEN_COORDINATES = listOf(
        Triple(100f, 100f, 0.8f),
        Triple(200f, 150f, 0.9f),
        Triple(100f, 200f, 0.85f),
        Triple(200f, 250f, 0.9f),
        Triple(100f, 300f, 0.8f)
    )

    /**
     * 압력 변화가 큰 스트로크 시퀀스
     */
    val PRESSURE_VARYING_COORDINATES = listOf(
        Triple(100f, 100f, 0.2f),  // 약한 필압
        Triple(150f, 150f, 0.5f),
        Triple(200f, 200f, 0.9f),  // 강한 필압
        Triple(250f, 250f, 0.5f),
        Triple(300f, 300f, 0.2f)   // 약한 필압
    )
}

// ============================================================================
// 내부 helper — StrokePoint sequence 생성을 HandwritingTestUtils 와 응집
// ============================================================================
//
// `createStrokeElement` 는 [HandwritingTestUtils.createStrokePointSequence] 를 사용하여
// invariant I-PE1 (bounds.width / height > 0) 을 자연 만족합니다. StrokePoint 클래스 자체는
// v1 / v2 시그니처 변화 없음 (Domain Model spec v0.2 §3.9.1 정합).
//
// 만약 Stroke (단독 클래스) 객체가 필요한 호출처가 있었다면, v2 에서는 [StrokeElement] 가
// strokes 를 inline 보유하므로 (D4 결정), Stroke 클래스 자체를 우회합니다.
//
// 본 Worklog: DOCUNOTE-178 Stage 1 (UDQ-11 = A)
// ============================================================================
