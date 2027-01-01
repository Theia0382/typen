package com.starpiece.typen.presentation.compose.screens.input

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.core.rendering.PageLocalHit
import com.starpiece.typen.domain.common.input.PointerKind
import com.starpiece.typen.presentation.gesture.GrabBase

/**
 * 어댑터(`EditorInputLayer`)와 순수 제스처 엔진(`presentation/gesture/`) 사이의 경계 변환 helper.
 *
 * 엔진은 도메인 어휘(`PointPx` / `PointerKind` / `GrabBase`)만 받으므로, Compose 입력 타입
 * (`Offset` / `PointerType`)과 presentation `PageLocalHit` 을 도메인 어휘로 변환하는 책임은
 * 어댑터(이 파일)에 둔다. 엔진 코어는 이 helper 를 호출하지 않는다 — 따라서 androidx 를 import 하는
 * 이 파일은 엔진 패키지(`presentation/gesture/`, androidx import 0)와 분리되어 어댑터-인접 위치에 둔다.
 */

/**
 * Compose [Offset](화면 px) → 도메인 [PointPx](화면 px). 좌표값을 그대로 보존한다.
 */
fun Offset.toPointPx(): PointPx = PointPx(Px(x), Px(y))

/**
 * Compose [PointerType] → 도메인 [PointerKind] 1:1 변환.
 *
 * `Touch → Touch`, `Stylus → Stylus`, `Eraser → Eraser`, `Mouse → Mouse`,
 * 그 외(알 수 없는 종류) → [PointerKind.Unknown].
 */
fun PointerType.toPointerKind(): PointerKind = when (this) {
    PointerType.Touch -> PointerKind.Touch
    PointerType.Stylus -> PointerKind.Stylus
    PointerType.Eraser -> PointerKind.Eraser
    PointerType.Mouse -> PointerKind.Mouse
    else -> PointerKind.Unknown
}

/**
 * 첫 down 의 입력 포인터 종류 해상 — 플랫폼 포인터 종류와 그 프레임의 버튼 상태로 [PointerKind] 를 정한다.
 *
 * 측면 버튼(`BUTTON_STYLUS_PRIMARY`)을 누른 채 닿은 스타일러스는 [PointerKind.Eraser](지우개 입력)다 — 지우개 끝과 같이
 * 지운다. 그 밖은 [toPointerKind] 의 1:1 변환이다. Compose `isPrimaryPressed` 는 마우스 좌클릭(`BUTTON_PRIMARY`)도 참이라
 * 스타일러스일 때만 측면 버튼으로 읽는다. 둘째 버튼(`BUTTON_STYLUS_SECONDARY`)은 보지 않는다. 첫 down 한 번만 해상한다 —
 * 획 도중 측면 버튼을 누르거나 떼도 그 gesture 는 손 뗄 때까지 첫 down 의 종류로 간다.
 *
 * @param type 첫 down 의 플랫폼 포인터 종류
 * @param buttons 첫 down 프레임의 버튼 상태
 * @return 엔진 진입 판정과 실행 인자 선택(지우개 끝 설정 · 손가락 판정 추적기)이 쓰는 포인터 종류
 */
fun resolveInputPointerKind(type: PointerType, buttons: PointerButtons): PointerKind =
    if (type == PointerType.Stylus && buttons.isPrimaryPressed) PointerKind.Eraser else type.toPointerKind()

/**
 * presentation [PageLocalHit] → 엔진-local [GrabBase] 분해 변환.
 *
 * 두 타입이 담는 실데이터 `(PageId, PointEMU)` 가 동일하므로 동등 분해다. 엔진이 presentation
 * `PageLocalHit` 을 참조하지 않도록 어댑터가 이 변환을 수행한다.
 */
fun PageLocalHit.toGrabBase(): GrabBase = GrabBase(pageId, point)
