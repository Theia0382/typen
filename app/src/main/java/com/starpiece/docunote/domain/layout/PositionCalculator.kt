package com.starpiece.docunote.domain.layout

import android.graphics.Paint
import android.graphics.Typeface
import android.util.Log
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.layout.LayoutConstants
import com.starpiece.docunote.domain.layout.model.*

/**
 * 좌표 변환 및 위치 매핑 담당 인터페이스
 *
 * 화면 픽셀 좌표와 문서 EMU 좌표 간 변환을 수행하고,
 * 화면 터치 위치를 문서 구조(Section, Paragraph, Run)로 매핑합니다.
 *
 * MVP Phase 1 간소화:
 * - 기본 좌표 변환 (EMU ↔ Pixel)
 * - Paragraph 레벨 hit test만 지원
 * - 줌 레벨 고정 (1.0)
 * - 단순 순차 탐색
 *
 * Phase 2+ 확장:
 * - Run 레벨 정밀 hit test
 * - DrawingElement, ImageElement hit test
 * - 줌/패닝 지원
 * - 공간 인덱싱 최적화
 *
 * 좌표 공간 정의 (Phase 2 명확화):
 * - Screen Space: 디바이스 화면 좌표 (원점 = 화면 왼쪽 상단)
 * - Content Space: 문서 콘텐츠 좌표 (원점 = 문서 첫 페이지 왼쪽 상단)
 * - Document EMU: .docx 표준 좌표 (원점 = 문서 시작점)
 *
 * 사용 예:
 * ```kotlin
 * val calculator = PositionCalculatorImpl(document, screenDensity)
 *
 * // Viewport 설정 (MainEditorView에서 호출)
 * calculator.setViewportState(headerHeightPx = 96f, scrollY = 0f)
 *
 * // 사용자 터치 처리 (Screen Space 좌표 그대로 전달)
 * val position = calculator.hitTest(touchX, touchY)
 * textEditor.setCursor(position.paragraph, position.run, position.offset)
 *
 * // 손글씨 입력 처리 (Screen Space 좌표 그대로 전달)
 * val coord = calculator.screenToDocumentEMU(touchX, touchY)
 * handwritingEngine.addStrokePoint(coord.x_EMU, coord.y_EMU)
 * ```
 */
interface PositionCalculator {

    /**
     * Viewport Transform 상태 설정
     *
     * MainEditorView에서 onDraw() 또는 onSizeChanged() 시 호출하여
     * 현재 뷰포트의 스크롤 및 헤더 오프셋 정보를 제공합니다.
     *
     * 이 정보는 Screen Space → Content Space 변환에 사용됩니다.
     *
     * @param headerHeightPx 헤더 영역 높이 (픽셀)
     * @param scrollY 수직 스크롤 위치 (픽셀)
     */
    fun setViewportState(headerHeightPx: Float, scrollY: Float)

    /**
     * 화면 픽셀 좌표를 문서 EMU 좌표로 변환
     *
     * 손글씨/도형 입력 시 터치 좌표를 문서 좌표로 변환하는 데 사용됩니다.
     *
     * Phase 2 개선:
     * - Screen Space → Content Space → Document EMU 변환을 내부에서 처리
     * - setViewportState()로 제공된 viewport 정보를 사용
     *
     * @param screenX 화면 픽셀 X 좌표 (Screen Space)
     * @param screenY 화면 픽셀 Y 좌표 (Screen Space)
     * @return 문서 EMU 좌표 + 소속 Section/Paragraph
     *
     * MVP 간소화:
     * - zoomLevel = 1.0 (고정)
     * - Section 단순 순차 탐색
     * - 화면 범위 클램핑 (화면 밖 좌표를 경계로 보정)
     *
     * Phase 2+: 줌 레벨 지원, 이진 탐색
     */
    fun screenToDocumentEMU(screenX: Float, screenY: Float): DocumentCoordinate

    /**
     * 문서 EMU 좌표를 화면 픽셀 좌표로 변환
     *
     * 렌더링 시 문서 요소의 화면 위치 계산에 사용됩니다.
     *
     * @param emuX 문서 EMU X 좌표
     * @param emuY 문서 EMU Y 좌표
     * @return 화면 픽셀 좌표
     *
     * MVP 간소화:
     * - 단순 공식 적용 (DPI 고려만)
     * - 캐싱 없음
     *
     * Phase 2+: 결과 캐싱, 줌 레벨 지원
     */
    fun documentToScreenPixel(emuX: Int, emuY: Int): ScreenCoordinate

