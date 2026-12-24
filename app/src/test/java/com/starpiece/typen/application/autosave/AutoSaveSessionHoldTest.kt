package com.starpiece.typen.application.autosave

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.body.BodyStore
import com.starpiece.typen.core.document.body.MemoryBodyStore
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.testing.TestImageLodEncoder
import com.starpiece.typen.data.document.session.SessionBodyStore
import com.starpiece.typen.data.serializer.OpenMode
import com.starpiece.typen.data.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.domain.common.logging.Logger
import com.starpiece.typen.domain.library.repository.LibraryRepository
import com.starpiece.typen.domain.library.repository.NoOpRecoverySnapshotStore
import com.starpiece.typen.domain.library.repository.NoOpSaveFailureStore
import com.starpiece.typen.domain.library.repository.SaveDocumentOutcome
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.FileOutputStream

/**
 * 자동 저장 시도의 세션 보유 — 시도마다 편집 세션 저장소의 보유를 하나 더 얻어 저장에 넘기고, 시도가 끝나면 닫는다. 세션이
 * 이미 닫혔으면 그 시도는 저장 없이 끝난다.
 */
class AutoSaveSessionHoldTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val serializer = TypenDocumentSerializer(TestImageLodEncoder)

    private fun openSession(): SessionBodyStore {
        val file = temp.newFile("doc.typen")
        FileOutputStream(file).use { serializer.serialize(Document.createEmpty(), MemoryBodyStore(), it) }
        return serializer.open(file, OpenMode.EDIT).bodies as SessionBodyStore
    }

    private fun controller(session: BodyStore, repository: LibraryRepository) = AutoSaveController(
        itemId = "item",
        documentVersion = MutableStateFlow(1L),
        currentDocument = { Document.createEmpty() },
        bodyStore = { session },
        libraryRepository = repository,
        saveFailureStore = NoOpSaveFailureStore,
        recoverySnapshotStore = NoOpRecoverySnapshotStore,
        logger = mockk<Logger>(relaxed = true),
    )

    @Test
    fun save_passesAnOwnHold_andClosesItWhenTheAttemptEnds() = runBlocking {
        val session = openSession()
        var received: BodyStore? = null
        var openDuringSave = false
        val repository = mockk<LibraryRepository>(relaxed = true)
        coEvery { repository.saveDocument(any(), any(), any()) } answers {
            received = thirdArg()
            // 저장 중에는 편집 화면의 보유가 닫혀도 세션이 열려 있다
            session.close()
            openDuringSave = session.containerForTest != null
            SaveDocumentOutcome.SAVED
        }

        controller(session, repository).flushNow()

        assertThat(received).isNotNull()
        assertThat(received).isNotSameInstanceAs(session)
        assertThat(openDuringSave).isTrue()
        assertThat(session.containerForTest).isNull()
    }

    @Test
    fun save_onAClosedSession_isSkippedWithoutSaving() = runBlocking {
        val session = openSession()
        session.close()
        val repository = mockk<LibraryRepository>(relaxed = true)
        val controller = controller(session, repository)

        controller.flushNow()

        coVerify(exactly = 0) { repository.saveDocument(any(), any(), any()) }
        assertThat(controller.savingState.value).isEqualTo(SavingState.Idle)
    }
}
