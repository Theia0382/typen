package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerType
import com.starpiece.docunote.domain.common.input.PointerKind
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.presentation.gesture.GrabBase
import com.starpiece.docunote.presentation.rendering.PageLocalHit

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
fun Offset.toPointPx(): PointPx = PointPx(x, y)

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
 * presentation [PageLocalHit] → 엔진-local [GrabBase] 분해 변환.
 *
 * 두 타입이 담는 실데이터 `(PageId, PointEMU)` 가 동일하므로 동등 분해다. 엔진이 presentation
 * `PageLocalHit` 을 참조하지 않도록 어댑터가 이 변환을 수행한다.
 */
fun PageLocalHit.toGrabBase(): GrabBase = GrabBase(pageId, point)
