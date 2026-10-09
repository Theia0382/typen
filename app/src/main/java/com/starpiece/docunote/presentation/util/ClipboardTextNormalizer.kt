package com.starpiece.docunote.presentation.util

/**
 * 클립보드에서 읽은 plain text 의 개행을 도메인 개행 SSoT(`\n` 단일)로 정규화한다.
 *
 * `\r\n`(Windows) → `\n`, 단독 `\r`(구 Mac) → `\n`. `\r\n` 을 `\r` 보다 먼저 치환해
 * 순서를 지켜야 `\r\n` 이 `\n\n` 으로 이중 치환되지 않는다.
 *
 * `EditorEngineImpl.executeInsertTextWithLineBreaks` 는 `text.split('\n')` 로 문단을
 * 나누므로, 정규화하지 않은 `\r\n`/`\r` 은 문단 경계 인식 실패 또는 잔존 `\r` 문자로
 * 이어진다. 붙여넣기 host helper(`MainActivity.handlePasteFromHost`)가 이 함수를
 * `InsertText` dispatch 직전에 호출한다.
 */
internal fun normalizeClipboardLineBreaks(text: String): String =
    text.replace("\r\n", "\n").replace('\r', '\n')
