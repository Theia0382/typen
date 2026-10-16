package com.starpiece.docunote.application.residency

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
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
import com.starpiece.docunote.domain.document.model.PageElement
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
import kotlinx.coroutines.runBlocking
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
 * 문서는 페이지 여덟(q0 ~ q7)에 획 둘씩. 거리순 방문은 같은 거리면 뒤쪽 페이지 먼저다(보이는 q3 이면 q4 · q2 · q5 · q1 …).
 * 가짜 저장소는 포트 계약대로 세대 · 고정 전환을 세고, 무게는 키마다 정한 값(컨테이너 추정 · 메모리 무게, 기본 둘 다 10)을
 * 돌려주며, 무게 조회 · peek · 적재 · 축출 호출을 센다.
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
            val store = fakeStore()
            val controller = controller(budget = 45)
            controller.bind(store)
            controller.onVisiblePages(setOf(ids[3]))
            advanceUntilIdle()
            // 대조: 기억 없는 첫 계획은 방문한 네 페이지의 키 여덟 + 올린 세 페이지의 다시 물음 여섯.
            assertThat(store.weightCalls).isEqualTo(14)

            // 창 안에서 보이는 페이지가 q4 로 — 방문 q4 · q5 · q3 · q6. 첫 계획에 적재가 있어 남기지 않은 q5 의 기억은 버렸다 —
            // 기억에 없는 q5 · q6 만 묻는다(키 넷) + q5 적재 뒤 다시 물음 둘. q2 가 창을 떠나 축출한다.
            store.weightCalls = 0
            controller.onVisiblePages(setOf(ids[4]))
            advanceUntilIdle()
            assertThat(store.weightCalls).isEqualTo(6)

            // 축출한 계획 뒤에도 기억을 쓴다(기대 세대에 자기 축출 몫을 센다) — 보이는 q5 로: 방문 q5 · q6 · q4 · q7, 새로 묻는
            // 것은 q6 · q7(키 넷) + q6 적재 뒤 다시 물음 둘.
            store.weightCalls = 0
            controller.onVisiblePages(setOf(ids[5]))
            advanceUntilIdle()
            assertThat(store.weightCalls).isEqualTo(6)
        }
    }

    @Test
    fun aGenerationTheManagerDidNotExpect_forgetsEverything() {
        runTest {
            val store = fakeStore()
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
            val store = fakeStore()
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
            val store = fakeStore()
            // q3 의 첫 키는 편집이 고정한 새 획이다.
            store.pinned += pageKeys[3][0]
            val controller = controller(budget = 45)
            controller.bind(store)
            controller.onVisiblePages(setOf(ids[3]))
            advanceUntilIdle()

            // 방문하지 않는 q7 에 원본 하나가 돌아온다(Undo) — 계획은 돌지만 적재 · 축출이 없어 멈춘 q5 의 기억(덜 올라감,
            // 무게 20)이 남는다. 이 계획은 q5 만 묻는다.
            store.weightCalls = 0
            replacePages(7 to pages[7].overlays + stroke("q7-restored", keys.stroke("q7-c")))
            advanceUntilIdle()
            assertThat(store.weightCalls).isEqualTo(2)

            // 저장의 재결선만 — 고정 q3-a 가 상주로, 고정 전환 +1, 세대 그대로. 새 세션이라 q5 원본의 컨테이너 무게가 2 씩.
            store.weightCalls = 0
            store.askedKeys.clear()
            store.rebind(setOf(pageKeys[3][0]), containerAfter = mapOf(pageKeys[5][0] to 2L, pageKeys[5][1] to 2L))
            advanceUntilIdle()

            // 고정이 있던 q3 · 덜 올라간 q5 의 기억만 버린다 — q4 · q2 는 묻지 않는다. q5 의 새 무게 4 가 남은 예산 5 안이라
            // q5 를 넣고 q1 에서 멈춘 뒤 q5 를 올려 다시 묻는다(q5 키는 두 번).
            assertThat(store.askedKeys).containsExactly(
                pageKeys[3][0], pageKeys[3][1], pageKeys[5][0], pageKeys[5][1],
                pageKeys[1][0], pageKeys[1][1], pageKeys[5][0], pageKeys[5][1],
            )
            assertThat(store.resident).containsAtLeast(pageKeys[5][0], pageKeys[5][1])
        }
    }

    @Test
    fun evictionRunsOnlyWhenSomethingMayLeave() {
        runTest {
            val store = fakeStore()
            val controller = controller(budget = 45)
            controller.bind(store)
            controller.onVisiblePages(setOf(ids[3]))
            advanceUntilIdle()
            // 대조: 기억 없는 첫 계획은 축출한다.
            assertThat(store.evictCalls).isEqualTo(1)

            // 창 안 q3 의 overlay 목록이 같은 element 의 새 인스턴스(키 구성이 같은 새 키 집합)로, 방문하지 않는 q7 에는 원본이
            // 하나 돌아온다 — 구성이 바뀌어 계획은 돌지만(멈춘 q5 만 묻는다) 축출하지 않는다.
            store.weightCalls = 0
            replacePages(
                3 to pages[3].overlays.toMutableList(),
                7 to pages[7].overlays + stroke("q7-restored", keys.stroke("q7-c")),
            )
            advanceUntilIdle()
            assertThat(store.weightCalls).isEqualTo(2)
            assertThat(store.evictCalls).isEqualTo(1)

            // 창이 그대로여도 q4 에서 획을 지우면 그 키의 상주를 정리하려 축출한다.
            replacePages(4 to pages[4].overlays.take(1))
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
            val store = fakeStore()
            store.failing = pageKeys[4][0]
            val controller = controller(budget = 45)
            controller.bind(store)
            controller.onVisiblePages(setOf(ids[3]))
            advanceUntilIdle()
            // 첫 계획: q3 · q4(실패) · q2 적재 시도.
            assertThat(store.loadCalls).isEqualTo(3)

            // 실패가 있던 계획 뒤에는 기억 없이 — q4 를 다시 시도하고, 다 올라간 q3 · q2 도 peek 으로 확인한다(q3 둘 · q4 첫 키 ·
            // q2 둘). 기억이 남았다면 q4 첫 키 하나뿐이다.
            store.failing = null
            store.loadCalls = 0
            store.peekCalls = 0
            store.transitions.value++   // 계획을 다시 돌릴 계기(저장 전환 — 맵 변화 없음)
            advanceUntilIdle()
            assertThat(store.loadCalls).isEqualTo(1)
            assertThat(store.loadArgs.last()).containsExactly("q4-a", "q4-b")
            assertThat(store.peekCalls).isEqualTo(5)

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
    fun aSaveThatMakesAPinnedPageBeyondTheWindowResident_evictsItThoughNoPageLeft() {
        runTest {
            // 멀리 있는 q0 의 획 둘은 편집이 고정한 새 획이다. 보이는 q5 · 예산 45 — 고정 20 이 예산을 먼저 써 남은 25: q6(20)
            // 을 넣고 q4 에서 멈춤. q0 은 방문하지 않는다.
            val store = fakeStore()
            pageKeys[0].forEach { store.pinned += it }
            val controller = controller(budget = 45)
            controller.bind(store)
            controller.onVisiblePages(setOf(ids[5]))
            advanceUntilIdle()
            assertThat(store.evictCalls).isEqualTo(1)
            assertThat(store.resident).containsExactlyElementsIn(pageKeys[5] + pageKeys[6])

            // 자동 저장의 재결선 — q0 의 고정이 상주로. 고정이 빠져 창이 q4 까지 넓어질 뿐 떠나는 페이지는 없지만, 창 밖에 생긴
            // 상주 q0 둘을 내린다.
            store.rebind(pageKeys[0].toSet())
            advanceUntilIdle()
            assertThat(store.evictCalls).isEqualTo(2)
            assertThat(store.lastEvicted).isEqualTo(2)
            assertThat(store.resident).containsExactlyElementsIn(pageKeys[4] + pageKeys[5] + pageKeys[6])
        }
    }

    @Test
    fun theFirstSaveOfA2xDocument_evictsOutsideTheNewWindow() {
        runTest {
            // 2.x 로 연 문서 — 전 원본 고정. 고정뿐인 페이지는 내릴 수 있는 무게가 0 이라 창은 문서 전체다(올릴 것은 없다).
            val store = fakeStore()
            pageKeys.flatten().forEach { store.pinned += it }
            val controller = controller(budget = 45)
            controller.bind(store)
            controller.onVisiblePages(setOf(ids[3]))
            advanceUntilIdle()
            assertThat(store.loadCalls).isEqualTo(0)
            assertThat(store.resident).isEmpty()

            // 첫 저장의 재결선 — 전 고정이 상주로. 다음 계획의 창은 q3 · q4 · q2 이고 그 밖 상주 열 개를 내린다.
            val before = store.evictCalls
            store.rebind(pageKeys.flatten().toSet())
            advanceUntilIdle()
            assertThat(store.evictCalls).isEqualTo(before + 1)
            assertThat(store.lastEvicted).isEqualTo(10)
            assertThat(store.resident).containsExactlyElementsIn(pageKeys[2] + pageKeys[3] + pageKeys[4])
        }
    }

    @Test
    fun aSharedImageLoadedOnOnePage_updatesTheWeightOfAnotherKeptPage() {
        runTest {
            // 예산 60, 보이는 q3 — 첫 계획은 q3 · q4 · q2 · q5 를 올린다.
            val image = keys.media("media/shared.png")
            val store = fakeStore(image)
            store.containerWeight[image] = 30
            store.memoryWeight[image] = 5
            val controller = controller(budget = 60)
            controller.bind(store)
            controller.onVisiblePages(setOf(ids[3]))
            advanceUntilIdle()

            // q3 · q4 에 같은 이미지(컨테이너 30, 메모리 5)가 놓인다(Undo) — 창은 q3(50) · q4(50). q3 이 이미지를 올리면 q4 는
            // 적재 없이 다 올라 있게 되지만 무게는 50 → 25 로 바뀐다.
            replacePages(
                3 to pages[3].overlays + imageElement(image),
                4 to pages[4].overlays + imageElement(image),
            )
            advanceUntilIdle()

            // 보이는 q5 — q6(20) 다음 q4 의 무게가 25 여야 남은 40 안에 들어 창이 q5 · q6 · q4 다(낡은 50 이면 q4 에서 멈춘다).
            controller.onVisiblePages(setOf(ids[5]))
            advanceUntilIdle()
            assertThat(store.resident).containsExactlyElementsIn(pageKeys[4] + pageKeys[5] + pageKeys[6] + image)
        }
    }

    @Test
    fun aSharedImageLoadedWithoutEviction_dropsTheStopPagesWeight() {
        runTest {
            // q4 · q6 에 같은 이미지(컨테이너 30, 메모리 5). 예산 45, 보이는 q3 — q4(50)에서 멈춰 q3 만.
            val image = keys.media("media/shared.png")
            replacePages(
                4 to pages[4].overlays + imageElement(image),
                6 to pages[6].overlays + imageElement(image),
            )
            val store = fakeStore(image)
            store.containerWeight[image] = 30
            store.memoryWeight[image] = 5
            val controller = controller(budget = 45)
            controller.bind(store)
            controller.onVisiblePages(setOf(ids[3]))
            advanceUntilIdle()

            // 보이는 q3 · q4 — 창이 넓어지기만 해 축출하지 않는다(q5 · q2 를 넣고 q6(50)에서 멈춤). q4 의 적재가 이미지를 올려
            // 멈춘 q6 의 실제 무게는 25 가 된다.
            controller.onVisiblePages(setOf(ids[3], ids[4]))
            advanceUntilIdle()
            assertThat(store.evictCalls).isEqualTo(1)

            // 보이는 q5 — 첫 방문 q6 의 무게가 25 여야 예산 45 안에 들어 창이 q5 · q6 이다(낡은 50 이면 q5 만).
            controller.onVisiblePages(setOf(ids[5]))
            advanceUntilIdle()
            assertThat(store.resident).containsExactlyElementsIn(pageKeys[5] + pageKeys[6] + image)
        }
    }

    @Test
    fun unbinding_releasesTheStore_evenWhileTheManagerIsHeld() {
        runTest {
            var store: FakeStore? = fakeStore()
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
                // 컨테이너 추정과 메모리 무게를 달리 둔다 — 적재 · 축출 · 재결선이 페이지 무게를 바꿔 낡은 기억이 계획에 드러난다.
                val remembered = fakeStore(memory = 6)
                val reference = fakeStore(memory = 6)
                val both = listOf(remembered, reference)
                val longLived = controller(budget = 70)
                longLived.bind(remembered)
                var visible = setOf(ids[3])

                // 오래 사는 관리자와 계획마다 새로 만든 관리자(기억 없음)가 같은 저장소 상태 · 같은 적재 순서를 낸다.
                fun settle(step: Int) {
                    longLived.onVisiblePages(visible)
                    advanceUntilIdle()
                    planFresh(reference, visible)
                    assertWithMessage("seed=$seed step=$step resident").that(remembered.resident)
                        .containsExactlyElementsIn(reference.resident)
                    assertWithMessage("seed=$seed step=$step pinned").that(remembered.pinned)
                        .containsExactlyElementsIn(reference.pinned)
                    assertWithMessage("seed=$seed step=$step loads").that(remembered.loadArgs)
                        .containsExactlyElementsIn(reference.loadArgs).inOrder()
                }

                fun keysOf(page: Int) = document.value.pages[page].overlays.map { (it as StrokeElement).body }

                fun save() {
                    // 저장 — 이전 세션이 아는 문서 밖 키 끌어올림, 문서 키 재결선(새 세션의 컨테이너 무게).
                    val docKeys: Set<BodyKey> = (0 until 8).flatMap { keysOf(it) }.toSet()
                    val sizes = docKeys.associateWith { 6L + random.nextInt(9) }
                    both.forEach { it.save(docKeys, sizes) }
                }

                settle(-1)
                repeat(30) { step ->
                    when (random.nextInt(7)) {
                        0 -> visible = setOf(ids[random.nextInt(8)])
                        1 -> {
                            // 획 하나 더함 — 편집 고정(세대 +1)과 문서 변경.
                            val p = random.nextInt(8)
                            val key = keys.stroke("s$seed-$step")
                            both.forEach { it.pin(key, BODY) }
                            replacePages(p to document.value.pages[p].overlays + stroke("e$seed-$step", key))
                        }
                        2 -> {
                            // 획 하나 지움(Undo 이력이 쥔다고 보고 저장소는 그대로).
                            val p = random.nextInt(8)
                            val overlays = document.value.pages[p].overlays
                            if (overlays.isNotEmpty()) replacePages(p to overlays.drop(1))
                        }
                        3 -> save()
                        4 -> {
                            // 스포이드 적재 — 관리자 밖의 load. 앱의 스포이드처럼 보이는 페이지의 원본을 올린다(계획 계기가 아니다).
                            val ks = (0 until 8).filter { ids[it] in visible }.flatMap { keysOf(it) }
                            both.forEach { runBlocking { it.load(ks) } }
                        }
                        5 -> {
                            // 다른 페이지의 원본을 이 페이지에도 둔다(같은 원본의 붙여넣기 · Undo) — 공유 키.
                            val p = random.nextInt(8)
                            val shared = keysOf(random.nextInt(8)).randomOrNull(random)
                            if (shared != null) {
                                replacePages(p to document.value.pages[p].overlays + stroke("c$seed-$step", shared))
                            }
                        }
                        else -> {
                            // 적재 실패 — 메모리에 없는 원본 하나를 읽지 못하는 동안 계획이 돌고, 읽게 된 뒤 다음 계획이 다시 시도한다.
                            val failing = (0 until 8).flatMap { keysOf(it) }
                                .filter { it !in remembered.resident && it !in remembered.pinned }
                                .randomOrNull(random)
                            both.forEach { it.failing = failing }
                            save()
                            settle(step)
                            both.forEach { it.failing = null }
                            save()
                        }
                    }
                    settle(step)
                }

                // 기억이 실제로 쓰였다 — 오래 사는 관리자가 무게를 덜 묻고 축출을 덜 불렀다.
                assertThat(remembered.weightCalls).isLessThan(reference.weightCalls)
                assertThat(remembered.evictCalls).isLessThan(reference.evictCalls)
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

    /** 처음 문서의 원본 키(와 [extra])를 컨테이너가 아는 가짜 저장소. */
    private fun fakeStore(vararg extra: BodyKey, memory: Long = 10) =
        FakeStore(known = pageKeys.flatten() + extra, memoryDefault = memory)

    /** 페이지들의 overlay 를 한 번의 문서 변경으로 바꾼다. */
    private fun replacePages(vararg changes: Pair<Int, List<PageElement>>) {
        val next = document.value.pages.toMutableList()
        for ((index, overlays) in changes) {
            val current = next[index] as PermanentPage
            next[index] = PermanentPage(id = current.id, pageSettings = current.pageSettings, overlays = overlays, flow = current.flow)
        }
        document.value = Document(id = document.value.id, pages = next)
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
    private fun imageElement(key: MediaBodyKey) = ImageElement(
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
        override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
        override fun info(tag: String, message: String) = Unit
        override fun warning(tag: String, message: String, throwable: Throwable?) = Unit
        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }

    /**
     * 포트 계약대로의 가짜 저장소 — 세대: load 호출마다 · 하나 이상 내린 축출 · pin 마다 · 상주를 옮긴 끌어올림. 고정 전환:
     * 끌어올림(옮긴 것이 있을 때) · 재결선(언제나). 무게: 고정 · 상주는 메모리 무게, 그 밖은 컨테이너 추정. 컨테이너가 아는
     * 키([known] — 처음 문서 · 마지막 재결선의 저장 문서 키)는 끌어올림의 대상이다.
     */
    private class FakeStore(
        known: Collection<BodyKey>,
        private val containerDefault: Long = 10,
        private val memoryDefault: Long = 10,
    ) : BodyStore by TestBodies.store {
        val known = HashSet(known)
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
                in pinned -> BodyWeight(memoryWeight[key] ?: memoryDefault, pinned = true)
                in resident -> BodyWeight(memoryWeight[key] ?: memoryDefault, pinned = false)
                else -> BodyWeight(containerWeight[key] ?: containerDefault, pinned = false)
            }
        }

        override fun pinnedBytes(): Long = pinned.sumOf { memoryWeight[it] ?: memoryDefault }
        override val pinTransitions: StateFlow<Long> = transitions
        override fun residencyGeneration(): Long = generation

        override fun pin(key: StrokeBodyKey, body: StrokeBody) {
            resident -= key
            pinned += key
            generation++
        }

        /** 저장 — 컨테이너가 아는 문서 밖 키(상주 · 컨테이너)를 고정으로, 그다음 문서 키를 재결선. */
        fun save(docKeys: Set<BodyKey>, containerAfter: Map<BodyKey, Long> = emptyMap()) {
            val outside = known.filter { it !in docKeys && it !in pinned }
            var fromResident = false
            for (key in outside) {
                if (resident.remove(key)) fromResident = true
                pinned += key
            }
            if (fromResident) generation++
            if (outside.isNotEmpty()) transitions.value++
            rebind(docKeys, containerAfter)
        }

        /** 재결선 — [saved] 의 고정을 상주로, 컨테이너가 아는 키는 [saved], 새 세션의 컨테이너 무게, 고정 전환 +1, 세대 그대로. */
        fun rebind(saved: Set<BodyKey>, containerAfter: Map<BodyKey, Long> = emptyMap()) {
            val moved = pinned.filter { it in saved }
            pinned -= moved.toSet()
            resident += moved
            known.clear()
            known += saved
            containerWeight.putAll(containerAfter)
            transitions.value++
        }
    }

    private companion object {
        val BODY = StrokeBody(listOf(StrokePoint(0, 0, 0.5f, 0), StrokePoint(5, 5, 0.5f, 8)))
        val MEDIA = MediaBody(MediaBytes(byteArrayOf(1, 2, 3)))
    }
}
