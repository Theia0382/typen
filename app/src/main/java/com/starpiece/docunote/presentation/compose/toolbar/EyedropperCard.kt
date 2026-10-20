package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.R
import com.starpiece.docunote.presentation.compose.components.LocalModalCardWindowOriginOnScreen
import com.starpiece.docunote.presentation.compose.components.ModeHintBanner
import com.starpiece.docunote.presentation.compose.theme.DimLevel
import com.starpiece.docunote.presentation.compose.theme.dimColor
import com.starpiece.docunote.presentation.rendering.util.DimOverlay
import com.starpiece.docunote.presentation.compose.util.isSystemPointerCancel
import kotlin.math.roundToInt

/** 돋보기 지름. */
private val LoupeDiameter = 120.dp

/** 포인터와 돋보기 사이 간격. */
private val LoupeGap = 24.dp

/** 돋보기 아래쪽 현재 색 칩 지름. */
private val LoupeChipDiameter = 20.dp

/** 돋보기에 보이는 스냅샷 화소 수(한 변) — 홀수라 가운데 화소가 하나다. */
private const val LoupeSourcePixels = 15

/**
 * 색상 팔레트 스포이드 카드 — 팔레트 창이 창 전체 카드([PaletteModalPresentation.FullWindow])로
 * 띄운다. 효과 없는 문서 그림([DocumentColorSnapshot]) 위에서 포인터 하나의 누르기 · 끌기 · 떼기 한
 * 번으로 색을 고른다.
 *
 * # 좌표
 *
 * 창 좌표 ↔ 스냅샷 좌표는 화면 좌표 차로 옮긴다 — 스냅샷 원점(편집 캔버스 viewport 의 화면 좌상단)
 * 에서 창 콘텐츠 루트의 화면 좌표([LocalModalCardWindowOriginOnScreen] — 골격이 이미 잰 값)를 빼고,
 * 가장 가까운 정수로 반올림해 화소 단위 차로 쓴다(두 창 원점이 같다고 가정하지 않는다). 창 원점이
 * 아직 없으면 그림 · dim · 돋보기를 그리지 않고 고르기 입력도 받지 않는다(안내 배너만 뜨고 나머지
 * 자리는 투명 — 아래 화면 그대로). 카드는 언제나 격자 카드에서 들어오므로 실제로는 교체 첫 프레임부터
 * 골격이 원점을 쥐고 있다.
 *
 * # 그리기
 *
 * 1. 상태바 아래 창 전체를 팔레트와 같은 1단계 dim([DimLevel.LIGHT])으로 덮되 고를 영역은 구멍을 뚫는다
 *    ([DimOverlay] — EvenOdd).
 * 2. 고를 영역마다 스냅샷의 같은 부분을 같은 자리에 그린다 — 페이지 안은 선택 하이라이트 · 핸들
 *    같은 효과가 없는 문서, 밖은 dim 너머의 실화면이다.
 * 3. 누르는 동안 돋보기 — 스냅샷의 누른 점 주변 [LoupeSourcePixels] × [LoupeSourcePixels] 화소를
 *    보간 없이 키워 원 안에 그리고, 가운데 화소에 십자 테두리 · 아래쪽에 현재 색 칩을 둔다. 고를 영역
 *    밖이면 가운데 칸에 X 를 그리고 칩을 비운다. 위치는 [placeLoupe](포인터 위, 위 가장자리에서는
 *    아래).
 * 4. 상단 중앙 안내 배너 — 취소는 [onCancel].
 *
 * # 입력 — 한 gesture 에 한 번 고르기
 *
 * 포인터 종류와 무관하다(손가락 · 스타일러스 · 마우스). 안내 배너(자식)가 소비한 누르기는 받지 않는다
 * — 배너가 고를 영역 위에 떠 있어도 취소 누르기가 고르기로 새지 않는다. 첫 down 이 고를 영역 밖이면
 * 그 gesture 전체를 무시한다. 안이면 그 포인터를 추적한다. 그 포인터가 눌린 동안 눌린 포인터가 둘
 * 이상이 되면(두 손가락 이동 · 확대 포함, 안내 배너를 누른 포인터 포함) 그 gesture 의 고르기를 버리고
 * 돋보기를 거둔 뒤 모든 포인터가 떨어질 때까지 흡수한다(카드에 남는다). 그 포인터를 떼는 자리가 고를
 * 영역 안이면 그 화소의 RGB 를 [onPicked] 로 넘기고, 밖이면 아무것도 하지 않는다(카드에 남는다). 그
 * 포인터가 시스템 터치 취소([isSystemPointerCancel] — 손바닥 거부 · 시스템 제스처 가로채기)로 끝나면
 * 떼기가 아니므로 고르지 않고 돋보기만 거둔다(카드에 남는다). 무효로 끝난 gesture 의 남은 포인터는 새
 * gesture 가 아니다 — 모든 포인터가 떨어져야 다음 gesture 다. 첫 down 순간에 이미 둘 이상 눌려 있으면 고르기를 시작하지 않는다
 * (방어 갈래 — 플랫폼과 테스트 주입이 down 을 포인터 하나씩 싣는 한 도달하지 않는다). 카드가 뜨기
 * 전부터 눌려 있던 포인터는 세지 않는다 — 포인터를 받을 노드는 그 포인터를 누르는 순간 정해지므로 이
 * 카드의 이벤트에 실리지 않는다. 이 카드는 창을 만들지 않는다(창은 [PaletteModalWindow] 한 곳).
 *
 * @param snapshot 효과 없는 문서 그림 — 호출자가 모드를 나갈 때 해제한다(이 카드가 더는 그리지 않게 된 뒤)
 * @param onPicked 고른 색 콜백 (`0xRRGGBB`)
 * @param onCancel 안내 배너 취소 콜백
 */
