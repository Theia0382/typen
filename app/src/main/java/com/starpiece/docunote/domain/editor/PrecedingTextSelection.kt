package com.starpiece.docunote.domain.editor

/**
 * 커서 문단 안에서 커서 바로 앞 [length] 자를 덮는 선택 — "커서 앞 N자" 범위의 단일 산출 지점.
 *
 * anchor 는 같은 문단의 `cursor.charOffset - length`, focus 는 [cursor] 다. 커서 앞 대체
 * ([EditorCommand.ReplaceTextBeforeCursor]) · 커서 앞 서식 적용
 * ([EditorCommand.ApplyTextFormatToPrecedingText]) 의 실행 범위와, 대체 명령이 대기 서식을 소비할 때
 * ViewModel 이 쓰는 base 서식 범위가 모두 이 함수로 만들어진다 — 세 곳이 같은 범위를 본다.
 *
 * 문단 경계를 넘지 않는다. 범위가 커서 문단 안에 다 들어가지 않거나 비어 있으면 `null` 이다.
 *
 * @param cursor 범위의 끝(focus)이 될 커서.
 * @param length 커서 앞 글자 수.
 * @return `1 <= length <= cursor.charOffset` 이면 그 범위의 선택, 아니면 `null`.
 */
internal fun precedingTextSelection(cursor: Cursor, length: Int): Selection? {
    if (length < 1 || length > cursor.charOffset) return null
    return Selection(
        anchor = Cursor(cursor.paragraphId, cursor.charOffset - length),
        focus = cursor
    )
}
