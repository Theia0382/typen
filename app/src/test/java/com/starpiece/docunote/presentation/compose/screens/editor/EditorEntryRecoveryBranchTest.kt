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
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.data.serializer.OpenMode
import com.starpiece.docunote.domain.document.body.BodyOrigins
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.repository.OpenedDocument
import com.starpiece.docunote.domain.library.model.SaveFailureKind
import com.starpiece.docunote.domain.library.model.SaveFailureReason
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.repository.RecoverySnapshotMeta
import com.starpiece.docunote.domain.library.repository.RecoverySnapshotStore
import com.starpiece.docunote.domain.library.repository.SaveFailureRecord
import com.starpiece.docunote.domain.library.repository.SaveFailureStore
import com.starpiece.docunote.presentation.compose.screens.PageThumbnailPanelTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.LocalUptimeClock
import io.mockk.coEvery
import io.mockk.mockk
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
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicInteger

/**
 * 편집 진입 호스트의 저장 실패 복구 게이트가 판정 결과대로 화면을 그리는지 실 [EditorScreenHost] 와 실 DI 그래프 위에서
 * 잰다 — 복구 수락 → 복구본 편집 분기는 [EditorEntryBodyVerificationTest] 등이 이미 실행하므로, 여기서는 나머지 분기를
 * 실행한다.
 *
 * | leg | 진입 | 단언 |
 * |---|---|---|
 * | 폐기 | 디스크 본 열림 · 복구본 제시 → "폐기" | 편집 화면(페이지 패널)이 뜨고, 사이드카 소거 1, 화면 이탈 0 |
 * | 손상 | 디스크 본 열림 · 복구본 제시 → "복구" → 복구본 읽기 손상 | 손상 안내 문면이 뜨고 디스크 본으로 편집 화면이 뜬다 |
 * | 로드 실패 · 폐기 | 디스크 본 열기 실패 · 복구본 제시 → "폐기" | 사이드카 소거 1, 화면 이탈 1, 편집 화면 없음 |
 * | 항목 없음 | Library 에 항목 없음 | "항목을 찾을 수 없습니다" 대화상자, 편집 화면 없음 |
 *
 * 이 테스트는 호스트의 공개 진입만 쓰므로 분기 판정을 순수 함수로 옮기기 전 코드에서도 같은 결과를 내야 한다(분기 동등).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class EditorEntryRecoveryBranchTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val navigateUps = AtomicInteger()

    @Test
    fun diskEntry_discardingTheProposal_entersTheDiskDocument_andClearsTheSidecar() {
        val document = PageNavigationGuardHarness.buildStaticDocumentWithImage().document
        val recovery = FakeRecoveryStore(snapshot = OpenedDocument(document, TestBodiesStore))
        PageNavigationGuardHarness.startTestKoin(document)
        overrideStores(recovery)

        hostEditor()
        clickWhenShown(DISCARD_BUTTON_TEXT)
        awaitEditorPanel()
        composeTestRule.waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) { recovery.clears.get() > 0 }

        assertWithMessage("폐기 — 사이드카를 한 번 소거한다").that(recovery.clears.get()).isEqualTo(1)
        assertWithMessage("폐기 — 디스크 본을 열었으므로 화면을 떠나지 않는다").that(navigateUps.get()).isEqualTo(0)
    }

    @Test
    fun diskEntry_acceptingACorruptedSnapshot_showsTheNotice_andEntersTheDiskDocument() {
        val document = PageNavigationGuardHarness.buildStaticDocumentWithImage().document
        val recovery = FakeRecoveryStore(snapshot = null)
        PageNavigationGuardHarness.startTestKoin(document)
        overrideStores(recovery)

        hostEditor()
        clickWhenShown(RECOVER_BUTTON_TEXT)
        awaitEditorPanel()
        composeTestRule.waitForIdle()

        assertWithMessage("손상 — 손상 안내를 띄운다").that(ShadowToast.getTextOfLatestToast()).isEqualTo(CORRUPTED_NOTICE)
        assertWithMessage("손상 — 디스크 본으로 들어가므로 화면을 떠나지 않는다").that(navigateUps.get()).isEqualTo(0)
    }

    @Test
    fun failedLoad_discardingTheProposal_leavesTheScreen_andClearsTheSidecar() {
        val document = PageNavigationGuardHarness.buildStaticDocumentWithImage().document
        val recovery = FakeRecoveryStore(snapshot = OpenedDocument(document, TestBodiesStore))
        PageNavigationGuardHarness.startTestKoin(document)
        overrideStores(recovery)
        loadKoinModules(module { single<DocumentSerializer> { FailingSerializer } })

        hostEditor()
        clickWhenShown(DISCARD_BUTTON_TEXT)
        composeTestRule.waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) { navigateUps.get() > 0 && recovery.clears.get() > 0 }
        composeTestRule.waitForIdle()

        assertWithMessage("로드 실패 · 폐기 — 들어갈 문서가 없어 화면을 떠난다").that(navigateUps.get()).isEqualTo(1)
        assertWithMessage("로드 실패 · 폐기 — 사이드카를 한 번 소거한다").that(recovery.clears.get()).isEqualTo(1)
        assertWithMessage("로드 실패 · 폐기 — 편집 화면에 들어가지 않는다")
            .that(composeTestRule.onAllNodesWithTag(PageThumbnailPanelTestTags.PANEL).fetchSemanticsNodes()).isEmpty()
    }

    @Test
    fun missingItem_showsTheFixedNotFoundDialog_withoutEnteringTheEditor() {
        val document = PageNavigationGuardHarness.buildStaticDocumentWithImage().document
        PageNavigationGuardHarness.startTestKoin(document)
        val library = mockk<LibraryRepository>(relaxed = true)
        coEvery { library.get(any()) } returns null
        loadKoinModules(module { single<LibraryRepository> { library } })

        hostEditor()
        composeTestRule.waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) {
            composeTestRule.onAllNodes(hasText(NOT_FOUND_TEXT)).fetchSemanticsNodes().isNotEmpty()
        }

        assertWithMessage("항목 없음 — 편집 화면에 들어가지 않는다")
            .that(composeTestRule.onAllNodesWithTag(PageThumbnailPanelTestTags.PANEL).fetchSemanticsNodes()).isEmpty()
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

    /** [EditorEntryBodyVerificationTest] 와 같은 조립 — 화면 이탈 콜백 횟수를 센다. */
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
                    EditorScreenHost(
                        itemId = PageNavigationGuardHarness.ITEM_ID,
                        onNavigateUp = { navigateUps.incrementAndGet() },
                    )
                }
            }
        }
    }

    private fun clickWhenShown(text: String) {
        composeTestRule.waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) {
            composeTestRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText(text).performClick()
    }

    private fun awaitEditorPanel() {
        composeTestRule.waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) {
            composeTestRule.onAllNodesWithTag(PageThumbnailPanelTestTags.PANEL).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** 제시 가능한 스냅샷 하나를 두고, 본문 읽기는 [snapshot](null 이면 손상)을 돌려주며 소거 횟수를 센다. */
    private class FakeRecoveryStore(private val snapshot: OpenedDocument?) : RecoverySnapshotStore {
        val clears = AtomicInteger()

        override suspend fun record(itemId: String, document: Document, origins: BodyOrigins, failedAt: Long, reason: SaveFailureReason) = Unit
        override suspend fun findProposable(itemId: String): RecoverySnapshotMeta =
            RecoverySnapshotMeta(failedAt = 1L, reason = SaveFailureReason(SaveFailureKind.WRITE_FAILED, null))
        override suspend fun readDocument(itemId: String): OpenedDocument? = snapshot
        override suspend fun clear(itemId: String) {
            clears.incrementAndGet()
        }
        override suspend fun <T> rewriteMainPreservingLineage(itemId: String, write: suspend () -> T): T = write()
        override suspend fun purgeOrphans(liveItemIds: Set<String>) = Unit
    }

    /** 디스크 본 열기를 실패시킨다. */
    private object FailingSerializer : DocumentSerializer {
        override fun serialize(document: Document, origins: BodyOrigins, output: OutputStream) = Unit
        override fun open(file: File, mode: OpenMode): OpenedDocument = throw IOException("디스크 본을 열지 못함")
    }

    private object NoRecordSaveFailureStore : SaveFailureStore {
        override suspend fun record(itemId: String, record: SaveFailureRecord) = Unit
        override suspend fun clear(itemId: String) = Unit
        override suspend fun get(itemId: String): SaveFailureRecord? = null
    }

    private companion object {
        const val WAIT_TIMEOUT_MS = 10_000L
        const val RECOVER_BUTTON_TEXT = "복구"
        const val DISCARD_BUTTON_TEXT = "폐기"
        const val NOT_FOUND_TEXT = "항목을 찾을 수 없습니다"
        const val CORRUPTED_NOTICE = "스냅샷이 손상되어 복구할 수 없습니다"
        val TestBodiesStore = com.starpiece.docunote.TestBodies.store
    }
}