@Composable
internal fun EyedropperCard(
    snapshot: DocumentColorSnapshot,
    onPicked: (rgb: Int) -> Unit,
    onCancel: () -> Unit,
) {
    val windowOrigin = LocalModalCardWindowOriginOnScreen.current
    val delta: IntOffset? = if (windowOrigin.isSpecified) {
        IntOffset(
            x = (snapshot.originOnScreen.x - windowOrigin.x).roundToInt(),
            y = (snapshot.originOnScreen.y - windowOrigin.y).roundToInt(),
        )
    } else {
        null
    }
    val currentOnPicked by rememberUpdatedState(onPicked)
    val image = remember(snapshot) { snapshot.bitmap.asImageBitmap() }
    var pressPosition by remember(snapshot) { mutableStateOf<Offset?>(null) }
    var cardSize by remember { mutableStateOf(IntSize.Zero) }
    val dimArgb = dimColor(DimLevel.LIGHT).toArgb()
    val dimOverlay = remember { DimOverlay() }
    val density = LocalDensity.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag(EyedropperCardTestTags.CARD)
            .onSizeChanged { cardSize = it }
            .pointerInput(snapshot, delta) {
                if (delta == null) return@pointerInput
                awaitEachGesture {
                    // 자식(안내 배너의 취소 버튼)이 먼저 소비한 누르기는 고르기로 받지 않는다 — 배너가 고를
                    // 영역 위에 떠 있어도 취소 누르기가 그 자리 색을 고르지 않는다.
                    val down = awaitFirstDown(requireUnconsumed = true)
                    down.consume()
                    if (pickableRectAt(snapshotPointOf(down.position, delta), snapshot.pickableRects) == null) {
                        consumeUntilAllUp()
                        return@awaitEachGesture
                    }
                    val trackedId = down.id
                    if (currentEvent.hasMultiplePressed()) {
                        consumeUntilAllUp()
                        return@awaitEachGesture
                    }
                    pressPosition = down.position
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == trackedId }
                            // 시스템 터치 취소 판별 — 이 카드가 소비하기 전에 부른다. 실제 떼기를 이 카드보다
                            // 먼저 소비할 노드가 없다 — 누르기를 소비한 자식(배너 취소 버튼)의 포인터는 추적하지
                            // 않고, 창 루트는 관찰만 한다. 추적 포인터의 떼기는 언제나 그 gesture 의 마지막 포인터
                            // 떼기다(다른 포인터가 눌렸다면 아래에서 이미 무효로 빠졌다).
                            val cancelled = event.isSystemPointerCancel()
                            // 추적 포인터가 눌린 동안 다른 포인터가 닿으면 그 gesture 는 고르기가 아니다 —
                            // 추적 포인터의 떼기보다 먼저 본다(두 번째 포인터가 닿은 뒤의 떼기는 고르지 않는다).
                            val multiPointer = event.hasMultiplePressed()
                            event.changes.forEach { it.consume() }
                            if (multiPointer) {
                                pressPosition = null
                                break
                            }
                            if (change == null) continue
                            if (!change.pressed) {
                                pressPosition = null
                                if (!cancelled) {
                                    pickRgbAt(snapshot, snapshotPointOf(change.position, delta))?.let(currentOnPicked)
                                }
                                break
                            }
                            pressPosition = change.position
                        }
                        consumeUntilAllUp()
                    } finally {
                        pressPosition = null
                    }
                }
            }
    ) {
        if (delta != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // 상태바 아래 창 전체 dim — 고를 영역(창 좌표로 옮긴 사각형)은 구멍.
                dimOverlay.draw(
                    drawContext.canvas.nativeCanvas,
                    DimOverlay.rectPath(0f, statusBarTopPx, size.width, size.height),
                    pickableHoles(snapshot.pickableRects, delta, Rect(0f, statusBarTopPx, size.width, size.height)),
                    dimArgb
                )
                snapshot.pickableRects.forEach { rect ->
                    drawImage(
                        image = image,
                        srcOffset = rect.topLeft,
                        srcSize = rect.size,
                        dstOffset = rect.topLeft + delta,
                        dstSize = rect.size,
                        filterQuality = FilterQuality.None,
                    )
                }
            }
        }

        ModeHintBanner(
            message = stringResource(R.string.eyedropper_banner_message),
            cancelLabel = stringResource(R.string.eyedropper_banner_cancel),
            onCancel = onCancel,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 16.dp),
        )

        val press = pressPosition
        if (press != null && delta != null) {
            val loupePx = with(density) { LoupeDiameter.toPx() }
            val topLeft = placeLoupe(
                pointer = press,
                loupeSizePx = loupePx,
                gapPx = with(density) { LoupeGap.toPx() },
                container = Size(cardSize.width.toFloat(), cardSize.height.toFloat()),
            )
            val sourceCenter = snapshotPointOf(press, delta)
            val chipPx = with(density) { LoupeChipDiameter.toPx() }
            Canvas(
                modifier = Modifier
                    .offset { IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()) }
                    .size(LoupeDiameter)
                    .testTag(EyedropperCardTestTags.LOUPE)
            ) {
                drawLoupe(image, snapshot, sourceCenter, chipPx)
            }
        }
    }
}

