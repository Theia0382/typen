package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.TestBodies
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.data.serializer.OpenMode
import com.starpiece.docunote.domain.document.body.BodyKey
import com.starpiece.docunote.domain.document.body.BodyOrigins
import com.starpiece.docunote.domain.document.body.BodyStore
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.repository.OpenedDocument
import com.starpiece.docunote.domain.library.model.SaveFailureKind
import com.starpiece.docunote.domain.library.model.SaveFailureReason
import com.starpiece.docunote.domain.library.repository.RecoverySnapshotMeta
import com.starpiece.docunote.domain.library.repository.RecoverySnapshotStore
import com.starpiece.docunote.domain.library.repository.SaveFailureRecord
import com.starpiece.docunote.domain.library.repository.SaveFailureStore
import com.starpiece.docunote.presentation.compose.screens.PageThumbnailPanelTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.LocalUptimeClock
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.loadKoinModules
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.OutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Editor 화면 진입이 연 문서(본문 저장소 보유)를 남기지 않는지 잰다 — 설치된 열기는 ViewModel 이 쥐고(진입이 닫지 않는다),
 * 설치되지 않은 열기는 정확히 한 번 닫힌다. 실 [EditorScreenHost] 와 실 DI 그래프 위에서, 열기마다 닫힘 횟수를 세는 저장소를
 * 돌려주는 직렬화기로 바꾼다.
 *
 * | leg | 진입 | 디스크 본 열기의 닫힘 |
 * |---|---|---|
 * | 복구 설치 | "복구" 선택 → 복구 문서 설치 | 1 (쓰이지 않는다) — 복구 문서는 0 |
 * | 복구 제안 중 이탈 | 제안이 뜬 채 화면이 사라짐 | 1 |
 * | Main 복귀 전 취소 | 열기가 끝나기 전에 화면이 사라지고 열기가 그 뒤 끝남 | 1 |
 * | 대조: 표준 설치 | 디스크 본 설치 | 0 (ViewModel 이 쥔다) |
 * | 대조: 재생성 설치 no-op | 같은 ViewModel 위에 화면이 다시 열림 | 첫 열기 0 · 둘째 열기 1 |
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class EditorOpenedDocumentReleaseTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val shown = mutableStateOf(true)

    @Test
    fun recoveryInstalled_closesTheUnusedDiskOpening() {
        val document = PageNavigationGuardHarness.buildStaticDocumentWithImage().document
        val serializer = CountingSerializer(document)
        val snapshot = CountingBodyStore()
        PageNavigationGuardHarness.startTestKoin(document)
        overrideStores(serializer, ProposingRecoveryStore(OpenedDocument(document, snapshot)))

        hostEditor(ViewModelStore())
        acceptRecovery()
        awaitEditorPanel()
        composeTestRule.waitForIdle()

        assertWithMessage("복구 문서를 설치하면 쓰이지 않는 디스크 본 열기를 닫아야 한다")
            .that(serializer.openings.single().closes.get()).isEqualTo(1)
        assertWithMessage("대조 — 설치된 복구 문서는 진입이 닫지 않는다").that(snapshot.closes.get()).isEqualTo(0)
    }

    @Test
    fun leavingDuringTheRecoveryProposal_closesTheDiskOpening() {
        val document = PageNavigationGuardHarness.buildStaticDocumentWithImage().document
        val serializer = CountingSerializer(document)
        PageNavigationGuardHarness.startTestKoin(document)
        overrideStores(serializer, ProposingRecoveryStore(OpenedDocument(document, CountingBodyStore())))

        hostEditor(ViewModelStore())
        awaitRecoveryProposal()
        shown.value = false
        composeTestRule.waitForIdle()

        assertWithMessage("복구 제안 중 화면이 사라지면 설치되지 않은 디스크 본 열기를 닫아야 한다")
            .that(serializer.openings.single().closes.get()).isEqualTo(1)
    }

    @Test
    fun cancelledBeforeReturningToMain_closesTheOpening() {
        val document = PageNavigationGuardHarness.buildStaticDocumentWithImage().document
        val serializer = CountingSerializer(document, gated = true)
        PageNavigationGuardHarness.startTestKoin(document)
        overrideStores(serializer, recovery = null)

        hostEditor(ViewModelStore())
        assertWithMessage("전제 — 열기가 시작돼야 한다").that(serializer.entered.await(WAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue()
        shown.value = false
        composeTestRule.waitForIdle()
        serializer.release.countDown()
        composeTestRule.waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) {
            serializer.openings.singleOrNull()?.closes?.get() == 1
        }

        assertWithMessage("결과가 버려진 열기는 정확히 한 번 닫혀야 한다")
            .that(serializer.openings.single().closes.get()).isEqualTo(1)
    }

    @Test
    fun standardInstall_keepsTheOpening_andARecreatedNoOpInstallClosesItsOwn() {
        val document = PageNavigationGuardHarness.buildStaticDocumentWithImage().document
        val serializer = CountingSerializer(document)
        PageNavigationGuardHarness.startTestKoin(document)
        overrideStores(serializer, recovery = null)
        val viewModels = ViewModelStore()

        hostEditor(viewModels)
        awaitEditorPanel()
        shown.value = false
        composeTestRule.waitForIdle()
        shown.value = true
        awaitEditorPanel()
        composeTestRule.waitForIdle()

        assertWithMessage("전제 — 열기 둘(첫 진입 · 재생성)").that(serializer.openings).hasSize(2)
        assertWithMessage("대조 — 설치된 첫 열기는 ViewModel 이 쥔다(진입이 닫지 않는다)")
            .that(serializer.openings[0].closes.get()).isEqualTo(0)
        assertWithMessage("대조 — 재생성의 설치 no-op 열기는 한 번 닫힌다")
            .that(serializer.openings[1].closes.get()).isEqualTo(1)
    }

    // ============================================================
    // 하니스
    // ============================================================

    private fun overrideStores(serializer: DocumentSerializer, recovery: RecoverySnapshotStore?) {
        loadKoinModules(
            module {
                single<DocumentSerializer> { serializer }
                single<SaveFailureStore> { NoRecordSaveFailureStore }
                if (recovery != null) single<RecoverySnapshotStore> { recovery }
            },
        )
    }

    /** [PageNavigationGuardHarness.hostEditor] 와 같은 조립 — [shown] 이 거짓이면 호스트를 뺀다(화면 이탈). */
    private fun hostEditor(store: ViewModelStore) {
        val owner = object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = store
        }
        val koin = GlobalContext.get()
        composeTestRule.setContent {
            KoinContext(context = koin) {
                CompositionLocalProvider(
                    LocalViewModelStoreOwner provides owner,
                    LocalTextClipboardHost provides FailingTextClipboardHost,
                    LocalUptimeClock provides { composeTestRule.mainClock.currentTime },
                ) {
                    if (shown.value) EditorScreenHost(itemId = PageNavigationGuardHarness.ITEM_ID, onNavigateUp = {})
                }
            }
        }
    }

    private fun awaitRecoveryProposal() {
        composeTestRule.waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) {
            composeTestRule.onAllNodes(hasText(RECOVER_BUTTON_TEXT)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun acceptRecovery() {
        awaitRecoveryProposal()
        composeTestRule.onNodeWithText(RECOVER_BUTTON_TEXT).performClick()
    }

    private fun awaitEditorPanel() {
        composeTestRule.waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) {
            composeTestRule.onAllNodesWithTag(PageThumbnailPanelTestTags.PANEL).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** 닫힘 횟수를 세는 본문 저장소 — 나머지는 테스트 공용 저장소에 넘긴다. */
    private class CountingBodyStore : BodyStore by TestBodies.store {
        val closes = AtomicInteger()

        override suspend fun load(keys: Collection<BodyKey>) = TestBodies.store.load(keys)

        override fun close() {
            closes.incrementAndGet()
        }
    }

    /** 열기마다 [document] 와 새 [CountingBodyStore] 를 돌려주는 직렬화기 — [gated] 면 열기가 [release] 까지 멈춘다. */
    private class CountingSerializer(private val document: Document, private val gated: Boolean = false) : DocumentSerializer {
        val openings = CopyOnWriteArrayList<CountingBodyStore>()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)

        override fun serialize(document: Document, origins: BodyOrigins, output: OutputStream) = Unit

        override fun open(file: File, mode: OpenMode): OpenedDocument {
            entered.countDown()
            if (gated) release.await(WAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            return OpenedDocument(document, CountingBodyStore().also { openings += it })
        }
    }

    /** 제시 가능한 스냅샷 하나를 두고 본문 읽기는 [snapshot] 을 돌려준다. */
    private class ProposingRecoveryStore(private val snapshot: OpenedDocument) : RecoverySnapshotStore {
        override suspend fun record(itemId: String, document: Document, origins: BodyOrigins, failedAt: Long, reason: SaveFailureReason) = Unit
        override suspend fun findProposable(itemId: String): RecoverySnapshotMeta =
            RecoverySnapshotMeta(failedAt = 1L, reason = SaveFailureReason(SaveFailureKind.WRITE_FAILED, null))
        override suspend fun readDocument(itemId: String): OpenedDocument = snapshot
        override suspend fun clear(itemId: String) = Unit
        override suspend fun <T> rewriteMainPreservingLineage(itemId: String, write: suspend () -> T): T = write()
        override suspend fun purgeOrphans(liveItemIds: Set<String>) = Unit
    }

    private object NoRecordSaveFailureStore : SaveFailureStore {
        override suspend fun record(itemId: String, record: SaveFailureRecord) = Unit
        override suspend fun clear(itemId: String) = Unit
        override suspend fun get(itemId: String): SaveFailureRecord? = null
    }

    private companion object {
        const val WAIT_TIMEOUT_MS = 10_000L
        const val RECOVER_BUTTON_TEXT = "복구"
    }
}
