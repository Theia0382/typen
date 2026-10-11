package com.starpiece.docunote.application.operation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/**
 * 사용자가 확인한 연산을 앱 수명 스코프에서 끝까지 실행한다 — Library 의 생성 · 이름 변경 · 삭제 · 가져오기 ·
 * 내보내기, 외부 열기의 가져오기, Editor 의 PDF 내보내기(ADR-0241, ADR-0050 원칙의 확장).
 *
 * 연산을 시작한 화면이 사라지거나(다른 화면으로 이동 · Activity 종료) 기다리던 코루틴이 취소돼도 연산은 계속되고,
 * 호출자는 기다림만 끊긴다. 그래서 결과 알림은 호출자가 아니라 블록 안에서 낸다 — 결과를 받을 호출자가 없어도
 * 알림은 뜬다.
 *
 * 블록은 취소가 아닌 예외를 스스로 잡아 알림 · 로그로 바꿔야 한다. 앱 수명 스코프에는 예외 처리기가 없어
 * [launch] 블록에서 새어 나간 예외는 앱을 종료시키고, [complete] 블록의 예외는 기다리던 호출자가 이미 취소됐으면
 * 조용히 사라진다. 블록이 취소를 관측하는 것은 앱 수명 스코프 자체가 취소될 때뿐이고(프로덕션 코드는 이 스코프를 취소하지
 * 않는다), 블록은 그 취소를 실패로 바꾸지 않고 다시 던진다. 앱 프로세스가 끝나면 블록은 아무것도 관측하지 못한 채 함께
 * 끝난다 — 막지 않는 한계다(ADR-0241).
 *
 * @param applicationScope 앱 수명 스코프(SupervisorJob + IO — 블록은 IO 에서 시작한다)
 */
class CompletingOperations(private val applicationScope: CoroutineScope) {

    /**
     * [block] 을 앱 수명 스코프에서 실행하고 결과를 기다린다. 호출자가 취소되면 기다림만 끊기고 [block] 은 끝까지 간다.
     * 재개는 호출자 문맥이다.
     *
     * @return [block] 의 결과
     */
    suspend fun <T> complete(block: suspend CoroutineScope.() -> T): T =
        applicationScope.async(block = block).await()

    /**
     * 결과가 필요 없는 [block] 을 앱 수명 스코프에서 실행한다.
     *
     * @return 실행 중인 연산의 [Job] — 호출자가 기다리지 않아도 된다
     */
    fun launch(block: suspend CoroutineScope.() -> Unit): Job = applicationScope.launch(block = block)
}
