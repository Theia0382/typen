package com.starpiece.docunote.presentation.compose.screens.layers

import android.util.Log
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import com.starpiece.docunote.BuildConfig

/**
 * 텍스트 제스처 핸들러
 *
 * Tap, LongPress, Drag 등 텍스트 관련 제스처를 처리합니다.
 * UnifiedGestureLayer에서 호출되며, 제스처 감지 결과를 콜백으로 전달합니다.
 *
 * ## 제스처 처리 흐름
 *
 * 1. **Tap 감지** (빠른 누르기 후 해제)
 *    - awaitLongPressOrCancellation() 반환값이 null
 *    - onTap 콜백 호출
 *    - 커서 이동 처리 (부모 컴포저블에서)
 *
 * 2. **Long Press 감지** (초 정도 누르기)
 *    - awaitLongPressOrCancellation() 반환값이 non-null
 *    - onLongPress 콜백 호출
 *    - 단어 선택 처리 (부모 컴포저블에서)
 *
 * 3. **Long Press + Drag** (Long Press 후 움직임)
 *    - Long Press 완료 후 while 루프에서 포인터 이동 추적
 *    - onDrag 콜백으로 변경 위치 전달
 *    - 선택 영역 확장 처리 (부모 컴포저블에서)
 *
 * 4. **Drag 종료** (포인터 해제)
 *    - change.pressed가 false가 될 때
 *    - onDragEnd 콜백 호출
 *    - Context Menu 표시 처리 (부모 컴포저블에서)
 *
 * ## Stage별 구현
 *
 * - Stage 12 (현재): 초기 구현
 *   - awaitLongPressOrCancellation() 기반 제스처 분기
 *   - Tap/Long Press 감지
 *   - Drag 이벤트 루프 처리
 *
 * ## 주의사항
 *
 * - 이 핸들러는 AwaitPointerEventScope 내에서만 호출 가능
 * - 스타일러스/지우개는 UnifiedGestureLayer에서 사전 필터링됨
 * - 터치만 처리 대상
 * - 모든 change 이벤트는 consume() 처리 필요 (부모에서)
 *
 * @see UnifiedGestureLayer
 */
object TextGestureHandler {

    /**
     * 텍스트 제스처 처리 (Tap, LongPress, Drag)
     *
     * awaitLongPressOrCancellation()을 사용하여 Long Press 여부를 판단합니다:
     * - Non-null: Long Press 감지 → onLongPress + Drag 루프
     * - Null: Long Press 취소 (빠른 해제) → onTap
     *
     * @param down 포인터 다운 이벤트
     * @param onTap Tap 감지 콜백 (초기 위치 전달)
     * @param onLongPress Long Press 감지 콜백 (Long Press 위치 전달)
     * @param onDrag Drag 중 포인터 이동 콜백 (현재 위치 전달)
     * @param onDragEnd Drag 종료 콜백 (포인터 해제 감지)
     */
    suspend fun AwaitPointerEventScope.handleTextGestures(
        down: PointerInputChange,
        onTap: (Offset) -> Unit,
        onLongPress: (Offset) -> Unit,
        onDrag: (Offset) -> Unit,
        onDragEnd: () -> Unit
    ) {
        // Step 1: Long Press 감지 시도 (초 정도 누르기)
        val longPress = awaitLongPressOrCancellation(down.id)

        if (longPress != null) {
            // Step 2: Long Press 감지됨
            if (BuildConfig.DEBUG) {
                Log.d("TextGestureHandler", "[Stage 12] Long press detected at: ${longPress.position}")
            }
            onLongPress(longPress.position)

            // Step 3: Drag 이벤트 루프
            // Long Press 후 포인터가 움직이는 동안 반복
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull() ?: break

                if (!change.pressed) {
                    // Step 4: 포인터 해제 - Drag 종료
                    if (BuildConfig.DEBUG) {
                        Log.d("TextGestureHandler", "[Stage 12] Selection drag ended")
                    }
                    onDragEnd()
                    break
                }

                // Drag 중 - 포인터 이동
                if (BuildConfig.DEBUG) {
                    Log.d("TextGestureHandler", "[Stage 12] Drag in progress at: ${change.position}")
                }
                onDrag(change.position)
                change.consume()
            }
        } else {
            // Step 2-alt: Long Press 취소됨 (빠른 해제 또는 포인터 이동)
            // → Tap 으로 처리
            if (BuildConfig.DEBUG) {
                Log.d("TextGestureHandler", "[Stage 12] Tap detected at: ${down.position}")
            }
            onTap(down.position)
        }
    }
}
