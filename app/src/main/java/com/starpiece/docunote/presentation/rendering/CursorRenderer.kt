package com.starpiece.docunote.presentation.rendering

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.util.Log
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.presentation.ui.EditorViewModel
import com.starpiece.docunote.ui.selection.SelectionState

/**
 * 커서 렌더러 (DOCUNOTE-63 Stage 4: SSoT 재설계)
 *
 * 책임:
 * - 텍스트 커서 수직 라인 렌더링
 * - TextEditorEngine을 SSoT로 사용한 커서 위치 조회
 * - SelectionState 기반 커서 표시/숨김 제어
 * - 깜박임 애니메이션 관리
 * - 커서 가시성 상태 관리
 *
 * SSoT 재설계 (Stage 4):
 * - TextEditorEngine.getCursorPosition()에서 커서 위치 직접 조회
 * - SelectionState.None일 때만 커서 표시
 * - SelectionState.Range일 때 커서 숨김
 * - Collapsed 상태 제거 완료
 *
 * MVP Phase 1 간소화:
 * - 단순 수직 라인 커서
 * - 기본 깜박임 (500ms 주기)
 * - 고정된 색상 (검은색) 및 두께 (2px)
 *
 * Phase 2+ 추가:
 * - 커서 스타일 (블록, 밑줄, 세로선)
 * - 커서 색상 설정 가능
 * - 커서 두께 조정
 * - 부드러운 애니메이션 효과
 *
 * 사용 예 (Stage 4):
 * ```kotlin
 * val cursorRenderer = CursorRenderer()
 * cursorRenderer.startBlink()
 * // 렌더링 루프에서
 * cursorRenderer.render(
 *     canvas = canvas,
 *     selectionState = viewState.selectionState,
 *     viewModel = editorViewModel
 * )
 * ```
 *
 * @see TextRenderer
 * @see RenderingPipeline
 */
class CursorRenderer {

    companion object {
        private const val TAG = "CursorRenderer"
    }

    // 깜박임 애니메이터
    private var blinkAnimator: ValueAnimator? = null

    // 커서 가시성 (깜박임 상태)
    @Volatile
    private var cursorVisible: Boolean = true

    // 커서 색상 (MVP: 고정값, Phase 2: 설정 가능)
    private val cursorColor: Int = 0xFF000000.toInt()  // 검은색

    // 커서 두께 (픽셀)
    private val cursorStrokeWidth: Float = 2f

    // 깜박임 주기 (밀리초)
    private val blinkPeriodMs: Long = 500L

    /**
     * 커서 렌더링 (DOCUNOTE-63 Stage 4: SSoT 재설계)
     *
     * TextEditorEngine을 SSoT로 사용하여 커서 위치를 조회하고 렌더링합니다.
     * SelectionState에 따라 커서 표시 여부를 결정합니다.
     *
     * @param canvas Android Canvas 객체
     * @param selectionState 현재 선택 상태
     * @param viewModel EditorViewModel (커서 위치 계산을 위한 컨텍스트 제공)
     *
     * SSoT 재설계 로직:
     * - SelectionState.None: TextEditorEngine에서 커서 위치 조회 → 렌더링
     * - SelectionState.Range: 커서 숨김 (선택 영역만 표시)
     * - SelectionState.Hidden: 커서 숨김
     *
     * 깜박임 상태 확인:
     * - cursorVisible이 false인 경우 렌더링하지 않음
     *
     * MVP 간소화:
     * - 단순 수직 라인 (drawLine)
     * - 깜박임 OFF 상태에서는 렌더링하지 않음
     *
     * Phase 2+ 개선:
     * - 블록 커서 (drawRect)
     * - 밑줄 커서 (하단 라인)
     * - 커서 애니메이션 효과 (페이드 인/아웃)
     */
    fun render(
        canvas: Canvas,
        selectionState: SelectionState,
        viewModel: EditorViewModel
    ) {
        // 깜박임 OFF 상태에서는 렌더링하지 않음
        if (!cursorVisible) {
            return
        }

        // SelectionState 기반 커서 표시 여부 결정 (SSoT)
        when (selectionState) {
            is SelectionState.None -> {
                // ✅ TextEditorEngine에서 커서 위치 가져오기 (SSoT)
                val cursorPosition = viewModel.textEditorEngine.getCursorPosition()

                if (cursorPosition == null) {
                    Log.w(TAG, "render: Cursor position is null, skipping cursor rendering")
                    return
                }

                // CursorPosition → DocumentPosition 변환
                // CursorPosition은 Paragraph-level offset만 가짐
                // DocumentPosition은 Run-level offset 필요
                val documentPosition = convertToDocumentPosition(cursorPosition)

                // 화면 좌표 계산 (MainEditorView의 getCursorScreenPosition() 로직 재사용)
                val screenPosition = calculateCursorScreenPosition(documentPosition, viewModel)

                if (screenPosition == null) {
                    Log.w(TAG, "render: Failed to calculate screen position, skipping cursor rendering")
                    return
                }

                // 커서 높이 계산
                val cursorHeight = calculateCursorHeight(documentPosition, viewModel)

                // 커서 Y 좌표 계산 (baseline + ascent)
                val cursorTopY = calculateCursorTopY(documentPosition, viewModel, screenPosition.y)

                // 커서 Paint 생성
                val paint = createCursorPaint()

                // 수직 라인 그리기
                canvas.drawLine(
                    screenPosition.x,
                    cursorTopY,
                    screenPosition.x,
                    cursorTopY + cursorHeight,
                    paint
                )

                Log.d(TAG, "Cursor rendered at x=${screenPosition.x}, topY=$cursorTopY, height=$cursorHeight (SSoT from TextEditorEngine)")
            }
            is SelectionState.Range -> {
                // Range 선택 중에는 커서 숨김
                // 선택 영역 하이라이트만 표시
                Log.d(TAG, "render: Range selection active, cursor hidden")
            }
            is SelectionState.Hidden -> {
                // Hidden 상태에서도 커서 숨김
                Log.d(TAG, "render: Hidden state, cursor hidden")
            }
        }
    }