    /**
     * 화면 터치 좌표로 문서 위치 찾기 (Hit Test)
     *
     * 텍스트 입력 시 커서 위치 설정에 사용됩니다.
     *
     * @param screenX 화면 픽셀 X 좌표
     * @param screenY 화면 픽셀 Y 좌표
     * @return 문서 위치 (Section, Paragraph, Run, offset)
     *
     * MVP 간소화:
     * - Paragraph 레벨까지만 정확
     * - Run/offset은 Paragraph 시작점으로 근사 (항상 0)
     * - DrawingElement는 무시
     *
     * Phase 2+:
     * - Run 레벨 정밀도
     * - 문자 단위 정확한 offset 계산
     * - DrawingElement, ImageElement 지원
     */
    fun hitTest(screenX: Float, screenY: Float): DocumentPosition
}

/**
 * PositionCalculator 기본 구현 (MVP Phase 1, Phase 2 Viewport 지원)
 *
 * 화면과 문서 좌표 간 변환 및 hit test를 수행합니다.
 *
 * Phase 2 개선:
 * - Viewport Transform 정보 관리 (헤더 높이, 스크롤 위치)
 * - Screen Space → Content Space 자동 변환
 * - 모든 InputHandler가 동일한 좌표 공간 사용 가능
 *
 * @property document 대상 문서
 * @property screenDensity 디바이스 화면 DPI (예: 320.0)
 *
 * MVP 간소화:
 * - 줌 레벨 1.0 고정
 * - 단순 순차 탐색
 * - Paragraph 레벨 hit test만 지원
 * - LayoutEngine 의존성 제거 (간소화를 위해 직접 계산)
 */
