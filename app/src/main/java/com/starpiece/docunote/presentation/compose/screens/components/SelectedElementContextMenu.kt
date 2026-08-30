package com.starpiece.docunote.presentation.compose.screens.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.starpiece.docunote.R
import com.starpiece.docunote.presentation.compose.screens.model.SelectedElementMenuAction
import kotlin.math.roundToInt

/**
 * 선택 element (도형 / 이미지) 위에 떠오르는 floating context menu.
 *
 * [androidx.compose.ui.window.Popup] 기반의 floating 메뉴로, `actions` 로 주입된 항목을 수직
 * 스택으로 노출한다 (도형은 삭제 1개, 이미지는 자르기 + 삭제 2개를 호출부가 구성한다).
 * 상태를 보유하지 않으며 (state hoisting) anchor 위치 · 항목 목록 · callback 만 외부에서
 * 주입받는다 — 표시 여부 / 신호 SSoT 는 호출부 (controller) 가 관리한다.
 *
 * "상단 중앙 배치"는 세 지점이 분할 소유하는 SSoT 의 합성 결과다 (배치 정책 전체를 provider
 * 단독 소유로 서술하지 않는다 — 세로 gap 은 1 이 소유한다):
 * 1. **anchor 정의** (상·하 base 점 + zoom 비례 세로 gap, page-local EMU) — 선택 element
 *    기하(bounds + transform)에서 anchor 쌍을 산출하는 presentation 헬퍼
 * 2. **좌표 산출** (page-local EMU → viewport-local px, forward 2 회) — 호출부(EditorCanvas)
 * 3. **재기준 + 배치 분기** (원점 가산 · y 정규화 · 사다리 3분기 · 가로 중앙 정렬 · 양변 clamp) —
 *    [AnchorPositionProvider] (아래)
 *
 * @param anchorScreenPx 상단 anchor 의 viewport-local px 좌표 (캔버스 outer Box 국소 좌표).
 * @param actions 노출할 액션 목록. 도형은 [SelectedElementMenuAction.Delete] 단일 항목, 이미지는
 *   [SelectedElementMenuAction.Crop] + [SelectedElementMenuAction.Delete] 를 호출부가 구성한다.
 * @param onAction 액션 항목 tap 시 호출 (선택된 [SelectedElementMenuAction] 전달). Composable 은
 *   dispatch 를 직접 호출하지 않고 본 callback 으로 상위 hub 에 위임한다.
 * @param onDismiss Popup 밖 tap / back 등 dismiss 요청 시 호출.
 * @param modifier 컨테이너 [Modifier].
 * @param anchorBottomScreenPx 하단 anchor 의 viewport-local px 좌표. null 이면 세로 flip 배치를
 *   적용하지 않고 상단 anchor 기준으로만 배치한다.
 */
@Composable
fun SelectedElementContextMenu(
    anchorScreenPx: Offset,
    actions: List<SelectedElementMenuAction>,
    onAction: (SelectedElementMenuAction) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    anchorBottomScreenPx: Offset? = null
) {
    val positionProvider = remember(anchorScreenPx, anchorBottomScreenPx) {
        AnchorPositionProvider(anchorScreenPx, anchorBottomScreenPx)
    }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        Surface(
            modifier = modifier,
            shape = MaterialTheme.shapes.medium,
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
            color = MaterialTheme.colorScheme.surface
        ) {
            // 다중 항목 (자르기 + 삭제) 을 수직 스택으로 배치한다 — Column 없이 Surface 에 직접
            // emit 하면 항목이 동일 위치에 겹쳐 히트 판정이 마지막 항목으로 쏠린다.
            Column {
                actions.forEach { action ->
                    when (action) {
                        SelectedElementMenuAction.Crop -> CropMenuItem(
                            onClick = { onAction(SelectedElementMenuAction.Crop) }
                        )
                        SelectedElementMenuAction.Delete -> DeleteMenuItem(
                            onClick = { onAction(SelectedElementMenuAction.Delete) }
                        )
                    }
                }
            }
        }
    }
}

/**
 * 자르기 메뉴 항목 (아이콘 + 라벨). [SelectedElementContextMenu] 내부 전용. 이미지 crop 편집
 * 진입의 보조 경로다.
 */
@Composable
private fun CropMenuItem(onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Icon(
            imageVector = Icons.Filled.Crop,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = stringResource(id = R.string.menu_crop),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

/**
 * 삭제 메뉴 항목 (아이콘 + 라벨). [SelectedElementContextMenu] 내부 전용.
 */
@Composable
private fun DeleteMenuItem(onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Icon(
            imageVector = Icons.Filled.Delete,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error
        )
        Text(
            text = stringResource(id = R.string.menu_delete),
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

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
 * 있다. 위쪽 이탈만 clamp 대상인 이 비대칭은 의도된 단순화다: 메뉴는 long-press 시점에 화면에서
 * 보이는 element 에만 열리므로 `aUp` 이 캔버스 아래쪽 밖인 상태는 메뉴 표출 중 pan/zoom 으로만
 * 도달하는 좁은 구간이고, 그 구간의 배치는 다음 프레임의 재배치로 자연 회복된다. 양방향 대칭이
 * 필요해지면 1 의 술어에 하한 항을 더하고 3 의 `coerceIn` 이 그 결과를 흡수한다.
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
 * # owner 전제
 *
 * `anchorScreenPx`/`anchorBottomScreenPx` 는 committed owner 기준 forward 산출값이며, 이 메뉴는
 * element 가 idle(비-transform) 상태일 때만 표출되므로 ephemeral owner override 상태와 값이
 * 어긋나지 않는다.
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
