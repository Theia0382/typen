package com.starpiece.docunote.presentation.rendering

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.util.Log
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.di.EditorDependencies
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.presentation.compose.selection.SelectionState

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
     * 커서 렌더링 (DOCUNOTE-74 Stage 8-4: EditorViewModel → EditorDependencies)
     *
     * Note: Phase 4에서 CursorLayer Composable이 렌더링을 담당하므로,
     * 이 메서드는 호환성 유지 목적으로만 존재하며 실제로는 호출되지 않습니다.
     *
     * @param canvas Android Canvas 객체
     * @param selectionState 현재 선택 상태
     * @param editorDependencies EditorDependencies (공유 의존성)
     * @param currentFormat 현재 텍스트 포맷 (빈 Paragraph일 때 사용)
     */
    fun render(
        canvas: Canvas,
        selectionState: SelectionState,
        editorDependencies: EditorDependencies,
        currentFormat: TextFormat
    ) {
        // Phase 4: Deprecated - CursorLayer Composable이 커서 렌더링을 담당합니다.
        // 이 메서드는 호환성 유지 목적으로만 존재합니다.
        Log.d(TAG, "render() is deprecated in Phase 4 - CursorLayer Composable handles cursor rendering")
    }

    // DOCUNOTE-74 Stage 8-4: 다음 메서드들은 Phase 4에서 더 이상 사용되지 않습니다.
    // CursorLayer Composable이 렌더링을 담당합니다.
    // 호환성을 위해 보존되었습니다.

    /**
     * CursorPosition → DocumentPosition 변환 (Deprecated - Phase 4)
     *
     * TextEditorEngine의 CursorPosition (Paragraph-level offset)을
     * DocumentPosition (Run-level offset)으로 변환합니다.
     *
     * @param cursorPos CursorPosition (from TextEditorEngine)
     * @return DocumentPosition
     */
    @Deprecated("Phase 4: CursorLayer Composable이 렌더링을 담당합니다", level = DeprecationLevel.HIDDEN)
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
     * 커서 화면 좌표 계산 (Deprecated - Phase 4)
     *
     * DocumentPosition으로부터 화면 픽셀 X, Y 좌표(baseline)를 계산합니다.
     * MainEditorView.getCursorScreenPosition() 로직을 재사용합니다.
     *
     * @param cursorPos 커서의 DocumentPosition
     * @param editorDependencies EditorDependencies (PositionCalculator, TextRenderer 접근용)
     * @return 화면 좌표 (baseline) 또는 null
     */
    @Deprecated("Phase 4: CursorLayer Composable이 렌더링을 담당합니다", level = DeprecationLevel.HIDDEN)
    private fun calculateCursorScreenPosition(
        cursorPos: com.starpiece.docunote.domain.layout.model.DocumentPosition,
        editorDependencies: EditorDependencies
    ): com.starpiece.docunote.domain.layout.model.ScreenCoordinate? {
        // Phase 4: 더 이상 사용되지 않음 - null 반환
        return null
    }

    /**
     * 커서 높이 계산 (Deprecated - Phase 4)
     *
     * TextRenderer를 사용하여 커서가 위치한 Run의 높이를 계산합니다.
     * 빈 Paragraph의 경우 currentFormat을 사용합니다.
     *
     * @param cursorPos 커서의 DocumentPosition
     * @param editorDependencies EditorDependencies (TextRenderer 접근용)
     * @param currentFormat 현재 텍스트 포맷 (빈 Paragraph일 때 사용)
     * @return 커서 높이 (픽셀)
     */
    @Deprecated("Phase 4: CursorLayer Composable이 렌더링을 담당합니다", level = DeprecationLevel.HIDDEN)
    private fun calculateCursorHeight(
        cursorPos: com.starpiece.docunote.domain.layout.model.DocumentPosition,
        editorDependencies: EditorDependencies,
        currentFormat: TextFormat
    ): Float {
        // Phase 4: 더 이상 사용되지 않음 - 기본값 반환
        return 20f
    }

    /**
     * 커서 상단 Y 좌표 계산 (Deprecated - Phase 4)
     *
     * Baseline Y 좌표에서 ascent를 더하여 커서 상단 위치를 계산합니다.
     *
     * @param cursorPos 커서의 DocumentPosition
     * @param editorDependencies EditorDependencies (TextRenderer 접근용)
     * @param currentFormat 현재 텍스트 포맷 (빈 Paragraph일 때 사용)
     * @param baselineY Baseline Y 좌표
     * @return 커서 상단 Y 좌표 (픽셀)
     */
    @Deprecated("Phase 4: CursorLayer Composable이 렌더링을 담당합니다", level = DeprecationLevel.HIDDEN)
    private fun calculateCursorTopY(
        cursorPos: com.starpiece.docunote.domain.layout.model.DocumentPosition,
        editorDependencies: EditorDependencies,
        currentFormat: TextFormat,
        baselineY: Float
    ): Float {
        // Phase 4: 더 이상 사용되지 않음 - baseline 반환
        return baselineY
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
