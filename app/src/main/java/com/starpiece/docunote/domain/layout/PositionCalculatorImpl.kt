package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.layout.LayoutConstants
import com.starpiece.docunote.domain.layout.model.*

/**
 * PositionCalculator 기본 구현 (Stateless, Thread-safe)
 *
 * 화면과 문서 좌표 간 변환 및 hit test를 수행합니다.
 *
 * Phase 3 개선:
 * - 완전한 Stateless 설계 (모든 상태는 파라미터로 전달)
 * - Thread-safe (내부 상태 없음, Pure Functions)
 * - hitTest()는 ViewportState 파라미터 사용
 * - HitTestResult로 실패 원인 명확화
 *
 * @property document 대상 문서
 * @property screenDensity 디바이스 화면 DPI (예: 320.0)
 * @property textMeasurement 텍스트 측정 구현 (Platform-independent interface)
 *
 * MVP 간소화:
 * - 줌 레벨 1.0 고정
 * - 단순 순차 탐색
 * - Run 레벨 hit test 지원
 * - LayoutEngine 의존성 제거 (간소화를 위해 직접 계산)
 *
 * Clean Architecture (DOCUNOTE-70 Phase 0):
 * - ITextMeasurement 인터페이스 주입으로 Android 의존성 제거
 * - Domain Layer는 플랫폼 독립적
 */
