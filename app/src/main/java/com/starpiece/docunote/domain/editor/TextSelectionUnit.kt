package com.starpiece.docunote.domain.editor

/**
 * 지점 기반 텍스트 선택이 겨냥하는 범위 단위.
 *
 * long-press(단일 tap 유래) 는 [Word], 더블탭 escalation 은 [Sentence], 트리플탭 이상은
 * [Paragraph] 로 사상된다 — 사상 자체는 presentation 어댑터(tap 횟수 판정)의 책임이고, 본
 * enum 은 도메인 명령(`EditorCommand.SelectTextUnitAt`)이 산출할 범위의 종류만 표현한다.
 */
enum class TextSelectionUnit {
    /** 단어 경계(`java.text.BreakIterator` word instance) 범위. */
    Word,

    /** 문장 경계(`java.text.BreakIterator` sentence instance) 범위. */
    Sentence,

    /** 지점이 속한 문단 전체 범위. */
    Paragraph
}
