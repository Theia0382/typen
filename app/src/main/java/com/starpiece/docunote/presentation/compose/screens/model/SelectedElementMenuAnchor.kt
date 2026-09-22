package com.starpiece.docunote.presentation.compose.screens.model

import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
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
 * # anchor 정의 — 회전 AABB 상하 중앙 ∓ 회전 핸들 오프셋
 *
 * 1. `bounds` 의 4꼭짓점(topLeft/topRight/bottomLeft/bottomRight)에 [ElementTransform.apply] 를
 *    적용합니다(pivot = `bounds` 중심) — element 가 실제로 화면에 보이는 가시 기하(S1')를 얻습니다.
 * 2. 변환된 4점의 min/max 로 축 정렬 경계 상자(AABB)를 구성합니다. **AABB 산출의 단일 소유 지점은
 *    이 함수입니다** — 코드베이스에 변환 AABB 산출 선례가 없고(신규 도입), min/max 구성이므로
 *    `left ≤ right`·`top ≤ bottom` 이 항상 성립해 [RectEMU] 의 좌표 순서 불변식을 별도 검사 없이
 *    만족합니다(빈 rect·역전 rect 가 구조적으로 발생하지 않음).
 * 3. AABB 의 상단/하단 중앙에서 [HandlePosition.ROTATION_HANDLE_OFFSET](180000 EMU ≈ 5mm)만큼
 *    각각 위/아래로 물러난 점을 상단/하단 anchor 로 반환합니다.
 *
 * 어떤 회전 각도에서도 회전 핸들이 AABB 상단을 넘어 돌출하는 양은 이 오프셋 이하이므로(원 중심에서
 * 핸들까지 `h/2 + K`, AABB 상단까지 `(w/2)|sin θ| + (h/2)|cos θ|` — 차는 `K·cos θ − (w/2)|sin θ| ≤
 * K`), 메뉴 하단은 어떤 각도에서도 회전 핸들을 덮지 않습니다(등호는 `θ = 0`, 이때 정확히 접함).
 * 신규 상수는 0 입니다 — `ROTATION_HANDLE_OFFSET` 을 그대로 재사용합니다.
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
    val offset = HandlePosition.ROTATION_HANDLE_OFFSET.toLong()
    val topAnchor = aabb.topCenter.offset(0L, -offset)
    val bottomAnchor = aabb.bottomCenter.offset(0L, offset)
    return topAnchor to bottomAnchor
}
