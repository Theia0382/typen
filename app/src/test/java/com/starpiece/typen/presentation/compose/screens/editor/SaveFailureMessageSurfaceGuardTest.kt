package com.starpiece.typen.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.autosave.AutoSaveController
import com.starpiece.typen.application.autosave.SavingState
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.exception.IOException as DomainIOException
import com.starpiece.typen.core.document.testing.saveDocument
import com.starpiece.typen.domain.library.repository.LibraryRepository
import com.starpiece.typen.domain.library.repository.RecoverySnapshotStore
import com.starpiece.typen.domain.library.repository.SaveDocumentOutcome
import com.starpiece.typen.domain.library.repository.SaveFailureStore
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test
import com.starpiece.typen.core.document.testing.TestBodies
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.saveDocument

/**
 * 저장 실패 Snackbar 문면 가드 — 실 [AutoSaveController] 가 만든 실패 상태를 표출 문면 함수에 넣는다.
 *
 * 저장소가 개발자용 메시지(절대 경로 · 문서 ID 가 든)를 실은 예외를 던져도, 사용자에게 보이는 Snackbar
 * 문면에는 내부 ID · 절대 경로가 없고 분류 문면만 있어야 한다(ADR-0189 — Snackbar 는 분류 문면만).
 */
class SaveFailureMessageSurfaceGuardTest {

    /** G-M1: 경로가 든 입출력 실패 → Snackbar 문면은 분류 문면 리터럴, 경로 · 확장자 · 문서 ID 없음 */
    @Test
    fun snackbarMessage_ioFailureWithPath_showsClassifiedTextOnly() = runTest {
        val state = settledFailureStateFor {
            coEvery { it.saveDocument(any(), any(), any()) } throws DomainIOException(LEAKY_MESSAGE)
        }

        val message = composeSaveFailureMessage(state)

        assertThat(message).doesNotContain("/data/")
        assertThat(message).doesNotContain(".typen")
        assertThat(message).doesNotContain("DocumentId(")
        assertThat(message).isEqualTo("저장 실패: 파일을 쓰지 못했습니다. 편집 내용은 복구용으로 보존되었습니다.")
    }

    /** G-M1 대조 leg: 대상 부재 → 기존 고정 문면 그대로 */
    @Test
    fun snackbarMessage_targetAbsent_keepsFixedText() = runTest {
        val state = settledFailureStateFor {
            coEvery { it.saveDocument(any(), any(), any()) } returns SaveDocumentOutcome.TARGET_ABSENT
        }

        assertThat(composeSaveFailureMessage(state)).isEqualTo("저장 실패: 문서가 삭제되어 저장할 수 없습니다.")
    }

    private suspend fun settledFailureStateFor(stub: (LibraryRepository) -> Unit): SavingState.Error {
        val libraryRepository = mockk<LibraryRepository>().also(stub)
        val controller = AutoSaveController(
            itemId = "abc",
            documentVersion = MutableStateFlow(1L),
            currentDocument = { Document.createEmpty() },
            libraryRepository = libraryRepository,
            saveFailureStore = mockk<SaveFailureStore>(relaxed = true),
            recoverySnapshotStore = mockk<RecoverySnapshotStore>(relaxed = true),
            logger = NoOpLogger,
            bodyStore = { TestBodies.store },
        )
        controller.flushNow()
        val state = controller.savingState.value
        assertThat(state).isInstanceOf(SavingState.Error::class.java)
        return state as SavingState.Error
    }

    private companion object {
        const val LEAKY_MESSAGE =
            "Failed to move temporary file to target: /data/user/0/com.starpiece.typen/files/library/abc.typen."
    }
}
