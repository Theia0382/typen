package com.starpiece.typen.presentation.compose.screens.editor

import com.starpiece.typen.core.document.body.BodyOrigins
import com.starpiece.typen.core.document.body.BodyStore
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.testing.saveDocument
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.testing.OffMainSnapshotProbe
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.library.model.LibraryItem
import com.starpiece.typen.domain.library.model.SaveFailureKind
import com.starpiece.typen.domain.library.model.SaveFailureReason
import com.starpiece.typen.domain.library.repository.LibraryRepository
import com.starpiece.typen.domain.library.repository.RecoverySnapshotMeta
import com.starpiece.typen.domain.library.repository.RecoverySnapshotStore
import com.starpiece.typen.domain.library.repository.SaveDocumentOutcome
import com.starpiece.typen.domain.library.repository.SaveFailureRecord
import com.starpiece.typen.domain.library.repository.SaveFailureStore
import com.starpiece.typen.presentation.compose.screens.PageThumbnailPanelTestTags
import com.starpiece.typen.presentation.compose.screens.layers.LocalUptimeClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.loadKoinModules
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicInteger
import com.starpiece.typen.record
import com.starpiece.typen.saveDocument
import com.starpiece.typen.core.document.body.BodyLookup
import com.starpiece.typen.core.document.repository.OpenedDocument
import com.starpiece.typen.core.document.testing.TestBodies