/** 이 이벤트에서 눌린 포인터가 둘 이상인가 — 고르기 무효 판별(눌리지 않은 hover 변화는 세지 않는다). */
private fun PointerEvent.hasMultiplePressed(): Boolean = changes.count { it.pressed } > 1

/** 모든 포인터가 떨어질 때까지 이벤트를 소비만 한다(이미 다 떨어졌으면 바로 끝난다). */
private suspend fun AwaitPointerEventScope.consumeUntilAllUp() {
    while (currentEvent.changes.any { it.pressed }) {
        awaitPointerEvent().changes.forEach { it.consume() }
    }
}

/** dim 의 구멍 — 고를 영역을 창 좌표로 옮겨 [outer] 와 겹친 사각형(빈 것은 뺀다). */
private fun pickableHoles(pickableRects: List<IntRect>, delta: IntOffset, outer: Rect): List<android.graphics.Path> =
    pickableRects.mapNotNull { rect ->
        val hole = Rect(
            left = (rect.left + delta.x).toFloat(),
            top = (rect.top + delta.y).toFloat(),
            right = (rect.right + delta.x).toFloat(),
            bottom = (rect.bottom + delta.y).toFloat(),
        ).intersect(outer)
        if (hole.isEmpty) null else DimOverlay.rectPath(hole.left, hole.top, hole.right, hole.bottom)
    }

