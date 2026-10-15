package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.repository.OpenedDocument
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.repository.RecoverySnapshotMeta
import io.mockk.mockk
import org.junit.Test

/**
 * [resolveEditorEntryScreen] 분기표 가드 — 저장 실패 복구 게이트의 화면 분기 15 행을 수기 리터럴로 고정한다.
 *
 * | load | 조건 | 선택 | 복구본 읽기 | 화면 |
 * |---|---|---|---|---|
 * | Loading | — | — | — | Loading |
 * | NotFound | — | — | — | NotFound |
 * | Success | 복구본 없음 | ACCEPTED | Loaded | DiskEditor(false) |
 * | Success | 복구본 있음 | 미선택 | — | RecoveryProposal(null) |
 * | Success | 복구본 있음 | ACCEPTED | 읽는 중 | ReadingRecovery |
 * | Success | 복구본 있음 | ACCEPTED | Corrupted | DiskEditor(true) |
 * | Success | 복구본 있음 | ACCEPTED | Loaded | RecoveredEditor(true) |
 * | Success | 복구본 있음 | DECLINED | 읽는 중 | DiskEditor(false) |
 * | Error | 항목 · 복구본 있음 | 미선택 | — | RecoveryProposal(cause) |
 * | Error | 항목 · 복구본 있음 | ACCEPTED | 읽는 중 | ReadingRecovery |
 * | Error | 항목 · 복구본 있음 | ACCEPTED | Corrupted | LoadFailed(cause, true) |
 * | Error | 항목 · 복구본 있음 | ACCEPTED | Loaded | RecoveredEditor(false) |
 * | Error | 항목 · 복구본 있음 | DECLINED | — | LoadFailed(cause, false) |
 * | Error | 항목 없음 · 복구본 있음 | 미선택 | — | LoadFailed(cause, false) |
 * | Error | 항목 있음 · 복구본 없음 | 미선택 | — | LoadFailed(cause, false) |
 */
class EditorEntryDecisionTest {

    private val item = mockk<LibraryItem>()
    private val opened = mockk<OpenedDocument>()
    private val recoveredOpened = mockk<OpenedDocument>()
    private val meta = mockk<RecoverySnapshotMeta>()
    private val cause = IllegalStateException("디스크 본을 열지 못함")

    private fun success(recovery: RecoverySnapshotMeta?) =
        LoadResult.Success(item, opened, recovery, anchor = null, pageFlowAxis = PageFlowAxis.VERTICAL)

    private fun error(item: LibraryItem?, recovery: RecoverySnapshotMeta?) =
        LoadResult.Error(cause, item, recovery, anchor = null, pageFlowAxis = PageFlowAxis.VERTICAL)

    private val loaded = RecoveredSnapshotResult.Loaded(recoveredOpened)

    @Test
    fun `로딩과 항목 없음은 선택과 무관하다`() {
        assertThat(resolveEditorEntryScreen(LoadResult.Loading, RecoveryChoice.ACCEPTED, loaded))
            .isEqualTo(EditorEntryScreen.Loading)
        assertThat(resolveEditorEntryScreen(LoadResult.NotFound, null, null))
            .isEqualTo(EditorEntryScreen.NotFound)
    }

    @Test
    fun `디스크 본을 열고 복구본이 없으면 선택과 무관하게 디스크 본 편집이다`() {
        assertThat(resolveEditorEntryScreen(success(recovery = null), RecoveryChoice.ACCEPTED, loaded))
            .isEqualTo(EditorEntryScreen.DiskEditor(recoveryCorrupted = false))
    }

    @Test
    fun `디스크 본을 열고 복구본이 있으면 선택 전에는 제안 · 수락 뒤 읽기 결과로 갈린다`() {
        val load = success(recovery = meta)
        assertThat(resolveEditorEntryScreen(load, null, null))
            .isEqualTo(EditorEntryScreen.RecoveryProposal(loadFailure = null))
        assertThat(resolveEditorEntryScreen(load, RecoveryChoice.ACCEPTED, null))
            .isEqualTo(EditorEntryScreen.ReadingRecovery)
        assertThat(resolveEditorEntryScreen(load, RecoveryChoice.ACCEPTED, RecoveredSnapshotResult.Corrupted))
            .isEqualTo(EditorEntryScreen.DiskEditor(recoveryCorrupted = true))
        assertThat(resolveEditorEntryScreen(load, RecoveryChoice.ACCEPTED, loaded))
            .isEqualTo(EditorEntryScreen.RecoveredEditor(closesDiskOpening = true))
        assertThat(resolveEditorEntryScreen(load, RecoveryChoice.DECLINED, null))
            .isEqualTo(EditorEntryScreen.DiskEditor(recoveryCorrupted = false))
    }

    @Test
    fun `디스크 본을 못 열었어도 항목과 복구본이 있으면 제안하고 수락 뒤 읽기 결과로 갈린다`() {
        val load = error(item = item, recovery = meta)
        assertThat(resolveEditorEntryScreen(load, null, null))
            .isEqualTo(EditorEntryScreen.RecoveryProposal(loadFailure = cause))
        assertThat(resolveEditorEntryScreen(load, RecoveryChoice.ACCEPTED, null))
            .isEqualTo(EditorEntryScreen.ReadingRecovery)
        assertThat(resolveEditorEntryScreen(load, RecoveryChoice.ACCEPTED, RecoveredSnapshotResult.Corrupted))
            .isEqualTo(EditorEntryScreen.LoadFailed(cause, recoveryCorrupted = true))
        assertThat(resolveEditorEntryScreen(load, RecoveryChoice.ACCEPTED, loaded))
            .isEqualTo(EditorEntryScreen.RecoveredEditor(closesDiskOpening = false))
        assertThat(resolveEditorEntryScreen(load, RecoveryChoice.DECLINED, null))
            .isEqualTo(EditorEntryScreen.LoadFailed(cause, recoveryCorrupted = false))
    }

    @Test
    fun `디스크 본을 못 열고 항목이나 복구본이 없으면 로드 실패다`() {
        assertThat(resolveEditorEntryScreen(error(item = null, recovery = meta), null, null))
            .isEqualTo(EditorEntryScreen.LoadFailed(cause, recoveryCorrupted = false))
        assertThat(resolveEditorEntryScreen(error(item = item, recovery = null), null, null))
            .isEqualTo(EditorEntryScreen.LoadFailed(cause, recoveryCorrupted = false))
    }
}
