package com.starpiece.docunote

import io.mockk.clearAllMocks
import io.mockk.unmockkAll
import org.junit.After

/**
 * 모든 테스트의 Base Class
 *
 * 역할:
 * - 각 테스트 메서드 실행 후 MockK 리소스 즉시 정리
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
 * 설계 핵심:
 * - clearAllMocks(): invocation 기록 정리
 * - unmockkAll(): mock 객체 완전 제거 (각 테스트 후 즉시!)
 * - System.gc(): GC 힌트 (메모리 회수 촉진)
 *
 * 설계 변경 이력:
 * - v1 (2025-10-30 15:57): unmockkAll()을 @AfterClass에 배치
 *   → 문제: 각 클래스 완료 후에만 실행되어 메모리 누적
 * - v2 (2025-10-30 17:00): unmockkAll()을 @After로 이동
 *   → 해결: 각 테스트 후 즉시 mock 객체 제거
 *
 * P1 근본 해결:
 * - forkEvery 제거 가능 (build.gradle.kts)
 * - 메모리 할당 감소 가능 (6GB→4GB, 1GB→512MB)
 * - 테스트 실행 시간 단축 (JVM 재시작 오버헤드 제거)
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
        unmockkAll()     // Mock 객체 완전 제거
        System.gc()      // GC 힌트
    }
}
