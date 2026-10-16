package com.starpiece.docunote.application.residency

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.TestBodies
import com.starpiece.docunote.createPermanentPage
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.document.body.BodyKey
import com.starpiece.docunote.domain.document.body.BodyKeys
import com.starpiece.docunote.domain.document.body.BodyResidency
import com.starpiece.docunote.domain.document.body.BodyStore
import com.starpiece.docunote.domain.document.body.BodyUnavailableException
import com.starpiece.docunote.domain.document.body.BodyWeight
import com.starpiece.docunote.domain.document.body.LodFactory
import com.starpiece.docunote.domain.document.body.MediaBody
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.document.body.StrokeBody
import com.starpiece.docunote.domain.document.body.StrokeBodyKey
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 원본 상주 관리자 — 보이는 페이지 · 문서의 원본 구성 · 묶인 저장소 · 저장소의 고정 전환이 바뀔 때마다 내리기를 먼저,
 * 그다음 보이는 페이지부터 거리순으로 페이지마다 올리고, 올린 페이지마다 신호를 올린다. 텍스트만 바뀐 문서는 다시 계획하지
 * 않는다.
 *
 * 문서는 페이지 셋(p0 · p1 · p2)에 획 하나씩(k0 · k1 · k2). 저장소 대역은 키마다 무게 10, 호출을 순서대로 기록하고, 올린 키만
 * 메모리에 있다고 답한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ResidencyControllerTest {

    private val keys = BodyKeys.interner()
    private val k0 = keys.stroke("k0")
    private val k1 = keys.stroke("k1")
    private val k2 = keys.stroke("k2")
    private val k3 = keys.stroke("k3")
    private val pages = listOf(page("p0", k0), page("p1", k1), page("p2", k2))
    private val p0 = pages[0].id
    private val p1 = pages[1].id
    private val document = MutableStateFlow(Document(id = DocumentId.generate(), pages = pages))

    private val scopes = CopyOnWriteArrayList<CoroutineScope>()

    @After
    fun tearDown() {
        scopes.forEach { it.cancel() }
    }

    /**
     * 테스트 스케줄러 위의 관리자 — 갱신 코루틴은 끝나지 않는 수집이라 테스트가 끝날 때 범위를 닫는다. `backgroundScope` 는
     * 쓰지 않는다 — `advanceUntilIdle` 이 그 작업을 진행시키지 않는다.
     */
    private fun TestScope.controller(budget: Long = 15, logger: Logger = NoOpLogger): ResidencyController {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(dispatcher + SupervisorJob()).also { scopes += it }
        return ResidencyController(scope, budget, document, logger, dispatcher)
    }

    @Test
    fun visiblePageFirst_thenNearest_evictsBeforeLoading() = runTest {
        // 보이는 p1 · 예산 15: 거리 1 의 p2(뒤쪽 먼저) 10 ≤ 15 → 남은 5, p0 10 > 5 → 멈춤. 남길 페이지 {p1, p2}.
        val store = RecordingStore()
        val controller = controller()
        controller.bind(store)

        controller.onVisiblePages(setOf(p1))
        advanceUntilIdle()

        assertThat(store.calls).containsExactly("evict:k1,k2", "load:k1", "load:k2").inOrder()
        assertThat(controller.epoch.value).isEqualTo(2)
    }

    @Test
    fun aFailingPage_doesNotStopTheOthers() = runTest {
        val store = RecordingStore(failing = k1)
        val controller = controller()
        controller.bind(store)

        controller.onVisiblePages(setOf(p1))
        advanceUntilIdle()

        assertThat(store.calls).containsExactly("evict:k1,k2", "load:k1", "load:k2").inOrder()
        assertThat(controller.epoch.value).isEqualTo(1)
    }

    @Test
    fun noVisiblePage_doesNothing() = runTest {
        val store = RecordingStore()
        controller().bind(store)

        advanceUntilIdle()

        assertThat(store.calls).isEmpty()
    }

    @Test
    fun visiblePageNotInTheDocument_doesNothing() = runTest {
        val store = RecordingStore()
        val controller = controller()
        controller.bind(store)

        controller.onVisiblePages(setOf(PageId("gone")))
        advanceUntilIdle()

        assertThat(store.calls).isEmpty()
    }

    @Test
    fun documentChange_loadsABodyThatCameBackOnAVisiblePage() = runTest {
        val store = RecordingStore()
        val controller = controller()
        controller.bind(store)
        controller.onVisiblePages(setOf(p1))
        advanceUntilIdle()
        store.calls.clear()

        // Undo 가 컨테이너 출처 획 k3 을 보이는 p1 에 되살렸다.
        val p1WithK3 = PermanentPage(id = p1, pageSettings = pages[1].pageSettings, overlays = pages[1].overlays + stroke("p1-k3", k3), flow = pages[1].flow)
        document.value = Document(id = document.value.id, pages = listOf(pages[0], p1WithK3, pages[2]))
        advanceUntilIdle()

        assertThat(store.calls).contains("load:k1,k3")
    }

    @Test
    fun aNewVisibleSet_whileLoading_stillEvictsFirst() = runTest {
        val gate = CompletableDeferred<Unit>()
        val store = RecordingStore(gated = k1, gate = gate)
        val controller = controller()
        controller.bind(store)
        controller.onVisiblePages(setOf(p1))
        advanceUntilIdle()

        // k1 올리기가 멈춘 동안 화면이 p0 으로 넘어갔다 — 앞 갱신은 버려진다. 새 계획: 보이는 p0, 거리 1 p1 10 ≤ 15 → 남은 5,
        // 거리 2 p2 10 > 5 → 멈춤. 남길 페이지 {p0, p1}.
        controller.onVisiblePages(setOf(p0))
        advanceUntilIdle()

        assertThat(store.calls).containsExactly(
            "evict:k1,k2", "load-start:k1", "evict:k0,k1", "load:k0", "load-start:k1",
        ).inOrder()
    }

    @Test
    fun planLog_countsTheResidentOriginalsItEvicts() = runTest {
        val logs = CopyOnWriteArrayList<String>()
        val store = RecordingStore()
        val controller = controller(logger = DebugRecordingLogger(logs))
        controller.bind(store)
        controller.onVisiblePages(setOf(p1))
        advanceUntilIdle()

        // {p1, p2} 가 올라 있다가 화면이 p0 으로 넘어갔다 — 새 계획 {p0, p1} 밖의 상주 원본은 k2 하나.
        controller.onVisiblePages(setOf(p0))
        advanceUntilIdle()

        val plans = plans(logs)
        assertThat(plans).hasSize(2)
        assertThat(plans[0]).contains(" evicted=0 ")
        assertThat(plans[1]).contains(" evicted=1 ")
        // 계획 시간과 적재 시간을 나눠 남긴다 — 하나로 합친 ms 필드는 없다.
        for (plan in plans) {
            assertThat(plan).contains(" planMs=")
            assertThat(plan).contains(" loadMs=")
            assertThat(plan).doesNotContain(" ms=")
        }
    }

    @Test
    fun planLog_countsWhatTheStoreEvicted_andTheHiddenPinnedBytes() = runTest {
        val logs = CopyOnWriteArrayList<String>()
        // 저장소 고정 합 17 = 보이지 않는 p0 의 고정 k0 10 + 어느 페이지에도 없는 고정 7.
        val store = RecordingStore(pinnedTotal = 17, pinned = setOf(k0))
        // 어느 페이지에도 없는 k3 가 상주로 남아 있다.
        store.load(listOf(k3))
        store.calls.clear()
        val controller = controller(logger = DebugRecordingLogger(logs))
        controller.bind(store)

        // 보이지 않는 곳 고정 = 17 − 보이는 p1 고정 0 = 17, 예산 15 − 17 → 0 이라 남길 페이지는 p1 뿐. 축출이 레이아웃 밖 k3 를
        // 내린다. 로그의 고정 값은 보이지 않는 p0 의 고정까지 센 17 이다(어느 페이지에도 없는 고정만이면 7).
        controller.onVisiblePages(setOf(p1))
        advanceUntilIdle()

        assertThat(store.calls).containsExactly("evict:k1", "load:k1").inOrder()
        val plans = plans(logs)
        assertThat(plans).hasSize(1)
        assertThat(plans[0]).contains(" evicted=1 ")
        assertThat(plans[0]).contains(" pinnedOutside=17 ")
    }

    @Test
    fun textOnlyEdit_doesNotReplan_butAStrokeAddedOnAVisiblePageDoes() = runTest {
        val logs = CopyOnWriteArrayList<String>()
        val store = RecordingStore()
        val controller = controller(logger = DebugRecordingLogger(logs))
        controller.bind(store)
        controller.onVisiblePages(setOf(p1))
        advanceUntilIdle()

        // 텍스트만 바뀐 p1 — 같은 overlay 목록, 다른 흐름의 새 문서 값.
        val p1Edited = PermanentPage(
            id = p1, pageSettings = pages[1].pageSettings, overlays = pages[1].overlays, flow = createPermanentPage("edited").flow,
        )
        document.value = Document(id = document.value.id, pages = listOf(pages[0], p1Edited, pages[2]))
        advanceUntilIdle()
        assertThat(plans(logs)).hasSize(1)

        // 대조: 보이는 p1 에 획 k3 이 더해지면 다시 계획하고 k3 을 올린다.
        store.calls.clear()
        val p1WithK3 = PermanentPage(
            id = p1, pageSettings = pages[1].pageSettings, overlays = p1Edited.overlays + stroke("p1-k3", k3), flow = p1Edited.flow,
        )
        document.value = Document(id = document.value.id, pages = listOf(pages[0], p1WithK3, pages[2]))
        advanceUntilIdle()
        assertThat(plans(logs)).hasSize(2)
        assertThat(store.calls).contains("load:k1,k3")
    }

    @Test
    fun aNewOverlayListWithTheSameKeys_doesNotReplan_butAnInsertedPageDoes() = runTest {
        val logs = CopyOnWriteArrayList<String>()
        val controller = controller(logger = DebugRecordingLogger(logs))
        controller.bind(RecordingStore())
        controller.onVisiblePages(setOf(p1))
        advanceUntilIdle()

        // 같은 element 의 새 목록 인스턴스 — 원본 키 집합은 같다.
        val p1Copied = PermanentPage(
            id = p1, pageSettings = pages[1].pageSettings, overlays = ArrayList(pages[1].overlays), flow = pages[1].flow,
        )
        document.value = Document(id = document.value.id, pages = listOf(pages[0], p1Copied, pages[2]))
        advanceUntilIdle()
        assertThat(plans(logs)).hasSize(1)

        // 대조: 원본 없는 페이지가 맨 앞에 끼어 페이지 순서가 바뀌면 다시 계획한다.
        document.value = Document(id = document.value.id, pages = listOf(page("pn"), pages[0], p1Copied, pages[2]))
        advanceUntilIdle()
        assertThat(plans(logs)).hasSize(2)
    }

    @Test
    fun aPinTransitionWithoutADocumentChange_replans() = runTest {
        val logs = CopyOnWriteArrayList<String>()
        val transitions = MutableStateFlow(0L)
        val controller = controller(logger = DebugRecordingLogger(logs))
        controller.bind(RecordingStore(transitions = transitions))
        controller.onVisiblePages(setOf(p1))
        advanceUntilIdle()
        // 대조: 문서 · 전환 모두 그대로면 다시 계획하지 않는다.
        advanceUntilIdle()
        assertThat(plans(logs)).hasSize(1)

        // 저장의 재결선처럼 문서 변경 없이 고정 구분이 바뀌었다.
        transitions.value = 1
        advanceUntilIdle()

        assertThat(plans(logs)).hasSize(2)
    }

    @Test
    fun pinnedBodiesOutsideEveryPage_comeOutOfTheBudget() = runTest {
        // 어느 페이지에도 없는 고정 원본 10 — 예산 15 − 10 = 5 라 p2 · p0 모두 안 맞는다.
        val store = RecordingStore(pinnedTotal = 10)
        val controller = controller()
        controller.bind(store)

        controller.onVisiblePages(setOf(p1))
        advanceUntilIdle()

        assertThat(store.calls).containsExactly("evict:k1", "load:k1").inOrder()
    }

    @Test
    fun unbound_doesNothing_andAwaitFails() = runTest {
        val store = RecordingStore()
        val controller = controller()
        controller.bind(store)
        controller.unbind()

        controller.onVisiblePages(setOf(p1))
        advanceUntilIdle()

        assertThat(store.calls).isEmpty()
        assertThrows(BodyUnavailableException::class.java) { kotlinx.coroutines.runBlocking { controller.awaitOriginals(setOf(p1)) } }
    }

    @Test
    fun awaitOriginals_loadsThosePages_andSignals() = runTest {
        val store = RecordingStore()
        val controller = controller()
        controller.bind(store)

        controller.awaitOriginals(setOf(p0, p1))

        assertThat(store.calls).containsExactly("load:k0,k1")
        assertThat(controller.epoch.value).isEqualTo(1)
        // 이미 있으면 올리지 않고 신호도 그대로다.
        controller.awaitOriginals(setOf(p0))
        assertThat(store.calls).hasSize(1)
        assertThat(controller.epoch.value).isEqualTo(1)
    }

    private fun plans(logs: List<String>) = logs.filter { it.startsWith("residency plan") }

    private fun page(name: String, vararg strokeKeys: StrokeBodyKey): PermanentPage {
        val base = createPermanentPage(name)
        val overlays = strokeKeys.mapIndexed { i, key -> stroke("$name-$i", key) }
        return PermanentPage(id = base.id, pageSettings = base.pageSettings, overlays = overlays, flow = base.flow)
    }

    private fun stroke(id: String, key: StrokeBodyKey) = StrokeElement(
        id = ElementId(id),
        bounds = RectEMU(0, 0, 10, 10),
        zOrder = 0,
        penType = PenType.PEN,
        color = 0,
        baseWidth = 2f,
        body = key,
        lod = LodFactory.strokeLod(BODY),
    )

    /** 디버그 로그 문면만 모으는 로거 — 계획 로그(실기기 판정 앵커)의 값을 본다. */
    private class DebugRecordingLogger(private val messages: MutableList<String>) : Logger {
        override fun verbose(tag: String, message: String) = Unit
        override fun debug(tag: String, message: String, throwable: Throwable?) {
            messages += message
        }
        override fun info(tag: String, message: String) = Unit
        override fun warning(tag: String, message: String, throwable: Throwable?) = Unit
        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }

    /**
     * 호출을 기록하는 저장소 대역 — 키마다 무게 10([pinned] 의 키만 고정), 올린 키만 메모리에 있다. 고정 합은 [pinnedTotal]
     * (어느 페이지에도 없는 고정까지 센 저장소 값)이다.
     */
    private class RecordingStore(
        private val failing: BodyKey? = null,
        private val gated: BodyKey? = null,
        private val gate: CompletableDeferred<Unit>? = null,
        private val pinnedTotal: Long = 0,
        private val pinned: Set<BodyKey> = emptySet(),
        transitions: StateFlow<Long>? = null,
    ) : BodyStore by TestBodies.store {
        override val pinTransitions: StateFlow<Long> = transitions ?: BodyResidency.NO_PIN_TRANSITIONS
        val calls = CopyOnWriteArrayList<String>()
        private val loaded = HashSet<BodyKey>()
        private var generation = 0L

        override fun peek(key: StrokeBodyKey): StrokeBody? = if (key in loaded) BODY else null
        override fun peek(key: MediaBodyKey): MediaBody? = null

        override suspend fun load(keys: Collection<BodyKey>) {
            // 포트 계약 — 호출마다 세대 1(기다리다 취소되거나 던져도).
            generation++
            if (gated != null && gated in keys) {
                calls += "load-start:${names(keys)}"
                gate!!.await()
            }
            calls += "load:${names(keys)}"
            if (failing != null && failing in keys) throw BodyUnavailableException(failing.raw)
            loaded += keys
        }

        override fun evictExcept(keep: Set<BodyKey>): Int {
            calls += "evict:${names(keep)}"
            val before = loaded.size
            loaded.retainAll(keep)
            val evicted = before - loaded.size
            if (evicted > 0) generation++
            return evicted
        }

        override fun residencyGeneration(): Long = generation

        override fun weightOf(key: BodyKey): BodyWeight = BodyWeight(10, pinned = key in pinned)

        override fun pinnedBytes(): Long = pinnedTotal

        private fun names(keys: Collection<BodyKey>) = keys.map { it.raw }.sorted().joinToString(",")
    }

    private companion object {
        val BODY = StrokeBody(listOf(StrokePoint(0, 0, 0.5f, 0), StrokePoint(5, 5, 0.5f, 8)))
    }
}
