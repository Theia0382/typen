package com.starpiece.docunote.presentation.ui.input

import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.ui.editor.RenderingViewModel

/**
 * 손글씨 입력 핸들러 (Phase 3 Stage 3 - RenderingViewModel 직접 주입)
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
 * val handler = HandwritingInputHandler(renderingViewModel, strokeEngine, positionCalculator)
 * handler.activate()  // 손글씨 모드 진입
 * handler.onTouchEvent(motionEvent)  // 터치 이벤트 전달
 * ```
 *
 * 의존성 변경 (Phase 3 Stage 3):
 * - Before: EditorViewModel 의존 (전체 메서드 접근)
 * - After: RenderingViewModel 의존 (필요한 2개 메서드만 접근 - ISP 준수)
 *
 * @property renderingViewModel 렌더링 ViewModel (getStylusOnlyMode, triggerRender)
 * @property strokeEngine 스트로크 엔진
 * @property positionCalculator 좌표 변환기
 */
class HandwritingInputHandler(
    private val renderingViewModel: RenderingViewModel,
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
     * 속도 기반 필압 시뮬레이터 (터치 입력용)
     *
     * 스타일러스 입력이 아닌 경우에만 생성되며,
     * 스트로크 종료 시 recycle()됩니다.
     */
    private var velocitySimulator: VelocitySimulator? = null

    /**
     * 터치 이벤트 처리
     *
     * MotionEvent를 받아서 스트로크로 변환합니다.
     *
     * Phase 2 개선:
     * - 입력 소스 필터링 (스타일러스/터치 구분)
     * - 터치 입력 시 속도 기반 필압 시뮬레이션
     *
     * @param event MotionEvent
     * @return 이벤트 처리 여부 (true: 처리됨, false: 처리 안 됨)
     */
    override fun onTouchEvent(event: MotionEvent): Boolean {
        // 입력 소스 필터링
        val stylusOnlyMode = renderingViewModel.getStylusOnlyMode()

        if (!InputSourceFilter.shouldAcceptInput(event, stylusOnlyMode)) {
            Log.d(TAG, "onTouchEvent: Input rejected - toolType=${InputSourceFilter.getToolTypeString(event)}, stylusOnlyMode=$stylusOnlyMode")
            return false  // 입력 거부
        }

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
     * Phase 2 개선:
     * - 입력 소스에 따라 필압 계산 방식 변경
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

        // 필압 값 가져오기 (스타일러스: 실제 필압, 터치: 속도 기반 시뮬레이션)
        val pressure = getPressureForEvent(event)

        Log.d(TAG, "handleActionDown: screenX=$screenX, screenY=$screenY, EMU=(${coord.x_EMU}, ${coord.y_EMU}), pressure=$pressure, toolType=${InputSourceFilter.getToolTypeString(event)}")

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
            recycleVelocitySimulator()
            isDrawing = false
            return false
        }

        // 화면 좌표 → EMU 좌표 변환
        val screenX = event.x
        val screenY = event.y
        val coord = positionCalculator.screenToDocumentEMU(screenX, screenY)

        // 필압 값 가져오기 (스타일러스: 실제 필압, 터치: 속도 기반 시뮬레이션)
        val pressure = getPressureForEvent(event)

        // 히스토리 포인트 처리 (배치된 이벤트)
        // Android는 성능을 위해 여러 MOVE 이벤트를 하나로 배치할 수 있음
        val historySize = event.historySize
        for (i in 0 until historySize) {
            val histX = event.getHistoricalX(i)
            val histY = event.getHistoricalY(i)
            val histCoord = positionCalculator.screenToDocumentEMU(histX, histY)

            // 히스토리 포인트의 필압도 계산
            val histPressure = if (InputSourceFilter.isStylus(event)) {
                event.getHistoricalPressure(i)
            } else {
                // 터치 입력: 현재 속도로 추정 (정확하지 않으므로 현재 필압 재사용)
                pressure
            }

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
        renderingViewModel.triggerRender()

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
        val pressure = getPressureForEvent(event)

        strokeEngine.continueStroke(
            x = coord.x_EMU,
            y = coord.y_EMU,
            pressure = pressure
        )

        // 스트로크 완료 및 Document에 추가
        // StrokeEngine.endStroke()에서 자동으로 DrawingElement 생성 후
        // targetParagraph.addElement(drawingElement) 호출됨
        val finishedStroke = strokeEngine.endStroke()

        Log.d(TAG, "handleActionUp: Stroke completed and added to document - points=${finishedStroke.getPointCount()}, length=${finishedStroke.estimateLength()}, toolType=${InputSourceFilter.getToolTypeString(event)}")

        // VelocitySimulator 정리
        recycleVelocitySimulator()

        isDrawing = false

        // 최종 렌더링 트리거
        renderingViewModel.triggerRender()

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
        recycleVelocitySimulator()
        isDrawing = false

        // 렌더링 트리거 (취소된 스트로크 제거)
        renderingViewModel.triggerRender()

        return true
    }

    /**
     * MotionEvent에서 필압 가져오기
     *
     * - 스타일러스: event.pressure 사용
     * - 터치: 속도 기반 시뮬레이션
     *
     * @param event MotionEvent
     * @return 필압 (0.0 ~ 1.0)
     */
    private fun getPressureForEvent(event: MotionEvent): Float {
        return if (InputSourceFilter.isStylus(event)) {
            // 스타일러스: 실제 필압 사용
            event.getPressure(event.actionIndex).coerceIn(0.0f, 1.0f)
        } else {
            // 터치: 속도 기반 시뮬레이션
            simulatePressureFromVelocity(event)
        }
    }

    /**
     * 속도 기반 필압 시뮬레이션
     *
     * @param event MotionEvent
     * @return 시뮬레이션된 필압 (0.0 ~ 1.0)
     */
    private fun simulatePressureFromVelocity(event: MotionEvent): Float {
        // VelocitySimulator 초기화 (첫 DOWN 이벤트 시)
        if (velocitySimulator == null && event.actionMasked == MotionEvent.ACTION_DOWN) {
            velocitySimulator = VelocitySimulator()
            Log.d(TAG, "simulatePressureFromVelocity: VelocitySimulator created")
        }

        val simulator = velocitySimulator

        if (simulator == null) {
            // VelocitySimulator 없으면 중간값 반환
            Log.w(TAG, "simulatePressureFromVelocity: VelocitySimulator not initialized, using default 0.5")
            return 0.5f
        }

        // 이벤트 추가
        simulator.addMovement(event)

        // DOWN 이벤트는 아직 속도 계산 불가
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            return 0.5f  // 초기 필압: 중간값
        }

        // 속도 기반 필압 계산
        return simulator.simulatePressure(event)
    }

    /**
     * VelocitySimulator 리소스 해제
     */
    private fun recycleVelocitySimulator() {
        velocitySimulator?.recycle()
        velocitySimulator = null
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
        recycleVelocitySimulator()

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

        recycleVelocitySimulator()

        // Phase 4: MainEditorView 손글씨 모드 해제
        // Phase 4: 커서 다시 표시
    }
}
