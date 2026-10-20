package com.starpiece.docunote.domain.formula

/**
 * 그룹 중첩 깊이의 상한 — 렌더러가 그룹을 재귀로 그리므로 스택을 지키는 기술 가드다(ADR-0296).
 *
 * 값은 실제 엔진 출력의 깊이를 잰 값(`FormulaLayoutChecksEngineCorpusTest` 의 코퍼스 최대 깊이)의 넉넉한 배수다 — 정상 수식을
 * 거르지 않는다. 크기 정책이 아니다.
 */
const val MAX_GROUP_DEPTH: Int = 64

/**
 * 조판 결과의 형상이 렌더러가 그리기에 맞는가 — 클립보드 붙여넣기 표현을 해독할 때 결과마다 건다(ADR-0296).
 *
 * 다른 앱이 extras 키와 평문을 맞춰 심은 표현도 해독 · 평문 대조를 통과하고, 결과 유효 판정 키는 공개 값으로 맞출 수 있다. 그래서
 * 렌더러로 바로 가는 값 중 앱을 멈추거나 그리기를 정의되지 않게 만드는 것을 여기서 거른다:
 *
 * - 그룹 중첩 깊이 ≤ [MAX_GROUP_DEPTH] — 렌더러의 재귀(그룹 → 항목 → 그룹). 검사 자신도 상한을 넘는 순간 더 내려가지 않는다
 * - 변환 행렬 계수(sx · ky · kx · sy)와 선 이음 한계(miter)가 유한 — 행렬 · 선 Paint 에 NaN · 무한대가 들어가지 않게
 * - 글자 크기 > 0, 선 굵기 ≥ 0, 점선 간격 각각 ≥ 0 — 글자 크기 · 선 굵기 · 점선 효과로 바로 가는 값
 *
 * 글리프 배열 길이 일치는 [FormulaItem.Glyphs] 의 init 이 이미 강제한다. advance · ascent · descent 의 부호는 보지 않는다 —
 * ascent · descent 는 잉크 경계라 잉크가 baseline 한쪽에만 있는 정상 수식(빼기 기호 · 프라임 등)에서 음수일 수 있고, 렌더러가
 * 이 값으로 Paint · 행렬을 만들지 않는다.
 */
fun FormulaLayout.isWellFormed(): Boolean = itemsWellFormed(items, depth = 0)

/**
 * [items] 가 놓인 그룹 깊이가 [depth] 일 때 모두 형상이 맞는가. 그룹 안 항목은 [depth] + 1 에 놓인다.
 */
private fun itemsWellFormed(items: List<FormulaItem>, depth: Int): Boolean = items.all { item ->
    when (item) {
        is FormulaItem.Glyphs -> item.size > 0
        is FormulaItem.Shape -> item.stroke?.let(::strokeWellFormed) ?: true
        is FormulaItem.Group ->
            depth + 1 <= MAX_GROUP_DEPTH && transformWellFormed(item.transform) && itemsWellFormed(item.items, depth + 1)
    }
}

private fun strokeWellFormed(stroke: FormulaStroke): Boolean =
    stroke.thickness >= 0 && stroke.miterLimit.isFinite() && stroke.dash.all { it >= 0 }

private fun transformWellFormed(transform: FormulaTransform): Boolean =
    transform.sx.isFinite() && transform.ky.isFinite() && transform.kx.isFinite() && transform.sy.isFinite()

/** [FormulaLayout] 의 그룹 중첩 깊이 — 그룹이 없으면 0. [MAX_GROUP_DEPTH] 산정의 실측에 쓴다. */
internal fun FormulaLayout.groupDepth(): Int = maxGroupDepth(items)

private fun maxGroupDepth(items: List<FormulaItem>): Int =
    items.maxOfOrNull { if (it is FormulaItem.Group) 1 + maxGroupDepth(it.items) else 0 } ?: 0
