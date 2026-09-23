package com.starpiece.docunote.presentation.compose.screens.model

import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.bottomCenter
import com.starpiece.docunote.domain.layout.model.bottomLeft
import com.starpiece.docunote.domain.layout.model.bottomRight
import com.starpiece.docunote.domain.layout.model.topCenter
import com.starpiece.docunote.domain.layout.model.topLeft
import com.starpiece.docunote.domain.layout.model.topRight

/**
 * 선택 element (도형 / 이미지) context menu 의 상·하 anchor(page-local EMU, S1')를 산출합니다.
 *
 * 반환은 `(상단 anchor, 하단 anchor)` 쌍이며, 소비측(EditorCanvas)이 각각을
 * [com.starpiece.docunote.presentation.rendering.InputCoordinateResolver.pageLocalEmuToScreenPx]
 * 로 forward 한 뒤 [com.starpiece.docunote.presentation.compose.screens.components.SelectedElementContextMenu]
 * 에 공급합니다 — 이 헬퍼는 EMU 단계(S1')에만 관여하며 px 변환·window 재기준·배치 분기는 알지
 * 못합니다 (SRP).
 *
 * # anchor 정의 — 회전 AABB 상하 중앙 ∓ 호출자 주입 gap (비대칭)
 *
 * 1. `bounds` 의 4꼭짓점(topLeft/topRight/bottomLeft/bottomRight)에 [ElementTransform.apply] 를
 *    적용합니다(pivot = `bounds` 중심) — element 가 실제로 화면에 보이는 가시 기하(S1')를 얻습니다.
 * 2. 변환된 4점의 min/max 로 축 정렬 경계 상자(AABB)를 구성합니다. **AABB 산출의 단일 소유 지점은
 *    이 함수입니다** — 코드베이스에 변환 AABB 산출 선례가 없고(신규 도입), min/max 구성이므로
 *    `left ≤ right`·`top ≤ bottom` 이 항상 성립해 [RectEMU] 의 좌표 순서 불변식을 별도 검사 없이
 *    만족합니다(빈 rect·역전 rect 가 구조적으로 발생하지 않음).
 * 3. AABB 상단 중앙에서 [topGapEmu] 만큼 위로, 하단 중앙에서 [bottomGapEmu] 만큼 아래로 물러난 점을
 *    각각 상단/하단 anchor 로 반환합니다. 두 값은 **의도적으로 다릅니다** — 상단에만 회전 핸들이
 *    있어(bounding box 상단 중앙에서 화면 dp 오프셋만큼 떨어져 놓이는 원) 그 핸들 원이 보이는 범위
 *    전체와 순수 여백을 더한 만큼 더 크게 물러나야 하고, 하단은 회전 핸들이 없어 원의 시각 바깥
 *    반지름과 순수 여백만 더한 만큼만 물러나면 됩니다. 이 함수는 그 비대칭의 **크기**(dp → EMU
 *    환산)를 모릅니다 — 호출자가 화면 dp 상수를 표시 시점 배율로 EMU 화해 두 인자로 주입하고,
 *    이 함수는 AABB 에 그 두 값을 적용만 합니다(SRP) — 즉 신규 상수는 이 파일에 0 입니다.
 *
 * 상단 gap 이 회전 핸들 원(오프셋 + 원의 **시각 바깥** 반지름)과 순수 여백을 모두 포함하는 크기로
 * 주입되므로, 어떤 회전 각도에서도 메뉴 상단이 회전 핸들 원과 겹치지 않습니다 — 핸들 원의 중심이
 * AABB 상단을 넘어 돌출하는 양은 오프셋 값 이하이고(원 중심에서 핸들까지 `h/2 + K`, AABB 상단까지
 * `(w/2)|sin θ| + (h/2)|cos θ|` — 차는 `K·cos θ − (w/2)|sin θ| ≤ K`, `K` = 회전 오프셋), 상단 gap 은
 * `K` 에 시각 바깥 반지름(테두리가 path 바깥으로 얹히는 절반까지 포함)과 여백을 더해 그보다 항상
 * 크기 때문입니다. 반지름을 path 값으로만 잡으면 테두리 절반만큼 여백이 잠식됩니다.
 *
 * # 회전 element 에서 회전 핸들과의 관계
 *
 * anchor 는 회전 AABB 기준이며, 회전한 element 에서는 실제 회전 핸들(`ROTATION` 핸들, 항상
 * element 상단변 중점 기준)의 화면 위치와 **일치하지 않습니다** — 비회전(`transform.rotation ==
 * 0f`) element 에서는 AABB 가 곧 `bounds` 이므로 두 지점이 일치합니다.
 *
 * # 입력 `bounds` 는 반드시 `element.bounds`
 *
 * `geometry.calculateBounds()` 등 다른 경로로 산출한 rect 를 넣지 않습니다 — 선택 테두리 · 9개
 * 변형 핸들이 전부 `element.bounds` + `transform` 으로 렌더되므로, 여기서 다른 소스를 쓰면 메뉴가
 * 사용자가 보는 선택 상자와 어긋납니다. raw `bounds` 를 transform 없이 그대로 쓰면 안 됩니다 — move
 * 는 `transform.offsetX/Y` 누적, rotate 는 `transform.rotation` 누적으로 `bounds` 자체는 불변으로
 * 두는 모델이라(도형·이미지 rebuilder 공통), transform 미적용 anchor 는 이동·회전 element 에서
 * 오배치됩니다.
 *
 * @param bounds 선택 element 의 `element.bounds` (owner-page-local 절대 EMU, ADR-0010).
 * @param transform 선택 element 의 `element.transform`.
 * @param topGapEmu AABB 상단 중앙에서 위로 물러나는 거리(owner-page-local EMU) — 회전 핸들 원이
 *   보이는 범위 전체와 순수 여백을 포함하는 화면 dp 규격을 호출자가 EMU 화한 값. 기본값 없음(배선
 *   누락이 조용히 되살아나는 것을 막는다).
 * @param bottomGapEmu AABB 하단 중앙에서 아래로 물러나는 거리(owner-page-local EMU) — 핸들 원의 시각
 *   바깥 반지름과 순수 여백만 포함하는 화면 dp 규격을 호출자가 EMU 화한 값. [topGapEmu] 보다 작다.
 *   기본값 없음.
 * @return `(상단 anchor, 하단 anchor)` — 둘 다 owner-page-local EMU.
 */
internal fun selectedElementMenuAnchors(
    bounds: RectEMU,
    transform: ElementTransform,
    topGapEmu: Long,
    bottomGapEmu: Long
): Pair<PointEMU, PointEMU> {
    val corners = listOf(bounds.topLeft, bounds.topRight, bounds.bottomLeft, bounds.bottomRight)
        .map { transform.apply(it, bounds.centerX, bounds.centerY) }
    val aabb = RectEMU(
        left = corners.minOf { it.x },
        top = corners.minOf { it.y },
        right = corners.maxOf { it.x },
        bottom = corners.maxOf { it.y }
    )
    val topAnchor = aabb.topCenter.offset(0L, -topGapEmu)
    val bottomAnchor = aabb.bottomCenter.offset(0L, bottomGapEmu)
    return topAnchor to bottomAnchor
}
