package com.starpiece.typen.application.viewstate

import com.starpiece.typen.document.TextAlignment
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.Pt
import com.starpiece.typen.document.ParagraphFormat

/**
 * HOME 툴바의 텍스트 서식 표시 상태 — 편집 화면이 문서 · 커서 · 선택 · 대기 서식에서 매번
 * 산출하는 파생값이며(editor Spec §11.4), 어떤 ViewModel 도 이 상태를 보유하지 않는다.
 *
 * 선택 범위의 서식이 섞였을 때(혼합)의 표시 규칙(ADR-0187):
 * - 굵게 · 기울임 · 밑줄 · 취소선은 범위 전체가 그 속성일 때만 `true` — 섞이면 `false`
 * - 글자 크기는 섞이면 `null` (크기 칸 빈 칸)
 * - 글자 색은 섞이면 `null` ("정해진 색 없음") — 사용자 지정 색 편집은 [customStartColor] 에서 시작
 *
 * 문단 서식(정렬 · 줄 간격)도 같은 원칙이다 — 선택 범위의 문단들이 모두 같은 값일 때만 그 값, 섞이면 `null`
 * (ADR-0267). 범위는 문단 서식 적용과 같은 정의(끝 char offset 이 0 이어도 끝 문단 포함)이고, 선택이 없으면
 * 커서 문단의 값이다.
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
 * @property currentAlignment 문단 정렬, 혼합이면 `null` (정렬 버튼이 모두 꺼진다).
 * @property currentLineSpacing 줄 간격 배수, 혼합이면 `null` (줄 간격 칸이 빈 칸).
 */
data class FormattingViewState(
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val isStrikethrough: Boolean = false,
    val fontSize: Pt? = TextFormat.DEFAULT_FONT_SIZE,
    val color: Int? = TextFormat.DOCUMENT_DEFAULT.color,
    val customStartColor: Int = TextFormat.DOCUMENT_DEFAULT.color,
    val currentAlignment: TextAlignment? = TextAlignment.LEFT,
    val currentLineSpacing: Float? = ParagraphFormat.DEFAULT_LINE_SPACING
) {
    companion object {
        /**
         * 저장 필드의 반 포인트 글자 크기 → [fontSize] 칸의 값(혼합이면 `null` 그대로). nullable 칸에 넣는 감싸기가 이 타입 안에서
         * 일어나 부르는 쪽(편집 화면)에 감싸는 호출이 남지 않는다.
         */
        fun fontSizeOf(halfPoints: Int?): Pt? = if (halfPoints == null) null else TextFormat.fontSizeFromHalfPoints(halfPoints)
    }
}
