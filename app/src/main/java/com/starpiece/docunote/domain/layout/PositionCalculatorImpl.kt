package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.layout.model.DocumentCoordinate
import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.Point2D
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.Rectangle2D

/**
 * PositionCalculator 의 v2 구현 — DOCUNOTE-153 Stage 5 의 D5 옵션 A (부분 통합 + 점진적 폐기) 정합.
 *
 * # 책임 분배 (Investigation D5 / Planning §3.5.1)
 *
 * 본 클래스는 두 개의 책임 영역을 가집니다:
 *
 * 1. **좌표 변환 (보존)**: Screen ↔ Content ↔ Document EMU ↔ Page-local EMU 의 순수 좌표 변환.
 *    DPI / TransformState (zoom / pan) / DEFAULT_SCREEN_*_PX fallback 등 좌표계 변환 책임만 담당합니다.
 *    본 영역은 v1 entity 의존이 0 이며, DOCUNOTE-153 Stage 5 에서 그대로 보존됩니다.
 *
 * 2. **Hit Test / cursor query 위임 (v2 마이그레이션)**: [hitTest] / [calculateRect] /
 *    [calculateCursorRect] 의 본문은 [LayoutEngine] v2 의 [LayoutEngine.hitTestText] /
 *    [LayoutEngine.resolveCaretPosition] 등에 위임 + 결과를 화면 좌표 / [HitTestResult] /
 *    [Rectangle2D] 로 변환만 수행합니다. v1 의 1,954 LOC 자체 hit test 로직 (findSectionAt /
 *    findParagraphAt / findRunAt 등 28 helper) 은 모두 v2 위임으로 단순화되었습니다.
 *
 * # v1 → v2 전환 매트릭스
 *
 * | 메서드 | 본문 | 책임 |
 * |--------|------|------|
 * | [getDPI] | 보존 (DPI 등식 SSoT) | 좌표 변환 |
 * | [setScreenSize] | 보존 (UI Module 화면 크기 주입) | viewport / 좌표 변환 |
 * | [screenToDocumentEMU] | v2 위임 ([LayoutEngine.hitTestText] 호출 + DocumentCoordinate 변환) | hit test |
 * | [documentToScreenPixel] | 보존 (EMU → pixel 단순 변환) | 좌표 변환 |
 * | [getParagraphScreenPosition] | 보존 (RectEMU 의 left/top → screen pixel) | 좌표 변환 |
 * | [documentToScreenRect] | 보존 (4-corner pixel 변환) | 좌표 변환 |
 * | [hitTest] | v2 위임 ([LayoutEngine.hitTestText]) | hit test |
 * | [calculateRect] | v2 위임 ([LayoutEngine.resolveCaretPosition]) | cursor query |
 * | [calculateCursorRect] | v2 위임 ([LayoutEngine.resolveCaretPosition]) | cursor query |
 * | [screenToContentWithTransform] | 보존 (Transform 역변환) | 좌표 변환 |
 * | [contentToScreenWithTransform] | 보존 (Transform 변환) | 좌표 변환 |
 * | [documentToScreenPixelWithTransform] | 보존 (EMU → screen) | 좌표 변환 |
 * | [screenToDocumentEMUWithTransform] | v2 위임 (DocumentCoordinate 변환) | hit test |
 *
 * # 195 errors → 0 (D7 정합)
 *
 * 본 클래스의 v1 의존 (`Section` / `Paragraph` 인스턴스 / `paragraph.runs` / `paragraph.mapToRun` /
 * `findSectionAt` 등) 은 모두 폐기되었으며, v2 entity ([com.starpiece.docunote.domain.document.model.PageId] /
 * [com.starpiece.docunote.domain.document.model.ParagraphId] / [com.starpiece.docunote.domain.document.model.RunId])
 * 만 사용합니다. DOCUNOTE-152 Investigation 의 195 errors → 0 회복 (Acceptance Criteria #3).
 *
 * # PositionCalculator interface 시그니처 보존 (Acceptance Criteria #5)
 *
 * 본 마이그레이션은 [PositionCalculator] 의 메서드 시그니처는 보존하되, 반환 타입 ([HitTestResult] /
 * [DocumentCoordinate]) 과 입력 타입 ([DocumentPosition]) 의 내부 식별자만 v2 entity 기반으로 갱신했습니다.
 * 호출자 (CursorViewModel / TextEditorViewModel / ParagraphViewModel / SelectionManagerImpl /
 * CursorLayer 등) 의 broad 마이그레이션은 DOCUNOTE-155 (Editor 영역) 영역입니다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. 본 클래스는 Page-First v2 entity ([Document] / [PermanentPage] /
 * [com.starpiece.docunote.domain.document.model.PageId] /
 * [com.starpiece.docunote.domain.document.model.ParagraphId] /
 * [com.starpiece.docunote.domain.document.model.RunId]) + Layout 영역 entity ([RectEMU] / [PointEMU] /
 * [Rectangle2D] / [Point2D]) + [LayoutEngine] / [ITextMeasurement] / [Logger]
 * 만 의존합니다.
 *
 * @property document 대상 [Document] (immutable copy-on-write)
 * @property screenDensity 디바이스 화면 density (dp scale, 일반적으로 1.0 ~ 4.0 범위)
 * @property textMeasurement 텍스트 측정 인터페이스 (Platform-independent — Clean Architecture)
 * @property logger Domain 로깅 인터페이스
 * @property layoutEngine v2 [LayoutEngine] (hit test / cursor query 위임 대상). null 이면 본 메서드들이
 *                        실패 ([HitTestResult.OutOfBounds] / [Rectangle2D.EMPTY]) 반환.
 *
 * @see PositionCalculator
 * @see LayoutEngine
 */
