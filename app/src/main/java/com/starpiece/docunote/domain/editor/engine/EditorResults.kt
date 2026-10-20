package com.starpiece.docunote.domain.editor.engine

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.Selection

/**
 * 편집 엔진과 그 협력 객체가 남기는 로그의 태그 — 협력 객체로 나뉜 뒤에도 관측 문면이 한 태그로
 * 모이도록 편집 엔진 클래스 단순명을 그대로 쓴다(선례: `EditorViewModel.TAG`).
 */
internal const val EDITOR_ENGINE_LOG_TAG = "EditorEngineImpl"

/**
 * [document] / [cursor] / [selection] 을 입력 그대로 보존한 [ExecutionOutcome.NoOp] 결과 — 실행부의
 * NoOp 강등이 모두 이 함수로 결과를 만든다. [reason] 은 관측 계층이 갈래를 판별하는 문자열이라
 * 호출자가 정한 문면 그대로 싣는다.
 */
internal fun noOpResult(
    document: Document,
    cursor: Cursor,
    selection: Selection,
    reason: String
): EditorResult = EditorResult(
    document = document,
    cursor = cursor,
    selection = selection,
    outcome = ExecutionOutcome.NoOp(reason)
)

/**
 * 문단 식별자가 어느 PermanentPage 에도 해상되지 않는 국면의 공통 강등 (ADR-0031 규정 4 전반부 이행).
 *
 * 발화 자체가 새 결함의 신호다 — ADR-0037 이 유일 잔존 live 생산자(promote 미재매핑)를
 * 소거했으므로 본 경로는 도달 불가 국면의 방어선이다. document / cursor 는 무변동으로
 * 반환된다 (페이지 삭제의 3중 catch 선례와 동형). selection 은 호출자가
 * 전달한 값 그대로 반환되며, selection 인자를 갖지 못하는 명령부(InsertText /
 * DeleteBackward / DeleteForward / InsertParagraphBreak 계열)는 그 명령의 기존 NoOp 반환과
 * 동형으로 `Selection.collapsed(cursor)` 를 전달한다.
 *
 * @param logger 강등 경고를 남길 관측 채널 — 태그는 [EDITOR_ENGINE_LOG_TAG].
 * @param unresolvedParagraphId 실제로 해상에 실패한 문단 id. [cursor] 의 것이 아닐 수 있다
 *   (backspace impact 문단 / selection 끝점) — 사유 문자열·warning 은 이 값을 각인한다.
 * @param commandName 강등을 유발한 명령 이름 — warning 로그의 진단 맥락.
 * @see <a href="/Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약">ADR-0037</a>
 */
internal fun degradeCursorUnresolvable(
    logger: Logger,
    document: Document,
    cursor: Cursor,
    selection: Selection,
    unresolvedParagraphId: ParagraphId,
    commandName: String
): EditorResult {
    logger.warning(
        EDITOR_ENGINE_LOG_TAG,
        "cursor-paragraph-unresolvable(${unresolvedParagraphId.raw}) in $commandName " +
            "— degraded to NoOp (ADR-0031 규정 4)"
    )
    return EditorResult(
        document = document,
        cursor = cursor,
        selection = selection,
        outcome = ExecutionOutcome.NoOp("cursor-paragraph-unresolvable(${unresolvedParagraphId.raw})")
    )
}
