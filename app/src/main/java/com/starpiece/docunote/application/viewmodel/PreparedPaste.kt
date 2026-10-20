package com.starpiece.docunote.application.viewmodel

import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.fragment.FlowFragment

/**
 * 준비가 끝난 흐름 조각 붙여넣기 — [EditorViewModel.pasteFragment] 가 만들고 [EditorViewModel.applyPreparedPaste] 가 적용한다
 * (ADR-0295).
 *
 * @property fragment 수식 결과를 채운 조각
 * @property overrideFormat 진입 때 대기 서식을 소비한 텍스트 서식. 대기 서식이 없었으면 null
 * @property entryVersion 진입 때의 문서 판 — 적용 때 같으면 진입 시점 커서 · 선택 위에서 넣는다
 * @property entryCursor 진입 때의 커서
 * @property entrySelection 진입 때의 선택
 */
data class PreparedPaste(
    val fragment: FlowFragment,
    val overrideFormat: TextFormat?,
    val entryVersion: Long,
    val entryCursor: Cursor,
    val entrySelection: Selection,
)