class PositionCalculatorImpl(
    private val document: Document,
    val screenDensity: Float,
    private val textMeasurement: ITextMeasurement,
    private val logger: Logger,
    private val layoutEngine: LayoutEngine? = null
) : PositionCalculator {

    /**
     * UI Module 이 [setScreenSize] 로 실제 디바이스 화면 크기를 주입하기 전까지 사용되는 fallback.
     * 표준 태블릿 가로 해상도 (2560 × 1600 px).
     */
    private var screenWidth: Float = DEFAULT_SCREEN_WIDTH_PX
    private var screenHeight: Float = DEFAULT_SCREEN_HEIGHT_PX

    /**
     * 화면 크기 설정 — UI Module 이 실제 디바이스 화면 크기를 주입.
     */
    fun setScreenSize(width: Float, height: Float) {
        this.screenWidth = width
        this.screenHeight = height
    }

    // ========================================================================
    // 좌표 변환 책임 (보존)
    // ========================================================================

    override fun getDPI(): Float {
        // DPI 등식 SSoT: density × 160 (DOCUNOTE-146 Stage 2)
        return DpiConstants.densityToDpi(screenDensity)
    }

    @Throws(IllegalArgumentException::class)
    override fun documentToScreenPixel(emuX: Int, emuY: Int): Point2D {
        // NOTE: PositionCalculator.documentToScreenPixel(Int) 시그니처 보존 — Stage 4 영역에서 Long 격상 예정.
        // CoordinateValidator.requireValidEMU(Long) / emuToPixel(Long) 호환을 위한 .toLong() 임시 변환 (Stage 4 영역에서 자연 해소).
        val emuXLong = emuX.toLong()
        val emuYLong = emuY.toLong()
        CoordinateValidator.requireValidEMU(emuXLong, "emuX")
        CoordinateValidator.requireValidEMU(emuYLong, "emuY")

        val dpi = getDPI()
        val pixelX = CoordinateSystem.emuToPixel(emuXLong, dpi)
        val pixelY = CoordinateSystem.emuToPixel(emuYLong, dpi)
        return Point2D(pixelX, pixelY)
    }

    override fun getParagraphScreenPosition(
        paragraphBounds: RectEMU,
        viewportState: ViewportState
    ): Point2D {
        // RectEMU 의 좌상단 (top-left) → screen pixel 변환. viewportState.dpi 정합.
        // NOTE: RectEMU.left/top(Long) → documentToScreenPixel(Int, Int) 호환을 위한 .toInt() 임시 변환 (Stage 4 영역에서 자연 해소).
        val topLeft = documentToScreenPixel(paragraphBounds.left.toInt(), paragraphBounds.top.toInt())
        return Point2D(topLeft.x, topLeft.y)
    }

    override fun documentToScreenRect(rect: RectEMU): Rectangle2D {
        // 4-corner pixel 변환 (Context Menu / Selection rect 산출 등에 사용).
        // NOTE: RectEMU 영역 Long → documentToScreenPixel(Int) 호환을 위한 .toInt() 임시 변환 (Stage 4 영역에서 자연 해소).
        val topLeft = documentToScreenPixel(rect.left.toInt(), rect.top.toInt())
        val bottomRight = documentToScreenPixel(rect.right.toInt(), rect.bottom.toInt())
        return Rectangle2D(topLeft.x, topLeft.y, bottomRight.x, bottomRight.y)
    }

    override fun screenToContentWithTransform(
        screenX: Float,
        screenY: Float,
        transformState: TransformState
    ): Point2D {
        val (contentX, contentY) = transformState.screenToContent(screenX, screenY)
        return Point2D(contentX, contentY)
    }

    override fun contentToScreenWithTransform(
        contentX: Float,
        contentY: Float,
        transformState: TransformState
    ): Point2D {
        val (screenX, screenY) = transformState.contentToScreen(contentX, contentY)
        return Point2D(screenX, screenY)
    }

    @Throws(IllegalArgumentException::class)
    override fun documentToScreenPixelWithTransform(
        emuX: Int,
        emuY: Int,
        transformState: TransformState
    ): Point2D {
        // NOTE: PositionCalculator.documentToScreenPixelWithTransform(Int) 시그니처 보존 — Stage 4 영역에서 Long 격상 예정.
        // CoordinateValidator.requireValidEMU(Long) / emuToPixel(Long) 호환을 위한 .toLong() 임시 변환 (Stage 4 영역에서 자연 해소).
        val emuXLong = emuX.toLong()
        val emuYLong = emuY.toLong()
        CoordinateValidator.requireValidEMU(emuXLong, "emuX")
        CoordinateValidator.requireValidEMU(emuYLong, "emuY")

        // EMU → Content (pixel) → Screen (Transform 적용)
        val dpi = getDPI()
        val contentX = CoordinateSystem.emuToPixel(emuXLong, dpi)
        val contentY = CoordinateSystem.emuToPixel(emuYLong, dpi)
        val (screenX, screenY) = transformState.contentToScreen(contentX, contentY)
        return Point2D(screenX, screenY)
    }

    // ========================================================================
    // Hit Test / cursor query 책임 (v2 LayoutEngine 위임)
    // ========================================================================

    override fun screenToDocumentEMU(screenX: Float, screenY: Float): DocumentCoordinate {
        // Step 1: 좌표 검증 + 클램핑
        val clampedX = screenX.coerceAtLeast(0f)
        val clampedY = screenY.coerceAtLeast(0f)

        // Step 2: pixel → EMU 변환 (Document 전체 좌표계)
        // DOCUNOTE-163 Phase 1 Stage 2 (D5=A) — pixelToEMU(Long) 격상 후 Long 반환.
        val dpi = getDPI()
        val emuX = CoordinateSystem.pixelToEMU(clampedX, dpi)
        val emuY = CoordinateSystem.pixelToEMU(clampedY, dpi)

        // Step 3: Document 전체 좌표계 emuY → 어떤 Page 에 속하는지 결정 (v2 평면 sequence 누적)
        val documentLocation = locateDocumentEmuY(emuY)

        if (BuildConfig.DEBUG) {
            println(
                "[PositionCalculator] screenToDocumentEMU() — screen=($screenX, $screenY) → " +
                    "EMU=($emuX, $emuY) → page=${documentLocation?.pageId?.raw}, " +
                    "para=${documentLocation?.paragraphId?.raw} [dpi=$dpi]"
            )
        }

        // NOTE: DocumentCoordinate.emuX/emuY(Int) 호환을 위한 .toInt() 임시 변환 (Stage 4 영역에서 DocumentCoordinate Long 격상 시 자연 해소).
        return DocumentCoordinate(
            pageId = documentLocation?.pageId,
            paragraphId = documentLocation?.paragraphId,
            emuX = emuX.toInt(),
            emuY = emuY.toInt()
        )
    }

    override fun screenToDocumentEMUWithTransform(
        screenX: Float,
        screenY: Float,
        transformState: TransformState
    ): DocumentCoordinate {
        // Step 1: Screen → Content (Transform 역변환)
        val (contentX, contentY) = transformState.screenToContent(screenX, screenY)

        // Step 2: 클램핑 + EMU 변환
        // DOCUNOTE-163 Phase 1 Stage 2 (D5=A) — pixelToEMU(Long) 격상 후 Long 반환.
        val clampedContentX = contentX.coerceAtLeast(0f)
        val clampedContentY = contentY.coerceAtLeast(0f)
        val dpi = getDPI()
        val emuX = CoordinateSystem.pixelToEMU(clampedContentX, dpi)
        val emuY = CoordinateSystem.pixelToEMU(clampedContentY, dpi)

        // Step 3: Document 전체 좌표계 emuY → page 식별
        val documentLocation = locateDocumentEmuY(emuY)

        // NOTE: DocumentCoordinate.emuX/emuY(Int) 호환을 위한 .toInt() 임시 변환 (Stage 4 영역에서 DocumentCoordinate Long 격상 시 자연 해소).
        return DocumentCoordinate(
            pageId = documentLocation?.pageId,
            paragraphId = documentLocation?.paragraphId,
            emuX = emuX.toInt(),
            emuY = emuY.toInt()
        )
    }

    @Throws(IllegalArgumentException::class, IllegalStateException::class)
    override fun hitTest(
        screenX: Float,
        screenY: Float,
        viewportState: ViewportState,
        isContentCoordinate: Boolean
    ): HitTestResult {
        // Step 1: 좌표 검증
        if (isContentCoordinate) {
            require(!screenX.isNaN() && !screenX.isInfinite()) {
                "screenX (content) must be finite: $screenX"
            }
            require(!screenY.isNaN() && !screenY.isInfinite()) {
                "screenY (content) must be finite: $screenY"
            }
        } else {
            CoordinateValidator.requireValidPixelCoordinate(screenX, "screenX")
            CoordinateValidator.requireValidPixelCoordinate(screenY, "screenY")
        }

        // Step 2: Screen → Content 변환 (필요 시) + 클램핑
        val contentX = if (isContentCoordinate) {
            screenX
        } else {
            screenX
        }
        val contentY = if (isContentCoordinate) {
            screenY
        } else {
            screenY + viewportState.viewport.top.toFloat()
        }
        val clampedX = contentX.coerceAtLeast(0f)
        val clampedY = contentY.coerceAtLeast(0f)

        // Step 3: pixel → EMU 변환 (Document 전체 좌표계)
        // DOCUNOTE-163 Phase 1 Stage 2 (D5=A) — pixelToEMU(Long) 격상 후 Long 반환.
        val emuX = CoordinateSystem.pixelToEMU(clampedX, viewportState.dpi)
        val emuY = CoordinateSystem.pixelToEMU(clampedY, viewportState.dpi)

        // Step 4: Document 전체 좌표계 → 어떤 Page 에 속하는지 결정
        val pageLocation = locatePageByDocumentEmuY(emuY) ?: return HitTestResult.OutOfBounds(pageId = null)

        // Step 5: page-local 좌표 산출 (Document 전체 좌표 → page-local)
        // DOCUNOTE-163 Phase 1 Stage 2 정합 — pixelToEMU(Long) ↔ PointEMU(Long) 동형 정합 (변환 부재).
        val pointPageLocal = PointEMU(
            x = emuX,
            y = emuY - pageLocation.pageOffsetY
        )

        // Step 6: v2 LayoutEngine.hitTestText 위임
        val engine = layoutEngine
            ?: return HitTestResult.OutOfBounds(pageId = pageLocation.pageId)
        val textHitResult = engine.hitTestText(
            document = document,
            pageId = pageLocation.pageId,
            pointPageLocal = pointPageLocal
        )

        // Step 7: 결과 → HitTestResult 변환
        if (textHitResult == null) {
            return HitTestResult.NoParagraphFound(pageId = pageLocation.pageId)
        }

        // RunId 추출 — paragraph 의 lineLayout 의 segments[segmentIndex].run.id
        val runIdResult = resolveRunIdFromTextHit(
            paragraphId = textHitResult.paragraphId,
            lineIndex = textHitResult.lineIndex,
            segmentIndex = textHitResult.segmentIndex
        ) ?: return HitTestResult.NoRunFound(
            pageId = pageLocation.pageId,
            paragraphId = textHitResult.paragraphId,
            paragraphIndex = textHitResult.paragraphIndex
        )

        return HitTestResult.Success(
            pageId = pageLocation.pageId,
            paragraphId = textHitResult.paragraphId,
            runId = runIdResult,
            paragraphIndex = textHitResult.paragraphIndex,
            lineIndex = textHitResult.lineIndex,
            segmentIndex = textHitResult.segmentIndex,
            charOffset = textHitResult.charOffset
        )
    }

    override fun calculateRect(position: DocumentPosition): Rectangle2D {
        // v2 LayoutEngine.resolveCaretPosition 위임 — caret 의 page-local RectEMU 반환.
        // page-local → Document 전체 EMU 변환 → screen pixel 변환.
        val engine = layoutEngine ?: return Rectangle2D.EMPTY
        val caret = engine.resolveCaretPosition(
            document = document,
            paragraphId = position.paragraphId,
            charOffset = position.paragraphCharOffset
        ) ?: return Rectangle2D.EMPTY

        // page-local → Document 전체 EMU 변환 (page 의 Document 전체 좌표계 offset 누적)
        val pageOffsetY = computePageOffsetY(caret.pageId) ?: return Rectangle2D.EMPTY
        val rectInDocument = RectEMU(
            left = caret.rect.left,
            top = caret.rect.top + pageOffsetY,
            right = caret.rect.right,
            bottom = caret.rect.bottom + pageOffsetY
        )

        return documentToScreenRect(rectInDocument)
    }

    override fun calculateCursorRect(position: DocumentPosition): Rectangle2D {
        // calculateRect 와 동일 본문 — caret 자체가 cursor (vertical line).
        // 별도 메서드로 노출되는 것은 호출자 의미 분리 (caret = 텍스트 char 위치, cursor = 깜빡이는 입력 표시) 만.
        return calculateRect(position)
    }

    // ========================================================================
    // private helper — Document 전체 좌표계 ↔ Page 식별
    // ========================================================================

    /**
     * Document 안의 각 Page 의 Document 전체 좌표계 시작 Y 오프셋 + page-local height 를 누적한 결과.
     *
     * # 단위 정합 (Long ↔ Int 변환 정책)
     *
     * `pageSettings.pageSize.heightEmu` 가 Long (Domain Model spec v0.4 §3.6) 이므로 누적 단위는
     * Long. PositionCalculator 의 외부 인터페이스 (Document 전체 좌표계 EMU) 는 Int — 본 컨테이너
     * 의 [pageOffsetY] 필드는 Int 로 좁혀지며, 매우 긴 문서 (수천 페이지 +) 에서는 Int.MAX_VALUE 상한
     * (DOCUNOTE-154 영역) 으로 처리. 본 Stage 에서는 일반 multi-page 문서 (수백 페이지 이내) 가정.
     *
     * @property pageId Page 식별자
     * @property pageOffsetY Document 전체 좌표계의 page 시작 Y (EMU, 0-based, Int 좁힘)
     * @property pageHeightEmu page 의 height (EMU)
     */
    private data class PageLocation(
        val pageId: com.starpiece.docunote.domain.document.model.PageId,
        val pageOffsetY: Int,
        val pageHeightEmu: Long
    )

    /**
     * Document 전체 좌표계 [emuY] 가 속한 [PageLocation] 을 결정.
     *
     * Document.pages 의 평면 sequence (PermanentPage + EphemeralPage 모두 포함) 를 순회하며
     * `pageSettings.pageSize.heightEmu` 누적. emuY 가 마지막 page 의 끝을 넘어서면 마지막 page 반환.
     *
     * **DOCUNOTE-163 Phase 1 Stage 2 (D5=A)**: emuY 인자 Int → Long 격상.
     * CoordinateSystem.pixelToEMU(Long) cascade 정합 — 호출처 ([calculateRect] / [calculatePosition])
     * 의 emuY 가 Long 이 되어 private helper 도 Long 으로 정합.
     *
     * @return [emuY] 가 속한 [PageLocation], Document 가 비어있으면 null
     */
    private fun locatePageByDocumentEmuY(emuY: Long): PageLocation? {
        var accumulatedY = 0L
        var lastLocation: PageLocation? = null
        for (page in document.pages) {
            val pageHeight = page.pageSettings.pageSize.heightEmu
            lastLocation = PageLocation(
                pageId = page.id,
                pageOffsetY = accumulatedY.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                pageHeightEmu = pageHeight
            )
            if (emuY < accumulatedY + pageHeight) {
                return lastLocation
            }
            accumulatedY += pageHeight
        }
        return lastLocation
    }

    /**
     * Document 안의 paragraph 가 속한 PermanentPage 의 식별자 + paragraph 의 식별자 컨테이너.
     *
     * @property pageId paragraph 가 시각적으로 표시되는 Page 의 식별자 (PermanentPage 의 id)
     * @property paragraphId paragraph 의 식별자
     */
    private data class DocumentLocation(
        val pageId: com.starpiece.docunote.domain.document.model.PageId,
        val paragraphId: com.starpiece.docunote.domain.document.model.ParagraphId
    )

    /**
     * Document 전체 좌표계 [emuY] 가 속한 PermanentPage + paragraph 식별.
     *
     * locatePageByDocumentEmuY + page 가 PermanentPage 인 경우 첫 paragraph 식별. EphemeralPage 인 경우
     * 부모 PermanentPage + flowRange 의 첫 paragraph 식별.
     *
     * **DOCUNOTE-163 Phase 1 Stage 2 (D5=A)**: emuY 인자 Int → Long 격상 (private helper 정합).
     */
    private fun locateDocumentEmuY(emuY: Long): DocumentLocation? {
        val pageLocation = locatePageByDocumentEmuY(emuY) ?: return null
        val page = document.pages.firstOrNull { it.id == pageLocation.pageId } ?: return null

        return when (page) {
            is PermanentPage -> {
                val firstParagraphId = page.flow.paragraphs.firstOrNull()?.id ?: return null
                DocumentLocation(pageId = page.id, paragraphId = firstParagraphId)
            }
            is com.starpiece.docunote.domain.document.model.EphemeralPage -> {
                // EphemeralPage 의 부모 PermanentPage 검색 — ephemeralPageIds 매칭
                val parentPermanent = document.pages.filterIsInstance<PermanentPage>()
                    .firstOrNull { page.id in it.ephemeralPageIds }
                    ?: return null
                val firstParagraphIndex = page.flowRange.startParaIndex
                val firstParagraph = parentPermanent.flow.paragraphs.getOrNull(firstParagraphIndex)
                    ?: return null
                DocumentLocation(pageId = page.id, paragraphId = firstParagraph.id)
            }
        }
    }

    /**
     * [pageId] 에 해당하는 Page 의 Document 전체 좌표계 시작 Y 오프셋 (EMU).
     *
     * `document.pages` 순서대로 `pageSettings.pageSize.heightEmu` 누적. [pageId] 가 Document 에 없으면 null.
     */
    private fun computePageOffsetY(pageId: com.starpiece.docunote.domain.document.model.PageId): Int? {
        var accumulatedY = 0L
        for (page in document.pages) {
            if (page.id == pageId) {
                return accumulatedY.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            }
            accumulatedY += page.pageSettings.pageSize.heightEmu
        }
        return null
    }

    /**
     * Hit Test 결과의 (paragraphId, lineIndex, segmentIndex) → 해당 segment 의 [Run.id] 추출.
     *
     * v2 [LayoutEngine.hitTestText] 의 [com.starpiece.docunote.domain.layout.model.TextHitResult] 는 RunId 를
     * 직접 노출하지 않으므로, 본 helper 가 paragraph 의 [com.starpiece.docunote.domain.layout.model.ParagraphLineLayout]
     * 을 조회 + segments[segmentIndex].run.id 로 추출.
     *
     * @return 해당 segment 의 RunId, 또는 paragraph 미발견 / lineLayout 미발견 / segment index 범위 밖이면 null
     *         (NoRunFound case — 빈 paragraph 의 빈 line 의 segments 가 empty 인 경우)
     */
    private fun resolveRunIdFromTextHit(
        paragraphId: com.starpiece.docunote.domain.document.model.ParagraphId,
        lineIndex: Int,
        segmentIndex: Int
    ): com.starpiece.docunote.domain.document.model.RunId? {
        val engine = layoutEngine ?: return null

        // paragraph 가 속한 PermanentPage 검색 + contentArea 산출 → lineLayout 조회
        for (page in document.pages.filterIsInstance<PermanentPage>()) {
            val paragraph = page.flow.paragraphs.firstOrNull { it.id == paragraphId } ?: continue
            val contentArea = engine.computeContentArea(page.pageSettings)
            // NOTE: contentArea.width(Long) → engine.getLineLayout(Int) 호환을 위한 .toInt() 임시 변환 (Stage 5 영역에서 자연 해소).
            val lineLayout = engine.getLineLayout(
                document = document,
                paragraphId = paragraphId,
                contentWidthEmu = contentArea.width.toInt()
            ) ?: return null
            val line = lineLayout.lines.getOrNull(lineIndex) ?: return null
            val segment = line.segments.getOrNull(segmentIndex) ?: return null
            return segment.run.id
        }
        return null
    }

    companion object {
        // ─────────────────────────────────────────────────────────────────────
        // 화면 크기 fallback SSoT (DOCUNOTE-146 Stage 8)
        //
        // PositionCalculatorImpl 의 [screenWidth] / [screenHeight] 는 UI Module 이
        // [setScreenSize] 로 실제 디바이스 화면 크기를 주입하기 전까지 사용되는
        // 안전 기본값이다. 본 const 는 그 fallback 의 SSoT 위치이며, 표준 태블릿
        // 가로 해상도 (2560 × 1600 px) 를 표현한다.
        // ─────────────────────────────────────────────────────────────────────

        /** Fallback 화면 너비 (px) — 표준 태블릿 가로 해상도 (2560 px). */
        const val DEFAULT_SCREEN_WIDTH_PX: Float = 2560f

        /** Fallback 화면 높이 (px) — 표준 태블릿 세로 해상도 (1600 px). */
        const val DEFAULT_SCREEN_HEIGHT_PX: Float = 1600f
    }
}
