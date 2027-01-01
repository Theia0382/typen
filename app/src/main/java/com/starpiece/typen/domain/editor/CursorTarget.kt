package com.starpiece.typen.domain.editor

import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.Emu

/**
 * cursor 이동 / selection 확장의 목표 위치 표현.
 *
 * **두 변종**:
 * - [Coordinate]: 사용자 좌표 (탭 / 클릭) — Page-local EMU 좌표. LayoutEngine 의 hitTestText
 *   가 `(pageId, pointPageLocal) → (paragraphId, charOffset)` 매핑을 수행합니다.
 * - [Direction]: 키보드 방향 키 — 방향 + granularity 단위. EditorEngine 안에서 현재 cursor
 *   기준 상대 이동량을 계산합니다.
 *
 * @see EditorCommand.MoveCursor
 * @see EditorCommand.ExtendSelection
 * @see <a href="docs/Specs/editor/editor-spec.md">Editor spec §11.1</a>
 */
sealed interface CursorTarget {

    /**
     * 사용자 좌표 (탭 / 클릭 / 드래그) 기반 목표 위치.
     *
     * @property pageId 좌표의 owner [PageId] (PermanentPage 또는 EphemeralPage).
     * @property pointPageLocal Page-local EMU 좌표 (Page 좌상단 = `(0, 0)`).
     * @property basis 좌표를 해석할 문서 — 조작 때 화면에 그려져 있던 문서. `null` 이면 지금 문서로 해석한다
     *   ([LayoutBasis] — 해석 규칙은 엔진 `resolveTextHit` 하나).
     */
    data class Coordinate(
        val pageId: PageId,
        val pointPageLocal: PointEMU,
        val basis: LayoutBasis? = null
    ) : CursorTarget

    /**
     * 키보드 방향 키 기반 목표 위치.
     *
     * @property direction 이동 방향 [MoveDirection].
     * @property granularity 이동 단위 [MoveGranularity].
     * @property goalXInContent 수직 이동([MoveDirection.Up] / [MoveDirection.Down] + [MoveGranularity.Line])의
     *   목표 X 좌표 — contentArea-local EMU. `null` 이면 엔진이 현재 caret 위치의 X 를 새로
     *   캡처한다. 그 외 방향 조합에서는 무시된다.
     */
    data class Direction(
        val direction: MoveDirection,
        val granularity: MoveGranularity,
        val goalXInContent: Emu? = null
    ) : CursorTarget {

        /**
         * [goalXInContent] 를 [goalX] 로 둔 사본 — nullable 칸에 값을 넣는 감싸기가 이 타입 안에서 일어나, 부르는 쪽(프레임 경로의
         * 명령 dispatch)에 감싸는 호출이 남지 않는다.
         */
        fun withGoalX(goalX: Emu): Direction = copy(goalXInContent = goalX)
    }
}

/**
 * cursor / selection 이동 방향.
 *
 * 4 방향 + 라인 / paragraph / document 의 시작 / 끝 위치 단축 이동.
 */
enum class MoveDirection {
    /** 위 (이전 라인). */
    Up,

    /** 아래 (다음 라인). */
    Down,

    /** 왼쪽 (이전 char / word / line / paragraph / page). */
    Left,

    /** 오른쪽 (다음 char / word / line / paragraph / page). */
    Right,

    /**
     * 현재 시각 라인(wrap 라인)의 시작 — bare Home 결선(editor Spec §23.5).
     */
    LineStart,

    /**
     * 현재 시각 라인(wrap 라인)의 끝 — bare End 결선(editor Spec §23.5). 말단 라인은
     * `endCharOffset`, 비말단 라인은 `endCharOffset - 1` (editor Spec §23.4).
     */
    LineEnd,

    /** 현재 paragraph 의 시작. */
    ParagraphStart,

    /** 현재 paragraph 의 끝. */
    ParagraphEnd,

    /**
     * 문서 전체의 시작. 현재 이 값으로 귀착하는 프로덕션 키 바인딩은 없다 — Ctrl+Home 은
     * 뷰포트 전용 첫 페이지 이동([com.starpiece.typen.presentation.compose.screens.editor.CtrlShortcutAction.JumpFirstPage])
     * 으로만 처리된다.
     */
    DocumentStart,

    /**
     * 문서 전체의 끝. 현재 이 값으로 귀착하는 프로덕션 키 바인딩은 없다 — Ctrl+End 는
     * 뷰포트 전용 마지막 페이지 이동([com.starpiece.typen.presentation.compose.screens.editor.CtrlShortcutAction.JumpLastPage])
     * 으로만 처리된다.
     */
    DocumentEnd
}

/**
 * cursor / selection 이동 단위.
 *
 * [MoveDirection] 과 결합하여 이동량을 결정합니다.
 */
enum class MoveGranularity {
    /** 단일 char (좌우 방향 키). */
    Character,

    /** word (Ctrl+좌우 방향 키 — word boundary 기반). */
    Word,

    /** line (상하 방향 키 — wrap 라인 기준). */
    Line,

    /** paragraph (Ctrl+상하 방향 키). */
    Paragraph,

    /** page (Page Up / Page Down). */
    Page
}
