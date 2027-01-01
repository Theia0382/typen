package com.starpiece.typen.application.residency

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.domain.body.MemoryBodyStore
import com.starpiece.typen.document.StrokeBody
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.model.domain.testing.ReachabilityProbe
import com.starpiece.typen.document.model.domain.testing.createPermanentPage
import com.starpiece.typen.platform.logging.api.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.lang.ref.WeakReference
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.model.domain.body.ArrayStrokeLod

/**
 * 편집 세션 해제 뒤 상주 관리자가 남아도(해제된 편집 ViewModel 을 화면 쪽 내부 상태가 붙든 경우) 놓은 저장소 · 그 원본을
 * 붙들지 않는다 — 계획을 한 번 끝낸 뒤여도.
 *
 * 해제 순서는 편집 ViewModel 해제와 같다 — 갱신 범위(ViewModel 범위)가 먼저 닫히고, 그다음 [ResidencyController.unbind] 가
 * 불린다. 그래서 저장소를 바꾸거나 놓을 때 수집 안에서 도는 기억 비우기는 돌지 않는다.
 *
 * 테스트는 관리자를 끝까지 강하게 쥔다. 저장소 · 원본은 만드는 함수 안에서만 강하게 쥐고, 테스트는 약한 참조만 받는다 —
 * 회수는 [ReachabilityProbe] 로 관측한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ResidencyControllerReleaseGuardTest {

    private val key = BodyKey.newStroke()
    private val page = page("p0")
    private val document = MutableStateFlow(Document(id = DocumentId.generate(), pages = listOf(page)))

    @Test
    fun releasedAfterAPlan_doesNotKeepTheStoreOrItsBodies() = runTest {
        val planLogs = mutableListOf<String>()
        val (scope, controller, held) = controllerAfterOnePlan(planLogs)
        // 전제 — 계획이 한 번 끝났다(그 끝에서 기억이 맞는 저장소 상태를 남긴다).
        assertThat(planLogs.single()).startsWith("residency plan visible=1 keep=1 evicted=0 loaded=0 failed=0")
        // 대조 — 해제 전에는 묶인 저장소와 그 원본이 남는다.
        assertThat(ReachabilityProbe.awaitCollected(held.store)).isFalse()

        scope.cancel()
        controller.unbind()
        // 취소된 수집이 테스트 스케줄러 위에서 끝나 자기 지역 참조(저장소)를 놓게 한다 — 실 편집 세션에서는 ViewModel 범위의
        // 디스패처가 바로 돌린다.
        advanceUntilIdle()

        assertThat(ReachabilityProbe.awaitCollected(held.store)).isTrue()
        assertThat(ReachabilityProbe.awaitCollected(held.body)).isTrue()
    }

    /** 저장소와 그 원본의 약한 참조. */
    private class HeldStore(val store: WeakReference<MemoryBodyStore>, val body: WeakReference<StrokeBody>)

    /**
     * 원본 하나를 고정한 저장소를 묶고 그 페이지를 보이게 해 계획을 한 번 끝낸 관리자 — 저장소 · 원본은 이 함수 안에서만 강하게
     * 쥔다.
     */
    private fun TestScope.controllerAfterOnePlan(
        planLogs: MutableList<String>,
    ): Triple<CoroutineScope, ResidencyController, HeldStore> {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(dispatcher + SupervisorJob())
        val controller = ResidencyController(scope, BUDGET, document, PlanLogger(planLogs), dispatcher)
        val store = MemoryBodyStore()
        val body = StrokeBody.fromAbsolute(POINTS, StrokeElement.originOf(BOUNDS))
        store.pin(key, body)
        controller.bind(store)
        controller.onVisiblePages(setOf(page.id))
        advanceUntilIdle()
        return Triple(scope, controller, HeldStore(WeakReference(store), WeakReference(body)))
    }

    private fun page(name: String): PermanentPage {
        val base = createPermanentPage(name)
        val stroke = StrokeElement(
            id = ElementId("$name-0"),
            bounds = BOUNDS,
            zOrder = 0,
            penType = PenType.PEN,
            color = 0,
            baseWidth = Pt(2f),
            body = key,
            lod = ArrayStrokeLod.of(StrokeBody.fromAbsolute(POINTS, StrokeElement.originOf(BOUNDS))),
        )
        return PermanentPage(id = base.id, pageSettings = base.pageSettings, overlays = listOf(stroke), flow = base.flow)
    }

    /** 계획 로그(디버그) 문면만 모으는 로거. */
    private class PlanLogger(private val messages: MutableList<String>) : Logger {
        override fun verbose(tag: String, message: String) = Unit
        override fun debug(tag: String, message: String, throwable: Throwable?) {
            if (message.startsWith("residency plan")) messages += message
        }
        override fun info(tag: String, message: String) = Unit
        override fun warning(tag: String, message: String, throwable: Throwable?) = Unit
        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }

    private companion object {
        const val BUDGET = 1_000L
        val BOUNDS = RectEMU(Emu(1_000), Emu(2_000), Emu(1_301), Emu(2_601))
        val POINTS = listOf(StrokePoint(Emu(1_000), Emu(2_000), 0.5f, 100), StrokePoint(Emu(1_300), Emu(2_600), 0.625f, 108))
    }
}
