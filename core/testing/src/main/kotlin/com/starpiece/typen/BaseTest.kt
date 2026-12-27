package com.starpiece.typen

import android.os.Looper
import com.starpiece.typen.core.document.testing.TestBodies
import com.starpiece.typen.testing.compose.StuckComposeDispatcherRule
import io.mockk.clearAllMocks
import io.mockk.unmockkAll
import org.junit.After
import org.junit.AfterClass
import org.junit.Rule
import org.junit.rules.TestRule
import org.koin.core.context.stopKoin
import org.robolectric.Shadows.shadowOf

/**
 * 모든 테스트의 Base Class
 *
 * 역할:
 * - Robolectric 환경에서 각 테스트 메서드 시작 때 Compose 디스패처가 멈춰 있지 않은지 확인
 * - Robolectric 환경에서 각 테스트 메서드 실행 후 main Looper 의 대기 작업을 소진
 * - 각 테스트 메서드 실행 후 MockK invocation 기록 정리
 * - 각 테스트 메서드 실행 후 Koin 정지 (다음 테스트의 중복 시작 방지)
 * - 각 테스트 클래스 완료 후 Mock 객체 완전 제거
 * - 각 테스트 클래스 완료 후 [TestBodies] 에 더한 저장소 해제, 실제 수식 엔진 적재 여부 확인
 *
 * 사용법:
 * ```
 * class SomeTest : BaseTest() {
 *     private lateinit var mock: Something
 *
 *     @Before
 *     fun setUp() {
 *         mock = mockk<Something>(relaxed = true)
 *     }
 *
 *     @Test
 *     fun test1() {
 *         // 테스트 로직
 *         // baseTearDown() 자동 호출됨
 *     }
 * }
 * ```
 *
 * # main Looper 소진이 필요한 이유
 *
 * Robolectric 은 테스트 사이 reset 에서 main Looper 의 대기 메시지를 실행하지 않고 버린다.
 * Compose 의 `AndroidUiDispatcher` 는 샌드박스(클래스로더)마다 하나만 만들어 재사용하는데,
 * 예약 플래그를 세우고 post 해 둔 콜백이 이렇게 버려지면 플래그가 내려가지 않아 같은
 * 샌드박스 안에서 다시는 dispatch 하지 않는다 — 그 뒤 전역 snapshot 쓰기의 apply 통지를
 * 기다리는 Compose 테스트는 idle 에 도달하지 못한다. 그래서 teardown 이 reset 보다 먼저 대기
 * 메시지를 실행해 비운다. 이 계약의 실행 오라클은 [BaseTestMainLooperDrainGuardTest] 다.
 *
 * 이 소진은 teardown 전에 끝난 작업만 비운다. Compose 상태를 쓰는 백그라운드 코루틴 · 스레드는 테스트가 끝날 때까지
 * 기다려 끝낸다(취소만 하지 않는다) — teardown 뒤에 온 쓰기는 비울 기회가 없다.
 *
 * # Robolectric 러너 상속 의무
 *
 * `@RunWith(RobolectricTestRunner::class)`(또는 `ParameterizedRobolectricTestRunner`·
 * `AndroidJUnit4`) 로 도는 테스트 클래스는 반드시 이 클래스를 상속해야 한다(강제:
 * source-gate 모듈의 `RobolectricBaseTestSourceGateTest`). main Looper 소진·Koin 정지 중 하나라도 빠진 테스트가
 * 하나 있으면, 그 테스트가 남긴 대기 작업·Koin 인스턴스가 같은 JVM 안 이후 테스트 전부를
 * 오염시킨다(순수 JVM 테스트는 이 소진·정지가 무동작이라 상속해도 해가 없다).
 */
abstract class BaseTest {

    /** 앞선 테스트가 Compose 디스패처를 멈춘 채 끝났으면 시작하자마자 실패시킨다. 다른 규칙보다 먼저 돈다. */
    @get:Rule(order = Int.MIN_VALUE)
    val stuckComposeDispatcherRule: TestRule = StuckComposeDispatcherRule()

