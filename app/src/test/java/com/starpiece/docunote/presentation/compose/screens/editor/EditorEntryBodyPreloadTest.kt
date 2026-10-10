package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.runtime.CompositionLocalProvider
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
import com.starpiece.docunote.domain.document.body.BodyUnavailableException
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ImageElement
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
import org.robolectric.shadows.ShadowToast
import java.io.File
import java.io.OutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * Editor 화면 진입이 문서를 설치하기 전에 그 문서의 모든 원본을 올리는지, 복구 진입에서 원본을 올리지 못하면 복구 사이드카를
 * 소거하고 디스크 본으로 들어가는지 잰다 — 실 [EditorScreenHost] 와 실 DI 그래프 위에서, 열린 문서의 본문 저장소만 올리기
 * 호출을 기록하는 대역으로 바꾼다.
 *
 * | leg | 진입 | 단언 |
 * |---|---|---|
 * | 표준 | 디스크 본 열기 | 편집 화면이 뜰 때 그 열기의 저장소가 받은 첫 올리기 = 문서의 이미지 원본 키 하나 |
 * | 복구 성공 | "복구" 선택 · 스냅샷 원본 올리기 성공 | 스냅샷 저장소가 받은 첫 올리기 = 같은 키 하나, 사이드카 소거 0, 스냅샷 닫힘 0 |
 * | 복구 실패 | "복구" 선택 · 스냅샷 원본 올리기 실패 | 사이드카 소거 1, 스냅샷 닫힘 1, 손상 Toast, 디스크 본 편집 화면 |
 *
 * 기대 키는 fixture 가 놓은 이미지 element 의 원본 키다(문서에서 키 집합을 다시 산출하지 않는다).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class EditorEntryBodyPreloadTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun standardEntry_loadsEveryBodyBeforeTheEditorAppears() {
        val document = PageNavigationGuardHarness.buildStaticDocumentWithImage().document
        val opened = RecordingBodyStore(failLoad = false)
        PageNavigationGuardHarness.startTestKoin(document)
        loadKoinModules(module { single<DocumentSerializer> { SerializerOpening(document, opened) } })

        hostEditor()
        awaitEditorPanel()

        assertWithMessage("표준 진입 — 편집 화면이 뜨기 전에 연 문서의 모든 원본을 올려야 한다")
            .that(opened.loads.firstOrNull()).isEqualTo(setOf<BodyKey>(imageKeyOf(document)))
    }

    @Test
    fun recoveryEntry_loadsEveryRecoveredBodyBeforeTheEditorAppears() {
        val document = PageNavigationGuardHarness.buildStaticDocumentWithImage().document
        val snapshot = RecordingBodyStore(failLoad = false)
        val recovery = FakeRecoveryStore(OpenedDocument(document, snapshot))
        PageNavigationGuardHarness.startTestKoin(document)
        overrideStores(recovery)

        hostEditor()
        acceptRecovery()
        awaitEditorPanel()

        assertWithMessage("복구 진입 — 편집 화면이 뜨기 전에 스냅샷의 모든 원본을 올려야 한다")
            .that(snapshot.loads.firstOrNull()).isEqualTo(setOf<BodyKey>(imageKeyOf(document)))
        assertWithMessage("대조 — 올리기가 성공하면 사이드카를 소거하지 않는다").that(recovery.clears.get()).isEqualTo(0)
        assertWithMessage("대조 — 설치된 스냅샷은 진입이 닫지 않는다").that(snapshot.closes.get()).isEqualTo(0)
    }

    @Test
    fun recoveryEntry_bodyLoadFails_cullsTheSidecarAndFallsBackToTheDiskDocument() {
        val document = PageNavigationGuardHarness.buildStaticDocumentWithImage().document
        val snapshot = RecordingBodyStore(failLoad = true)
        val recovery = FakeRecoveryStore(OpenedDocument(document, snapshot))
        PageNavigationGuardHarness.startTestKoin(document)
        overrideStores(recovery)

        hostEditor()
        acceptRecovery()
        awaitEditorPanel()
        composeTestRule.waitForIdle()

        assertWithMessage("전제 — 스냅샷 원본 올리기를 시도했어야 한다").that(snapshot.loads).hasSize(1)
        assertWithMessage("올리기 실패 — 사이드카를 소거해야 한다(남기면 다음 진입에서 다시 제안된다)")
            .that(recovery.clears.get()).isEqualTo(1)
        assertWithMessage("올리기 실패 — 연 스냅샷을 닫아야 한다").that(snapshot.closes.get()).isEqualTo(1)
        assertWithMessage("올리기 실패 — 손상으로 표출해야 한다")
            .that(ShadowToast.getTextOfLatestToast()).isEqualTo(CORRUPTED_TOAST_TEXT)
    }

    // ============================================================
    // 하니스
    // ============================================================

    private fun overrideStores(recovery: RecoverySnapshotStore) {
        loadKoinModules(
            module {
                single<SaveFailureStore> { NoRecordSaveFailureStore }
                single<RecoverySnapshotStore> { recovery }
            },
        )
    }

    /** [PageNavigationGuardHarness.hostEditor] 와 같은 조립으로 호스트를 올리되, 복구 제안에서 멈출 수 있게 진입을 기다리지 않는다. */
    private fun hostEditor() {
        val store = ViewModelStore()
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
                    EditorScreenHost(itemId = PageNavigationGuardHarness.ITEM_ID, onNavigateUp = {})
                }
            }
        }
    }

    private fun acceptRecovery() {
        composeTestRule.waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) {
            composeTestRule.onAllNodes(hasText(RECOVER_BUTTON_TEXT)).fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText(RECOVER_BUTTON_TEXT).performClick()
    }

    private fun awaitEditorPanel() {
        composeTestRule.waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) {
            composeTestRule.onAllNodesWithTag(PageThumbnailPanelTestTags.PANEL).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun imageKeyOf(document: Document): BodyKey =
        (document.pages.single().overlays.single() as ImageElement).body

    /** 올리기 호출을 기록하고 닫힘 횟수를 세는 본문 저장소 — 나머지는 테스트 공용 저장소에 넘긴다. */
    private class RecordingBodyStore(private val failLoad: Boolean) : BodyStore by TestBodies.store {
        val loads = CopyOnWriteArrayList<Set<BodyKey>>()
        val closes = AtomicInteger()

        override suspend fun load(keys: Collection<BodyKey>) {
            loads += keys.toSet()
            if (failLoad) throw BodyUnavailableException("preload-failure")
            TestBodies.store.load(keys)
        }

        override fun close() {
            closes.incrementAndGet()
        }
    }

    /** 열기마다 [document] 와 [bodies] 를 돌려주는 직렬화기 — 표준 진입의 열기가 받는 저장소를 고정한다. */
    private class SerializerOpening(private val document: Document, private val bodies: BodyStore) : DocumentSerializer {
        override fun serialize(document: Document, origins: BodyOrigins, output: OutputStream) = Unit
        override fun open(file: File, mode: OpenMode): OpenedDocument = OpenedDocument(document, bodies)
    }

    /** 제시 가능한 스냅샷 하나를 두고 본문 읽기는 [snapshot] 을 돌려주며, 소거 횟수를 센다. */
    private class FakeRecoveryStore(private val snapshot: OpenedDocument) : RecoverySnapshotStore {
        val clears = AtomicInteger()

        override suspend fun record(itemId: String, document: Document, origins: BodyOrigins, failedAt: Long, reason: SaveFailureReason) = Unit
        override suspend fun findProposable(itemId: String): RecoverySnapshotMeta =
            RecoverySnapshotMeta(failedAt = 1L, reason = SaveFailureReason(SaveFailureKind.WRITE_FAILED, null))
        override suspend fun readDocument(itemId: String): OpenedDocument = snapshot
        override suspend fun clear(itemId: String) {
            clears.incrementAndGet()
        }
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

        /** 복구 스냅샷 손상 Toast 문면(`EditorScreenHost` 의 복구 결과 표출). */
        const val CORRUPTED_TOAST_TEXT = "스냅샷이 손상되어 복구할 수 없습니다"
    }
}