class PositionCalculatorImpl(
    private val document: Document,
    val screenDensity: Float,
    private val textMeasurement: ITextMeasurement,
    private val logger: Logger,
    private val layoutEngine: LayoutEngine? = null
) : PositionCalculator {

    // MVP: 줌 레벨 고정 (Phase 3에서 가변으로)
    private val zoomLevel: Float = 1.0f

    // 화면 크기 (클램핑용)
    // MVP: 고정값 사용, Phase 2에서 동적으로 변경
    // DOCUNOTE-146 Stage 8: 표준 태블릿 fallback 해상도 (2560 × 1600 px) 를 [Companion]
    // const 로 분리하여 단일 변경점 보장. UI Module 이 [setScreenSize] 로 실제 값 주입.
    private var screenWidth: Float = DEFAULT_SCREEN_WIDTH_PX
    private var screenHeight: Float = DEFAULT_SCREEN_HEIGHT_PX


    /**
     * 화면 크기 설정
     *
     * UI Module에서 실제 화면 크기를 설정합니다.
     *
     * @param width 화면 너비 (픽셀)
     * @param height 화면 높이 (픽셀)
     */
    fun setScreenSize(width: Float, height: Float) {
        this.screenWidth = width
        this.screenHeight = height
    }

    /**
     * 현재 화면 DPI 반환
     *
     * 렌더링 시 EMU → 픽셀 변환에 사용됩니다.
     *
     * **DOCUNOTE-146 Stage 2**:
     * - `PositionCalculator` 인터페이스 시그니처로 격상 (DIP 강화, cast 4 곳 제거)
     * - 본문 등식을 `DpiConstants.densityToDpi(screenDensity)` 로 통합 (DPI 등식 SSoT)
     *
     * @return 화면 DPI (`DpiConstants.densityToDpi(screenDensity)` = `screenDensity × 160`)
     *
     * @see DpiConstants.densityToDpi
     * @see PositionCalculator.getDPI
     */
    override fun getDPI(): Float {
        return DpiConstants.densityToDpi(screenDensity)
    }



    override fun screenToDocumentEMU(screenX: Float, screenY: Float): DocumentCoordinate {
        // MVP Phase 3: 단순 픽셀 → EMU 변환 (viewport 변환 없음)
        // 손글씨 모듈은 스크롤 없이 고정 화면에서 동작한다고 가정

        // 1. 좌표 클램핑 (음수만 방지)
        // Stage 16에서 screenToContent() 적용 후 Content 좌표가 전달되므로
        // 패닝 후 화면 크기를 초과할 수 있음 - 상한 제한 제거
        val clampedX = screenX.coerceAtLeast(0f)
        val clampedY = screenY.coerceAtLeast(0f)

        // 2. 픽셀 → EMU 변환 (DPI 사용)
        val dpi = getDPI() // screenDensity × 160
        val emuX = CoordinateSystem.pixelToEMU(clampedX, dpi)
        val emuY = CoordinateSystem.pixelToEMU(clampedY, dpi)

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator] screenToDocumentEMU() - screen($screenX, $screenY) → EMU($emuX, $emuY) [dpi=$dpi]")
        }

        // 3. EMU 좌표로 Section 찾기
        val section = findSectionAt(emuY) ?: run {
            // 빈 문서: 첫 Section 또는 기본 Section 반환
            document.sections.firstOrNull() ?: createDefaultSection()
        }

        // 4. Section 내에서 Paragraph 찾기
        val paragraph = findParagraphAt(section, emuY) ?: run {
            // 빈 Section: 첫 Paragraph 또는 빈 Paragraph
            section.paragraphs.firstOrNull() ?: createEmptyParagraph(section)
        }

        return DocumentCoordinate(
            section = section,
            paragraph = paragraph,
            x_EMU = emuX,
            y_EMU = emuY
        )
    }

    @Throws(IllegalArgumentException::class)
    override fun documentToScreenPixel(emuX: Int, emuY: Int): ScreenCoordinate {
        // 검증 (CoordinateValidator 사용)
        CoordinateValidator.requireValidEMU(emuX, "emuX")
        CoordinateValidator.requireValidEMU(emuY, "emuY")

        // EMU → 픽셀 변환 (줌 레벨 적용)
        val dpi = getDPI() // screenDensity × 160
        val pixelX = CoordinateSystem.emuToPixel(emuX, dpi) * zoomLevel
        val pixelY = CoordinateSystem.emuToPixel(emuY, dpi) * zoomLevel

        return ScreenCoordinate(pixelX, pixelY)
    }

    override fun getParagraphScreenPosition(
        paragraphBounds: RectEMU,
        viewportState: ViewportState
    ): Point2D {
        // 현재 구현: ViewportState를 받지만 dpi만 사용
        // 향후: viewport.left, viewport.top을 고려한 offset 계산 가능

        val topLeft = documentToScreenPixel(
            paragraphBounds.left,
            paragraphBounds.top
        )

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator] getParagraphScreenPosition: bounds.left=${paragraphBounds.left}, bounds.top=${paragraphBounds.top} → topLeft.x=${topLeft.x}, topLeft.y=${topLeft.y}")
        }

        // 향후 확장: Viewport offset 적용
        // val adjustedX = topLeft.x - viewportState.viewport.left
        // val adjustedY = topLeft.y - viewportState.viewport.top

        return Point2D(topLeft.x, topLeft.y)
    }

    override fun documentToScreenRect(rect: RectEMU): Rectangle2D {
        // 1. 각 꼭짓점을 화면 좌표로 변환
        val topLeft = documentToScreenPixel(rect.left, rect.top)
        val bottomRight = documentToScreenPixel(rect.right, rect.bottom)

        // 2. Rectangle2D 생성
        val screenRect = Rectangle2D(
            topLeft.x,
            topLeft.y,
            bottomRight.x,
            bottomRight.y
        )

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator] documentToScreenRect: EMU($rect) → Screen($screenRect)")
        }

        return screenRect
    }


    /**
     * 신규 Stateless hitTest 구현 (Phase 2, DOCUNOTE-101 Stage 22 수정)
     *
     * Viewport 상태를 파라미터로 받아 정확한 좌표 변환을 수행합니다.
     * 실패 시 구체적인 원인을 HitTestResult로 반환합니다.
     *
     * **DOCUNOTE-101 Stage 22**: isContentCoordinate 파라미터 추가
     * - true: 입력 좌표가 이미 Content Space -> screenToContentCoordinatesStateless 호출 생략
     * - false (기본): 입력 좌표가 Screen Space -> 변환 수행
     * - 이 변경으로 EditorCanvas에서 screenToContent() 호출 후 hitTest() 호출 시 이중 변환 방지
     *
     * **DOCUNOTE-115 Stage 7**: 다중 줄 Hit Test 지원
     * - contentY를 findRunAt()에 전달하여 줄 탐색
     * - LayoutEngine의 ParagraphLineLayout 활용
     */
    @Throws(IllegalArgumentException::class, IllegalStateException::class)
    override fun hitTest(
        screenX: Float,
        screenY: Float,
        viewportState: ViewportState,
        isContentCoordinate: Boolean
    ): HitTestResult {
        // 좌표 검증: content 좌표는 문서 전체 좌표계이므로 screen 상한 제한 부적합
        if (isContentCoordinate) {
            require(!screenX.isNaN() && !screenX.isInfinite()) { "screenX (content) must be finite: $screenX" }
            require(!screenY.isNaN() && !screenY.isInfinite()) { "screenY (content) must be finite: $screenY" }
        } else {
            CoordinateValidator.requireValidScreenCoordinate(screenX, "screenX")
            CoordinateValidator.requireValidScreenCoordinate(screenY, "screenY")
        }

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator] hitTest(stateless) - input=($screenX, $screenY), isContentCoordinate=$isContentCoordinate, viewport=${viewportState.viewport}")
        }

        // 1. Screen Space → Content Space 변환 (isContentCoordinate가 true면 생략)
        // DOCUNOTE-101 Stage 22: 이중 변환 방지
        val (contentX, contentY) = if (isContentCoordinate) {
            // 이미 Content 좌표이면 변환 생략
            screenX to screenY
        } else {
            // Screen 좌표이면 Content로 변환
            screenToContentCoordinatesStateless(screenX, screenY, viewportState)
        }

        // 2. 하한 클램핑 (Content 좌표는 문서 전체 좌표계이므로 상한 제한 불가)
        val clampedX = contentX.coerceAtLeast(0f)
        val clampedY = contentY.coerceAtLeast(0f)

        // 3. 픽셀 → EMU 변환
        val emuX = CoordinateSystem.pixelToEMU(clampedX, viewportState.dpi)
        val emuY = CoordinateSystem.pixelToEMU(clampedY, viewportState.dpi)

        println("[PositionCalculator]   → content=($contentX, $contentY) [isContentCoordinate=$isContentCoordinate] → EMU=($emuX, $emuY)")

        // 4. Section 찾기
        val section = findSectionAt(emuY)
        if (section == null) {
            println("[PositionCalculator]   → No section found (empty document)")
            return HitTestResult.NoParagraphFound(section = null)
        }

        // 5. Paragraph 찾기
        val paragraph = findParagraphAt(section, emuY)
        if (paragraph == null) {
            println("[PositionCalculator]   → No paragraph found in section ${section.id}")
            return HitTestResult.NoParagraphFound(section = section)
        }

        val paragraphIndex = section.paragraphs.indexOf(paragraph)
        val firstRunText = paragraph.runs.filterIsInstance<Run>().firstOrNull()?.text ?: "(empty)"
        println("[PositionCalculator]   → Found paragraph[$paragraphIndex] text='$firstRunText'")

        // 6. Run 찾기 (DOCUNOTE-115: contentX, contentY 전달로 다중 줄 지원)
        val runResult = findRunAt(paragraph, contentX, contentY, viewportState)
        if (runResult == null) {
            println("[PositionCalculator]   → No run found in paragraph")
            return HitTestResult.NoRunFound(paragraph = paragraph)
        }

        val (targetRun, runStartX, segment) = runResult

        // 7. Run 내 offset 계산 (DOCUNOTE-115: segment 기반 offset 계산)
        val offset = if (segment != null) {
            getOffsetInRunWithLineLayout(targetRun, contentX, runStartX, segment)
        } else {
            getOffsetInRun(targetRun, contentX, runStartX)
        }

        println("[PositionCalculator]   → Success: run='${targetRun.text}', offset=$offset")

        return HitTestResult.Success(
            section = section,
            paragraph = paragraph,
            run = targetRun,
            localOffset = offset
        )
    }


    /**
     * Screen Space → Content Space 변환 (Stateless 버전)
     *
     * viewportState 파라미터를 사용하여 변환합니다.
     *
     * @param screenX Screen Space X 좌표 (픽셀)
     * @param screenY Screen Space Y 좌표 (픽셀)
     * @param viewportState Viewport 상태
     * @return Content Space 좌표 (픽셀)
     */
    private fun screenToContentCoordinatesStateless(
        screenX: Float,
        screenY: Float,
        viewportState: ViewportState
    ): Pair<Float, Float> {
        // viewport.top이 scrollY를 나타냄
        // viewport.bottom - viewport.top이 가시 영역 높이
        val scrollY = viewportState.viewport.top.toFloat()
        val headerHeightPx = 0f // ViewportState에서는 이미 반영된 것으로 가정

        val contentX = screenX
        val contentY = screenY + scrollY - headerHeightPx

        println("[PositionCalculator] screenToContentCoordinatesStateless() - screen($screenX, $screenY) → content($contentX, $contentY) [scrollY=$scrollY]")

        return Pair(contentX, contentY)
    }

    // ========================================================================
    // Private Helper Methods
    // ========================================================================

    /**
     * Y 좌표로 Section 찾기
     *
     * MVP: 순차 탐색 (Phase 3: 이진 탐색)
     *
     * @param emuY 문서 전체 기준 Y 좌표 (EMU)
     * @return 해당 Section 또는 null
     */
    private fun findSectionAt(emuY: Int): Section? {
        // 문서에 Section이 없는 경우
        if (document.sections.isEmpty()) {
            return null
        }

        // Y 좌표가 첫 번째 Section보다 위인 경우: 첫 번째 Section 반환
        if (emuY < 0) {
            return document.sections.firstOrNull()
        }

        var currentY = 0
        for (section in document.sections) {
            val sectionHeight = calculateSectionHeight(section)
            if (emuY < currentY + sectionHeight) {
                return section
            }
            currentY += sectionHeight
        }

        // 모든 Section을 벗어난 경우: 마지막 Section 반환
        // (문서 끝 아래를 터치한 경우, 마지막 Section의 마지막 Paragraph를 찾기 위함)
        return document.sections.lastOrNull()
    }

    /**
     * Section 내에서 Y 좌표로 Paragraph 찾기
     *
     * DOCUNOTE-115 Stage 1: LayoutEngine이 주입된 경우 bounds 기반 탐색 (SSoT).
     * LayoutEngine이 없는 경우 직접 계산 (하위 호환성).
     *
     * @param section 대상 Section
     * @param globalEmuY 문서 전체 기준 Y 좌표 (EMU)
     * @return 해당 Paragraph 또는 null
     */
    private fun findParagraphAt(section: Section, globalEmuY: Int): Paragraph? {
        val sectionStartY = getSectionStartY(section)

        println("[PositionCalculator] findParagraphAt() - globalEmuY=$globalEmuY, sectionStartY=$sectionStartY")

        // Section에 Paragraph가 없는 경우
        if (section.paragraphs.isEmpty()) {
            println("[PositionCalculator]   → Section is empty, returning null")
            return null
        }

        // DOCUNOTE-115: LayoutEngine이 주입된 경우 bounds 기반 탐색
        // DOCUNOTE-115 bugfix: isLayoutValid() 전역 플래그 체크 제거.
        // invalidate(paragraph)는 해당 paragraph의 lineLayoutCache만 제거하므로,
        // 다른 paragraph의 bounds 캐시(layoutCache)는 여전히 유효하다.
        // 전역 플래그에 의존하면 하나의 paragraph invalidate로 모든 paragraph가 fallback되는 버그 발생.
        if (layoutEngine != null) {
            return findParagraphAtWithLayoutEngine(section, globalEmuY)
        }

        // Fallback: 직접 계산 (LayoutEngine 미주입 시 하위 호환성)
        return findParagraphAtFallback(section, globalEmuY, sectionStartY)
    }

    /**
     * LayoutEngine bounds 기반 Paragraph 탐색 (DOCUNOTE-115)
     *
     * DOCUNOTE-115 bugfix: pageInfoCache 기반 탐색으로 전환.
     * 기존 getParagraphBounds()는 페이지 분할된 Paragraph의 연속 좌표를 반환하므로
     * 두 번째 페이지 이후의 좌표가 bounds 범위에 들어가지 않는 문제가 있었다.
     *
     * 수정된 알고리즘:
     * 1. getPages()로 pageInfoCache를 조회하여 globalEmuY가 속하는 페이지를 찾는다.
     * 2. 해당 페이지의 ParagraphInPage 목록에서 boundsInPage + pageOffsetY로 정확한 매칭.
     * 3. pageInfoCache가 없으면 기존 bounds 기반 탐색으로 fallback.
     *
     * @param section 대상 Section
     * @param globalEmuY 문서 전체 기준 Y 좌표 (EMU)
     * @return 해당 Paragraph 또는 null
     */
    private fun findParagraphAtWithLayoutEngine(section: Section, globalEmuY: Int): Paragraph? {
        // pageInfoCache 기반 탐색 시도
        val pages = layoutEngine!!.getPages()
        if (pages.isNotEmpty()) {
            val result = findParagraphAtWithPageInfo(section, globalEmuY, pages)
            if (result != null) return result
        }

        // Fallback: 기존 bounds 기반 탐색 (pageInfoCache가 비어있는 경우)
        return findParagraphAtWithBounds(section, globalEmuY)
    }

    /**
     * pageInfoCache 기반 Paragraph 탐색
     *
     * globalEmuY가 속하는 페이지를 찾고, 그 페이지의 ParagraphInPage에서
     * boundsInPage + pageOffsetY로 정확한 Paragraph를 매칭한다.
     *
     * @param section 대상 Section
     * @param globalEmuY 문서 전체 기준 Y 좌표 (EMU)
     * @param pages pageInfoCache 목록
     * @return 해당 Paragraph 또는 null
     */
    private fun findParagraphAtWithPageInfo(
        section: Section,
        globalEmuY: Int,
        pages: List<PageInfo>
    ): Paragraph? {
        // globalEmuY가 속하는 페이지 찾기
        val page = pages.find { it.containsY(globalEmuY) }

        if (page != null) {
            println("[PositionCalculator]   findParagraphAtWithPageInfo: page=${page.pageNumber}, globalEmuY=$globalEmuY, paragraphs=${page.paragraphs.size}")

            // 이 페이지의 ParagraphInPage 목록에서 탐색
            for (pip in page.paragraphs) {
                // pip.boundsInPage는 페이지 내 상대 좌표이므로 pageOffsetY를 더해 문서 좌표로 변환
                val pipTopInDoc = page.pageOffsetY + pip.boundsInPage.top
                val pipBottomInDoc = page.pageOffsetY + pip.boundsInPage.bottom

                val firstRunText = pip.paragraph.runs.filterIsInstance<Run>().firstOrNull()?.text ?: "(empty)"
                println("[PositionCalculator]     ParagraphInPage text='$firstRunText', lines=[${pip.startLine}..${pip.endLine}), docTop=$pipTopInDoc, docBottom=$pipBottomInDoc")

                // 첫 번째 ParagraphInPage이면서 Y가 top보다 위인 경우
                if (pip == page.paragraphs.first() && globalEmuY < pipTopInDoc) {
                    println("[PositionCalculator]     → Y above first paragraph in page, returning it")
                    return pip.paragraph
                }

                if (globalEmuY >= pipTopInDoc && globalEmuY < pipBottomInDoc) {
                    println("[PositionCalculator]     → Found! (globalEmuY=$globalEmuY)")
                    return pip.paragraph
                }
            }

            // 페이지 내에서 찾지 못한 경우 마지막 ParagraphInPage 반환
            if (page.paragraphs.isNotEmpty()) {
                println("[PositionCalculator]     → Y beyond all paragraphs in page, returning last")
                return page.paragraphs.last().paragraph
            }
        }

        // 첫 페이지보다 위인 경우: 첫 Paragraph 반환
        if (pages.isNotEmpty() && globalEmuY < pages.first().pageOffsetY) {
            println("[PositionCalculator]   → Y above first page, returning first paragraph")
            return section.paragraphs.firstOrNull()
        }

        // 마지막 페이지보다 아래인 경우: 마지막 Paragraph 반환
        if (pages.isNotEmpty() && globalEmuY >= pages.last().pageBottomY) {
            println("[PositionCalculator]   → Y beyond last page, returning last paragraph")
            return section.paragraphs.lastOrNull()
        }

        return null
    }

    /**
     * Bounds 기반 Paragraph 탐색 (Fallback)
     *
     * pageInfoCache가 없을 때 사용하는 기존 getParagraphBounds() 기반 탐색.
     *
     * @param section 대상 Section
     * @param globalEmuY 문서 전체 기준 Y 좌표 (EMU)
     * @return 해당 Paragraph 또는 null
     */
    private fun findParagraphAtWithBounds(section: Section, globalEmuY: Int): Paragraph? {
        for ((index, paragraph) in section.paragraphs.withIndex()) {
            val bounds = layoutEngine!!.getParagraphBounds(paragraph)

            val firstRunText = paragraph.runs.filterIsInstance<Run>().firstOrNull()?.text ?: "(empty)"
            println("[PositionCalculator]   Paragraph[$index] text='$firstRunText', top=${bounds.top} EMU, bottom=${bounds.bottom} EMU, height=${bounds.height} EMU (LayoutEngine)")

            // 첫 번째 Paragraph인 경우, Y 좌표가 top보다 작으면 첫 줄 위를 터치한 것으로 간주
            if (index == 0 && globalEmuY < bounds.top) {
                println("[PositionCalculator]   → Y coordinate above first paragraph, returning first paragraph")
                return paragraph
            }

            if (globalEmuY >= bounds.top && globalEmuY < bounds.bottom) {
                println("[PositionCalculator]   → Found! Paragraph[$index] (globalEmuY=$globalEmuY)")
                return paragraph
            }
        }

        // 모든 Paragraph를 벗어난 경우: 마지막 Paragraph 반환
        println("[PositionCalculator]   → Y coordinate beyond all paragraphs, returning last paragraph")
        return section.paragraphs.lastOrNull()
    }

    /**
     * Paragraph 직접 계산 탐색 (Fallback)
     *
     * LayoutEngine이 없을 때 사용하는 폴백 구현.
     *
     * @param section 대상 Section
     * @param globalEmuY 문서 전체 기준 Y 좌표 (EMU)
     * @param sectionStartY Section 시작 Y 좌표 (EMU)
     * @return 해당 Paragraph 또는 null
     */
    private fun findParagraphAtFallback(section: Section, globalEmuY: Int, sectionStartY: Int): Paragraph? {
        var currentY = sectionStartY + section.pageSettings.marginTop

        for ((index, paragraph) in section.paragraphs.withIndex()) {
            // 첫 Paragraph에 오프셋 적용 (LayoutEngine과 동일)
            val isFirstParagraph = (sectionStartY == 0 && index == 0)
            val topOffset = if (isFirstParagraph) {
                CoordinateSystem.pointToEMU(LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT)
            } else 0

            val paragraphHeight = estimateParagraphHeight(paragraph)
            val paragraphTop = currentY + topOffset
            val paragraphBottom = currentY + paragraphHeight + topOffset

            val firstRunText = paragraph.runs.filterIsInstance<Run>().firstOrNull()?.text ?: "(empty)"
            println("[PositionCalculator]   Paragraph[$index] text='$firstRunText', top=$paragraphTop EMU, bottom=$paragraphBottom EMU, height=$paragraphHeight EMU, offset=$topOffset EMU")

            // 첫 번째 Paragraph인 경우, Y 좌표가 top보다 작으면 첫 줄 위를 터치한 것으로 간주
            if (index == 0 && globalEmuY < paragraphTop) {
                println("[PositionCalculator]   → Y coordinate above first paragraph, returning first paragraph")
                return paragraph
            }

            // globalEmuY와 비교 (relativeY 아님 - 이미 글로벌 좌표)
            if (globalEmuY >= paragraphTop && globalEmuY < paragraphBottom) {
                println("[PositionCalculator]   → Found! Paragraph[$index] (globalEmuY=$globalEmuY)")
                return paragraph
            }

            currentY += paragraphHeight + topOffset
        }

        // 모든 Paragraph를 벗어난 경우: 마지막 Paragraph 반환
        println("[PositionCalculator]   → Y coordinate beyond all paragraphs, returning last paragraph")
        return section.paragraphs.lastOrNull()
    }

    /**
     * Section의 시작 Y 좌표 계산
     *
     * @param targetSection 대상 Section
     * @return 문서 전체 기준 Y 좌표 (EMU)
     */
    private fun getSectionStartY(targetSection: Section): Int {
        var y = 0
        for (section in document.sections) {
            if (section == targetSection) break
            y += calculateSectionHeight(section)
        }
        return y
    }

    /**
     * Section 전체 높이 계산
     *
     * DOCUNOTE-115 Stage 1: LayoutEngine이 주입된 경우 bounds 기반 계산 (SSoT).
     * LayoutEngine이 없는 경우 직접 추정 (하위 호환성).
     *
     * @param section 대상 Section
     * @return 높이 (EMU)
     */
    private fun calculateSectionHeight(section: Section): Int {
        // DOCUNOTE-115: LayoutEngine이 주입된 경우, bounds의 bottom 최댓값으로 계산
        // DOCUNOTE-115 bugfix: isLayoutValid() 전역 플래그 체크 제거 (개별 캐시 유효성으로 판단)
        if (layoutEngine != null && section.paragraphs.isNotEmpty()) {
            val sectionStartY = getSectionStartY(section)
            val maxBottom = section.paragraphs.maxOfOrNull { paragraph ->
                val bounds = layoutEngine.getParagraphBounds(paragraph)
                bounds.bottom
            } ?: 0
            // Section 높이 = 마지막 Paragraph bottom - Section 시작 Y + 하단 마진
            val height = maxBottom - sectionStartY + section.pageSettings.marginBottom
            if (height > 0) {
                return height
            }
        }

        // Fallback: 직접 추정
        val contentHeight = section.paragraphs.sumOf { paragraph ->
            estimateParagraphHeight(paragraph)
        }
        return section.pageSettings.marginTop +
                contentHeight +
                section.pageSettings.marginBottom
    }

    /**
     * Paragraph 높이 추정
     *
     * MVP: 단순 추정 (Run 개수 기반)
     * Phase 2+: TextRenderer를 이용한 정확한 측정
     *
     * @param paragraph 대상 Paragraph
     * @return 추정 높이 (EMU)
     */
    private fun estimateParagraphHeight(paragraph: Paragraph): Int {
        if (paragraph.runs.isEmpty()) {
            // 빈 Paragraph: 기본 줄 높이
            return CoordinateSystem.pointToEMU(LayoutConstants.DEFAULT_LINE_HEIGHT_PT)
        }

        // Run별 추정 높이 계산
        val runHeights = paragraph.runs.filterIsInstance<Run>().map { run ->
            val fontSize = run.format.getFontSizeInPoints()  // 포인트 단위
            CoordinateSystem.pointToEMU(fontSize)
        }

        // MVP: 가장 큰 Run 높이 사용 (줄 바꿈 무시)
        val maxRunHeight = runHeights.maxOrNull() ?: CoordinateSystem.pointToEMU(LayoutConstants.DEFAULT_LINE_HEIGHT_PT)

        // MVP: 항상 1줄로 가정
        return maxRunHeight
    }

    /**
     * 기본 Section 생성 (빈 문서 처리용)
     *
     * @return 기본 Section
     */
    private fun createDefaultSection(): Section {
        val section = Section()
        section.addParagraph(createEmptyParagraph(null))
        return section
    }

    /**
     * 빈 Paragraph 생성 (빈 Section 처리용)
     *
     * @param section 소속 Section (null 가능)
     * @return 빈 Paragraph
     */
    private fun createEmptyParagraph(section: Section?): Paragraph {
        return Paragraph()
    }

    /**
     * findRunAt 결과: Run, 해당 세그먼트/Run의 화면 시작 X 좌표, 줄 레이아웃의 LineSegment(있으면)
     *
     * segment가 null이 아니면 다중 줄 모드에서 찾은 결과이며,
     * getOffsetInRunWithLineLayout()으로 offset을 계산해야 한다.
     */
    private data class FindRunResult(
        val run: Run,
        val startX: Float,
        val segment: LineSegment?
    )

    /**
     * Paragraph 내에서 화면 좌표(X, Y)로 Run 찾기
     *
     * DOCUNOTE-115 Stage 7: 다중 줄 Hit Test 지원
     * - Y 좌표로 먼저 줄(line)을 찾고, 그 줄 내에서 X 좌표로 segment/Run 결정
     * - LayoutEngine의 ParagraphLineLayout 활용
     * - lineLayout이 없으면 기존 단일 줄 로직 fallback
     *
     * DOCUNOTE-33 FIX: getParagraphScreenPosition() 사용하여 DRY 준수
     *
     * @param paragraph 대상 Paragraph
     * @param screenX 화면 X 좌표 (Content Space 픽셀)
     * @param screenY 화면 Y 좌표 (Content Space 픽셀) - 줄 탐색용
     * @param viewportState Viewport 상태
     * @return FindRunResult 또는 null (Run을 찾지 못한 경우)
     */
    private fun findRunAt(
        paragraph: Paragraph,
        screenX: Float,
        screenY: Float,
        viewportState: ViewportState
    ): FindRunResult? {
        val paragraphBounds = getParagraphBoundsDirectly(paragraph)
        if (paragraphBounds.isEmpty()) {
            println("[PositionCalculator] findRunAt: Paragraph bounds empty")
            return null
        }

        // LayoutEngine 기반 다중 줄 탐색 시도
        // DOCUNOTE-115 bugfix: isLayoutValid() 전역 플래그 대신 getLineLayout() null 체크로 판단.
        // invalidate(paragraph)는 해당 paragraph의 lineLayoutCache만 제거하므로,
        // null이면 자연스럽게 fallback, 캐시가 있으면 사용.
        val lineLayout = layoutEngine?.getLineLayout(paragraph.id)

        if (lineLayout != null && lineLayout.lines.isNotEmpty()) {
            return findRunAtWithLineLayout(paragraph, screenX, screenY, viewportState, paragraphBounds, lineLayout)
        }

        // Fallback: 기존 단일 줄 로직
        return findRunAtLegacy(paragraph, screenX, viewportState, paragraphBounds)
    }

    /**
     * 다중 줄 Run 탐색 (DOCUNOTE-115 Stage 7)
     *
     * Y 좌표로 줄을 찾고, 해당 줄의 segments에서 X 좌표로 Run을 찾는다.
     * 정렬(LEFT, CENTER, RIGHT, JUSTIFY)을 적용하여 정확한 X 좌표를 계산한다.
     *
     * DOCUNOTE-115 bugfix: pageInfoCache 기반 줄 탐색으로 수정.
     * 기존 코드는 paragraphTopY에서 모든 줄 높이를 연속 누적하여 Y 매핑했으나,
     * 페이지 분할된 Paragraph에서는 페이지 갭(마진)을 건너뛰므로
     * 연속 누적이 실제 화면 좌표와 일치하지 않는 문제가 있었다.
     *
     * 수정된 알고리즘:
     * 1. pageInfoCache에서 현재 Paragraph의 ParagraphInPage 목록을 수집
     * 2. screenY(EMU)가 속하는 ParagraphInPage를 찾아 해당 줄 범위 내에서 탐색
     * 3. ParagraphInPage의 boundsInPage + pageOffsetY로 정확한 화면 Y 계산
     * 4. pageInfoCache가 없으면 기존 연속 누적 방식으로 fallback
     *
     * @param paragraph 대상 Paragraph
     * @param screenX 화면 X 좌표 (Content Space 픽셀)
     * @param screenY 화면 Y 좌표 (Content Space 픽셀)
     * @param viewportState Viewport 상태
     * @param paragraphBounds Paragraph EMU 경계
     * @param lineLayout 줄 바꿈 레이아웃 정보
     * @return FindRunResult 또는 null
     */
    private fun findRunAtWithLineLayout(
        paragraph: Paragraph,
        screenX: Float,
        screenY: Float,
        viewportState: ViewportState,
        paragraphBounds: RectEMU,
        lineLayout: ParagraphLineLayout
    ): FindRunResult? {
        val position = getParagraphScreenPosition(paragraphBounds, viewportState)
        val paragraphStartX = position.x
        val dpi = getDPI()

        // Paragraph 콘텐츠 영역 너비 (정렬 계산용)
        val contentWidthPixel = CoordinateSystem.emuToPixel(
            paragraphBounds.right - paragraphBounds.left, dpi
        )

        println("[PositionCalculator] findRunAtWithLineLayout: paragraphStartX=$paragraphStartX, screenY=$screenY, lines=${lineLayout.lineCount}")

        // 1. pageInfoCache 기반 줄 인덱스 탐색 시도
        val targetLineIdx = findTargetLineWithPageInfo(paragraph, screenY, dpi, lineLayout)
            ?: findTargetLineFallback(screenY, position.y, dpi, lineLayout)

        val targetLine = lineLayout.lines[targetLineIdx]
        println("[PositionCalculator] findRunAtWithLineLayout: targetLine=$targetLineIdx, segments=${targetLine.segments.size}")

        if (targetLine.segments.isEmpty()) {
            println("[PositionCalculator] findRunAtWithLineLayout: target line has no segments")
            return null
        }

        // 2. 정렬 적용하여 줄 시작 X 좌표 계산
        val lineWidthPixel = CoordinateSystem.emuToPixel(targetLine.width, dpi)
        val lineStartX = when (paragraph.format.alignment) {
            TextAlignment.LEFT -> paragraphStartX
            TextAlignment.CENTER -> paragraphStartX + (contentWidthPixel - lineWidthPixel) / 2
            TextAlignment.RIGHT -> paragraphStartX + contentWidthPixel - lineWidthPixel
            TextAlignment.JUSTIFY -> paragraphStartX
        }

        println("[PositionCalculator] findRunAtWithLineLayout: lineStartX=$lineStartX, lineWidth=$lineWidthPixel, alignment=${paragraph.format.alignment}")

        // 3. X 좌표로 세그먼트 내 Run 찾기
        var segmentX = lineStartX
        for (segment in targetLine.segments) {
            val segmentWidthPx = CoordinateSystem.emuToPixel(segment.widthEMU, dpi)
            println("[PositionCalculator] findRunAtWithLineLayout: segment run='${segment.run.text}' [${segment.startOffset}..${segment.endOffset}], segmentX=$segmentX, width=$segmentWidthPx")

            if (screenX <= segmentX + segmentWidthPx) {
                return FindRunResult(segment.run, segmentX, segment)
            }
            segmentX += segmentWidthPx
        }

        // 줄의 마지막 세그먼트 반환 (클릭이 줄 끝을 넘은 경우)
        val lastSegment = targetLine.segments.last()
        var lastSegStartX = lineStartX
        for (segment in targetLine.segments) {
            if (segment == lastSegment) break
            lastSegStartX += CoordinateSystem.emuToPixel(segment.widthEMU, dpi)
        }
        return FindRunResult(lastSegment.run, lastSegStartX, lastSegment)
    }

    /**
     * pageInfoCache 기반 타겟 줄 인덱스 탐색
     *
     * DOCUNOTE-115 bugfix: 페이지 분할된 Paragraph에서 정확한 줄을 찾기 위해
     * pageInfoCache의 ParagraphInPage 정보를 활용한다.
     *
     * 알고리즘:
     * 1. 모든 페이지에서 현재 Paragraph의 ParagraphInPage를 수집
     * 2. screenY(EMU)가 속하는 ParagraphInPage를 찾음
     * 3. 해당 ParagraphInPage의 startLine~endLine 범위 내에서 Y 좌표 매칭
     *
     * @param paragraph 대상 Paragraph
     * @param screenY 화면 Y 좌표 (Content Space 픽셀)
     * @param dpi 화면 DPI
     * @param lineLayout 줄 바꿈 레이아웃 정보
     * @return 줄 인덱스 또는 null (pageInfoCache가 없거나 매칭 실패)
     */
    private fun findTargetLineWithPageInfo(
        paragraph: Paragraph,
        screenY: Float,
        dpi: Float,
        lineLayout: ParagraphLineLayout
    ): Int? {
        val pages = layoutEngine?.getPages() ?: return null
        if (pages.isEmpty()) return null

        // screenY를 EMU로 변환하여 어느 페이지에 속하는지 찾기
        val screenYEmu = CoordinateSystem.pixelToEMU(screenY, dpi)

        // screenY가 속하는 페이지에서 이 Paragraph의 ParagraphInPage 찾기
        for (page in pages) {
            if (!page.containsY(screenYEmu)) continue

            // 이 페이지에서 해당 Paragraph의 ParagraphInPage 찾기
            val pip = page.paragraphs.find { it.paragraph === paragraph }
                ?: continue

            // ParagraphInPage의 문서 좌표 계산
            val pipTopInDoc = page.pageOffsetY + pip.boundsInPage.top
            val pipTopPx = CoordinateSystem.emuToPixel(pipTopInDoc, dpi)

            println("[PositionCalculator] findTargetLineWithPageInfo: page=${page.pageNumber}, pip.lines=[${pip.startLine}..${pip.endLine}), pipTopPx=$pipTopPx, screenY=$screenY")

            // pip의 줄 범위(startLine ~ endLine) 내에서 Y 매칭
            var currentY = pipTopPx
            for (lineIdx in pip.startLine until pip.endLine) {
                val line = lineLayout.lines[lineIdx]
                val lineHeightPx = CoordinateSystem.emuToPixel(line.lineHeight, dpi)

                if (screenY < currentY + lineHeightPx) {
                    println("[PositionCalculator] findTargetLineWithPageInfo: → lineIdx=$lineIdx (matched)")
                    return lineIdx
                }
                currentY += lineHeightPx
            }

            // screenY가 이 ParagraphInPage 범위 내의 모든 줄 아래인 경우: 마지막 줄 반환
            val lastLineIdx = (pip.endLine - 1).coerceAtLeast(pip.startLine)
            println("[PositionCalculator] findTargetLineWithPageInfo: → lastLineIdx=$lastLineIdx (beyond all lines in pip)")
            return lastLineIdx
        }

        // screenY가 어느 페이지에도 속하지 않는 경우 (페이지 갭 영역 등)
        // 가장 가까운 페이지의 ParagraphInPage에서 찾기
        return findTargetLineInNearestPage(paragraph, screenYEmu, dpi, lineLayout, pages)
    }

    /**
     * 가장 가까운 페이지에서 타겟 줄 찾기
     *
     * screenY가 페이지 갭 영역(마진)에 있는 경우,
     * 가장 가까운 페이지의 ParagraphInPage에서 적절한 줄을 반환한다.
     *
     * @param paragraph 대상 Paragraph
     * @param screenYEmu 화면 Y 좌표 (EMU)
     * @param dpi 화면 DPI
     * @param lineLayout 줄 바꿈 레이아웃 정보
     * @param pages pageInfoCache 목록
     * @return 줄 인덱스 또는 null
     */
    private fun findTargetLineInNearestPage(
        paragraph: Paragraph,
        screenYEmu: Int,
        dpi: Float,
        lineLayout: ParagraphLineLayout,
        pages: List<PageInfo>
    ): Int? {
        // 해당 Paragraph를 포함하는 모든 ParagraphInPage를 수집
        data class PipWithPage(val pip: ParagraphInPage, val page: PageInfo)
        val pipsForParagraph = mutableListOf<PipWithPage>()
        for (page in pages) {
            for (pip in page.paragraphs) {
                if (pip.paragraph === paragraph) {
                    pipsForParagraph.add(PipWithPage(pip, page))
                }
            }
        }

        if (pipsForParagraph.isEmpty()) return null

        // screenYEmu보다 위에 있는 가장 가까운 pip 또는 아래에 있는 가장 가까운 pip
        for ((pipIdx, pipWithPage) in pipsForParagraph.withIndex()) {
            val pipTopInDoc = pipWithPage.page.pageOffsetY + pipWithPage.pip.boundsInPage.top
            val pipBottomInDoc = pipWithPage.page.pageOffsetY + pipWithPage.pip.boundsInPage.bottom

            if (screenYEmu < pipTopInDoc) {
                // screenY가 이 pip보다 위에 있음 → 이 pip의 첫 줄
                return pipWithPage.pip.startLine
            }
            if (screenYEmu >= pipTopInDoc && screenYEmu < pipBottomInDoc) {
                // screenY가 이 pip 범위 내 → 기본적으로 첫 줄
                return pipWithPage.pip.startLine
            }
        }

        // 모든 pip보다 아래에 있음 → 마지막 pip의 마지막 줄
        val lastPip = pipsForParagraph.last()
        return (lastPip.pip.endLine - 1).coerceAtLeast(lastPip.pip.startLine)
    }

    /**
     * 연속 누적 기반 타겟 줄 인덱스 탐색 (Fallback)
     *
     * pageInfoCache가 없는 경우 사용하는 기존 로직.
     * paragraphTopY에서 모든 줄 높이를 연속 누적하여 Y 매핑한다.
     * 단일 페이지 Paragraph에서는 정확하게 동작한다.
     *
     * @param screenY 화면 Y 좌표 (Content Space 픽셀)
     * @param paragraphTopY Paragraph 상단 Y 좌표 (픽셀)
     * @param dpi 화면 DPI
     * @param lineLayout 줄 바꿈 레이아웃 정보
     * @return 줄 인덱스
     */
    private fun findTargetLineFallback(
        screenY: Float,
        paragraphTopY: Float,
        dpi: Float,
        lineLayout: ParagraphLineLayout
    ): Int {
        var currentY = paragraphTopY
        var targetLineIdx = 0
        for ((idx, line) in lineLayout.lines.withIndex()) {
            val lineHeightPx = CoordinateSystem.emuToPixel(line.lineHeight, dpi)
            if (screenY < currentY + lineHeightPx) {
                targetLineIdx = idx
                return targetLineIdx
            }
            currentY += lineHeightPx
            targetLineIdx = idx
        }
        return targetLineIdx
    }

    /**
     * 특정 줄의 화면 상단 Y 좌표를 pageInfoCache 기반으로 계산
     *
     * DOCUNOTE-115 bugfix: 페이지 분할된 Paragraph에서 줄의 정확한 Y좌표를 반환.
     *
     * 알고리즘:
     * 1. 모든 페이지에서 현재 Paragraph의 ParagraphInPage를 찾음
     * 2. lineIdx가 속하는 ParagraphInPage를 결정
     * 3. ParagraphInPage의 boundsInPage.top + pageOffsetY → 문서 좌표
     * 4. pip 내에서의 상대 줄 오프셋 추가
     * 5. 문서 좌표를 화면 픽셀로 변환
     *
     * @param paragraph 대상 Paragraph
     * @param lineIdx 줄 인덱스 (0-based, lineLayout 기준)
     * @param lineLayout 줄 바꿈 레이아웃 정보
     * @param dpi 화면 DPI
     * @return 화면 Y 좌표 (픽셀), pageInfoCache가 없으면 null
     */
    private fun getLineTopPixelWithPageInfo(
        paragraph: Paragraph,
        lineIdx: Int,
        lineLayout: ParagraphLineLayout,
        dpi: Float
    ): Float? {
        val pages = layoutEngine?.getPages() ?: return null
        if (pages.isEmpty()) return null

        // lineIdx가 속하는 ParagraphInPage 찾기
        for (page in pages) {
            val pip = page.paragraphs.find {
                it.paragraph === paragraph && lineIdx >= it.startLine && lineIdx < it.endLine
            } ?: continue

            // pip 내에서의 줄 상대 오프셋 계산
            // startLine부터 lineIdx까지의 줄 높이 합산
            var lineOffsetInPip = 0
            for (i in pip.startLine until lineIdx) {
                lineOffsetInPip += lineLayout.lines[i].lineHeight
            }

            // 문서 좌표: pageOffsetY + boundsInPage.top + lineOffsetInPip
            val lineTopEMU = page.pageOffsetY + pip.boundsInPage.top + lineOffsetInPip
            val lineTopPx = CoordinateSystem.emuToPixel(lineTopEMU, dpi)

            println("[PositionCalculator] getLineTopPixelWithPageInfo: page=${page.pageNumber}, pip.lines=[${pip.startLine}..${pip.endLine}), lineIdx=$lineIdx, lineOffsetInPip=$lineOffsetInPip, lineTopEMU=$lineTopEMU, lineTopPx=$lineTopPx")

            return lineTopPx
        }

        // lineIdx에 맞는 ParagraphInPage를 찾지 못한 경우
        return null
    }

    /**
     * 단일 줄 Run 탐색 (Fallback, 기존 로직 유지)
     *
     * LayoutEngine이 없거나 lineLayout이 없을 때 사용하는 기존 단일 줄 로직.
     *
     * @param paragraph 대상 Paragraph
     * @param screenX 화면 X 좌표 (픽셀)
     * @param viewportState Viewport 상태
     * @param paragraphBounds Paragraph EMU 경계
     * @return FindRunResult 또는 null
     */
    private fun findRunAtLegacy(
        paragraph: Paragraph,
        screenX: Float,
        viewportState: ViewportState,
        paragraphBounds: RectEMU
    ): FindRunResult? {
        // FIX: getParagraphScreenPosition() 사용 (DRY 준수)
        val position = getParagraphScreenPosition(paragraphBounds, viewportState)
        val paragraphStartX = position.x

        println("[PositionCalculator] findRunAtLegacy: paragraphStartX=$paragraphStartX (from bounds.left=${paragraphBounds.left} EMU)")

        // 각 Run의 시작 X 좌표 누적
        var currentX = paragraphStartX

        for (element in paragraph.runs) {
            // Run만 처리 (DrawingElement 무시)
            if (element !is Run) continue

            val run = element as Run

            // Run의 텍스트 폭 측정 (픽셀)
            val runWidth = measureRunWidth(run)

            println("[PositionCalculator] findRunAtLegacy: run='${run.text}', currentX=$currentX, runWidth=$runWidth, screenX=$screenX")

            // 클릭 위치가 이 Run 범위 내에 있는지 확인
            if (screenX >= currentX && screenX <= currentX + runWidth) {
                return FindRunResult(run, currentX, null)
            }

            // 다음 Run 위치로 이동
            currentX += runWidth
        }

        // Run을 찾지 못한 경우: 마지막 Run 반환 (텍스트 끝)
        val lastRun = paragraph.runs.filterIsInstance<Run>().lastOrNull()
        if (lastRun != null) {
            // 마지막 Run의 시작 X 좌표 계산
            var lastRunStartX = paragraphStartX
            for (element in paragraph.runs) {
                if (element !is Run) continue
                if (element == lastRun) break
                lastRunStartX += measureRunWidth(element)
            }
            return FindRunResult(lastRun, lastRunStartX, null)
        }

        return null
    }

    /**
     * Run 내에서 화면 X 좌표로 문자 offset 계산
     *
     * Run의 각 문자 폭을 측정하며 클릭 위치에 가장 가까운 offset을 찾습니다.
     * 문자의 중간점을 기준으로 왼쪽/오른쪽을 판단합니다.
     *
     * @param run 대상 Run
     * @param screenX 화면 X 좌표 (픽셀)
     * @param runStartX Run 시작 X 좌표 (픽셀)
     * @return 문자 offset (0 ~ run.text.length)
     */
    private fun getOffsetInRun(run: Run, screenX: Float, runStartX: Float): Int {
        if (run.text.isEmpty()) {
            return 0
        }

        // 클릭 위치의 Run 내 상대 X 좌표
        val relativeX = screenX - runStartX

        println("[PositionCalculator] getOffsetInRun: text='${run.text}', relativeX=$relativeX")

        // 텍스트 시작 전
        if (relativeX < 0) {
            return 0
        }

        // 각 문자의 누적 폭을 계산하며 offset 찾기
        var accumulatedWidth = 0f
        for (i in 0 until run.text.length) {
            val charWidth = textMeasurement.measureTextWidth(run.format, run.text, i, i + 1)

            println("[PositionCalculator]   char[$i]='${run.text[i]}', accumulatedWidth=$accumulatedWidth, charWidth=$charWidth")

            // 클릭 위치가 이 문자의 중간보다 왼쪽이면 현재 offset
            if (relativeX < accumulatedWidth + charWidth / 2) {
                println("[PositionCalculator]   → offset=$i")
                return i
            }

            accumulatedWidth += charWidth
        }

        // 텍스트 끝 이후
        println("[PositionCalculator]   → offset=${run.text.length} (end)")
        return run.text.length
    }

    /**
     * LineSegment 기반 Run 내 offset 계산 (DOCUNOTE-115 Stage 7)
     *
     * 다중 줄 환경에서 LineSegment가 Run의 일부만 포함할 수 있으므로,
     * segment의 startOffset/endOffset 범위 내에서만 offset을 계산한다.
     *
     * @param run 대상 Run
     * @param screenX 화면 X 좌표 (Content Space 픽셀)
     * @param segmentStartX 세그먼트 시작 X 좌표 (픽셀)
     * @param segment 줄 내 세그먼트 정보
     * @return Run 내 문자 offset (segment.startOffset ~ segment.endOffset)
     */
    private fun getOffsetInRunWithLineLayout(
        run: Run,
        screenX: Float,
        segmentStartX: Float,
        segment: LineSegment
    ): Int {
        val relativeX = screenX - segmentStartX

        println("[PositionCalculator] getOffsetInRunWithLineLayout: text='${run.text}', segment=[${segment.startOffset}..${segment.endOffset}], relativeX=$relativeX")

        if (relativeX < 0) {
            return segment.startOffset
        }

        // 세그먼트 범위 내 각 문자의 누적 폭을 계산하며 offset 찾기
        var accumulatedWidth = 0f
        for (i in segment.startOffset until segment.endOffset) {
            val charWidth = textMeasurement.measureTextWidth(run.format, run.text, i, i + 1)

            // 클릭 위치가 이 문자의 중간보다 왼쪽이면 현재 offset
            if (relativeX < accumulatedWidth + charWidth / 2) {
                println("[PositionCalculator] getOffsetInRunWithLineLayout: → offset=$i")
                return i
            }
            accumulatedWidth += charWidth
        }

        // 세그먼트 끝을 넘은 경우
        println("[PositionCalculator] getOffsetInRunWithLineLayout: → offset=${segment.endOffset} (end)")
        return segment.endOffset
    }

    /**
     * Paragraph의 경계 영역 계산
     *
     * DOCUNOTE-115 Stage 1: LayoutEngine이 주입된 경우 위임하여 SSoT 보장.
     * LayoutEngine이 없는 경우(하위 호환성) 직접 계산.
     *
     * 주의: LayoutEngineImpl과 동일한 로직을 사용하여 일관성 유지
     * - 첫 Paragraph에 추가 오프셋 적용 (헤더 아래 공간 확보)
     *
     * @param paragraph 대상 Paragraph
     * @return Paragraph 경계 영역 (EMU)
     */
    private fun getParagraphBoundsDirectly(paragraph: Paragraph): RectEMU {
        // DOCUNOTE-115: LayoutEngine 위임 (SSoT)
        if (layoutEngine != null) {
            val bounds = layoutEngine.getParagraphBounds(paragraph)
            if (!bounds.isEmpty()) {
                return bounds
            }
        }

        // Fallback: 직접 계산 (LayoutEngine 미주입 시 하위 호환성)
        return calculateParagraphBoundsFallback(paragraph)
    }

    /**
     * Paragraph 경계 영역 직접 계산 (Fallback)
     *
     * LayoutEngine이 없거나 bounds가 비어있을 때 사용하는 폴백 구현.
     * LayoutEngineImpl.estimateParagraphHeight()와 동일한 로직 사용.
     *
     * @param paragraph 대상 Paragraph
     * @return Paragraph 경계 영역 (EMU)
     */
    private fun calculateParagraphBoundsFallback(paragraph: Paragraph): RectEMU {
        // Section 찾기
        val section = document.sections.find { section ->
            section.paragraphs.contains(paragraph)
        } ?: return RectEMU.empty()

        // Section 시작 Y 좌표
        val sectionStartY = getSectionStartY(section)

        // Paragraph 시작 Y 좌표 (Section 내 상대 위치)
        var paragraphY = section.pageSettings.marginTop

        // 첫 Paragraph 확인
        val isFirstInDocument = (sectionStartY == 0 && section.paragraphs.firstOrNull() == paragraph)

        for (p in section.paragraphs) {
            if (p == paragraph) break

            // 이전 Paragraph들의 높이 누적
            val prevHeight = estimateParagraphHeight(p)

            // 각 Paragraph의 첫 번째 여부 확인하여 오프셋 적용
            val isPrevFirst = (sectionStartY == 0 && section.paragraphs.firstOrNull() == p)
            val prevOffset = if (isPrevFirst) {
                CoordinateSystem.pointToEMU(LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT)
            } else 0

            paragraphY += prevHeight + prevOffset
        }

        // 현재 Paragraph에 오프셋 적용
        val topOffset = if (isFirstInDocument) {
            CoordinateSystem.pointToEMU(LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT)
        } else 0

        // Paragraph 높이
        val paragraphHeight = estimateParagraphHeight(paragraph)

        // 경계 영역 계산
        return RectEMU(
            left = section.pageSettings.marginLeft,
            top = sectionStartY + paragraphY + topOffset,
            right = section.pageSettings.pageWidth - section.pageSettings.marginRight,
            bottom = sectionStartY + paragraphY + paragraphHeight + topOffset
        )
    }

    /**
     * Run의 화면 폭 측정
     *
     * Run의 텍스트가 화면에 차지하는 폭을 픽셀 단위로 측정합니다.
     *
     * @param run 대상 Run
     * @return 텍스트 폭 (픽셀)
     */
    private fun measureRunWidth(run: Run): Float {
        if (run.text.isEmpty()) {
            return 0f
        }

        return textMeasurement.measureTextWidth(run.format, run.text)
    }

    // ========================================================================
    // DOCUNOTE-86 Stage 1: calculateRect() and calculateCursorRect()
    // ========================================================================

    override fun calculateRect(position: DocumentPosition): Rectangle2D {
        val paragraph = position.paragraph
        val run = position.run ?: return Rectangle2D.EMPTY
        val offset = position.offset

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator] calculateRect() - paragraph=${paragraph.id}, run.text='${run.text}', offset=$offset")
        }

        // 1. Get paragraph bounds (EMU)
        val paragraphBounds = getParagraphBoundsDirectly(paragraph)
        if (paragraphBounds.isEmpty()) {
            if (BuildConfig.DEBUG) {
                println("[PositionCalculator]   → paragraphBounds empty, returning EMPTY")
            }
            return Rectangle2D.EMPTY
        }

        // DOCUNOTE-115 Stage 7: 다중 줄 Rect 계산
        // DOCUNOTE-115 bugfix: isLayoutValid() 전역 플래그 대신 getLineLayout() null 체크로 판단
        val lineLayout = layoutEngine?.getLineLayout(paragraph.id)

        if (lineLayout != null && lineLayout.lines.isNotEmpty()) {
            return calculateRectWithLineLayout(paragraph, paragraphBounds, lineLayout, run, offset)
        }

        // Fallback: 기존 단일 줄 Rect 계산
        return calculateRectLegacy(paragraph, paragraphBounds, run, offset)
    }

    /**
     * 다중 줄 Rect 계산 (DOCUNOTE-115 Stage 7)
     *
     * 문자 위치가 속한 줄을 찾고, 해당 줄의 좌표에서 문자 rect를 계산한다.
     *
     * DOCUNOTE-115 bugfix: 페이지 분할된 Paragraph의 줄 Y좌표를 pageInfoCache 기반으로 계산.
     * 기존 코드는 paragraphBounds.top + lineTopOffset으로 연속 좌표를 사용했으나,
     * 페이지 분할 시 줄이 다른 페이지에 있으면 Y좌표가 불연속적이므로
     * ParagraphInPage의 boundsInPage + pageOffsetY를 사용해야 한다.
     *
     * @param paragraph 대상 Paragraph
     * @param paragraphBounds Paragraph EMU 경계
     * @param lineLayout 줄 바꿈 레이아웃
     * @param run 대상 Run
     * @param offset Run 내 문자 offset
     * @return 문자 사각형 (픽셀)
     */
    private fun calculateRectWithLineLayout(
        paragraph: Paragraph,
        paragraphBounds: RectEMU,
        lineLayout: ParagraphLineLayout,
        run: Run,
        offset: Int
    ): Rectangle2D {
        val dpi = getDPI()
        val paragraphTopLeft = documentToScreenPixel(paragraphBounds.left, paragraphBounds.top)

        // Run offset을 Paragraph offset으로 변환
        val paragraphOffset = paragraph.mapFromRun(run, offset)

        // 어느 줄에 있는지 찾기
        val lineIdx = lineLayout.findLineIndexForOffset(paragraphOffset)
        val line = lineLayout.lines[lineIdx]

        // 줄의 Y 좌표 계산 (pageInfoCache 기반)
        val lineTopPx = getLineTopPixelWithPageInfo(paragraph, lineIdx, lineLayout, dpi)
            ?: (paragraphTopLeft.y + CoordinateSystem.emuToPixel(lineLayout.getLineTopOffset(lineIdx), dpi))
        val lineHeightPx = CoordinateSystem.emuToPixel(line.lineHeight, dpi)

        // 정렬 적용하여 줄 시작 X
        val contentWidthPixel = CoordinateSystem.emuToPixel(
            paragraphBounds.right - paragraphBounds.left, dpi
        )
        val lineWidthPixel = CoordinateSystem.emuToPixel(line.width, dpi)
        val lineStartX = when (paragraph.format.alignment) {
            TextAlignment.LEFT -> paragraphTopLeft.x
            TextAlignment.CENTER -> paragraphTopLeft.x + (contentWidthPixel - lineWidthPixel) / 2
            TextAlignment.RIGHT -> paragraphTopLeft.x + contentWidthPixel - lineWidthPixel
            TextAlignment.JUSTIFY -> paragraphTopLeft.x
        }

        // 이 줄 이전 줄들의 문자 수 계산
        var charsBeforeLine = 0
        for (i in 0 until lineIdx) {
            charsBeforeLine += lineLayout.lines[i].segments.sumOf { it.length }
        }
        var remainingOffset = paragraphOffset - charsBeforeLine

        // 세그먼트를 순회하며 문자의 X 좌표 및 너비 계산
        var charStartX = lineStartX
        var charWidth = 5f  // default width
        var found = false

        for (segment in line.segments) {
            if (remainingOffset < segment.length) {
                // 이 세그먼트 내에 문자 위치
                if (remainingOffset > 0) {
                    val textBefore = segment.run.text.substring(
                        segment.startOffset,
                        (segment.startOffset + remainingOffset).coerceAtMost(segment.endOffset)
                    )
                    charStartX += textMeasurement.measureTextWidth(segment.run.format, textBefore)
                }
                // 문자 너비 계산
                val charIdx = segment.startOffset + remainingOffset
                if (charIdx < segment.endOffset) {
                    charWidth = textMeasurement.measureTextWidth(
                        segment.run.format, segment.run.text, charIdx, charIdx + 1
                    )
                }
                found = true
                break
            }
            charStartX += CoordinateSystem.emuToPixel(segment.widthEMU, dpi)
            remainingOffset -= segment.length
        }

        // 세그먼트 끝에 있는 경우 (줄 끝 커서 위치)
        if (!found) {
            charWidth = 5f
        }

        val result = Rectangle2D(
            left = charStartX,
            top = lineTopPx,
            right = charStartX + charWidth,
            bottom = lineTopPx + lineHeightPx
        )

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator]   → rect(multiLine)=[${result.left}, ${result.top}, ${result.right}, ${result.bottom}], lineIdx=$lineIdx")
        }

        return result
    }

    /**
     * 단일 줄 Rect 계산 (Fallback, 기존 로직 유지)
     */
    private fun calculateRectLegacy(
        paragraph: Paragraph,
        paragraphBounds: RectEMU,
        run: Run,
        offset: Int
    ): Rectangle2D {
        // 2. Convert paragraph top-left to screen pixels
        val paragraphTopLeft = documentToScreenPixel(paragraphBounds.left, paragraphBounds.top)
        val paragraphBottom = documentToScreenPixel(paragraphBounds.left, paragraphBounds.bottom)

        // 3. Calculate run start X position (sum of previous run widths)
        var runStartX = paragraphTopLeft.x
        for (element in paragraph.runs) {
            if (element !is Run) continue
            if (element == run) break
            runStartX += measureRunWidth(element)
        }

        // 4. Calculate character position within run
        val charStartX = if (offset > 0) {
            runStartX + textMeasurement.measureTextWidth(run.format, run.text, 0, offset)
        } else {
            runStartX
        }

        // 5. Calculate character width
        val charWidth = if (offset < run.text.length) {
            textMeasurement.measureTextWidth(run.format, run.text, offset, offset + 1)
        } else {
            5f // Default width for cursor at end of run
        }

        val result = Rectangle2D(
            left = charStartX,
            top = paragraphTopLeft.y,
            right = charStartX + charWidth,
            bottom = paragraphBottom.y
        )

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator]   → rect=[${result.left}, ${result.top}, ${result.right}, ${result.bottom}], width=${result.width}, height=${result.height}")
        }

        return result
    }

    override fun calculateCursorRect(position: DocumentPosition): Rectangle2D {
        // [Step 1] 입력 파라미터 로그
        if (BuildConfig.DEBUG) {
            logger.debug("CursorCalc", "[Step 1] Input - position.run.text='${position.run?.text}', position.offset=${position.offset}")
            logger.debug("CursorDebug", """
                ===== calculateCursorRect() 호출 =====
                position: $position
                position.paragraph.id: ${position.paragraph.id}
                position.run: ${position.run}
                position.offset: ${position.offset}
                position.paragraph.runs.size: ${position.paragraph.runs.size}
                ========================================
            """.trimIndent())
        }

        val paragraph = position.paragraph

        // Stage 5 수정: mapToRun()으로 최신 Run 획득
        // 1. Position의 (Run, offset)을 Paragraph offset으로 변환
        val paragraphOffset = if (position.run != null) {
            paragraph.mapFromRun(position.run!!, position.offset)
        } else {
            // position.run이 null이면 0으로 설정 (Paragraph 시작)
            0
        }

        // [Step 2] mapFromRun() 결과 로그
        if (BuildConfig.DEBUG) {
            logger.debug("CursorCalc", "[Step 2] mapFromRun - paragraphOffset=$paragraphOffset")
        }

        // 2. Paragraph offset으로 최신 Run 획득
        val (latestRun, latestRunOffset) = paragraph.mapToRun(paragraphOffset)

        // [Step 3] mapToRun() 결과 로그
        if (BuildConfig.DEBUG) {
            logger.debug("CursorCalc", "[Step 3] mapToRun - latestRun.text='${latestRun?.text}', latestRunOffset=$latestRunOffset")
            logger.debug("CursorDebug", """
                ===== mapToRun() 후 Run 정보 =====
                Original run: ${position.run}
                Original run.text: '${position.run?.text}'
                Latest run: $latestRun
                Latest run.text: '${latestRun?.text}'
                Paragraph offset: $paragraphOffset
                Latest run offset: $latestRunOffset
                ========================================
            """.trimIndent())
        }

        // 3. Get paragraph bounds (EMU)
        val paragraphBounds = getParagraphBoundsDirectly(paragraph)
        if (paragraphBounds == null || paragraphBounds.isEmpty()) {
            if (BuildConfig.DEBUG) {
                logger.warning("CursorDebug", "paragraphBounds empty/null → EMPTY 반환")
                println("[PositionCalculator]   → paragraphBounds empty, returning EMPTY")
            }
            return Rectangle2D.EMPTY
        }

        // 4. Handle empty paragraph (no runs)
        if (latestRun == null) {
            // 빈 Paragraph: paragraphBounds의 X, Y 좌표 사용, default height 적용
            val dpi = getDPI()
            val defaultHeight = dpi * 0.3f  // 22pt ≈ 0.3 inch

            // Convert paragraph top-left to screen pixels
            val paragraphTopLeft = documentToScreenPixel(paragraphBounds.left, paragraphBounds.top)

            val cursorRect = Rectangle2D(
                left = paragraphTopLeft.x,
                top = paragraphTopLeft.y,
                right = paragraphTopLeft.x,  // Vertical line (width = 0)
                bottom = paragraphTopLeft.y + defaultHeight
            )

            if (BuildConfig.DEBUG) {
                logger.debug("CursorDebug", """
                    ===== Empty Paragraph 커서 생성 =====
                    paragraphBounds: (left=${paragraphBounds.left}, top=${paragraphBounds.top})
                    paragraphTopLeft: (x=${paragraphTopLeft.x}, y=${paragraphTopLeft.y})
                    dpi: $dpi
                    defaultHeight: $defaultHeight
                    cursorRect: (left=${cursorRect.left}, top=${cursorRect.top}, right=${cursorRect.right}, bottom=${cursorRect.bottom})
                    height: ${cursorRect.height}
                    ========================================
                """.trimIndent())
            }

            return cursorRect
        }

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator] calculateCursorRect() - paragraph=${paragraph.id}, run.text='${latestRun.text}', offset=$latestRunOffset")
        }

        // DOCUNOTE-115 Stage 7: 다중 줄 커서 위치 계산
        // DOCUNOTE-115 bugfix: isLayoutValid() 전역 플래그 대신 getLineLayout() null 체크로 판단
        val lineLayout = layoutEngine?.getLineLayout(paragraph.id)

        if (lineLayout != null && lineLayout.lines.isNotEmpty()) {
            return calculateCursorRectWithLineLayout(
                paragraph, paragraphBounds, lineLayout, paragraphOffset, latestRun, latestRunOffset
            )
        }

        // Fallback: 기존 단일 줄 커서 계산
        return calculateCursorRectLegacy(paragraph, paragraphBounds, latestRun, latestRunOffset)
    }

    /**
     * 다중 줄 커서 Rect 계산 (DOCUNOTE-115 Stage 7)
     *
     * lineLayout에서 paragraphOffset이 어느 줄에 있는지 찾고,
     * 해당 줄의 Y 좌표 + segment 내 X 좌표로 커서 rect를 생성한다.
     *
     * DOCUNOTE-115 bugfix: 페이지 분할된 Paragraph의 줄 Y좌표를 pageInfoCache 기반으로 계산.
     *
     * @param paragraph 대상 Paragraph
     * @param paragraphBounds Paragraph EMU 경계
     * @param lineLayout 줄 바꿈 레이아웃 정보
     * @param paragraphOffset Paragraph 전체 내 문자 offset
     * @param latestRun 최신 Run
     * @param latestRunOffset Run 내 offset
     * @return 커서 사각형 (픽셀)
     */
    private fun calculateCursorRectWithLineLayout(
        paragraph: Paragraph,
        paragraphBounds: RectEMU,
        lineLayout: ParagraphLineLayout,
        paragraphOffset: Int,
        latestRun: Run,
        latestRunOffset: Int
    ): Rectangle2D {
        val dpi = getDPI()

        // 1. Paragraph 화면 좌표 계산
        val paragraphTopLeft = documentToScreenPixel(paragraphBounds.left, paragraphBounds.top)

        // 2. paragraphOffset이 어느 줄에 있는지 찾기
        val lineIdx = lineLayout.findLineIndexForOffset(paragraphOffset)
        val line = lineLayout.lines[lineIdx]

        // 3. 해당 줄의 Y 좌표 계산 (pageInfoCache 기반)
        val lineTopPx = getLineTopPixelWithPageInfo(paragraph, lineIdx, lineLayout, dpi)
            ?: (paragraphTopLeft.y + CoordinateSystem.emuToPixel(lineLayout.getLineTopOffset(lineIdx), dpi))
        val lineHeightPx = CoordinateSystem.emuToPixel(line.lineHeight, dpi)

        // 4. 정렬 적용하여 줄 시작 X 좌표 계산
        val contentWidthPixel = CoordinateSystem.emuToPixel(
            paragraphBounds.right - paragraphBounds.left, dpi
        )
        val lineWidthPixel = CoordinateSystem.emuToPixel(line.width, dpi)
        val lineStartX = when (paragraph.format.alignment) {
            TextAlignment.LEFT -> paragraphTopLeft.x
            TextAlignment.CENTER -> paragraphTopLeft.x + (contentWidthPixel - lineWidthPixel) / 2
            TextAlignment.RIGHT -> paragraphTopLeft.x + contentWidthPixel - lineWidthPixel
            TextAlignment.JUSTIFY -> paragraphTopLeft.x
        }

        // 5. 이 줄 이전 줄들의 문자 수 계산하여 줄 내 상대 offset 구하기
        var charsBeforeLine = 0
        for (i in 0 until lineIdx) {
            charsBeforeLine += lineLayout.lines[i].segments.sumOf { it.length }
        }
        var remainingOffset = paragraphOffset - charsBeforeLine

        // 6. 줄의 세그먼트들을 순회하며 X 좌표 계산
        var cursorX = lineStartX
        for (segment in line.segments) {
            if (remainingOffset <= segment.length) {
                // 이 세그먼트 내에 커서 위치
                if (remainingOffset > 0) {
                    val textBeforeCursor = segment.run.text.substring(
                        segment.startOffset,
                        (segment.startOffset + remainingOffset).coerceAtMost(segment.endOffset)
                    )
                    cursorX += textMeasurement.measureTextWidth(segment.run.format, textBeforeCursor)
                }
                break
            }
            cursorX += CoordinateSystem.emuToPixel(segment.widthEMU, dpi)
            remainingOffset -= segment.length
        }

        val result = Rectangle2D(
            left = cursorX,
            top = lineTopPx,
            right = cursorX,  // 세로선
            bottom = lineTopPx + lineHeightPx
        )

        if (BuildConfig.DEBUG) {
            logger.debug("CursorCalc", "[MultiLine] lineIdx=$lineIdx, paragraphOffset=$paragraphOffset, charsBeforeLine=$charsBeforeLine, cursorX=$cursorX, lineTopPx=$lineTopPx, lineHeightPx=$lineHeightPx")
            logger.debug("CursorDebug", """
                ===== calculateCursorRect 다중 줄 완료 =====
                lineIdx: $lineIdx / ${lineLayout.lineCount}
                paragraphOffset: $paragraphOffset
                cursorX: $cursorX
                lineTopPx: $lineTopPx
                lineHeightPx: $lineHeightPx
                result: (${result.left}, ${result.top}, ${result.right}, ${result.bottom})
                ========================================
            """.trimIndent())
            println("[PositionCalculator]   → cursorRect(multiLine)=[${result.left}, ${result.top}, ${result.right}, ${result.bottom}], height=${result.height}")
        }

        return result
    }

    /**
     * 단일 줄 커서 Rect 계산 (Fallback, 기존 로직 유지)
     *
     * LayoutEngine이 없거나 lineLayout이 없을 때 사용하는 기존 커서 계산 로직.
     *
     * @param paragraph 대상 Paragraph
     * @param paragraphBounds Paragraph EMU 경계
     * @param latestRun 최신 Run
     * @param latestRunOffset Run 내 offset
     * @return 커서 사각형 (픽셀)
     */
    private fun calculateCursorRectLegacy(
        paragraph: Paragraph,
        paragraphBounds: RectEMU,
        latestRun: Run,
        latestRunOffset: Int
    ): Rectangle2D {
        // 5. Convert paragraph top-left to screen pixels
        val paragraphTopLeft = documentToScreenPixel(paragraphBounds.left, paragraphBounds.top)
        val paragraphBottom = documentToScreenPixel(paragraphBounds.left, paragraphBounds.bottom)

        // 6. Calculate run start X position (sum of previous run widths)
        var runStartX = paragraphTopLeft.x
        for (element in paragraph.runs) {
            if (element == latestRun) break
            runStartX += measureRunWidth(element)
        }

        // 7. Calculate cursor X position (character offset within run)
        if (BuildConfig.DEBUG) {
            logger.debug("CursorDebug", """
                ===== calculateCursorRect - Run 상태 확인 (measureTextWidth 호출 전) =====
                offset: $latestRunOffset
                run.text: '${latestRun.text}'
                run.text.isEmpty(): ${latestRun.text.isEmpty()}
                run.text.length: ${latestRun.text.length}
                runStartX: $runStartX
                ===== 다음: measureTextWidth 호출 =====
            """.trimIndent())
        }

        val textWidth = if (latestRunOffset > 0) {
            textMeasurement.measureTextWidth(latestRun.format, latestRun.text, 0, latestRunOffset)
        } else {
            0f
        }

        // [Step 4] textWidth 계산 로그
        if (BuildConfig.DEBUG) {
            logger.debug("CursorCalc", "[Step 4] textWidth - latestRunOffset=$latestRunOffset, textWidth=$textWidth")
        }

        // [Step 5] runStartX 계산 로그
        if (BuildConfig.DEBUG) {
            logger.debug("CursorCalc", "[Step 5] runStartX - value=$runStartX")
        }

        val cursorX = runStartX + textWidth

        // [Step 6] 최종 cursorX 로그
        if (BuildConfig.DEBUG) {
            logger.debug("CursorCalc", "[Step 6] Final - cursorX=$cursorX (runStartX=$runStartX + textWidth=$textWidth)")
            logger.debug("CursorDebug", """
                ===== calculateCursorRect 커서 X 계산 =====
                run.text: '${latestRun.text}'
                run.format.fontSize: ${latestRun.format.fontSize}
                offset: $latestRunOffset
                runStartX: $runStartX
                textMeasurement.measureTextWidth(0, $latestRunOffset) 반환값: $textWidth
                cursorX (최종): $cursorX
                ========================================
            """.trimIndent())
        }

        // 8. Cursor is a vertical line (left == right)
        val result = Rectangle2D(
            left = cursorX,
            top = paragraphTopLeft.y,
            right = cursorX, // Vertical line
            bottom = paragraphBottom.y
        )

        if (BuildConfig.DEBUG) {
            logger.debug("CursorDebug", """
                커서 Rect 계산 완료:
                - left: ${result.left}, top: ${result.top}
                - width: ${result.width}, height: ${result.height}
            """.trimIndent())
            println("[PositionCalculator]   → cursorRect=[${result.left}, ${result.top}, ${result.right}, ${result.bottom}], height=${result.height}")
        }

        return result
    }

    // ========================================================================
    // v1.1 Transform Support (DOCUNOTE-101 Stage 3)
    // ========================================================================

    /**
     * Screen 좌표를 Content 좌표로 변환 (Transform 적용)
     *
     * 줌/패닝 상태를 고려하여 화면 좌표를 콘텐츠 좌표로 변환합니다.
     *
     * @param screenX Screen Space X 좌표 (픽셀)
     * @param screenY Screen Space Y 좌표 (픽셀)
     * @param transformState 줌/패닝 Transform 상태
     * @return Content Space 좌표 (픽셀)
     */
    override fun screenToContentWithTransform(
        screenX: Float,
        screenY: Float,
        transformState: TransformState
    ): Point2D {
        val (contentX, contentY) = transformState.screenToContent(screenX, screenY)

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator] screenToContentWithTransform() - " +
                    "screen($screenX, $screenY) → content($contentX, $contentY) " +
                    "[scale=${transformState.scale}, offset=(${transformState.offsetX}, ${transformState.offsetY})]")
        }

        return Point2D(contentX, contentY)
    }

    /**
     * Content 좌표를 Screen 좌표로 변환 (Transform 적용)
     *
     * 줌/패닝 상태를 고려하여 콘텐츠 좌표를 화면 좌표로 변환합니다.
     *
     * @param contentX Content Space X 좌표 (픽셀)
     * @param contentY Content Space Y 좌표 (픽셀)
     * @param transformState 줌/패닝 Transform 상태
     * @return Screen Space 좌표 (픽셀)
     */
    override fun contentToScreenWithTransform(
        contentX: Float,
        contentY: Float,
        transformState: TransformState
    ): Point2D {
        val (screenX, screenY) = transformState.contentToScreen(contentX, contentY)

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator] contentToScreenWithTransform() - " +
                    "content($contentX, $contentY) → screen($screenX, $screenY) " +
                    "[scale=${transformState.scale}, offset=(${transformState.offsetX}, ${transformState.offsetY})]")
        }

        return Point2D(screenX, screenY)
    }

    /**
     * 문서 EMU 좌표를 화면 픽셀 좌표로 변환 (Transform 적용)
     *
     * 변환 순서:
     * 1. EMU -> Content (픽셀) via CoordinateSystem.emuToPixel()
     * 2. Content -> Screen via TransformState.contentToScreen()
     *
     * @param emuX 문서 EMU X 좌표
     * @param emuY 문서 EMU Y 좌표
     * @param transformState 줌/패닝 Transform 상태
     * @return 화면 픽셀 좌표
     */
    @Throws(IllegalArgumentException::class)
    override fun documentToScreenPixelWithTransform(
        emuX: Int,
        emuY: Int,
        transformState: TransformState
    ): ScreenCoordinate {
        // Step 1: Validate input
        CoordinateValidator.requireValidEMU(emuX, "emuX")
        CoordinateValidator.requireValidEMU(emuY, "emuY")

        // Step 2: EMU -> Content (픽셀)
        val dpi = getDPI()
        val contentX = CoordinateSystem.emuToPixel(emuX, dpi)
        val contentY = CoordinateSystem.emuToPixel(emuY, dpi)

        // Step 3: Content -> Screen (Transform 적용)
        val (screenX, screenY) = transformState.contentToScreen(contentX, contentY)

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator] documentToScreenPixelWithTransform() - " +
                    "EMU($emuX, $emuY) → content($contentX, $contentY) → screen($screenX, $screenY) " +
                    "[dpi=$dpi, scale=${transformState.scale}, offset=(${transformState.offsetX}, ${transformState.offsetY})]")
        }

        return ScreenCoordinate(screenX, screenY)
    }

    /**
     * 화면 픽셀 좌표를 문서 EMU 좌표로 변환 (Transform 적용)
     *
     * 변환 순서:
     * 1. Screen -> Content via TransformState.screenToContent()
     * 2. Content (픽셀) -> EMU via CoordinateSystem.pixelToEMU()
     *
     * @param screenX 화면 픽셀 X 좌표 (Screen Space)
     * @param screenY 화면 픽셀 Y 좌표 (Screen Space)
     * @param transformState 줌/패닝 Transform 상태
     * @return 문서 EMU 좌표 + 소속 Section/Paragraph
     */
    override fun screenToDocumentEMUWithTransform(
        screenX: Float,
        screenY: Float,
        transformState: TransformState
    ): DocumentCoordinate {
        // Step 1: Screen -> Content (역Transform)
        val (contentX, contentY) = transformState.screenToContent(screenX, screenY)

        // Step 2: 하한 클램핑 (Content 좌표는 문서 전체 좌표계이므로 상한 제한 불가)
        val clampedContentX = contentX.coerceAtLeast(0f)
        val clampedContentY = contentY.coerceAtLeast(0f)

        // Step 3: Content (픽셀) -> EMU
        val dpi = getDPI()
        val emuX = CoordinateSystem.pixelToEMU(clampedContentX, dpi)
        val emuY = CoordinateSystem.pixelToEMU(clampedContentY, dpi)

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator] screenToDocumentEMUWithTransform() - " +
                    "screen($screenX, $screenY) → content($contentX, $contentY) → EMU($emuX, $emuY) " +
                    "[dpi=$dpi, scale=${transformState.scale}, offset=(${transformState.offsetX}, ${transformState.offsetY})]")
        }

        // Step 4: EMU 좌표로 Section/Paragraph 찾기
        val section = findSectionAt(emuY) ?: run {
            document.sections.firstOrNull() ?: createDefaultSection()
        }

        val paragraph = findParagraphAt(section, emuY) ?: run {
            section.paragraphs.firstOrNull() ?: createEmptyParagraph(section)
        }

        return DocumentCoordinate(
            section = section,
            paragraph = paragraph,
            x_EMU = emuX,
            y_EMU = emuY
        )
    }

    companion object {
        // ─────────────────────────────────────────────────────────────────────
        // 화면 크기 fallback SSoT (DOCUNOTE-146 Stage 8)
        //
        // PositionCalculatorImpl 의 [screenWidth] / [screenHeight] 는 UI Module 이
        // [setScreenSize] 로 실제 디바이스 화면 크기를 주입하기 전까지 사용되는
        // 안전 기본값이다. 본 const 는 그 fallback 의 SSoT 위치이며, 표준 태블릿
        // 가로 해상도 (2560 × 1600 px) 를 표현한다.
        //
        // **시각 영향**: fallback 값은 hit test / 좌표 변환의 클램핑 상한에만
        // 사용되며, 실제 좌표 변환 결과 (EMU ↔ pixel) 에 영향을 주지 않으므로
        // 본 값 변경 시 시각 회귀 없음. 단, hit test 클램핑 상한이 변경되어
        // 화면 외 좌표 처리 동작이 변할 수 있음.
        //
        // **하드코딩 금지**: `2560f` / `1600f` 직접 사용 금지. 본 const 참조.
        // ─────────────────────────────────────────────────────────────────────

        /**
         * Fallback 화면 너비 (px) — 일반적인 태블릿 가로 해상도 (2560 px).
         *
         * UI Module 이 [setScreenSize] 로 실제 값 주입하기 전까지 사용되는 안전 기본값.
         *
         * # 정책 (단일 변경점)
         *
         * - 표준 태블릿 fallback 해상도 변경 시 본 const 1 곳만 수정.
         * - **하드코딩 금지**: `2560f` 직접 사용 시 Code Review 차단.
         *
         * # 호출처
         *
         * - [PositionCalculatorImpl.screenWidth] init 값
         *
         * **단위**: px
         *
         * @see DEFAULT_SCREEN_HEIGHT_PX
         * @see setScreenSize
         */
        const val DEFAULT_SCREEN_WIDTH_PX: Float = 2560f

        /**
         * Fallback 화면 높이 (px) — 일반적인 태블릿 세로 해상도 (1600 px).
         *
         * UI Module 이 [setScreenSize] 로 실제 값 주입하기 전까지 사용되는 안전 기본값.
         *
         * # 정책 (단일 변경점)
         *
         * - 표준 태블릿 fallback 해상도 변경 시 본 const 1 곳만 수정.
         * - **하드코딩 금지**: `1600f` 직접 사용 시 Code Review 차단.
         *
         * # 호출처
         *
         * - [PositionCalculatorImpl.screenHeight] init 값
         *
         * **단위**: px
         *
         * @see DEFAULT_SCREEN_WIDTH_PX
         * @see setScreenSize
         */
        const val DEFAULT_SCREEN_HEIGHT_PX: Float = 1600f
    }
}