/**
 * Editor 진입 호스트가 composition 범위 코루틴에서 메인이 아닌 스레드에서 끝나는 작업을 기다린 뒤,
 * 그 결과를 메인 스레드에서 상태에 반영하는지 재는 가드(ui-assembly Spec UI-INV7).
 *
 * # 왜 이 성질을 재는가
 *
 * Compose UI 테스트 하니스의 기본 effect 디스패처(`UnconfinedTestDispatcher`)는 composition 범위
 * 코루틴의 재개를 완료한 스레드에서 그대로 이어 가고, 재개 직후 그 스레드에서 snapshot apply 통지를
 * 보낸다. 호스트가 IO 에서 끝나는 작업의 결과를 그 자리에서 상태에 쓰면, 통지가 Recomposer 를 메인이
 * 아닌 스레드에서 깨워 재합성 · 레이아웃 변경이 그 스레드에서 돌 수 있다 —
 * `CalledFromWrongThreadException` 과 slot table 손상(`ArrayIndexOutOfBoundsException` at
 * `SlotTable`)으로 나타나는 간헐 실패다. 마지막 단계는 테스트 스레드의 가상 시계 전진과의 경합이라
 * 비결정적이지만, 그 앞 단계인 "메인이 아닌 스레드의 상태 쓰기 · apply 통지" 는 경합 없이 일어나므로
 * [OffMainSnapshotProbe] 로 결정론적으로 잰다. 프로덕션 창 Recomposer 문맥은 UI 스레드로 dispatch
 * 하므로 이 결함은 테스트에서만 드러나지만, 호스트는 호출자 문맥과 무관하게 결과 반영을 메인에 둬야
 * 한다(`withMainResume`).
 *
 * # leg 와 대상 지점
 *
 * | leg | 대상 | 입력 | 도달 단언 |
 * |---|---|---|---|
 * | G0 (대조) | — | 즉시 반환하는 저장 실패 저장소, 진입 완료 뒤 탐침을 켜고 페이지 tap | 편집 세션 활성(포커스된 IME 필드) |
 * | G1 | 로드(상태 생산 효과) | 표준 진입 | 페이지 썸네일 패널 노드 |
 * | G2 | 재진입 실패 조회(효과) | 느린 저장 실패 저장소가 기록을 돌려줌 | 재진입 실패 Snackbar 문면 |
 * | G3 | 저장 실패 마커 조회(상태 생산 효과) | 제시 가능한 복구 스냅샷 + 느린 저장 실패 저장소(메타와 다른 분류) | 복구 제안 문면에 기록 쪽 분류 문면 |
 * | G4 | 복구 스냅샷 읽기(상태 생산 효과) | G3 입력 + "복구" 선택 + 느린 스냅샷 읽기 | 페이지 썸네일 패널 노드 |
 * | G5 | 표시 이름 수집(흐름 수집) | 진입 완료 뒤 Library 목록 흐름이 IO 스레드에서 바뀐 이름을 낸다 | AppBar 의 바뀐 표시 이름 |
 * | G6 | 저장 상태 수집(수명 인지 흐름 수집) | 편집 뒤 즉시 저장 — 저장 상태가 저장 잠금 디스패처(IO)에서 바뀐다 | 저장소 저장 호출 0 → 1회 |
 *
 * 오라클은 독립 리터럴 0 이다 — 탐침이 메인이 아닌 스레드에서 기록한 상태 쓰기 0건 · apply 통지 0건.
 * 도달 단언은 대상 경로가 탐침이 켜진 동안 실제로 끝났음을 보인다(경로가 돌지 않으면 기록도 0 이라
 * 공허해진다). G3 의 도달 단언이 "제안 표시" 가 아니라 기록 쪽 분류 문면인 이유: 제안 대화상자는
 * 마커 조회가 끝나기 전에 복구 스냅샷 메타 값으로 먼저 뜨고, 조회가 끝나면 기록 값으로 바뀐다.
 *
 * # 느린 가짜 저장소
 *
 * 경계 저장소만 가짜로 덮는다(실 DI 모듈 위의 조립은 [PageNavigationGuardHarness] 와 같다). 가짜는 실
 * 저장소와 같은 스레드 형태 — `withContext(Dispatchers.IO)` 안에서 끝남 — 에 [SLOW_COMPLETION_MS]
 * 지연을 더한다. 지연은 완료가 테스트 프레임 처리 구간과 겹쳐 메인으로 미뤄지는 경우를 피해, 완료가
 * 늘 IO 스레드에서 재개를 일으키게 하는 장치다. 지연 값 자체는 오라클이 아니다. G5 의 Library 저장소
 * 가짜는 실 저장소처럼 목록 흐름 값을 IO 스레드에서 바꾼다 — 탐침은 진입이 끝난 뒤 켜므로 지연이 필요 없다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class CompositionMainResumeGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** 경계 저장소를 가짜로 덮는다 — [PageNavigationGuardHarness.startTestKoin] 뒤에 부른다. */
    private fun overrideStores(
        saveFailureStore: SaveFailureStore? = null,
        recoverySnapshotStore: RecoverySnapshotStore? = null,
    ) {
        loadKoinModules(
            module {
                if (saveFailureStore != null) single<SaveFailureStore> { saveFailureStore }
                if (recoverySnapshotStore != null) single<RecoverySnapshotStore> { recoverySnapshotStore }
            },
        )
    }

    /** 스레드를 바꾸지 않고 [record] 를 즉시 돌려주는 저장 실패 저장소. */
    private fun immediateSaveFailureStore(record: SaveFailureRecord?): SaveFailureStore =
        object : SaveFailureStore {
            override suspend fun record(itemId: String, record: SaveFailureRecord) = Unit
            override suspend fun clear(itemId: String) = Unit
            override suspend fun get(itemId: String): SaveFailureRecord? = record
        }

    /** IO 에서 [SLOW_COMPLETION_MS] 뒤 [record] 를 돌려주는 저장 실패 저장소. */
    private fun slowSaveFailureStore(record: SaveFailureRecord?): SaveFailureStore =
        object : SaveFailureStore {
            override suspend fun record(itemId: String, record: SaveFailureRecord) = Unit
            override suspend fun clear(itemId: String) = Unit
            override suspend fun get(itemId: String): SaveFailureRecord? = withContext(Dispatchers.IO) {
                Thread.sleep(SLOW_COMPLETION_MS)
                record
            }
        }

    /** 제시 가능한 복구 스냅샷 [meta] 를 즉시 돌려주고, 본문 읽기는 IO 에서 [SLOW_COMPLETION_MS] 뒤 [document] 를 돌려준다. */
    private fun recoveryStore(meta: RecoverySnapshotMeta, document: Document): RecoverySnapshotStore =
        object : RecoverySnapshotStore {
            override suspend fun record(itemId: String, document: Document, origins: BodyOrigins, failedAt: Long, reason: SaveFailureReason) = Unit
            override suspend fun findProposable(itemId: String): RecoverySnapshotMeta? = meta
            override suspend fun readDocument(itemId: String): OpenedDocument? = withContext(Dispatchers.IO) {
                Thread.sleep(SLOW_COMPLETION_MS)
                OpenedDocument(document, TestBodies.store)
            }
            override suspend fun clear(itemId: String) = Unit
            override suspend fun <T> rewriteMainPreservingLineage(itemId: String, write: suspend () -> T): T = write()
            override suspend fun purgeOrphans(liveItemIds: Set<String>) = Unit
        }

    /**
     * [PageNavigationGuardHarness.hostEditor] 와 같은 조립(기본 인자 — ViewModel store 주입 · 실패하는
     * 클립보드 host · 가상 시계 uptime)으로 호스트를 올리되 편집 화면 진입을 기다리지 않는다 — 복구 제안
     * 대화상자에서 멈추는 진입(G3 · G4)용.
     */
    private fun hostWithoutEditorWait() {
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
                    LocalElementClipMarker provides InertElementClipMarker,
                    LocalUptimeClock provides { composeTestRule.mainClock.currentTime },
                ) {
                    EditorScreenHost(itemId = PageNavigationGuardHarness.ITEM_ID, onNavigateUp = {})
                }
            }
        }
    }

    private fun awaitText(text: String) {
        composeTestRule.waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) {
            composeTestRule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun awaitEditorPanel() {
        composeTestRule.waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) {
            composeTestRule.onAllNodesWithTag(PageThumbnailPanelTestTags.PANEL)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun assertNoOffMainSnapshotActivity(probe: OffMainSnapshotProbe, path: String) {
        assertWithMessage(
            "$path — 메인이 아닌 스레드에서 상태 쓰기가 일어났다(결과 반영이 메인 스레드가 아니다): " +
                "${probe.offMainWrites}"
        ).that(probe.offMainWrites).isEmpty()
        assertWithMessage(
            "$path — 메인이 아닌 스레드에서 snapshot apply 통지가 나갔다(Recomposer 가 그 스레드에서 깨어날 수 있다): " +
                "${probe.offMainApplies}"
        ).that(probe.offMainApplies).isEmpty()
    }

    @Test
    fun `G0 대조 - 진입 완료 뒤 메인 스레드의 편집 조작은 off-main 기록을 남기지 않는다`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        overrideStores(saveFailureStore = immediateSaveFailureStore(record = null))
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        val probe = OffMainSnapshotProbe.start()
        try {
            PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        } finally {
            probe.close()
        }

        assertWithMessage("도달 — 페이지 tap 뒤 편집 세션이 활성이어야 한다(포커스된 IME 필드)")
            .that(composeTestRule.onAllNodes(isFocused() and hasSetTextAction()).fetchSemanticsNodes())
            .isNotEmpty()
        assertNoOffMainSnapshotActivity(probe, "G0 진입 뒤 페이지 tap")
    }

    @Test
    fun `G1 로드 - 표준 진입의 로드 결과는 메인 스레드에서 반영된다`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))

        val probe = OffMainSnapshotProbe.start()
        try {
            PageNavigationGuardHarness.hostEditor(composeTestRule)
        } finally {
            probe.close()
        }

        assertWithMessage("도달 — 편집 화면(페이지 썸네일 패널)에 진입해야 한다")
            .that(composeTestRule.onAllNodesWithTag(PageThumbnailPanelTestTags.PANEL).fetchSemanticsNodes())
            .isNotEmpty()
        assertNoOffMainSnapshotActivity(probe, "G1 로드")
    }

    @Test
    fun `G2 재진입 실패 조회 - 지난 저장 실패 기록의 조회 결과는 메인 스레드에서 반영된다`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        overrideStores(saveFailureStore = slowSaveFailureStore(record = recordOf(SaveFailureKind.WRITE_FAILED)))

        val probe = OffMainSnapshotProbe.start()
        try {
            PageNavigationGuardHarness.hostEditor(composeTestRule)
            awaitText(REENTRY_FAILURE_SNACKBAR_TEXT)
        } finally {
            probe.close()
        }

        assertWithMessage("도달 — 재진입 실패 Snackbar 가 떠야 한다(조회가 끝나야 뜬다)")
            .that(composeTestRule.onAllNodes(hasText(REENTRY_FAILURE_SNACKBAR_TEXT, substring = true)).fetchSemanticsNodes())
            .isNotEmpty()
        assertNoOffMainSnapshotActivity(probe, "G2 재진입 실패 조회")
    }

    @Test
    fun `G3 저장 실패 마커 조회 - 복구 제안의 마커 조회 결과는 메인 스레드에서 반영된다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        overrideStores(
            saveFailureStore = slowSaveFailureStore(record = recordOf(SaveFailureKind.INSUFFICIENT_STORAGE)),
            recoverySnapshotStore = recoveryStore(metaOf(SaveFailureKind.WRITE_FAILED), document),
        )

        val probe = OffMainSnapshotProbe.start()
        try {
            hostWithoutEditorWait()
            awaitText(MARKER_REASON_TEXT)
        } finally {
            probe.close()
        }

        assertWithMessage("도달 — 복구 제안 문면이 마커 기록의 분류 문면으로 바뀌어야 한다(조회가 끝나야 바뀐다)")
            .that(composeTestRule.onAllNodes(hasText(MARKER_REASON_TEXT, substring = true)).fetchSemanticsNodes())
            .isNotEmpty()
        assertNoOffMainSnapshotActivity(probe, "G3 저장 실패 마커 조회")
    }

    @Test
    fun `G4 복구 스냅샷 읽기 - 복구를 고른 뒤 스냅샷 본문 읽기 결과는 메인 스레드에서 반영된다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        overrideStores(
            saveFailureStore = slowSaveFailureStore(record = recordOf(SaveFailureKind.INSUFFICIENT_STORAGE)),
            recoverySnapshotStore = recoveryStore(metaOf(SaveFailureKind.WRITE_FAILED), document),
        )

        val probe = OffMainSnapshotProbe.start()
        try {
            hostWithoutEditorWait()
            awaitText(MARKER_REASON_TEXT)
            composeTestRule.onNodeWithText(RECOVER_BUTTON_TEXT).performClick()
            awaitEditorPanel()
        } finally {
            probe.close()
        }

        assertWithMessage("도달 — 복구를 고른 뒤 편집 화면(페이지 썸네일 패널)에 진입해야 한다(스냅샷 읽기가 끝나야 진입한다)")
            .that(composeTestRule.onAllNodesWithTag(PageThumbnailPanelTestTags.PANEL).fetchSemanticsNodes())
            .isNotEmpty()
        assertNoOffMainSnapshotActivity(probe, "G4 복구 스냅샷 읽기")
    }

    @Test
    fun `G5 표시 이름 수집 - IO 스레드에서 바뀐 Library 목록은 메인 스레드에서 반영된다`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val item = LibraryItem(
            id = PageNavigationGuardHarness.ITEM_ID,
            displayName = INITIAL_DISPLAY_NAME,
            sourceUri = "/dev/null/composition-main-resume-g5.typen",
            createdAt = 0L,
            modifiedAt = 0L,
        )
        val items = MutableStateFlow(listOf(item))
        loadKoinModules(module { single<LibraryRepository> { ObservableLibraryRepository(item, items) } })
        PageNavigationGuardHarness.hostEditor(composeTestRule)
        awaitText(INITIAL_DISPLAY_NAME)

        val probe = OffMainSnapshotProbe.start()
        try {
            runBlocking(Dispatchers.IO) { items.value = listOf(item.copy(displayName = RENAMED_DISPLAY_NAME)) }
            awaitText(RENAMED_DISPLAY_NAME)
        } finally {
            probe.close()
        }

        assertWithMessage("도달 — AppBar 가 IO 스레드에서 바뀐 표시 이름을 보여야 한다(수집 결과가 반영돼야 보인다)")
            .that(composeTestRule.onAllNodes(hasText(RENAMED_DISPLAY_NAME)).fetchSemanticsNodes())
            .isNotEmpty()
        assertNoOffMainSnapshotActivity(probe, "G5 표시 이름 수집")
    }

    @Test
    fun `G6 저장 상태 수집 - 저장 잠금 디스패처에서 바뀐 저장 상태는 메인 스레드에서 반영된다`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val item = LibraryItem(
            id = PageNavigationGuardHarness.ITEM_ID,
            displayName = INITIAL_DISPLAY_NAME,
            sourceUri = "/dev/null/composition-main-resume-g6.typen",
            createdAt = 0L,
            modifiedAt = 0L,
        )
        val repository = ObservableLibraryRepository(item, MutableStateFlow(listOf(item)))
        loadKoinModules(module { single<LibraryRepository> { repository } })
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        // 문서를 바꿔 저장할 내용을 만든다 — 자동 저장 지연(실시간 debounce)은 테스트 looper 가 시간을
        //   전진시키지 않아 발화하지 않으므로, 저장은 아래 즉시 저장 한 번뿐이다(전제 단언으로 확인).
        editorViewModel.dispatch(EditorCommand.InsertText(text = "g6"))
        composeTestRule.waitForIdle()
        assertWithMessage("전제 — 즉시 저장 전에는 저장소 저장이 없어야 한다(있으면 즉시 저장이 아무것도 하지 않아 공허해진다)")
            .that(repository.saveCount.get()).isEqualTo(0)

        val probe = OffMainSnapshotProbe.start()
        try {
            // 즉시 저장은 저장 잠금 디스패처(IO)에서 저장 상태를 저장 중 → 대기로 바꾼다.
            runBlocking { editorViewModel.autoSave.flushNow() }
            composeTestRule.waitForIdle()
        } finally {
            probe.close()
        }

        assertWithMessage("도달 — 즉시 저장이 저장소 저장을 한 번 불러야 한다(저장 상태가 바뀌어야 한다)")
            .that(repository.saveCount.get()).isEqualTo(1)
        assertNoOffMainSnapshotActivity(probe, "G6 저장 상태 수집")
    }

    /**
     * 목록 흐름이 [items] 를 그대로 내는 Library 저장소 — G5 · G6 용. 나머지 응답은 하니스의 가짜와 같다(조회는
     * [item], 쓰기는 성공). 저장 호출은 [saveCount] 로 센다.
     */
    private class ObservableLibraryRepository(
        private val item: LibraryItem,
        private val items: MutableStateFlow<List<LibraryItem>>,
    ) : LibraryRepository {
        /** 저장소 저장 호출 횟수 — G6 의 도달 단언용. */
        val saveCount = AtomicInteger(0)

        override fun observeAll(): Flow<List<LibraryItem>> = items
        override suspend fun awaitLoaded() = Unit
        override suspend fun get(itemId: String): LibraryItem? = item
        override suspend fun createDocument(displayName: String?): LibraryItem = item
        override suspend fun delete(itemId: String): Boolean = true
        override suspend fun rename(itemId: String, newName: String): Boolean = true
        override suspend fun saveDocument(itemId: String, document: Document, bodies: BodyStore): SaveDocumentOutcome {
            saveCount.incrementAndGet()
            return SaveDocumentOutcome.SAVED
        }
        override suspend fun importFromStream(input: InputStream, displayName: String?): LibraryItem = item
        override suspend fun exportToStream(itemId: String, output: OutputStream): Boolean = true
        override suspend fun exportToPdfStream(itemId: String, output: OutputStream): Boolean = true
        override suspend fun ensureThumbnail(itemId: String): String? = null
    }

    private companion object {
        /** G5 진입 때의 표시 이름과, IO 스레드에서 바꾼 뒤의 표시 이름. */
        const val INITIAL_DISPLAY_NAME = "g5-initial-name"
        const val RENAMED_DISPLAY_NAME = "g5-renamed-on-io"

        /** 느린 가짜 저장소의 완료 지연 — 완료를 테스트 프레임 처리 구간 밖으로 보내는 장치(오라클 아님). */
        const val SLOW_COMPLETION_MS = 300L

        const val WAIT_TIMEOUT_MS = 10_000L

        /** 재진입 실패 Snackbar 문면의 고정 앞부분(`EditorScreenHost` 재진입 실패 표출). */
        const val REENTRY_FAILURE_SNACKBAR_TEXT = "이전 세션에서 마지막 저장이 실패했습니다"

        /** 마커 기록 쪽 분류(저장 공간 부족)의 사유 문면 — 메타 쪽 분류(쓰기 실패)와 다르게 둔다. */
        const val MARKER_REASON_TEXT = "저장 공간이 부족합니다"

        const val RECOVER_BUTTON_TEXT = "복구"

        fun recordOf(kind: SaveFailureKind) = SaveFailureRecord(failedAt = 1L, reason = SaveFailureReason(kind, null))

        fun metaOf(kind: SaveFailureKind) = RecoverySnapshotMeta(failedAt = 1L, reason = SaveFailureReason(kind, null))
    }
}