class PositionCalculatorImpl(
    private val document: Document,
    val screenDensity: Float
) : PositionCalculator {

    // MVP: 줌 레벨 고정 (Phase 3에서 가변으로)
    private val zoomLevel: Float = 1.0f

    // 화면 크기 (클램핑용)
    // MVP: 고정값 사용, Phase 2에서 동적으로 변경
    private var screenWidth: Float = 2560f  // 일반적인 태블릿 가로 해상도
    private var screenHeight: Float = 1600f // 일반적인 태블릿 세로 해상도

    // Viewport Transform 정보 (Phase 2)
    private var headerHeightPx: Float = 0f
    private var scrollY: Float = 0f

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
     * @return 화면 DPI (screenDensity × 160)
     */
    fun getDPI(): Float {
        return screenDensity * 160f
    }

    override fun setViewportState(headerHeightPx: Float, scrollY: Float) {
        this.headerHeightPx = headerHeightPx
        this.scrollY = scrollY
        Log.d("PositionCalculator", "setViewportState() - headerHeightPx=$headerHeightPx, scrollY=$scrollY")
    }

    /**
     * Screen Space → Content Space 변환
     *
     * 화면 좌표를 문서 콘텐츠 좌표로 변환합니다.
     * setViewportState()로 설정된 viewport 정보를 사용합니다.
     *
     * 변환 공식:
     * - contentX = screenX (수평 스크롤 없음)
     * - contentY = screenY + scrollY - headerHeightPx
     *
     * @param screenX Screen Space X 좌표 (픽셀)
     * @param screenY Screen Space Y 좌표 (픽셀)
     * @return Content Space 좌표 (픽셀)
     */
    private fun screenToContentCoordinates(screenX: Float, screenY: Float): Pair<Float, Float> {
        val contentX = screenX
        val contentY = screenY + scrollY - headerHeightPx

        Log.d("PositionCalculator", "screenToContentCoordinates() - screen($screenX, $screenY) → content($contentX, $contentY) [scrollY=$scrollY, header=$headerHeightPx]")

        return Pair(contentX, contentY)
    }

    override fun screenToDocumentEMU(screenX: Float, screenY: Float): DocumentCoordinate {
        // 1. Screen Space → Content Space 변환 (Phase 2 개선)
        val (contentX, contentY) = screenToContentCoordinates(screenX, screenY)

        // 2. 화면 범위 클램핑 (화면 밖 좌표 보정)
        val clampedX = contentX.coerceIn(0f, screenWidth)
        val clampedY = contentY.coerceIn(0f, screenHeight)

        // 3. 픽셀 → EMU 변환 (DPI 사용)
        val dpi = getDPI() // screenDensity × 160
        val emuX = CoordinateSystem.pixelToEMU(clampedX, dpi)
        val emuY = CoordinateSystem.pixelToEMU(clampedY, dpi)

        Log.d("PositionCalculator", "screenToDocumentEMU() - screen($screenX, $screenY) → content($contentX, $contentY) → EMU($emuX, $emuY) [dpi=$dpi]")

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

    override fun documentToScreenPixel(emuX: Int, emuY: Int): ScreenCoordinate {
        // EMU → 픽셀 변환 (줌 레벨 적용)
        val dpi = getDPI() // screenDensity × 160
        val pixelX = CoordinateSystem.emuToPixel(emuX, dpi) * zoomLevel
        val pixelY = CoordinateSystem.emuToPixel(emuY, dpi) * zoomLevel

        return ScreenCoordinate(pixelX, pixelY)
    }

    override fun hitTest(screenX: Float, screenY: Float): DocumentPosition {
        Log.d("PositionCalculator", "hitTest() - screenX=$screenX, screenY=$screenY")

        // 1. 화면 좌표 → 문서 좌표 변환
        val coord = screenToDocumentEMU(screenX, screenY)

        // Paragraph 인덱스 찾기 (디버깅용)
        val paragraphIndex = coord.section.paragraphs.indexOf(coord.paragraph)
        Log.d("PositionCalculator", "hitTest() - Found paragraph at index=$paragraphIndex, text='${coord.paragraph.runs.filterIsInstance<Run>().firstOrNull()?.text}'")

        // 2. Paragraph 내에서 Run 찾기
        val (targetRun, runStartX) = findRunAt(coord.paragraph, screenX) ?: run {
            // Run을 찾지 못한 경우: Paragraph 시작점
            Log.d("PositionCalculator", "hitTest() - No run found, using paragraph start")
            return DocumentPosition(
                section = coord.section,
                paragraph = coord.paragraph,
                run = coord.paragraph.runs.firstOrNull() as? Run,
                offset = 0
            )
        }

        // 3. Run 내에서 정확한 문자 offset 계산
        val offset = getOffsetInRun(targetRun, screenX, runStartX)

        Log.d("PositionCalculator", "hitTest() - Final result: paragraphIndex=$paragraphIndex, run='${targetRun.text}', offset=$offset")

        return DocumentPosition(
            section = coord.section,
            paragraph = coord.paragraph,
            run = targetRun,
            offset = offset
        )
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
     * MVP: 순차 탐색
     *
     * @param section 대상 Section
     * @param globalEmuY 문서 전체 기준 Y 좌표 (EMU)
     * @return 해당 Paragraph 또는 null
     */
    private fun findParagraphAt(section: Section, globalEmuY: Int): Paragraph? {
        val sectionStartY = getSectionStartY(section)

        Log.d("PositionCalculator", "findParagraphAt() - globalEmuY=$globalEmuY, sectionStartY=$sectionStartY")

        // Section에 Paragraph가 없는 경우
        if (section.paragraphs.isEmpty()) {
            Log.d("PositionCalculator", "  → Section is empty, returning null")
            return null
        }

        // LayoutEngine에서 계산된 bounds와 동일한 좌표계 사용
        // globalY 기준으로 비교 (sectionStartY 고려)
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
            Log.d("PositionCalculator", "  Paragraph[$index] text='$firstRunText', top=$paragraphTop EMU, bottom=$paragraphBottom EMU, height=$paragraphHeight EMU, offset=$topOffset EMU")

            // 첫 번째 Paragraph인 경우, Y 좌표가 top보다 작으면 첫 줄 위를 터치한 것으로 간주
            if (index == 0 && globalEmuY < paragraphTop) {
                Log.d("PositionCalculator", "  → Y coordinate above first paragraph, returning first paragraph")
                return paragraph
            }

            // globalEmuY와 비교 (relativeY 아님 - 이미 글로벌 좌표)
            if (globalEmuY >= paragraphTop && globalEmuY < paragraphBottom) {
                Log.d("PositionCalculator", "  → Found! Paragraph[$index] (globalEmuY=$globalEmuY)")
                return paragraph
            }

            currentY += paragraphHeight + topOffset
        }

        // 모든 Paragraph를 벗어난 경우: 마지막 Paragraph 반환
        // (문서 끝 아래를 터치한 경우, 마지막 줄 끝에 커서를 위치시키기 위함)
        Log.d("PositionCalculator", "  → Y coordinate beyond all paragraphs, returning last paragraph")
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
     * @param section 대상 Section
     * @return 높이 (EMU)
     */
    private fun calculateSectionHeight(section: Section): Int {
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
     * Paragraph 내에서 화면 X 좌표로 Run 찾기
     *
     * Paragraph의 모든 Run을 순회하며 화면 X 좌표에 해당하는 Run을 찾습니다.
     * 각 Run의 시작 X 좌표도 함께 반환하여 offset 계산에 사용합니다.
     *
     * @param paragraph 대상 Paragraph
     * @param screenX 화면 X 좌표 (픽셀)
     * @return (타겟 Run, Run 시작 X 좌표) 또는 null (Run을 찾지 못한 경우)
     */
    private fun findRunAt(paragraph: Paragraph, screenX: Float): Pair<Run, Float>? {
        // Paragraph의 경계 영역 가져오기 (LayoutEngine 없이 직접 계산)
        val paragraphBounds = getParagraphBoundsDirectly(paragraph)
        if (paragraphBounds.isEmpty()) {
            Log.w("PositionCalculator", "findRunAt: Paragraph bounds empty")
            return null
        }

        // Paragraph 시작 X 좌표 (픽셀)
        val dpi = getDPI()
        val paragraphStartX = CoordinateSystem.emuToPixel(paragraphBounds.left, dpi)

        // 각 Run의 시작 X 좌표 누적
        var currentX = paragraphStartX

        for (element in paragraph.runs) {
            // Run만 처리 (DrawingElement 무시)
            if (element !is Run) continue

            val run = element as Run

            // Run의 텍스트 폭 측정 (픽셀)
            val runWidth = measureRunWidth(run)

            Log.d("PositionCalculator", "findRunAt: run='${run.text}', currentX=$currentX, runWidth=$runWidth, screenX=$screenX")

            // 클릭 위치가 이 Run 범위 내에 있는지 확인
            if (screenX >= currentX && screenX <= currentX + runWidth) {
                return Pair(run, currentX)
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
            return Pair(lastRun, lastRunStartX)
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

        // Paint 객체 생성 (Run의 서식 적용)
        val paint = createPaintForRun(run)

        // 클릭 위치의 Run 내 상대 X 좌표
        val relativeX = screenX - runStartX

        Log.d("PositionCalculator", "getOffsetInRun: text='${run.text}', relativeX=$relativeX")

        // 텍스트 시작 전
        if (relativeX < 0) {
            return 0
        }

        // 각 문자의 누적 폭을 계산하며 offset 찾기
        var accumulatedWidth = 0f
        for (i in 0 until run.text.length) {
            val charWidth = paint.measureText(run.text, i, i + 1)

            Log.d("PositionCalculator", "  char[$i]='${run.text[i]}', accumulatedWidth=$accumulatedWidth, charWidth=$charWidth")

            // 클릭 위치가 이 문자의 중간보다 왼쪽이면 현재 offset
            if (relativeX < accumulatedWidth + charWidth / 2) {
                Log.d("PositionCalculator", "  → offset=$i")
                return i
            }

            accumulatedWidth += charWidth
        }

        // 텍스트 끝 이후
        Log.d("PositionCalculator", "  → offset=${run.text.length} (end)")
        return run.text.length
    }

    /**
     * Paragraph의 경계 영역 직접 계산
     *
     * LayoutEngine을 사용하지 않고 Paragraph의 위치를 직접 계산합니다.
     * (LayoutEngine이 의존성으로 없으므로 직접 계산)
     *
     * 주의: LayoutEngineImpl과 동일한 로직을 사용하여 일관성 유지
     * - 첫 Paragraph에 추가 오프셋 적용 (헤더 아래 공간 확보)
     *
     * @param paragraph 대상 Paragraph
     * @return Paragraph 경계 영역 (EMU)
     */
    private fun getParagraphBoundsDirectly(paragraph: Paragraph): RectEMU {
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

        val paint = createPaintForRun(run)
        return paint.measureText(run.text)
    }

    /**
     * Run의 서식을 적용한 Paint 객체 생성
     *
     * Run의 TextFormat을 Android Paint 객체로 변환합니다.
     * TextRenderer의 createPaint()와 동일한 로직을 사용합니다.
     *
     * @param run 대상 Run
     * @return 서식이 적용된 Paint 객체
     */
    private fun createPaintForRun(run: Run): Paint {
        val format = run.format
        return Paint().apply {
            // 스타일 플래그 계산
            val style = when {
                format.bold && format.italic -> Typeface.BOLD_ITALIC
                format.bold -> Typeface.BOLD
                format.italic -> Typeface.ITALIC
                else -> Typeface.NORMAL
            }

            // 폰트 패밀리 및 스타일 설정
            typeface = Typeface.create(
                format.fontFamily.toAndroidFontFamily(),
                style
            )

            // 폰트 크기 설정
            // format.fontSize는 Half-points 단위 (22 = 11pt)
            val fontSizeInPoints = format.fontSize / 2.0f
            val dpi = getDPI()
            // 포인트 → 픽셀 변환: points × (DPI / POINTS_PER_INCH)
            textSize = fontSizeInPoints * (dpi / CoordinateSystem.POINTS_PER_INCH)

            // 안티앨리어싱 활성화
            isAntiAlias = true
        }
    }
}
