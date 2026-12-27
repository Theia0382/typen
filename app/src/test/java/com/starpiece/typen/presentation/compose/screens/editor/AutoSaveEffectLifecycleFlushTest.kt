package com.starpiece.typen.presentation.compose.screens.editor

import com.starpiece.typen.core.document.body.BodyStore
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.autosave.AutoSaveController
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.testing.saveDocument
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.library.model.LibraryItem
import com.starpiece.typen.domain.library.repository.LibraryRepository
import com.starpiece.typen.domain.library.repository.NoOpRecoverySnapshotStore
import com.starpiece.typen.domain.library.repository.NoOpSaveFailureStore
import com.starpiece.typen.domain.library.repository.SaveDocumentOutcome
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicInteger
import com.starpiece.typen.core.document.testing.TestBodies
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.saveDocument
import com.starpiece.typen.core.document.body.BodyLookup

/**
 * [AutoSaveEffect] 어댑터 결선 가드 — 실 composition 위에서 두 생명주기 경로가
 * [AutoSaveController.flushNow] 를 정확히 1회씩 유발함을 고정한다.
 *
 * # 배경 (가드 소멸 복구)
 *
 * 자동 저장 오케스트레이션이 컴포저블 내부에서 [AutoSaveController] 로 옮겨가면서, 구
 * `performSave` 를 직접 호출하던 `AutoSaveEffectWiringTest`(AC4-b 가드)가 대상 함수와 함께
 * 사라졌다. 그 결과 "어댑터가 생명주기 이벤트를 flush 로 옮긴다" 는 **결선** 자체는 어떤
 * 테스트도 재지 않는 공백이 됐다 — 컨트롤러 단위 테스트는 `flushNow()` 를 스스로 호출하므로
 * 어댑터가 그것을 호출하지 **않아도** 전부 GREEN 이다. 본 클래스가 그 공백을 메운다.
 *
 * # 오라클 — flush 시도의 실측 대역
 *
 * flush 횟수는 [FlushCountingLibraryRepository] 의 저장 시도 횟수로 잰다. 저장이 **항상
 * 실패** 하도록 고정했기 때문에 컨트롤러의 dirty 상태가 결코 해소되지 않고, 따라서
 * `flushNow()` 1회 = `saveDocument` 시도 1회가 정확히 대응한다 (성공하는 대역을 쓰면 두 번째
 * flush 가 dirty 무효로 no-op 이 되어 "2회 호출" 회귀를 통과시킨다 — false-green).
 * 컨트롤러의 debounce 루프는 [AutoSaveController.start] 를 호출하지 않아 아예 돌지 않으므로,
 * 관측된 시도는 어댑터가 유발한 것뿐이다.
 *
 * # 본 영역 외
 *
 * 저장 성패·상태 전이·재진입 경계는 `AutoSaveControllerTest` 소관이다. 여기서는 **어댑터가
 * 부르는가** 만 본다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class AutoSaveEffectLifecycleFlushTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val itemId = "item-effect-wiring"
    private val repository = FlushCountingLibraryRepository()

    /**
     * `ON_PAUSE` flush 의 launch 대상. [Dispatchers.Unconfined] 라 launch 가 호출 스레드에서
     * 즉시 실행돼 관측이 결정론적이다 (프로덕션은 Koin `applicationScope`).
     */
    private val applicationScope = CoroutineScope(Dispatchers.Unconfined)

    private val controller = AutoSaveController(
        itemId = itemId,
        documentVersion = MutableStateFlow(1L), // dirty 고정 (savedVersion 초기값 0)
        currentDocument = { Document.createEmpty() },
        libraryRepository = repository,
        saveFailureStore = NoOpSaveFailureStore,
        recoverySnapshotStore = NoOpRecoverySnapshotStore,
        logger = NoOpLogger,
        // ON_PAUSE 경로의 즉시 실행(Unconfined)을 잠금 구간까지 이어 간다 — waitForIdle 직후 시도 횟수를 잰다.
        lockDispatcher = Dispatchers.Unconfined,
        bodyStore = { TestBodies.store },
    )

    private val editorViewModel: EditorViewModel = mockk(relaxed = true) {
        every { autoSave } returns controller
    }

    private fun resumedOwner(): TestLifecycleOwner =
        TestLifecycleOwner().apply { registry.currentState = Lifecycle.State.RESUMED }

    /** AC4-b (a): `ON_PAUSE` 이벤트 1회 → flush 1회. */
    @Test
    fun onPauseEvent_dispatchesExactlyOneFlush() {
        val owner = resumedOwner()
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                AutoSaveEffect(editorViewModel = editorViewModel, applicationScope = applicationScope)
            }
        }
        composeTestRule.waitForIdle()
        assertThat(repository.saveAttempts.get()).isEqualTo(0) // 진입만으로는 flush 하지 않는다

        composeTestRule.runOnUiThread {
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        composeTestRule.waitForIdle()

        assertThat(repository.saveAttempts.get()).isEqualTo(1)
        assertThat(repository.savedItemIds).containsExactly(itemId)
    }

    /** AC4-b (b): composition 이탈(onDispose) → flush 1회. */
    @Test
    fun compositionLeave_dispatchesExactlyOneFlush() {
        val owner = resumedOwner()
        val attached = mutableStateOf(true)
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                if (attached.value) {
                    AutoSaveEffect(editorViewModel = editorViewModel, applicationScope = applicationScope)
                }
            }
        }
        composeTestRule.waitForIdle()
        assertThat(repository.saveAttempts.get()).isEqualTo(0)

        composeTestRule.runOnUiThread { attached.value = false }
        composeTestRule.waitForIdle()

        assertThat(repository.saveAttempts.get()).isEqualTo(1)
        assertThat(repository.savedItemIds).containsExactly(itemId)
    }

    /**
     * 두 경로가 각각 독립적으로 1회씩 유발한다 — `ON_PAUSE` 후 이탈이면 합계 2회.
     * (한 경로가 다른 경로를 대체하거나, 하나가 조용히 사라진 회귀를 잡는다.)
     */
    @Test
    fun onPauseThenLeave_dispatchesTwoFlushes() {
        val owner = resumedOwner()
        val attached = mutableStateOf(true)
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                if (attached.value) {
                    AutoSaveEffect(editorViewModel = editorViewModel, applicationScope = applicationScope)
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread {
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        composeTestRule.waitForIdle()
        assertThat(repository.saveAttempts.get()).isEqualTo(1)

        composeTestRule.runOnUiThread { attached.value = false }
        composeTestRule.waitForIdle()

        assertThat(repository.saveAttempts.get()).isEqualTo(2)
    }
}

/** [LifecycleRegistry] 를 테스트가 직접 구동하는 최소 [LifecycleOwner]. */
private class TestLifecycleOwner : LifecycleOwner {
    val registry: LifecycleRegistry = LifecycleRegistry.createUnsafe(this)
    override val lifecycle: Lifecycle get() = registry
}

/**
 * 저장 시도를 세는 [LibraryRepository] 대역 — 항상 실패해 dirty 를 유지한다
 * (클래스 KDoc "# 오라클" 참조). 자동 저장 경로 밖의 메서드는 호출될 수 없으므로 도달 시
 * 즉시 드러낸다.
 */
private class FlushCountingLibraryRepository : LibraryRepository {
    val saveAttempts = AtomicInteger(0)
    val savedItemIds: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())

    override suspend fun saveDocument(itemId: String, document: Document, bodies: BodyStore): SaveDocumentOutcome {
        saveAttempts.incrementAndGet()
        if (!savedItemIds.contains(itemId)) savedItemIds += itemId
        throw java.io.IOException("고정 실패 — flush 시도 계수용 대역")
    }

    private fun unused(): Nothing = error("AutoSaveEffect 결선 가드 영역 밖 호출")

    override fun observeAll(): Flow<List<LibraryItem>> = unused()
    override suspend fun awaitLoaded() = Unit
    override suspend fun get(itemId: String): LibraryItem? = unused()
    override suspend fun createDocument(displayName: String?): LibraryItem = unused()
    override suspend fun delete(itemId: String): Boolean = unused()
    override suspend fun rename(itemId: String, newName: String): Boolean = unused()
    override suspend fun importFromStream(input: InputStream, displayName: String?): LibraryItem = unused()
    override suspend fun exportToStream(itemId: String, output: OutputStream): Boolean = unused()
    override suspend fun exportToPdfStream(itemId: String, output: OutputStream): Boolean = unused()
    override suspend fun ensureThumbnail(itemId: String): String? = unused()
}
