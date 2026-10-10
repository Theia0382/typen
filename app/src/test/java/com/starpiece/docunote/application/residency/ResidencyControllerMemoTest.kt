package com.starpiece.docunote.application.residency

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.ReachabilityProbe
import com.starpiece.docunote.TestBodies
import com.starpiece.docunote.createPermanentPage
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.body.BodyKey
import com.starpiece.docunote.domain.document.body.BodyKeys
import com.starpiece.docunote.domain.document.body.BodyStore
import com.starpiece.docunote.domain.document.body.BodyUnavailableException
import com.starpiece.docunote.domain.document.body.BodyWeight
import com.starpiece.docunote.domain.document.body.ImageLod
import com.starpiece.docunote.domain.document.body.LodFactory
import com.starpiece.docunote.domain.document.body.MediaBody
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.document.body.StrokeBody
import com.starpiece.docunote.domain.document.body.StrokeBodyKey
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.image.model.MediaBytes
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.RectEMU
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
import org.junit.Test
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random

/**
 * 원본 상주 관리자의 페이지 기억 — 저장소 세대가 기대값과 같을 때만 앞 계획의 무게 · 다 올라 있음을 다시 쓰고(바뀐 페이지만
 * 저장소에 묻는다), 세대는 같고 고정 전환만 늘면 고정이 있거나 덜 올라간 페이지 기억만 버리며, 내릴 것이 생길 수 있을 때만
 * 축출한다. 계획 결과는 기억이 없을 때와 같다.
 *
 * 문서는 페이지 여덟(q0 ~ q7)에 획 둘씩. 가짜 저장소는 포트 계약대로 세대 · 고정 전환을 세고, 무게는 키마다 정한 값(컨테이너
 * 추정 · 메모리 무게)을 돌려주며, 무게 조회 · 적재 · 축출 호출을 센다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ResidencyControllerMemoTest {

    private val keys = BodyKeys.interner()
    private val pageKeys = (0 until 8).map { p -> listOf(keys.stroke("q$p-a"), keys.stroke("q$p-b")) }
    private val pages = pageKeys.mapIndexed { p, ks -> page("q$p", ks) }
    private val ids = pages.map { it.id }
    private val document = MutableStateFlow(Document(id = DocumentId.generate(), pages = pages))
    private val scopes = CopyOnWriteArrayList<CoroutineScope>()

    @After
    fun tearDown() {
        scopes.forEach { it.cancel() }
    }

    @Test
    fun aMoveInsideTheWindow_asksOnlyTheNewlyVisitedPages() {
        runTest {
            // 예산 45 — 페이지 무게 20(키 10 둘): 보이는 q3 + 거리 1 의 q4 · q2(40) → q5 20 > 5 에서 멈춤. 방문 q3 · q4 · q2 · q5.
            val store = FakeStore()
            val controller = controller(budget = 45)
            controller.bind(store)
            controller.onVisiblePages(setOf(ids[3]))
            advanceUntilIdle()
            // 대조: 기억 없는 첫 계획은 방문한 네 페이지의 키 여덟 + 올린 세 페이지의 다시 물음 여섯.
            assertThat(store.weightCalls).isEqualTo(14)

            // 창 안에서 보이는 페이지가 q4 로 — 방문 q4 · q5 · q3 · q6. 기억에 없는 q5 · q6 만 묻는다(키 넷) + q5 적재 뒤 다시 물음 둘.
            store.weightCalls = 0
            controller.onVisiblePages(setOf(ids[4]))
            advanceUntilIdle()

            assertThat(store.weightCalls).isEqualTo(6)
        }
    }

    @Test
    fun aGenerationTheManagerDidNotExpect_forgetsEverything() {
        runTest {
            val store = FakeStore()
            val controller = controller(budget = 45)
            controller.bind(store)
            controller.onVisiblePages(setOf(ids[3]))
            advanceUntilIdle()

            // 관리자 밖에서 편집 고정이 한 번(세대 +1) — 다음 계획은 방문 페이지 키를 전부 다시 묻는다.
            store.pin(keys.stroke("elsewhere"), BODY)
            store.weightCalls = 0
            controller.onVisiblePages(setOf(ids[4]))
            advanceUntilIdle()

            // 고정 10 이 예산을 먼저 써 남은 35 — 보이는 q4 + q5(20) 를 넣고 q3 20 > 15 에서 멈춤. 방문 q4 · q5 · q3 의 키 여섯
            // + 적재한 q5 의 다시 물음 둘. 기억이 남아 있었다면 q4 · q3 은 묻지 않는다(대조는 앞 테스트).
            assertThat(store.weightCalls).isEqualTo(8)
        }
    }

    @Test
    fun someoneElsePuttingTheKeyInMemoryBeforeTheManagersLoad_stillForgets() {
        runTest {
            val store = FakeStore()
            val controller = controller(budget = 45)
            controller.bind(store)
            // 관리자의 첫 적재 직전에 남이 그 키들을 메모리에 둔다(스포이드 적재 흉내) — 관리자 load 는 아무것도 남기지 않는다.
            store.beforeLoad = { requested -> store.resident += requested; store.generation++ }
            controller.onVisiblePages(setOf(ids[3]))
            advanceUntilIdle()
            store.beforeLoad = null

            store.weightCalls = 0
            controller.onVisiblePages(setOf(ids[4]))
            advanceUntilIdle()

            // 남의 세대 몫이 관리자 몫과 상쇄되지 않아 기억을 전부 버린다 — 방문 q4 · q5 · q3 · q6 의 키 여덟 + q5 적재 뒤
            // q5 · q3 의 다시 물음 넷(이 계획에 적재가 있었으면 남길 페이지 무게를 다시 묻는다). 기억이 쓰였다면 여섯(앞 테스트).
            assertThat(store.weightCalls).isEqualTo(12)
        }
    }

    @Test
    fun aSaveOnlyTransition_forgetsPinnedAndPartlyLoadedPagesOnly() {
        runTest {
            val store = FakeStore()
            // q3 의 첫 키는 편집이 고정한 새 획이다.
            store.pinned += pageKeys[3][0]
            val controller = controller(budget = 45)
            controller.bind(store)
            controller.onVisiblePages(setOf(ids[3]))
            advanceUntilIdle()

            // 저장의 재결선만 — 고정 q3-a 가 상주로, 고정 전환 +1, 세대 그대로.
            store.weightCalls = 0
            store.askedKeys.clear()
            store.rebind(setOf(pageKeys[3][0]))
            advanceUntilIdle()

            // 고정이 있던 q3 · 덜 올라간(멈춘) q5 의 기억만 버린다 — q3 키 둘 + q5 키 둘. q2 · q4 는 묻지 않는다.
            assertThat(store.weightCalls).isEqualTo(4)
            assertThat(store.askedKeys).containsExactly(pageKeys[3][0], pageKeys[3][1], pageKeys[5][0], pageKeys[5][1])
        }
    }

    @Test
    fun evictionRunsOnlyWhenSomethingMayLeave() {
        runTest {
            val store = FakeStore()
            val controller = controller(budget = 45)
            controller.bind(store)
            controller.onVisiblePages(setOf(ids[3]))
            advanceUntilIdle()
            // 대조: 기억 없는 첫 계획은 축출한다.
            assertThat(store.evictCalls).isEqualTo(1)

            // 키 구성이 같은 새 목록 인스턴스(같은 키) — 축출하지 않는다.
            replacePage(3, pages[3].overlays.toMutableList())
            advanceUntilIdle()
            assertThat(store.evictCalls).isEqualTo(1)

            // 창이 그대로여도 q4 에서 획을 지우면 그 키의 상주를 정리하려 축출한다.
            replacePage(4, pages[4].overlays.take(1))
            advanceUntilIdle()
            assertThat(store.evictCalls).isEqualTo(2)
            assertThat(store.resident).doesNotContain(pageKeys[4][1])

            // 창을 떠나는 페이지가 생기면 축출한다.
            controller.onVisiblePages(setOf(ids[0]))
            advanceUntilIdle()
            assertThat(store.evictCalls).isEqualTo(3)
        }
    }

    @Test
    fun rememberedFullyLoadedPages_skipTheLoadCheck_andAFailedPageIsRetriedWithoutMemory() {
        runTest {
            val store = FakeStore()
            store.failing = pageKeys[4][0]
            val controller = controller(budget = 45)
            controller.bind(store)
            controller.onVisiblePages(setOf(ids[3]))
            advanceUntilIdle()
            // 첫 계획: q3 · q4(실패) · q2 적재 시도.
            assertThat(store.loadCalls).isEqualTo(3)

            // 실패가 있던 계획 뒤에는 기억 없이 — q4 를 다시 시도하고, 다 올라간 q3 · q2 는 peek 만 보고 load 하지 않는다.
            store.failing = null
            store.loadCalls = 0
            store.peekCalls = 0
            store.transitions.value++   // 계획을 다시 돌릴 계기(저장 전환 — 맵 변화 없음)
            advanceUntilIdle()
            assertThat(store.loadCalls).isEqualTo(1)
            assertThat(store.loadArgs.last()).containsExactly("q4-a", "q4-b")

            // 그다음 계획은 기억으로 — 다 올라 있는 q3 · q4 · q2 는 peek · load 모두 없다.
            store.loadCalls = 0
            store.peekCalls = 0
            controller.onVisiblePages(setOf(ids[2], ids[3]))
            advanceUntilIdle()
            assertThat(store.peekCalls).isEqualTo(1)   // 새로 남길 q1 의 첫 키에서 빠진 것을 보고 바로 적재한다
            assertThat(store.loadCalls).isEqualTo(1)
        }
    }

    @Test
    fun theFirstSaveOfA2xDocument_evictsOutsideTheWidenedWindow() {
        runTest {
            // 2.x 로 연 문서 — 전 원본 고정. 창은 보이는 q3 뿐이다(고정 합이 예산을 넘음).
            val store = FakeStore()
            pageKeys.flatten().forEach { store.pinned += it }
            val controller = controller(budget = 45)
            controller.bind(store)
            controller.onVisiblePages(setOf(ids[3]))
            advanceUntilIdle()
            val before = store.evictCalls

            // 대조: 아무것도 바뀌지 않으면 계획도 축출도 없다.
            advanceUntilIdle()
            assertThat(store.evictCalls).isEqualTo(before)

            // 첫 저장의 재결선 — 전 고정이 상주로. 다음 계획은 창(q3 · q4 · q2) 밖 상주 열 개를 내린다.
            store.rebind(pageKeys.flatten().toSet())
            advanceUntilIdle()
            assertThat(store.evictCalls).isEqualTo(before + 1)
            assertThat(store.lastEvicted).isEqualTo(10)
            assertThat(store.resident).containsExactlyElementsIn(pageKeys[2] + pageKeys[3] + pageKeys[4])
        }
    }

    @Test
    fun aSharedImageLoadedOnOnePage_updatesTheOtherPagesWeight() {
        runTest {
            // q2 · q4 가 같은 이미지(컨테이너 추정 30, 메모리 무게 5)를 둔다 — 보이는 q3 · 예산 60.
            val image = keys.media("media/shared.png")
            val store = FakeStore()
            store.containerWeight[image] = 30
            store.memoryWeight[image] = 5
            replacePage(2, pages[2].overlays + imageless(image))
            replacePage(4, pages[4].overlays + imageless(image))
            val reference = FakeStore()
            reference.containerWeight[image] = 30
            reference.memoryWeight[image] = 5

            val controller = controller(budget = 60)
            controller.bind(store)
            controller.onVisiblePages(setOf(ids[3]))
            advanceUntilIdle()
            controller.onVisiblePages(setOf(ids[2], ids[3]))
            advanceUntilIdle()

            // 같은 상태의 저장소에서 기억 없는 관리자가 같은 보이는 페이지로 계획한 결과와 같아야 한다.
            reference.resident += store.resident
            reference.generation = 0
            val fresh = controller(budget = 60)
            fresh.bind(reference)
            fresh.onVisiblePages(setOf(ids[2], ids[3]))
            advanceUntilIdle()

            assertThat(store.resident).containsExactlyElementsIn(reference.resident)
        }
    }

    @Test
    fun unbinding_releasesTheStore_evenWhileTheManagerIsHeld() {
        runTest {
            var store: FakeStore? = FakeStore()
            val reference = WeakReference(store)
            val controller = controller(budget = 45)
            controller.bind(store!!)
            controller.onVisiblePages(setOf(ids[3]))
            advanceUntilIdle()
            // 대조: 묶여 있는 동안은 관리자가 쥔다.
            store = null
            assertThat(ReachabilityProbe.awaitCollected(reference)).isFalse()

            controller.unbind()
            advanceUntilIdle()

            assertThat(ReachabilityProbe.awaitCollected(reference)).isTrue()
            assertThat(controller.epoch.value).isAtLeast(1)
        }
    }

    @Test
    fun withAndWithoutMemory_planTheSame_overRandomEditsAndSaves() {
        for (seed in listOf(3, 17, 41, 349)) {
            runTest {
                document.value = Document(id = document.value.id, pages = pages)
                val random = Random(seed)
                val remembered = FakeStore()
                val reference = FakeStore()
                val longLived = controller(budget = 70)
                longLived.bind(remembered)
                var visible = setOf(ids[3])
                longLived.onVisiblePages(visible)
                advanceUntilIdle()
                planFresh(reference, visible)

                repeat(30) { step ->
                    when (random.nextInt(5)) {
                        0 -> visible = setOf(ids[random.nextInt(8)])
                        1 -> {
                            // 획 하나 더함 — 편집 고정(세대 +1)과 문서 변경.
                            val p = random.nextInt(8)
                            val key = keys.stroke("s$seed-$step")
                            listOf(remembered, reference).forEach { it.pin(key, BODY) }
                            replacePage(p, document.value.pages[p].overlays + stroke("e$seed-$step", key))
                        }
                        2 -> {
                            // 획 하나 지움(Undo 이력이 쥔다고 보고 저장소는 그대로).
                            val p = random.nextInt(8)
                            val overlays = document.value.pages[p].overlays
                            if (overlays.isNotEmpty()) replacePage(p, overlays.drop(1))
                        }
                        3 -> {
                            // 저장 — 문서 밖 키 끌어올림, 문서 키 재결선.
                            val docKeys = document.value.pages.flatMap { pg -> pg.overlays.map { (it as StrokeElement).body } }.toSet()
                            listOf(remembered, reference).forEach { it.save(docKeys) }
                        }
                        else -> {
                            // 스포이드 적재 — 관리자 밖의 load. 앱의 스포이드처럼 보이는 페이지의 원본을 올린다(계획 계기가 아니다).
                            val ks = document.value.pages.filter { it.id in visible }
                                .flatMap { pg -> pg.overlays.map { (it as StrokeElement).body } }
                            listOf(remembered, reference).forEach { kotlinx.coroutines.runBlocking { it.load(ks) } }
                        }
                    }
                    longLived.onVisiblePages(visible)
                    advanceUntilIdle()
                    planFresh(reference, visible)

                    assertThat(remembered.resident).containsExactlyElementsIn(reference.resident)
                    assertThat(remembered.pinned).containsExactlyElementsIn(reference.pinned)
                }
            }
        }
    }

    /** 기억 없는 관리자로 한 번 계획한다 — 계획마다 새로 만든다. */
    private fun TestScope.planFresh(store: FakeStore, visible: Set<PageId>) {
        val fresh = controller(budget = 70)
        fresh.bind(store)
        fresh.onVisiblePages(visible)
        advanceUntilIdle()
        fresh.unbind()
        advanceUntilIdle()
    }

    private fun TestScope.controller(budget: Long): ResidencyController {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(dispatcher + SupervisorJob()).also { scopes += it }
        return ResidencyController(scope, budget, document, NoLogger, dispatcher)
    }

    private fun replacePage(index: Int, overlays: List<com.starpiece.docunote.domain.document.model.PageElement>) {
        val current = document.value.pages[index]
        val next = PermanentPage(id = current.id, pageSettings = current.pageSettings, overlays = overlays, flow = (current as PermanentPage).flow)
        document.value = Document(id = document.value.id, pages = document.value.pages.toMutableList().also { it[index] = next })
    }

    private fun page(name: String, strokeKeys: List<StrokeBodyKey>): PermanentPage {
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

    /** 이미지 원본 키를 쥔 element. */
    private fun imageless(key: MediaBodyKey) = ImageElement(
        id = ElementId("image-${key.raw}-${counter++}"),
        bounds = RectEMU(0, 0, 10, 10),
        zOrder = 0,
        body = key,
        mimeType = "image/png",
        lod = ImageLod.Undecodable,
        transform = ElementTransform.IDENTITY,
        style = ImageStyle.DEFAULT,
    )

    private var counter = 0

    private object NoLogger : Logger {
        override fun verbose(tag: String, message: String) = Unit
        override fun debug(tag: String, message: String) = Unit
        override fun info(tag: String, message: String) = Unit
        override fun warning(tag: String, message: String) = Unit
        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }

    /**
     * 포트 계약대로의 가짜 저장소 — 세대: load 호출마다 · 하나 이상 내린 축출 · pin 마다 · 상주를 옮긴 끌어올림. 고정 전환:
     * 끌어올림(옮긴 것이 있을 때) · 재결선. 무게: 고정 · 상주는 메모리 무게, 그 밖은 컨테이너 추정(기본 10).
     */
    private class FakeStore : BodyStore by TestBodies.store {
        val resident = HashSet<BodyKey>()
        val pinned = HashSet<BodyKey>()
        val containerWeight = HashMap<BodyKey, Long>()
        val memoryWeight = HashMap<BodyKey, Long>()
        var generation = 0L
        val transitions = MutableStateFlow(0L)
        var weightCalls = 0
        val askedKeys = ArrayList<BodyKey>()
        var peekCalls = 0
        var loadCalls = 0
        val loadArgs = ArrayList<List<String>>()
        var evictCalls = 0
        var lastEvicted = 0
        var failing: BodyKey? = null
        var beforeLoad: ((Collection<BodyKey>) -> Unit)? = null

        override fun peek(key: StrokeBodyKey): StrokeBody? = (peekCalls++).let { if (key in resident || key in pinned) BODY else null }
        override fun peek(key: MediaBodyKey): MediaBody? = (peekCalls++).let { if (key in resident || key in pinned) MEDIA else null }

        override suspend fun load(keys: Collection<BodyKey>) {
            generation++
            loadCalls++
            beforeLoad?.invoke(keys)
            loadArgs += keys.map { it.raw }.sorted()
            failing?.let { if (it in keys) throw BodyUnavailableException(it.raw) }
            resident += keys.filter { it !in pinned }
        }

        override fun evictExcept(keep: Set<BodyKey>): Int {
            evictCalls++
            val before = resident.size
            resident.retainAll(keep)
            lastEvicted = before - resident.size
            if (lastEvicted > 0) generation++
            return lastEvicted
        }

        override fun weightOf(key: BodyKey): BodyWeight {
            weightCalls++
            askedKeys += key
            return when (key) {
                in pinned -> BodyWeight(memoryWeight[key] ?: 10, pinned = true)
                in resident -> BodyWeight(memoryWeight[key] ?: 10, pinned = false)
                else -> BodyWeight(containerWeight[key] ?: 10, pinned = false)
            }
        }

        override fun pinnedBytes(): Long = pinned.sumOf { memoryWeight[it] ?: 10 }
        override val pinTransitions: StateFlow<Long> = transitions
        override fun residencyGeneration(): Long = generation

        override fun pin(key: StrokeBodyKey, body: StrokeBody) {
            resident -= key
            pinned += key
            generation++
        }

        /** 저장 — 문서 밖 키(관리자가 아는 상주 · 컨테이너)를 고정으로, 그다음 문서 키의 고정을 상주로. */
        fun save(docKeys: Set<BodyKey>) {
            val outside = resident.filter { it !in docKeys }
            if (outside.isNotEmpty()) {
                resident -= outside.toSet()
                pinned += outside
                generation++
                transitions.value++
            }
            rebind(docKeys)
        }

        /** 재결선 — [saved] 의 고정을 상주로, 고정 전환 +1, 세대 그대로. */
        fun rebind(saved: Set<BodyKey>) {
            val moved = pinned.filter { it in saved }
            pinned -= moved.toSet()
            resident += moved
            transitions.value++
        }
    }

    private companion object {
        val BODY = StrokeBody(listOf(StrokePoint(0, 0, 0.5f, 0), StrokePoint(5, 5, 0.5f, 8)))
        val MEDIA = MediaBody(MediaBytes(byteArrayOf(1, 2, 3)))
    }
}
