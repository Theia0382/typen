package com.starpiece.docunote

import io.mockk.clearAllMocks
import io.mockk.unmockkAll
import org.junit.After
import org.junit.AfterClass
import org.koin.core.context.stopKoin

/**
 * 모든 테스트의 Base Class
 *
 * 역할:
 * - 각 테스트 메서드 실행 후 MockK invocation 기록 정리
 * - 각 테스트 클래스 완료 후 Mock 객체 완전 제거
 * - OOM 방지를 위한 메모리 관리
 * - 테스트 간 격리 보장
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
 * 설계 핵심 (Best Practice P0 조치):
 * - @After: clearAllMocks() → 각 테스트 후 invocation 기록 정리
 * - @AfterClass: unmockkAll() → 클래스 완료 후 mock 객체 완전 제거
 *
 * 설계 변경 이력:
 * - legacy (2025-10-30 15:57): unmockkAll()을 @AfterClass에 배치
 *   → 문제: 각 클래스 완료 후에만 실행되어 메모리 누적
 * - (2025-10-30 17:00): unmockkAll()을 @After로 이동
 *   → 문제: Mock 재생성 오버헤드 증가, 테스트 실행 시간 증가
 * - v3 (2025-10-31 P0 조치): unmockkAll()을 @AfterClass로 복귀
 *   → 해결: Best Practice 준수, Mock 재생성 오버헤드 제거
 *   → 조합: build.gradle.kts forkEvery=100으로 메모리 누적 방지
 */
abstract class BaseTest {

    /**
     * 각 테스트 메서드 실행 후 자동 호출
     *
     * 중요: unmockkAll()을 @After에서 호출하여
     * 각 테스트 후 즉시 mock 객체를 제거합니다.
     * (@AfterClass는 클래스 완료 후에만 실행되어 메모리 누적 발생)
     *
     * Purpose:
     * - MockK는 모든 mock 호출 기록을 메모리에 저장
     * - Mock 객체 자체도 메모리를 대량 사용 (relaxed mock의 경우 더욱)
     * - 754개 테스트가 54개 클래스에 분산되어 있어, @AfterClass만으로는
     *   클래스 간 실행 중 mock 객체가 메모리에 누적됨
     * - @After에서 unmockkAll()을 호출하여 각 테스트 후 즉시 제거
     *
     * Trade-off:
     * - 장점: 메모리 누수 근본 차단, OOM 방지
     * - 단점: Mock 객체 재생성 오버헤드 (실행 시간 소폭 증가 예상)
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
        clearAllMocks()  // MockK invocation 기록 정리
        // unmockkAll()은 @AfterClass로 이동 (Best Practice)

        // Koin 정리 (Robolectric 테스트에서 중복 시작 방지)
        try {
            stopKoin()
        } catch (e: Exception) {
            // Koin이 시작되지 않은 경우 무시
        }
    }

    companion object {
        /**
         * 클래스의 모든 테스트 완료 후 호출
         *
         * Best Practice (P0 조치):
         * - @After: clearAllMocks() → 각 테스트 후 invocation 기록 정리
         * - @AfterClass: unmockkAll() → 클래스 완료 후 mock 객체 제거
         *
         * 이유:
         * - Mock 객체 재생성 오버헤드 감소 (클래스당 1회만 제거)
         * - 테스트 간 격리는 clearAllMocks()로 충분히 보장
         * - 전체 테스트 실행 시간 단축
         */
        @AfterClass
        @JvmStatic
        fun tearDownClass() {
            unmockkAll()  // Mock 객체 완전 제거
        }
    }
}
