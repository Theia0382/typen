package com.starpiece.docunote.presentation.ui.input

import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.ui.EditorViewModel

/**
 * 손글씨 입력 핸들러 (Phase 3 완성)
 *
 * 스타일러스 터치 이벤트를 받아 벡터 스트로크로 변환합니다.
 *
 * 책임:
 * - 터치 이벤트 처리 (DOWN, MOVE, UP, CANCEL)
 * - 화면 좌표 → EMU 좌표 변환 (PositionCalculator 사용)
 * - StrokeEngine에 포인트 전달
 * - 현재 그리는 중인 스트로크 관리
 *
 * MVP Phase 3:
 * - ACTION_DOWN: 스트로크 시작
 * - ACTION_MOVE: 포인트 추가
 * - ACTION_UP: 스트로크 완료, Document에 추가
 * - ACTION_CANCEL: 스트로크 취소
 * - 필압 감지 (MotionEvent.getPressure())
 *
 * Phase 4+:
 * - 팜 리젝션 (손바닥 터치 무시)
 * - 멀티터치 제스처
 * - 지우개 기능
 *
 * 사용 예:
 * ```kotlin
 * val handler = HandwritingInputHandler(viewModel, strokeEngine, positionCalculator)
 * handler.activate()  // 손글씨 모드 진입
 * handler.onTouchEvent(motionEvent)  // 터치 이벤트 전달
 * ```
 *
 * @property viewModel 편집 ViewModel
 * @property strokeEngine 스트로크 엔진
 * @property positionCalculator 좌표 변환기
 */