    /**
     * CursorPosition → DocumentPosition 변환
     *
     * TextEditorEngine의 CursorPosition (Paragraph-level offset)을
     * DocumentPosition (Run-level offset)으로 변환합니다.
     *
     * @param cursorPos CursorPosition (from TextEditorEngine)
     * @return DocumentPosition
     */
    private fun convertToDocumentPosition(
        cursorPos: com.starpiece.docunote.domain.editor.model.CursorPosition
    ): com.starpiece.docunote.domain.layout.model.DocumentPosition {
        val paragraph = cursorPos.paragraph
        val paragraphOffset = cursorPos.offset

        // Paragraph offset → Run-level offset 변환
        var accumulatedLength = 0
        var targetRun: Run? = null
        var runLocalOffset = 0

        for (run in paragraph.runs) {
            if (run !is Run) continue  // TextRun만 처리

            val runLength = run.text.length

            if (paragraphOffset <= accumulatedLength + runLength) {
                // 커서가 이 Run 내에 있음
                targetRun = run
                runLocalOffset = paragraphOffset - accumulatedLength
                break
            }

            accumulatedLength += runLength
        }

        // Run을 찾지 못한 경우 (빈 Paragraph 또는 끝점)
        if (targetRun == null) {
            targetRun = paragraph.runs.filterIsInstance<Run>().lastOrNull()
            runLocalOffset = targetRun?.text?.length ?: 0
        }

        return com.starpiece.docunote.domain.layout.model.DocumentPosition(
            section = cursorPos.section,
            paragraph = paragraph,
            run = targetRun,
            offset = runLocalOffset
        )
    }

