package com.starpiece.docunote

import android.os.Looper
import io.mockk.clearAllMocks
import io.mockk.unmockkAll
import org.junit.After
import org.junit.AfterClass
import org.koin.core.context.stopKoin
import org.robolectric.Shadows.shadowOf

/**
 * 모든 테스트의 Base Class
 *
 * 역할:
 * - Robolectric 환경에서 각 테스트 메서드 실행 후 main Looper 의 대기 작업을 소진
 * - 각 테스트 메서드 실행 후 MockK invocation 기록 정리
 * - 각 테스트 메서드 실행 후 Koin 정지 (다음 테스트의 중복 시작 방지)
 * - 각 테스트 클래스 완료 후 Mock 객체 완전 제거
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
 * # Robolectric 러너 상속 의무
 *
 * `@RunWith(RobolectricTestRunner::class)`(또는 `ParameterizedRobolectricTestRunner`·
 * `AndroidJUnit4`) 로 도는 테스트 클래스는 반드시 이 클래스를 상속해야 한다(강제:
 * [RobolectricBaseTestSourceGateTest]). main Looper 소진·Koin 정지 중 하나라도 빠진 테스트가
 * 하나 있으면, 그 테스트가 남긴 대기 작업·Koin 인스턴스가 같은 JVM 안 이후 테스트 전부를
 * 오염시킨다(순수 JVM 테스트는 이 소진·정지가 무동작이라 상속해도 해가 없다).
 */
abstract class BaseTest {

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
         * 클래스의 모든 테스트 완료 후 호출된다. MockK 가 쥔 mock 객체를 완전히 제거해
         * 클래스 사이 메모리 누적을 막는다.
         */
        @AfterClass
        @JvmStatic
        fun tearDownClass() {
            unmockkAll()
        }
    }
}
