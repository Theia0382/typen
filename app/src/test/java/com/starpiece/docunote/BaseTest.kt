package com.starpiece.docunote

import io.mockk.clearAllMocks
import io.mockk.unmockkAll
import org.junit.After
import org.junit.AfterClass

/**
 * 모든 테스트의 기본 클래스
 *
 * 역할:
 * - 테스트 생명주기 표준화
 * - Mock 객체 자동 정리 (메모리 누수 방지)
 * - 테스트 격리 보장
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
 * 메모리 관리:
 * - @After: 각 테스트 메서드 후 mock invocation 기록 정리 (clearAllMocks)
 * - @AfterClass: 테스트 클래스 완료 후 모든 mock 객체 제거 (unmockkAll)
 *
 * P1 근본 해결:
 * - forkEvery 제거 가능 (build.gradle.kts)
 * - 메모리 할당 감소 가능 (6GB→4GB, 1GB→512MB)
 * - 테스트 실행 시간 단축 (JVM 재시작 오버헤드 제거)
 */
abstract class BaseTest {

    /**
     * 각 테스트 메서드 실행 후 자동 호출
     * 모든 mock invocation 기록 정리
     *
     * Purpose:
     * - MockK는 모든 mock 호출 기록을 메모리에 저장
     * - 테스트마다 호출 기록이 누적되면 메모리 누수 발생
     * - clearAllMocks()로 invocation 기록만 정리, mock 객체는 유지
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
        clearAllMocks()
    }

    companion object {
        /**
         * 테스트 클래스 완료 후 자동 호출
         * 모든 mock 객체 완전 제거
         *
         * Purpose:
         * - 테스트 클래스 내 모든 테스트 완료 후 호출
         * - unmockkAll()로 mock 객체 자체를 메모리에서 제거
         * - 클래스 간 완전한 격리 보장
         *
         * Lifecycle:
         * 1. Test method 1 실행 → @After baseTearDown() (기록 정리)
         * 2. Test method 2 실행 → @After baseTearDown() (기록 정리)
         * 3. ...
         * 4. 모든 테스트 완료 → @AfterClass afterClass() (객체 제거)
         */
        @AfterClass
        @JvmStatic
        fun afterClass() {
            unmockkAll()
        }
    }
}