    /**
     * 커서 화면 좌표 계산
     *
     * DocumentPosition으로부터 화면 픽셀 X, Y 좌표(baseline)를 계산합니다.
     * MainEditorView.getCursorScreenPosition() 로직을 재사용합니다.
     *
     * @param cursorPos 커서의 DocumentPosition
     * @param viewModel EditorViewModel (PositionCalculator, TextRenderer 접근용)
     * @return 화면 좌표 (baseline) 또는 null
     */
    private fun calculateCursorScreenPosition(
        cursorPos: com.starpiece.docunote.domain.layout.model.DocumentPosition,
        viewModel: EditorViewModel
    ): com.starpiece.docunote.domain.layout.model.ScreenCoordinate? {
        // Paragraph bounds 조회 (EMU 좌표)
        val paragraphBounds = viewModel.getParagraphBounds(cursorPos.paragraph)
        if (paragraphBounds.isEmpty()) {
            Log.w(TAG, "calculateCursorScreenPosition: paragraph bounds is empty")
            return null
        }

        // Paragraph 시작 위치 (EMU → 픽셀)
        val dpi = (viewModel.positionCalculator as? com.starpiece.docunote.domain.layout.PositionCalculatorImpl)?.getDPI()
            ?: 160f  // Fallback DPI
        val paragraphStartX = CoordinateSystem.emuToPixel(paragraphBounds.left, dpi)

        // Baseline Y 좌표 계산 (캐시 활용)
        val finalBaselineY = viewModel.getBaselineY(cursorPos.paragraph) ?: run {
            Log.w(TAG, "calculateCursorScreenPosition: baseline not found in cache, calculating")
            viewModel.calculateBaselineY(cursorPos.paragraph)
        }

        // 커서 이전 Run들의 폭 누적 계산
        var accumulatedWidth = 0f
        val targetRun = cursorPos.run

        // RenderingPipeline에서 TextRenderer 가져오기
        // (EditorViewModel은 presentation layer이므로 renderingPipeline 참조 가능)
        val renderingPipeline = viewModel.renderingPipeline
        if (renderingPipeline == null) {
            Log.w(TAG, "calculateCursorScreenPosition: renderingPipeline not available")
            return null
        }
        val textRenderer = renderingPipeline.textRenderer

        for (run in cursorPos.paragraph.runs) {
            if (run === targetRun) {
                // 커서가 이 Run 내부에 있음 → offset까지만 계산
                if (run is Run && cursorPos.offset > 0 && cursorPos.offset <= run.text.length) {
                    val textBeforeCursor = run.text.substring(0, cursorPos.offset)
                    val textWidth = textRenderer.measureWidthPixel(run, textBeforeCursor)
                    accumulatedWidth += textWidth
                }
                break
            } else {
                // 커서 이전 Run → 전체 폭 누적
                if (run is Run) {
                    val runWidth = textRenderer.measureWidthPixel(run, run.text)
                    accumulatedWidth += runWidth
                }
            }
        }

        val finalX = paragraphStartX + accumulatedWidth

        return com.starpiece.docunote.domain.layout.model.ScreenCoordinate(
            x = finalX,
            y = finalBaselineY
        )
    }

    /**
     * 커서 높이 계산
     *
     * TextRenderer를 사용하여 커서가 위치한 Run의 높이를 계산합니다.
     * 빈 Paragraph의 경우 currentFormat을 사용합니다.
     *
     * @param cursorPos 커서의 DocumentPosition
     * @param viewModel EditorViewModel (TextRenderer 접근용)
     * @return 커서 높이 (픽셀)
     */
    private fun calculateCursorHeight(
        cursorPos: com.starpiece.docunote.domain.layout.model.DocumentPosition,
        viewModel: EditorViewModel
    ): Float {
        val renderingPipeline = viewModel.renderingPipeline
        if (renderingPipeline == null) {
            Log.w(TAG, "calculateCursorHeight: renderingPipeline not available, using default 20px")
            return 20f  // Fallback
        }
        val textRenderer = renderingPipeline.textRenderer

        val targetRun = cursorPos.run

        return if (targetRun != null && targetRun is Run && targetRun.text.isNotEmpty()) {
            textRenderer.measureHeightPixel(targetRun)
        } else {
            // 빈 Paragraph: currentFormat 사용
            textRenderer.measureHeightPixel(viewModel.viewState.value.currentFormat)
        }
    }

    /**
     * 커서 상단 Y 좌표 계산
     *
     * Baseline Y 좌표에서 ascent를 더하여 커서 상단 위치를 계산합니다.
     *
     * @param cursorPos 커서의 DocumentPosition
     * @param viewModel EditorViewModel (TextRenderer 접근용)
     * @param baselineY Baseline Y 좌표
     * @return 커서 상단 Y 좌표 (픽셀)
     */
    private fun calculateCursorTopY(
        cursorPos: com.starpiece.docunote.domain.layout.model.DocumentPosition,
        viewModel: EditorViewModel,
        baselineY: Float
    ): Float {
        val renderingPipeline = viewModel.renderingPipeline
        if (renderingPipeline == null) {
            Log.w(TAG, "calculateCursorTopY: renderingPipeline not available, using baseline")
            return baselineY
        }
        val textRenderer = renderingPipeline.textRenderer

        val targetRun = cursorPos.run

        val ascent = if (targetRun != null && targetRun is Run && targetRun.text.isNotEmpty()) {
            textRenderer.measureAscentPixel(targetRun)
        } else {
            // 빈 Paragraph: currentFormat 사용
            textRenderer.measureAscentPixel(viewModel.viewState.value.currentFormat)
        }

        return baselineY + ascent
    }

