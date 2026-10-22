package com.starpiece.docunote.presentation.compose.toolbar

import com.starpiece.docunote.application.viewmodel.element.LassoKind

/**
 * 올가미 종류 필터에서 [kind] 칸을 켜고 끈 결과 — 켜져 있으면 끄고, 꺼져 있으면 켠다. 켜진 칸이 [kind] 하나뿐이면 끄지 않고 그대로
 * 둔다(올가미가 아무것도 고를 수 없는 상태를 만들지 않는다).
 *
 * @param current 지금 켜진 칸.
 * @param kind 누른 칸.
 * @return 바뀐 켜진 칸 (마지막 하나를 끄려 했으면 [current] 그대로).
 */
internal fun toggledLassoKinds(current: Set<LassoKind>, kind: LassoKind): Set<LassoKind> = when {
    kind !in current -> current + kind
    current.size == 1 -> current
    else -> current - kind
}