class HandwritingInputHandler(
    private val viewModel: EditorViewModel,
    private val strokeEngine: StrokeEngine,
    private val positionCalculator: PositionCalculator
) : InputHandler {

    companion object {
        private const val TAG = "HandwritingInputHandler"
    }

    override val mode = InputMode.HandwritingInput

    /**
     * 현재 그리는 중인지 여부
     *
     * ACTION_DOWN ~ ACTION_UP/CANCEL 사이에 true
     */
    private var isDrawing = false

    /**
     * 터치 이벤트 처리
     *
     * MotionEvent를 받아서 스트로크로 변환합니다.
     *
     * @param event MotionEvent
     * @return 이벤트 처리 여부 (true: 처리됨, false: 처리 안 됨)
     */
    override fun onTouchEvent(event: MotionEvent): Boolean {
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> handleActionDown(event)
            MotionEvent.ACTION_MOVE -> handleActionMove(event)
            MotionEvent.ACTION_UP -> handleActionUp(event)
            MotionEvent.ACTION_CANCEL -> handleActionCancel(event)
            else -> false
        }
    }

    /**
     * ACTION_DOWN 처리 - 스트로크 시작
     *
     * 터치 다운 시 새 스트로크를 시작합니다.
     *
     * @param event MotionEvent
     * @return true (항상 처리)
     */
    private fun handleActionDown(event: MotionEvent): Boolean {
        // 멀티터치는 무시 (첫 포인터만 처리)
        if (event.pointerCount > 1) {
            Log.d(TAG, "handleActionDown: Multi-touch detected, ignoring")
            return false
        }

        // 화면 좌표 → EMU 좌표 변환
        val screenX = event.x
        val screenY = event.y
        val coord = positionCalculator.screenToDocumentEMU(screenX, screenY)

        // 필압 값 가져오기 (0.0 ~ 1.0)
        val pressure = event.getPressure(event.actionIndex)

        Log.d(TAG, "handleActionDown: screenX=$screenX, screenY=$screenY, EMU=(${coord.x_EMU}, ${coord.y_EMU}), pressure=$pressure")

        // StrokeEngine에 스트로크 시작 전달
        strokeEngine.startStroke(
            x = coord.x_EMU,
            y = coord.y_EMU,
            pressure = pressure,
            targetParagraph = coord.paragraph
        )

        isDrawing = true
        return true
    }

    /**
     * ACTION_MOVE 처리 - 포인트 추가
     *
     * 터치 무브 시 현재 스트로크에 포인트를 추가합니다.
     *
     * @param event MotionEvent
     * @return true (처리됨) 또는 false (그리는 중이 아님)
     */
    private fun handleActionMove(event: MotionEvent): Boolean {
        if (!isDrawing) {
            Log.w(TAG, "handleActionMove: Not drawing, ignoring")
            return false
        }

        // 멀티터치는 무시
        if (event.pointerCount > 1) {
            Log.d(TAG, "handleActionMove: Multi-touch detected, cancelling stroke")
            strokeEngine.cancelStroke()
            isDrawing = false
            return false
        }

        // 화면 좌표 → EMU 좌표 변환
        val screenX = event.x
        val screenY = event.y
        val coord = positionCalculator.screenToDocumentEMU(screenX, screenY)

        // 필압 값 가져오기
        val pressure = event.getPressure(event.actionIndex)

        // 히스토리 포인트 처리 (배치된 이벤트)
        // Android는 성능을 위해 여러 MOVE 이벤트를 하나로 배치할 수 있음
        val historySize = event.historySize
        for (i in 0 until historySize) {
            val histX = event.getHistoricalX(i)
            val histY = event.getHistoricalY(i)
            val histCoord = positionCalculator.screenToDocumentEMU(histX, histY)
            val histPressure = event.getHistoricalPressure(i)

            strokeEngine.continueStroke(
                x = histCoord.x_EMU,
                y = histCoord.y_EMU,
                pressure = histPressure
            )
        }

        // 현재 포인트 추가
        strokeEngine.continueStroke(
            x = coord.x_EMU,
            y = coord.y_EMU,
            pressure = pressure
        )

        // 실시간 렌더링 트리거 (Phase 4: HandwritingRenderer에서 현재 스트로크 렌더링)
        viewModel.triggerRender()

        return true
    }

    /**
     * ACTION_UP 처리 - 스트로크 완료
     *
     * 터치 업 시 스트로크를 완료하고 Document에 추가합니다.
     *
     * @param event MotionEvent
     * @return true (처리됨) 또는 false (그리는 중이 아님)
     */
    private fun handleActionUp(event: MotionEvent): Boolean {
        if (!isDrawing) {
            Log.w(TAG, "handleActionUp: Not drawing, ignoring")
            return false
        }

        // 마지막 포인트 추가 (UP 시점의 좌표)
        val screenX = event.x
        val screenY = event.y
        val coord = positionCalculator.screenToDocumentEMU(screenX, screenY)
        val pressure = event.getPressure(event.actionIndex)

        strokeEngine.continueStroke(
            x = coord.x_EMU,
            y = coord.y_EMU,
            pressure = pressure
        )

        // 스트로크 완료
        val finishedStroke = strokeEngine.endStroke()

        Log.d(TAG, "handleActionUp: Stroke completed - points=${finishedStroke.getPointCount()}, length=${finishedStroke.estimateLength()}")

        // Document에 추가 (Phase 6에서 구현)
        // viewModel.addHandwritingStroke(finishedStroke)

        isDrawing = false

        // 최종 렌더링 트리거
        viewModel.triggerRender()

        return true
    }

    /**
     * ACTION_CANCEL 처리 - 스트로크 취소
     *
     * 터치 캔슬 시 (시스템 인터럽트 등) 현재 스트로크를 파기합니다.
     *
     * @param event MotionEvent
     * @return true (처리됨) 또는 false (그리는 중이 아님)
     */
    private fun handleActionCancel(event: MotionEvent): Boolean {
        if (!isDrawing) {
            return false
        }

        Log.d(TAG, "handleActionCancel: Cancelling current stroke")

        strokeEngine.cancelStroke()
        isDrawing = false

        // 렌더링 트리거 (취소된 스트로크 제거)
        viewModel.triggerRender()

        return true
    }

    /**
     * 키 이벤트 처리
     *
     * 손글씨 모드에서는 키 이벤트를 무시합니다.
     *
     * @param event KeyEvent
     * @return false (항상 무시)
     */
    override fun onKeyEvent(event: KeyEvent): Boolean {
        // 손글씨 모드에서는 키보드 입력 무시
        return false
    }

    /**
     * 손글씨 모드 활성화
     *
     * InputHandlerManager에서 호출됩니다.
     * 모드 진입 시 필요한 초기화를 수행합니다.
     */
    override fun activate() {
        Log.d(TAG, "activate: Handwriting mode activated")
        isDrawing = false

        // Phase 4: MainEditorView에 손글씨 모드 설정
        // Phase 4: 커서 숨기기
        // Phase 4: 손글씨 레이어 표시
    }

    /**
     * 손글씨 모드 비활성화
     *
     * InputHandlerManager에서 호출됩니다.
     * 모드 종료 시 정리 작업을 수행합니다.
     */
    override fun deactivate() {
        Log.d(TAG, "deactivate: Handwriting mode deactivated")

        // 진행 중인 스트로크가 있으면 취소
        if (isDrawing) {
            strokeEngine.cancelStroke()
            isDrawing = false
        }

        // Phase 4: MainEditorView 손글씨 모드 해제
        // Phase 4: 커서 다시 표시
    }
}
