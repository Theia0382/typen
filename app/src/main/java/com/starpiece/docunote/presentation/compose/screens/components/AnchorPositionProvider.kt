package com.starpiece.docunote.presentation.compose.screens.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.PopupPositionProvider
import kotlin.math.roundToInt

/**
 * 상·하 anchor 쌍을 window 좌표로 재기준하고, 겹침을 피해 배치하는 [PopupPositionProvider].
 *
 * # 배치 사다리
 *
 * `anchorScreenPx`(상단 anchor) / `anchorBottomScreenPx`(하단 anchor, nullable) 를 각각
 * `anchorBounds.topLeft` 로 재기준한 뒤 **y 로 정규화**한다 — 정규화 후 `aUp` 은 두 점 중 y 가
 * 작은(시각적으로 위인) 점, `aDown` 은 y 가 큰(아래인) 점이다(`anchorBottomScreenPx == null` 이면
 * `aDown` 도 null). 이 정규화로 provider 는 호출부의 인자 순서에 결합되지 않는다
 * (swap-invariant) — 두 인자가 뒤바뀌어 결선돼도 배치 결과가 바뀌지 않는다.
 *
 * 정규화된 쌍에 아래 사다리를 순서대로 적용한다 (모든 항은 재기준 후 좌표, `R` = `anchorBounds`):
 * 1. **위쪽 1순위** — 메뉴 하단이 `aUp` 에 접하도록(`y = aUp.y - H`) 배치. 그 y 가 `R.top` 이상이면
 *    채택
 * 2. **세로 flip** — `aDown` 이 있고, 메뉴 상단이 `aDown` 에 접하도록(`y = aDown.y`) 배치했을 때
 *    메뉴 하단이 `R.bottom` 이하로 들어오면 채택 (element 아래로 뒤집는다 — 예: 캔버스 상단 근처
 *    element 는 상시 이 분기)
 * 3. **fallback** — 위 두 분기 모두 불성립할 때 1 의 y 를 `[R.top, R.bottom - H]` 로 강제 조정
 *    (popup 이 `R` 보다 큰 축퇴 케이스에서도 상한이 하한 아래로 내려가지 않도록
 *    `max(R.top, R.bottom - H)` 로 방어)
 *
 * 가로는 채택된 분기의 anchor x 를 중심으로 정렬한 뒤 `R` 안으로 양변 clamp 한다
 * (`x = (anchorX - W / 2).coerceIn(R.left, max(R.left, R.right - W))`) — 분기별로 x 짝이 다른
 * 이유는 회전한 element 에서 상·하 anchor 의 x 가 달라질 수 있기 때문이다.
 *
 * # 세로 clamp 의 비대칭 (자기완결 근거)
 *
 * 1 의 적합 술어는 상한(`y >= R.top`)만 검사하고 하한(`y + H <= R.bottom`)은 검사하지 않는다 —
 * `aUp` 이 `R` 아래쪽 밖에 있는 입력에서는 1 이 그대로 채택되어 메뉴가 `R.bottom` 아래로 놓일 수
 * 있다. 텍스트 context menu 는 선택이 살아있는 동안 상주하므로(editor Spec §24.4 게이트 7항),
 * 선택 rect 전부가 뷰포트 밖으로 나가면 그 게이트가 Popup 호출 자체를 막아 이 provider 에 도달하지
 * 않는다 — 남는 구간은 줄바꿈 wrap 다중 rect 선택에서 **일부** rect 만 뷰포트에 보이는데 anchor
 * 산출 대상(첫/마지막 rect)은 화면 밖인 경우뿐이다(선택 element 메뉴는 애초에 idle 상태에서만
 * 열려 이 구간이 pan/zoom 으로만 도달하는 좁은 구간이다). 이 좁은 잔여 구간에서도 비대칭은 의도된
 * 단순화로 유지한다 — 하한 항을 대칭으로 더하면 element 메뉴 배치 계약(ADR-0068)까지 함께
 * 건드리는 비용이 커 채택하지 않았다. 양방향 대칭이 필요해지면 1 의 술어에 하한 항을 더하고 3 의
 * `coerceIn` 이 그 결과를 흡수한다.
 *
 * # 의도적 미사용 (자기완결 근거)
 *
 * - `windowSize` — 배치 경계는 전체 window 가 아니라 `anchorBounds`(캔버스 rect) 다. 캔버스
 *   밖(AppBar·썸네일 패널·우측 툴바)과의 겹침 회피가 `anchorBounds` clamp 로 이미 달성된다
 * - `layoutDirection` — 가로 정렬은 center 대칭 + 좌우 대칭 clamp 라 start/end 방향에 무관하고,
 *   세로 flip 은 위/아래 축이라 방향성이 없다 — 이 provider 가 다루는 두 축 모두 RTL/LTR 에
 *   무관하다는 사실에서 나오는 결론이다
 *
 * # 버전 결합
 *
 * `anchorBounds` 가 이 Popup 을 emit 한 부모 레이아웃의 window 내 위치를 담고, provider 의
 * 반환값이 sub-window 의 `WindowManager.LayoutParams.x/y` 로 채택되는 것은 Compose UI 1.7.3
 * (BOM 2024.09.03) 바이트코드 실측 관찰이며 공개 계약으로 문서화된 것은 아니다 — 라이브러리
 * 상향 시 이 관찰이 바뀔 수 있다.
 *
 * # 입력 전제(소비처별)
 *
 * 이 provider 는 element context menu 뿐 아니라 텍스트 context menu(선택 fragment / caret rect
 * 기반)에도 공용으로 재사용된다([AnchoredContextMenuPopup] 경유) — 두 소비처는 좌표 산출 전제가
 * 다르다:
 * - **element 메뉴**: `anchorScreenPx`/`anchorBottomScreenPx` 는 committed owner 기준 forward
 *   산출값이며, element 가 idle(비-transform) 일 때만 표출되므로 ephemeral owner override 상태와
 *   값이 어긋나지 않는다.
 * - **텍스트 메뉴**: page 귀속 EMU(pageId 키 overload)로 forward 하므로 element owner override
 *   개념이 적용되지 않는다.
 *
 * editor Spec §24.4 — 텍스트 context menu 의 "배치 3분할 재사용" 조항에서, 재기준 + 배치 분기를
 * 소유하는 3번째 지점이 본 provider 다.
 */
