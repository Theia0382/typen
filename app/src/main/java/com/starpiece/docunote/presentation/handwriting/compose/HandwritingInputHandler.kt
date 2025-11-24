package com.starpiece.docunote.presentation.handwriting.compose

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.ink.brush.Brush
import androidx.ink.brush.InputToolType
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke as InkStroke
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.handwriting.model.PenType

/**
 * 터치 입력 → Ink Stroke 변환 핸들러
 *
 * Phase 3 Stage 5: Android Ink API 통합
 *
 * Compose Modifier를 통해 터치 이벤트를 처리하고 InProgressStroke로 변환합니다.
 * 스타일러스 필압 정보를 수집하여 실시간 렌더링과 최종 스트로크 저장을 지원합니다.
 *
 * **아키텍처**:
 * - Presentation Layer (Compose)
 * - pointerInput + awaitEachGesture: 제스처별 이벤트 처리
 * - InProgressStroke.Builder: 실시간 스트로크 구축
 * - Callbacks: 상위 컴포넌트로 이벤트 전파
 *
 * **사용 예시**:
 * ```kotlin
 * val inputHandler = remember {
 *     HandwritingInputHandler(
 *         onStrokeStart = { },
 *         onStrokeUpdate = { inProgressStroke ->
 *             viewModel.updateLiveStroke(inProgressStroke)
 *         },
 *         onStrokeEnd = { stroke ->
 *             viewModel.addStroke(stroke)
 *         },
 *         getCurrentBrush = { brush },
 *         getCurrentPenType = { PenType.PEN },
 *         getCurrentColor = { Color.BLACK },
 *         getCurrentWidth = { 2.0f },
 *         dpi = 160f
 *     )
 * }
 *
 * Canvas(
 *     modifier = Modifier
 *         .fillMaxSize()
 *         .with(inputHandler) { handleHandwritingInput() }
 * )
 * ```
 *
 * @property onStrokeStart 스트로크 시작 콜백
 * @property onStrokeUpdate 실시간 스트로크 업데이트 콜백 (InkStroke)
 * @property onStrokeEnd 스트로크 완료 콜백 (최종 Stroke)
 * @property getCurrentBrush 현재 Brush 제공 함수
 * @property getCurrentPenType 현재 PenType 제공 함수
 * @property getCurrentColor 현재 색상 제공 함수 (ARGB)
 * @property getCurrentWidth 현재 굵기 제공 함수 (Points)
 * @property dpi 화면 DPI (EMU 변환용)
 *
 * @see androidx.ink.strokes.InProgressStroke
 * @see androidx.compose.foundation.gestures.awaitEachGesture
 * @see InkStrokeConverter
 */
