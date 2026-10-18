package com.starpiece.docunote.domain.layout.model

import com.starpiece.docunote.domain.formula.FormulaLayout

/**
 * 줄 안 인라인 수식 한 자리의 상자 — 줄바꿈 · 줄 높이 · hit · 렌더가 함께 쓰는 크기와 그릴 결과.
 *
 * 모든 길이는 EMU, baseline 기준이다. [layout] 이 null 이면 유효한 조판 결과가 없다(조판 전 · 실패 · 무효) — 그 자리는
 * 자리 표지로 재고 그린다. 상자는 레이아웃 시점에 한 번 정해 [LineSegment.formula] 로 hit · 렌더에 전달한다.
 *
 * @property advance 수식 폭
 * @property ascent baseline 위 높이
 * @property descent baseline 아래 깊이
 * @property layout 그릴 조판 결과. 자리 표지면 null
 */
data class FormulaBox(
    val advance: Long,
    val ascent: Long,
    val descent: Long,
    val layout: FormulaLayout?,
)