    /**
     * 깜박임 시작
     *
     * 500ms 주기로 cursorVisible을 토글하는 애니메이터를 시작합니다.
     * 이미 실행 중인 애니메이터가 있으면 먼저 정리합니다.
     *
     * MVP 간소화:
     * - ValueAnimator를 사용한 단순 토글
     * - 고정 주기 (500ms)
     *
     * Phase 2+ 개선:
     * - 부드러운 페이드 애니메이션
     * - 설정 가능한 깜박임 주기
     * - 타이핑 중 깜박임 중단 (UX 개선)
     *
     * 주의:
     * - 이 메서드는 UI Thread에서 호출되어야 합니다.
     * - 실제로는 RenderingEngine에서 invalidate 요청이 필요합니다.
     */
    fun startBlink() {
        // 기존 애니메이터 정리
        stopBlink()

        // ValueAnimator 생성 (0 → 1 반복)
        blinkAnimator = ValueAnimator.ofInt(0, 1).apply {
            duration = blinkPeriodMs  // 500ms 주기
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART

            addUpdateListener {
                // 깜박임 토글
                cursorVisible = !cursorVisible

                // MVP: 실제로는 RenderingEngine에 invalidate 요청 필요
                // Phase 2: onCursorBlinkListener?.onBlink()
            }

            start()
        }
    }

    /**
     * 깜박임 중지
     *
     * 실행 중인 애니메이터를 중지하고 정리합니다.
     * 커서는 visible 상태로 리셋됩니다.
     *
     * 용도:
     * - 포커스 상실 시
     * - 문서 닫기 시
     * - 텍스트 선택 중 (커서 숨김)
     */
    fun stopBlink() {
        blinkAnimator?.cancel()
        blinkAnimator = null
        cursorVisible = true  // 중지 후 visible 상태로 리셋
    }

    /**
     * 커서 즉시 표시
     *
     * 깜박임 상태를 무시하고 커서를 즉시 visible 상태로 만듭니다.
     * 텍스트 입력 시 사용자에게 즉각적인 피드백을 제공합니다.
     *
     * 용도:
     * - 키 입력 시
     * - 커서 이동 시
     */
    fun showImmediately() {
        cursorVisible = true
    }

    /**
     * 커서 즉시 숨김
     *
     * 깜박임 상태를 무시하고 커서를 즉시 invisible 상태로 만듭니다.
     *
     * 용도:
     * - 텍스트 선택 중
     * - 포커스 상실 시
     */
    fun hide() {
        cursorVisible = false
    }

    /**
     * 현재 가시성 상태 반환
     *
     * @return true if cursor is visible, false otherwise
     */
    fun isVisible(): Boolean = cursorVisible

    /**
     * 커서 Paint 생성
     *
     * 커서 렌더링에 사용할 Paint 객체를 생성합니다.
     *
     * MVP 고정 속성:
     * - 색상: 검은색 (0xFF000000)
     * - 두께: 2픽셀
     * - 스타일: STROKE (라인)
     *
     * Phase 2 설정 가능:
     * - color: 사용자 설정
     * - strokeWidth: 사용자 설정
     * - style: FILL (블록 커서)
     */
    private fun createCursorPaint(): Paint {
        return Paint().apply {
            color = cursorColor
            strokeWidth = cursorStrokeWidth
            style = Paint.Style.STROKE  // 라인 스타일
            isAntiAlias = true  // 부드러운 라인
        }
    }

    /**
     * 리소스 정리
     *
     * 커서 렌더러 사용 종료 시 호출됩니다.
     * 애니메이터를 정리합니다.
     *
     * 용도:
     * - Activity/Fragment onDestroy
     * - ViewModel onCleared
     */
    fun cleanup() {
        stopBlink()
    }
}

/**
 * 커서 깜박임 리스너 (Phase 2+)
 *
 * 커서 깜박임 상태 변경 시 알림을 받습니다.
 * RenderingEngine에서 자동 invalidate를 구현할 때 사용합니다.
 */
interface CursorBlinkListener {
    /**
     * 커서 깜박임 상태 변경 시 호출
     *
     * @param visible 현재 커서 가시성
     */
    fun onCursorBlink(visible: Boolean)
}