/**
 * 돋보기 한 장 — 원 안에 스냅샷 [sourceCenter] 주변 화소를 보간 없이 키우고, 가운데 화소 십자 테두리와
 * 아래쪽 현재 색 칩을 그린다. 스냅샷 밖 화소는 회색으로 비운다.
 */
private fun DrawScope.drawLoupe(
    image: ImageBitmap,
    snapshot: DocumentColorSnapshot,
    sourceCenter: IntOffset,
    chipPx: Float,
) {
    val circle = Path().apply { addOval(Rect(Offset.Zero, size)) }
    val cell = size.width / LoupeSourcePixels
    val half = LoupeSourcePixels / 2
    val srcLeft = sourceCenter.x - half
    val srcTop = sourceCenter.y - half
    val clampedLeft = srcLeft.coerceIn(0, snapshot.bitmap.width)
    val clampedTop = srcTop.coerceIn(0, snapshot.bitmap.height)
    val clampedRight = (srcLeft + LoupeSourcePixels).coerceIn(0, snapshot.bitmap.width)
    val clampedBottom = (srcTop + LoupeSourcePixels).coerceIn(0, snapshot.bitmap.height)
    val rgb = pickRgbAt(snapshot, sourceCenter)

    clipPath(circle) {
        drawRect(Color(0xFF9E9E9E))
        if (clampedRight > clampedLeft && clampedBottom > clampedTop) {
            drawImage(
                image = image,
                srcOffset = IntOffset(clampedLeft, clampedTop),
                srcSize = IntSize(clampedRight - clampedLeft, clampedBottom - clampedTop),
                dstOffset = IntOffset(
                    ((clampedLeft - srcLeft) * cell).roundToInt(),
                    ((clampedTop - srcTop) * cell).roundToInt(),
                ),
                dstSize = IntSize(
                    ((clampedRight - clampedLeft) * cell).roundToInt(),
                    ((clampedBottom - clampedTop) * cell).roundToInt(),
                ),
                filterQuality = FilterQuality.None,
            )
        }
        val centerCell = Rect(Offset(half * cell, half * cell), Size(cell, cell))
        drawRect(Color.Black, centerCell.topLeft, centerCell.size, style = Stroke(width = 2f))
        drawRect(Color.White, centerCell.deflate(1.5f).topLeft, centerCell.deflate(1.5f).size, style = Stroke(width = 1f))
        if (rgb == null) {
            drawLine(Color.Black, centerCell.topLeft, centerCell.bottomRight, strokeWidth = 2f)
            drawLine(Color.Black, centerCell.topRight, centerCell.bottomLeft, strokeWidth = 2f)
        }
        val chipCenter = Offset(size.width / 2f, size.height - chipPx)
        if (rgb != null) drawCircle(Color(0xFF000000.toInt() or rgb), radius = chipPx / 2f, center = chipCenter)
        drawCircle(Color.White, radius = chipPx / 2f, center = chipCenter, style = Stroke(width = 2f))
    }
    drawCircle(Color.Black, radius = size.minDimension / 2f, style = Stroke(width = 2f))
}

/** [EyedropperCard] 의 테스트 태그. */
internal object EyedropperCardTestTags {
    const val CARD = "eyedropperCard"
    const val LOUPE = "eyedropperLoupe"
}
