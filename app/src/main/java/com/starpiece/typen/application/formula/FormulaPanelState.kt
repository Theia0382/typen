package com.starpiece.typen.application.formula

import com.starpiece.typen.core.document.formula.FormulaDiagnostic
import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.formula.FormulaFailureKind
import com.starpiece.typen.core.document.formula.FormulaLayout
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.FormulaTarget

/**
 * 열린 수식 편집 패널의 표시 상태 — [FormulaPanelViewModel.state] 가 낸다(닫히면 null).
 *
 * @property mode 새 수식 넣기인가, 문서의 수식 재편집인가
 * @property source 소스 칸의 typst 수식 소스
 * @property display 인라인 / 블록 선택
 * @property fontSizeHalfPoints 조판 글자 크기(반 포인트) — 열 때 넣을 자리 · 그 수식의 서식에서 정하고 바꾸지 않는다
 * @property runColor 미리보기에서 소스가 색을 정하지 않은 부분의 색(ARGB) — 열 때 서식의 글자 색
 * @property preview 미리보기 그림 — 마지막으로 성공한 조판 결과. 성공한 적이 없으면 null
 * @property previewCurrent [preview] 가 지금 입력의 결과인가 — 아니면(실패 · 조판 대기 · 빈 소스) 흐리게 그린다
 * @property failure 지금 입력의 조판 실패 — 성공 · 대기 중 · 빈 소스면 null
 * @property anchor 카드를 붙일 편집 위치 — 열 때 한 번 정한다
 * @property closing 닫힘 처분 중인가 — 마지막 반영을 끝낼 때까지 카드는 남고 입력을 받지 않는다
 */
data class FormulaPanelState(
    val mode: FormulaPanelMode,
    val source: String,
    val display: FormulaDisplay,
    val fontSizeHalfPoints: Int,
    val runColor: Int,
    val preview: FormulaLayout?,
    val previewCurrent: Boolean,
    val failure: FormulaPanelFailure?,
    val anchor: FormulaPanelAnchor,
    val closing: Boolean,
)

/** 패널을 연 목적. */
enum class FormulaPanelMode {
    /** 넣는 자리에 새 수식을 넣는다 — 첫 성공 조판에서 문서에 들어간다. */
    NEW,

    /** 문서의 수식 하나를 고친다. */
    EDIT,
}

/**
 * 지금 입력의 조판 실패.
 *
 * @property kind 실패 종류 — 소스 오류인지 엔진 사정인지 가른다
 * @property diagnostics 엔진 진단(원문 메시지 · 소스 범위)
 */
data class FormulaPanelFailure(val kind: FormulaFailureKind, val diagnostics: List<FormulaDiagnostic>)

/** 카드를 붙일 편집 위치 — presentation 이 화면 좌표로 바꾼다. */
sealed interface FormulaPanelAnchor {

    /** 새 수식 — 열 때의 커서(선택이 있으면 그 시작) caret 자리. */
    data class Caret(val cursor: Cursor) : FormulaPanelAnchor

    /** 재편집 — 그 수식 글자 자리. */
    data class Formula(val target: FormulaTarget) : FormulaPanelAnchor
}

/** 패널이 닫힌 까닭 — 문서 입력 세션 재개 여부를 가른다. */
enum class FormulaPanelCloseReason {
    /** 앱 안에서 닫음 — 닫기 버튼 · 바깥 tap · back · Esc · Enter. */
    DISMISS,

    /** 편집 화면 일시정지(`ON_PAUSE` — 다른 앱 전환 등). */
    PAUSE,
}

/**
 * 패널 닫힘 완료 신호 — 마지막 반영과 Undo 묶음 확정이 끝난 뒤 한 번 온다.
 *
 * @property resumeImeSession 문서 입력 세션을 다시 켤 것인가 — 열 때 세션이 켜져 있었고 앱 안에서 닫혔으며 닫힘 처분 중에 일시정지가
 *   오지 않았을 때만 참(ADR-0291)
 */
data class FormulaPanelClosed(val resumeImeSession: Boolean)