class HandwritingInputHandler(
    private val onStrokeStart: () -> Unit,
    private val onStrokeUpdate: (InkStroke) -> Unit,
    private val onStrokeEnd: (Stroke) -> Unit,
    private val getCurrentBrush: () -> Brush,
    private val getCurrentPenType: () -> PenType,
    private val getCurrentColor: () -> Int,
    private val getCurrentWidth: () -> Float,
    private val dpi: Float
) {
    /** 현재 구축 중인 스트로크 입력 배치 */
    private var currentInputBatch: MutableStrokeInputBatch? = null

    /** 스트로크 시작 시간 (경과 시간 계산용) */
    private var startTimeMillis = 0L

    /**
     * Compose Modifier 생성: 터치 이벤트 처리
     *
     * awaitEachGesture를 사용하여 제스처별로 이벤트를 처리합니다.
     * 각 제스처는 down → move* → up/cancel 순서로 진행됩니다.
     *
     * **동작 흐름**:
     * 1. awaitFirstDown(): 터치 다운 이벤트 대기
     * 2. inputFilter: 입력 필터링 (조건 미충족 시 제스처 종료)
     * 3. handleDragStart(): MutableStrokeInputBatch 생성, 첫 포인트 추가
     * 4. 무한 루프에서 PointerEvent 수집:
     *    - positionChanged(): Move 이벤트 처리 (handleDrag)
     *    - 모든 포인터 UP: 루프 탈출, handleDragEnd() 호출
     * 5. 제스처 종료 후 다음 제스처를 위해 awaitEachGesture 재시작
     *
     * **필압 처리**:
     * - PointerInputChange.pressure로 필압 값 획득 (0.0 ~ 1.0)
     * - PenType.PRESSURE_PEN에서 필압에 따른 굵기 변화 구현
     *
     * **입력 필터링**:
     * - inputFilter 콜백: 입력을 처리할지 결정 (true = 처리, false = 무시)
     * - false 반환 시 이벤트는 하위 레이어로 전파됨
     *
     * @param inputFilter 입력 필터링 콜백 (기본값: true, 모든 입력 처리)
     * @return 터치 입력을 처리하는 Modifier
     */
    fun createInputModifier(
        inputFilter: (PointerInputChange) -> Boolean = { true }
    ): Modifier {
        return Modifier.pointerInput(Unit) {
            awaitEachGesture {
                // 1. 터치 다운 대기
                val down = awaitFirstDown(requireUnconsumed = false)

                // 2. 입력 필터링
                if (!inputFilter(down)) {
                    // 필터 미통과 → 제스처 종료, 이벤트는 하위 레이어로 전달
                    return@awaitEachGesture
                }

                // 3. 필터 통과 → 손글씨 처리
                handleDragStart(
                    x = down.position.x,
                    y = down.position.y,
                    pressure = down.pressure,
                    pointerType = down.type
                )

                // 4. Move/Up 이벤트 처리
                var dragging = true
                while (dragging) {
                    val event = awaitPointerEvent()

                    // Move 이벤트 처리
                    event.changes.forEach { change ->
                        if (change.positionChange() != androidx.compose.ui.geometry.Offset.Zero) {
                            handleDrag(change, change.type)
                        }
                    }

                    // Up 이벤트 확인 (모든 포인터가 UP되면 종료)
                    if (event.changes.all { it.pressed.not() }) {
                        handleDragEnd()
                        dragging = false
                    }
                }
            }
        }
    }

    /**
     * 드래그 시작 처리
     *
     * 터치 다운 시 호출됩니다.
     * MutableStrokeInputBatch를 생성하고 첫 번째 포인트를 추가합니다.
     *
     * @param x 화면 X 좌표 (Pixels)
     * @param y 화면 Y 좌표 (Pixels)
     * @param pressure 필압 값 (0.0 ~ 1.0, 기본값 1.0)
     * @param pointerType 입력 장치 타입 (Stylus, Touch, Eraser 등)
     */
    private fun handleDragStart(
        x: Float,
        y: Float,
        pressure: Float = 1.0f,
        pointerType: PointerType = PointerType.Touch
    ) {
        onStrokeStart()

        // 새 스트로크 시작
        startTimeMillis = System.currentTimeMillis()
        currentInputBatch = MutableStrokeInputBatch()

        // PointerType에 따라 InputToolType 동적 설정
        val toolType = when (pointerType) {
            PointerType.Stylus -> InputToolType.STYLUS
            PointerType.Eraser -> InputToolType.STYLUS
            PointerType.Mouse -> InputToolType.MOUSE
            else -> InputToolType.TOUCH
        }

        // 첫 번째 포인트 추가
        currentInputBatch?.addOrThrow(
            type = toolType,
            x = x,
            y = y,
            elapsedTimeMillis = 0L,
            pressure = pressure
        )

        // Live 스트로크 업데이트
        currentInputBatch?.let { batch ->
            val liveStroke = InkStroke(getCurrentBrush(), batch)
            onStrokeUpdate(liveStroke)
        }
    }

    /**
     * 드래그 진행 처리
     *
     * 터치 이동 시 호출됩니다.
     * MutableStrokeInputBatch에 포인트를 추가하고 실시간 업데이트 콜백을 호출합니다.
     *
     * @param change PointerInputChange (위치, 필압 정보 포함)
     * @param pointerType 입력 장치 타입 (Stylus, Touch, Eraser 등)
     */
    private fun handleDrag(change: PointerInputChange, pointerType: PointerType = PointerType.Touch) {
        val elapsedMillis = System.currentTimeMillis() - startTimeMillis
        val pressure = change.pressure

        // PointerType에 따라 InputToolType 동적 설정
        val toolType = when (pointerType) {
            PointerType.Stylus -> InputToolType.STYLUS
            PointerType.Eraser -> InputToolType.STYLUS
            PointerType.Mouse -> InputToolType.MOUSE
            else -> InputToolType.TOUCH
        }

        currentInputBatch?.addOrThrow(
            type = toolType,
            x = change.position.x,
            y = change.position.y,
            elapsedTimeMillis = elapsedMillis,
            pressure = pressure
        )

        // Live 스트로크 업데이트
        currentInputBatch?.let { batch ->
            val liveStroke = InkStroke(getCurrentBrush(), batch)
            onStrokeUpdate(liveStroke)
        }
    }

    /**
     * 드래그 종료 처리
     *
     * 터치 업 시 호출됩니다.
     * MutableStrokeInputBatch를 Ink Stroke로 변환하고 Legacy Stroke로 변환하여 완료 콜백을 호출합니다.
     *
     * **변환 과정**:
     * 1. InkStroke(brush, batch) 호출 (최종 Ink Stroke 생성)
     * 2. InkStrokeConverter.fromInkStroke() 호출 (Ink → Legacy Stroke 변환)
     * 3. onStrokeEnd() 콜백으로 최종 Stroke 전달
     * 4. currentInputBatch 초기화
     */
    private fun handleDragEnd() {
        // 스트로크 완성
        currentInputBatch?.let { batch ->
            val finishedInkStroke = InkStroke(getCurrentBrush(), batch)

            // Ink Stroke → Legacy Stroke 변환
            val legacyStroke = InkStrokeConverter.fromInkStroke(
                inkStroke = finishedInkStroke,
                dpi = dpi,
                id = java.util.UUID.randomUUID().toString(),
                penType = getCurrentPenType(),
                color = getCurrentColor(),
                baseWidth = getCurrentWidth()
            )
            onStrokeEnd(legacyStroke)
        }

        currentInputBatch = null
    }
}

