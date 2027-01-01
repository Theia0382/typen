package com.starpiece.typen.presentation.compose.toolbar

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import com.starpiece.typen.document.Px
import kotlin.math.floor

/**
 * 창 좌표 → 스냅샷 좌표(화소 인덱스).
 *
 * 스포이드 카드는 팔레트 창 안에서 포인터를 받고, 스냅샷은 편집 캔버스 viewport 기준으로 그려져
 * 있다. 두 창의 원점이 같다고 가정하지 않으므로 [delta] = `스냅샷 원점(화면) − 창 콘텐츠 원점(화면)`
 * 을 빼서 옮긴다. 화소 인덱스이므로 내림한다(음수는 음의 무한대 쪽으로).
 *
 * @param windowPoint 창 콘텐츠 좌표의 점 (px)
 * @param delta 스냅샷 원점과 창 콘텐츠 원점의 화면 좌표 차 (px)
 * @return 스냅샷 화소 좌표 — 스냅샷 밖이면 음수이거나 크기 이상일 수 있다
 */
internal fun snapshotPointOf(windowPoint: Offset, delta: IntOffset): IntOffset =
    IntOffset(
        x = floor(windowPoint.x - delta.x).toInt(),
        y = floor(windowPoint.y - delta.y).toInt(),
    )

/**
 * [point] 가 든 고를 영역을 돌려준다 — 반열린 구간 `[left, right) × [top, bottom)`.
 *
 * @param point 스냅샷 화소 좌표
 * @param rects 고를 영역 목록 ([DocumentColorSnapshot.pickableRects])
 * @return 점이 든 첫 영역, 없으면 null
 */
internal fun pickableRectAt(point: IntOffset, rects: List<IntRect>): IntRect? =
    rects.firstOrNull { rect ->
        point.x >= rect.left && point.x < rect.right && point.y >= rect.top && point.y < rect.bottom
    }

/**
 * 스냅샷의 [point] 화소를 RGB 24비트로 읽는다 — 고를 영역 밖이면 null.
 *
 * 고를 영역은 안쪽 정수화로 용지 위 불투명 화소만 담으므로 알파를 버려도 색이 바뀌지 않는다.
 * 표면 알파 합성(형광펜 반투명 등)은 적용하는 쪽이 한다.
 *
 * @param snapshot 효과 없는 문서 그림
 * @param point 스냅샷 화소 좌표
 * @return `0xRRGGBB`, 고를 영역 밖이면 null
 */
internal fun pickRgbAt(snapshot: DocumentColorSnapshot, point: IntOffset): Int? {
    pickableRectAt(point, snapshot.pickableRects) ?: return null
    return snapshot.bitmap.getPixel(point.x, point.y) and 0x00FFFFFF
}

/**
 * 돋보기의 좌상단 위치 — 손가락에 가리지 않도록 포인터 위에 가운데 맞춘다.
 *
 * - y: 포인터 위(`pointer.y − gap − size`). 그 값이 0 보다 작으면(위 가장자리) 포인터 아래
 *   (`pointer.y + gap`)로 뒤집고, 아래로도 넘치면 컨테이너 안으로 자른다.
 * - x: 포인터 중심(`pointer.x − size / 2`)을 컨테이너 안 `[0, width − size]` 로 자른다.
 *
 * @param pointer 포인터 위치 (창 콘텐츠 좌표)
 * @param loupeSizePx 돋보기 지름 (px)
 * @param gapPx 포인터와 돋보기 사이 간격 (px)
 * @param container 창 콘텐츠 크기 (px)
 * @return 돋보기 좌상단 (창 콘텐츠 좌표)
 */
internal fun placeLoupe(pointer: Offset, loupeSizePx: Px, gapPx: Px, container: Size): Offset {
    // 창 콘텐츠 좌표(Compose Offset · Size)와 같은 원시 px 수로 산식을 잇는다.
    val loupeSize = loupeSizePx.value
    val gap = gapPx.value
    val maxX = (container.width - loupeSize).coerceAtLeast(0f)
    val maxY = (container.height - loupeSize).coerceAtLeast(0f)
    val x = (pointer.x - loupeSize / 2f).coerceIn(0f, maxX)
    val above = pointer.y - gap - loupeSize
    val y = if (above >= 0f) above else (pointer.y + gap).coerceIn(0f, maxY)
    return Offset(x, y)
}
