package com.starpiece.typen.core.document.testing

import com.starpiece.typen.core.document.formula.FormulaItem
import com.starpiece.typen.core.document.formula.FormulaLayout
import com.starpiece.typen.core.document.formula.MAX_GROUP_DEPTH

/**
 * [FormulaLayout] 의 그룹 중첩 깊이 — 그룹이 없으면 0. [MAX_GROUP_DEPTH] 산정의 근거인 엔진 코퍼스 실측
 * (`FormulaLayoutChecksEngineCorpusTest`)이 쓰는 테스트 도우미다.
 */
fun FormulaLayout.groupDepth(): Int = maxGroupDepth(items)

private fun maxGroupDepth(items: List<FormulaItem>): Int =
    items.maxOfOrNull { if (it is FormulaItem.Group) 1 + maxGroupDepth(it.items) else 0 } ?: 0
