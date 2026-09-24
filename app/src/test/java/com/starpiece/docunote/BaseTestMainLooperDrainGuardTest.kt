package com.starpiece.docunote

import android.os.Looper
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import com.google.common.truth.Truth.assertWithMessage
import kotlin.coroutines.ContinuationInterceptor
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * `BaseTest` 의 teardown 이 main Looper 대기 디스패치를 실제로 비우는지를 재는 순서 의존
 * 회귀 가드.
 *
 * # 재는 연쇄
 *
 * Compose 런타임은 이 클래스로더(샌드박스) 안에서 `AndroidUiDispatcher.Main` 을 1개만
 * 만들어 재사용한다. 이 디스패처는 dispatch 될 때 트램펄린·프레임 예약 플래그를 세우고
 * main Looper 에 콜백을 post 하며, 그 콜백이 실제로 돌아 큐를 비워야만 플래그를 내린다.
 * 어떤 테스트가 composition 밖(전역 snapshot)에서 state 를 쓴 뒤 main Looper 를 비우지
 * 않고 끝나면 이 예약이 남는다 — Robolectric 의 테스트 간 reset 은 Looper 메시지 큐만
 * 비우고 이 디스패처 인스턴스(및 그 private 플래그)는 건드리지 않으므로, 다음 테스트가
 * 시작할 때도 예약은 그대로 남아 있다. `BaseTest` teardown 이 매 테스트 뒤 main Looper 를
 * 비워야 이 예약이 다음 테스트로 넘어가지 않는다.
 *
 * # 클래스 안 실행 순서 고정
 *
 * 이 가드는 한 클래스 안에서 메서드가 이름 오름차순(a → b → c → d)으로 도는 것을 전제한다.
 * 메서드 단독 실행(`a` 없이 `b`·`c`·`d` 만 돌리는 것)은 이 전제를 깨 실패한다.
 *
 * - `a` — Compose content 를 한 번 그려 이 샌드박스에서 위 디스패처를 초기화한다.
 * - `b` — 아직 트리거가 없는 상태에서 관측 절차를 실행해 GREEN 을 확인한다(관측 절차 자체가
 *   고장난 것이 아님을 보이는 대조).
 * - `c` — 새 전역 state 를 만들어 쓰고, main Looper 를 비우지 않은 채 끝난다. 그 직후
 *   main Looper 가 idle 이 아님을 전제로 단언해, 예약이 실제로 섰음을 고정한다.
 * - `d` — `c` 가 남긴 예약이 `BaseTest` teardown 에서 비워졌는지를 관측 절차로 확인한다.
 *   teardown 이 비우지 못했다면 `d` 진입 시점에 예약이 여전히 남아 있고, 실패 메시지의 진단
 *   값은 `tramp=true frame=true delivered=false appliedSize=0` 이다(두 플래그가 선 채로 남고,
 *   새 전역 쓰기의 apply 가 관찰자에 한 건도 전달되지 않는다).
 *
 * # 관측 절차의 두 축
 *
 * `b`·`d` 가 공유하는 관측 절차는 디스패처의 private 예약 플래그(둘 다 꺼져 있어야 한다)와,
 * 그 시점에 새로 만든 state 에 쓴 값이 실제로 apply 관찰자에 전달되는지(전역 쓰기 →
 * 관찰자 → 디스패처 위 소비 코루틴 → apply 통지 경로가 실제로 돈다는 뜻이다)를 함께 잰다.
 * 새로 만든 state 는 쓰기 전에 `Snapshot.notifyObjectsInitialized()` 로 초기화 완료 처리를
 * 해 둔다 — 그러지 않으면 그 state 의 첫 레코드가 현재 전역 snapshot 과 같은 id 를 가져
 * 쓰기가 전역 변경 집합에 기록되지 않고, apply 관찰자에도 영영 전달되지 않는다.
 *
 * 이 클래스가 도는 Compose UI 런타임의 private 필드 이름(`scheduledTrampolineDispatch`·
 * `scheduledFrameDispatch`)이 향후 라이브러리 개정으로 바뀌면 리플렉션이
 * `NoSuchFieldException` 을 던져 이 가드 자체가 실패로 신호한다(조용히 통과하지 않는다).
 *
 * # 전제 조건
 *
 * Robolectric 의 Looper 는 이 클래스에서 기본 PAUSED 모드로 동작한다 — 이 모드에서만
 * "post 됐지만 아직 실행되지 않은 콜백" 이라는 관측 대상이 존재한다. 이 클래스는 클래스
 * 수준 Compose rule 을 두지 않는다 — rule 을 두면 매 메서드 teardown 에서 rule 이 자체적으로
 * main Looper 를 돌려 관측 대상이 사라진다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class BaseTestMainLooperDrainGuardTest : BaseTest() {

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `a compose content starts the apply-notification dispatcher in this sandbox`() {
        runComposeUiTest {
            setContent { BasicText(COMPOSE_MARKER_TEXT) }
            onNodeWithText(COMPOSE_MARKER_TEXT).assertExists()
        }
    }

    @Test
    fun `b baseline before any trigger observes a fully drained dispatcher`() {
        observeTeardownDrainContract()
    }

    @Test
    fun `c writes a fresh global state without draining to arm the pending dispatch`() {
        val state = mutableStateOf(0)
        state.value = 1
        val isIdleAfterWrite = shadowOf(Looper.getMainLooper()).isIdle
        assertWithMessage(
            "전역 쓰기 직후 main Looper 가 이미 idle 이면 대기 디스패치가 서지 않은 것이다 " +
                "(isIdleAfterWrite=$isIdleAfterWrite)"
        ).that(isIdleAfterWrite).isFalse()
    }

    @Test
    fun `d observes the drain contract after the previous test's undrained write`() {
        observeTeardownDrainContract()
    }

    /**
     * 디스패처의 private 예약 플래그 둘 다 꺼져 있는지, 그리고 지금 새로 쓰는 state 가 apply
     * 관찰자에 실제로 전달되는지를 함께 재고 단언한다. 두 값 모두 계산을 마친 뒤에 단언하므로,
     * 어느 쪽이 실패해도 실패 메시지에 네 값(플래그 둘·전달 여부·전달된 객체 수)이 함께 남는다.
     */
    private fun observeTeardownDrainContract() {
        val dispatcher = requireNotNull(AndroidUiDispatcher.Main[ContinuationInterceptor]) {
            "AndroidUiDispatcher.Main 컨텍스트에 ContinuationInterceptor 원소가 없다"
        }
        val scheduledTrampolineDispatch = readPrivateBooleanField(dispatcher, "scheduledTrampolineDispatch")
        val scheduledFrameDispatch = readPrivateBooleanField(dispatcher, "scheduledFrameDispatch")

        val state = mutableStateOf(0)
        Snapshot.notifyObjectsInitialized()
        val appliedObjects = mutableSetOf<Any>()
        val observerHandle = Snapshot.registerApplyObserver { changed, _ -> appliedObjects.addAll(changed) }
        try {
            state.value = 1
            shadowOf(Looper.getMainLooper()).idle()
        } finally {
            observerHandle.dispose()
        }
        val delivered = appliedObjects.any { it === state }

        val diagnostics = "tramp=$scheduledTrampolineDispatch frame=$scheduledFrameDispatch " +
            "delivered=$delivered appliedSize=${appliedObjects.size}"

        assertWithMessage("main Looper 대기 디스패치 예약 플래그가 남아 있다 ($diagnostics)")
            .that(scheduledTrampolineDispatch || scheduledFrameDispatch)
            .isFalse()
        assertWithMessage("방금 쓴 state 객체가 apply 관찰자에 전달되지 않았다 ($diagnostics)")
            .that(delivered)
            .isTrue()
    }

    private fun readPrivateBooleanField(target: Any, fieldName: String): Boolean {
        val field = target.javaClass.getDeclaredField(fieldName)
        field.isAccessible = true
        return field.getBoolean(target)
    }

    private companion object {
        private const val COMPOSE_MARKER_TEXT = "BaseTestMainLooperDrainGuard"
    }
}