internal class AnchorPositionProvider(
    private val anchorScreenPx: Offset,
    private val anchorBottomScreenPx: Offset?
) : PopupPositionProvider {

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val origin = anchorBounds.topLeft
        val topWindow = origin + anchorScreenPx.roundToIntOffset()
        val bottomWindow = anchorBottomScreenPx?.let { origin + it.roundToIntOffset() }

        val aUp: IntOffset
        val aDown: IntOffset?
        if (bottomWindow != null && bottomWindow.y < topWindow.y) {
            aUp = bottomWindow
            aDown = topWindow
        } else {
            aUp = topWindow
            aDown = bottomWindow
        }

        val width = popupContentSize.width
        val height = popupContentSize.height

        fun clampedX(anchorX: Int): Int {
            val maxLeft = maxOf(anchorBounds.left, anchorBounds.right - width)
            return (anchorX - width / 2).coerceIn(anchorBounds.left, maxLeft)
        }

        val topPriorityY = aUp.y - height
        if (topPriorityY >= anchorBounds.top) {
            return IntOffset(clampedX(aUp.x), topPriorityY)
        }

        if (aDown != null) {
            val flippedY = aDown.y
            if (flippedY + height <= anchorBounds.bottom) {
                return IntOffset(clampedX(aDown.x), flippedY)
            }
        }

        val maxTop = maxOf(anchorBounds.top, anchorBounds.bottom - height)
        val fallbackY = topPriorityY.coerceIn(anchorBounds.top, maxTop)
        return IntOffset(clampedX(aUp.x), fallbackY)
    }

    private fun Offset.roundToIntOffset(): IntOffset = IntOffset(x.roundToInt(), y.roundToInt())
}
