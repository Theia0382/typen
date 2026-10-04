package com.starpiece.docunote.application.viewstate

import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.model.FontSizePresets

/**
 * HOME 툴바의 텍스트 서식 표시 상태 — 편집 화면이 문서 · 커서 · 선택 · 대기 서식에서 매번
 * 산출하는 파생값이며(editor Spec §11.4), 어떤 ViewModel 도 이 상태를 보유하지 않는다.
 *
 * 선택 범위의 서식이 섞였을 때(혼합)의 표시 규칙(ADR-0187):
 * - 굵게 · 기울임 · 밑줄 · 취소선은 범위 전체가 그 속성일 때만 `true` — 섞이면 `false`
 * - 글자 크기는 섞이면 `null` (크기 칸 빈 칸)
 * - 글자 색은 섞이면 `null` ("정해진 색 없음") — 사용자 지정 색 편집은 [customStartColor] 에서 시작
 *
 * 글꼴 패밀리는 표시하는 컨트롤이 없어 두지 않는다.
 *
 * @property isBold 굵게 켜짐 표시.
 * @property isItalic 기울임 켜짐 표시.
 * @property isUnderline 밑줄 켜짐 표시.
 * @property isStrikethrough 취소선 켜짐 표시.
 * @property fontSize 글자 크기(포인트), 혼합이면 `null`.
 * @property color 글자 색(ARGB), 혼합이면 `null`.
 * @property customStartColor 사용자 지정 색 편집의 시작 색(ARGB) — 혼합이면 선택 범위의 첫 보이는
 *   글자 색, 아니면 [color] 와 같다.
 * @property currentAlignment 커서 문단의 정렬.
 */
data class FormattingViewState(
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val isStrikethrough: Boolean = false,
    val fontSize: Float? = FontSizePresets.DEFAULT,
    val color: Int? = DEFAULT_TEXT_COLOR,
    val customStartColor: Int = DEFAULT_TEXT_COLOR,
    val currentAlignment: TextAlignment = TextAlignment.LEFT
) {
    private companion object {
        /** 문서 기본 글자색(검정) — [com.starpiece.docunote.domain.document.model.TextFormat] 기본값과 같다. */
        const val DEFAULT_TEXT_COLOR: Int = 0xFF000000.toInt()
    }
}