    /**
     * 각 테스트 메서드 실행 후 자동 호출된다.
     *
     * 가장 먼저 main Looper 의 대기 작업을 소진한다(Robolectric 환경이 아니면 무동작).
     * 그 작업이 예외를 던지면 그 예외가 전파된다 — 대기 작업은 이 테스트가 설정한 mock 을
     * 쓰므로, 그 실패는 이 테스트가 남긴 작업의 실패로 귀속된다. `clearAllMocks()`·
     * `stopKoin()` 은 소진이 던지더라도 반드시 실행되도록 `finally` 에 둔다 —
     * `stopKoin()` 을 거르면 다음 Robolectric 테스트가 Koin 중복 시작 예외로 연쇄
     * 실패한다.
     *
     * When to override:
     * - 자식 클래스에서 추가 cleanup 필요 시
     * - 반드시 super.baseTearDown() 호출 필요
     *
     * Example:
     * ```
     * @After
     * override fun baseTearDown() {
     *     // 추가 cleanup
     *     customCleanup()
     *     // BaseTest cleanup 실행
     *     super.baseTearDown()
     * }
     * ```
     */
    @After
    open fun baseTearDown() {
        try {
            drainMainLooper()
        } finally {
            clearAllMocks()
            try {
                stopKoin()
            } catch (e: Exception) {
                // Koin이 시작되지 않은 경우 무시
            }
        }
    }

    /**
     * main Looper 에 지금 바로 실행 가능한 상태로 쌓인 메시지를 모두 실행한다.
     *
     * Robolectric 은 테스트 클래스가 도는 동안 main Looper 를 항상 준비해 두지만, 순수
     * JVM 테스트(`Looper.getMainLooper()` 가 null 을 돌려주는 환경)에서는 아무 일도
     * 하지 않는다. 가상 시계를 진행시키지는 않는다 — 지연 예약된 작업은 이 소진의 대상이
     * 아니다.
     */
    private fun drainMainLooper() {
        val mainLooper = Looper.getMainLooper() ?: return
        shadowOf(mainLooper).idle()
    }

    companion object {
        /**
         * 클래스의 모든 테스트 완료 후 호출된다. MockK 가 쥔 mock 객체를 완전히 제거하고 [TestBodies] 에 더한
         * 저장소를 놓아, 같은 JVM 의 다음 클래스로 상태와 메모리가 넘어가지 않게 한다.
         */
        @AfterClass
        @JvmStatic
        fun tearDownClass() {
            unmockkAll()
            TestBodies.releaseAdopted()
            checkFormulaEngineNotLoaded()
        }

        /**
         * Robolectric 테스트가 실제 수식 엔진을 적재하려 했으면 그 클래스를 실패로 만든다.
         *
         * 네이티브 라이브러리는 JVM 하나에서 클래스 로더 하나만 적재할 수 있다. Robolectric 의 클래스 로더가 먼저
         * 적재하면 같은 JVM 에서 뒤에 도는 엔진 테스트가 실패하므로, 원인인 이 클래스에서 드러낸다. 수식을 다루는
         * 화면 테스트는 조판기를 `UnavailableFormulaTypesetter` 나 가짜로 바꾼다. 실제 엔진 테스트는 Robolectric
         * 없이 돈다.
         *
         * 적재 기록은 클래스 로더에 남으므로, 한 클래스가 걸리면 같은 Robolectric 환경의 뒤 클래스도 함께 걸린다 —
         * 먼저 실행된 클래스가 원인이다.
         *
         * 엔진 클래스가 클래스패스에 없는 모듈의 테스트는 적재할 수도 없으므로 건너뛴다. 이름이 틀려서 찾지 못하는 경우는
         * `BaseTestFormulaEngineNameSourceGateTest` 가 막는다.
         */
        private fun checkFormulaEngineNotLoaded() {
            if (Looper.getMainLooper() == null) return // Robolectric 환경이 아니다
            val engine = try {
                Class.forName(FORMULA_ENGINE_CLASS)
            } catch (e: ClassNotFoundException) {
                return
            }
            val loaded = engine.getDeclaredField("loaded")
                .apply { isAccessible = true }
                .get(null)
            check(loaded == null) {
                "Robolectric 테스트가 실제 수식 엔진을 적재하려 했다 — FormulaTypesetter 를 UnavailableFormulaTypesetter 로 바꾼다: $loaded"
            }
        }

        private const val FORMULA_ENGINE_CLASS = "com.starpiece.typen.presentation.formula.engine.TypstNative"
    }
}
