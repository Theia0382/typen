package com.starpiece.docunote.presentation.compose.util

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * composition 범위 코루틴에서 메인이 아닌 스레드에서 끝날 수 있는 suspend 작업을 기다리고, 그 뒤의
 * 실행을 메인 스레드에서 이어 간다 — [block] 을 `Dispatchers.Main.immediate` 문맥에서 실행한다.
 *
 * # 쓰는 자리
 *
 * `produceState` · `LaunchedEffect` · `rememberCoroutineScope().launch` 본문이 IO 등 메인이 아닌
 * 스레드에서 끝나는 작업을 기다릴 때. 호출자 쪽에 `withContext` 가 없어도 해당한다 — 데이터 계층 포트의
 * suspend 호출처럼 그 안에서 스레드가 바뀌면, 그 작업이 끝난 스레드에서 호출자의 재개가 일어난다.
 * 기다린 작업과 그 결과를 쓰는 코드를 함께 [block] 에 넣거나, 결과를 돌려받아 블록 밖에서 쓴다. 어느
 * 쪽이든 블록이 돌려준 뒤의 실행은 메인 스레드다.
 *
 * # 왜 필요한가
 *
 * composition 범위 코루틴의 재개 스레드는 그 코루틴 문맥의 디스패처가 정한다. 프로덕션의 창 Recomposer
 * 문맥(`AndroidUiDispatcher`)은 재개를 언제나 UI 스레드로 dispatch 한다. 반면 Compose UI 테스트 하니스의
 * 기본 effect 디스패처(`UnconfinedTestDispatcher`)는 재개를 작업이 끝난 스레드에서 그대로 이어 가고, 그
 * 자리에서 snapshot apply 통지까지 보낸다. 그러면 재합성 · 레이아웃 변경이 메인이 아닌 스레드에서 돌아
 * `CalledFromWrongThreadException` 과 slot table 손상이 난다. 이 함수는 호출자 문맥의 디스패처와
 * 무관하게 "기다린 결과의 반영은 메인 스레드" 를 코드로 보장한다. 블록 안에서 메인이 아닌 스레드에서
 * 끝난 작업은 블록의 continuation 을 재개하며, `Dispatchers.Main` 이 그 재개를 메인 루퍼로 dispatch 한다.
 *
 * # 비용
 *
 * 이미 메인 스레드에서 부르면 들어갈 때 dispatch 하지 않는다(`immediate`). 메인이 아닌 스레드에서 작업이
 * 끝나면 결과 반영까지 메인 루퍼 hop 이 한 번 늘어난다. 블록 안 예외와 취소는 그대로 전파된다.
 *
 * # 쓰지 않는 자리
 *
 * composition 밖의 코루틴(앱 수명 스코프 · 저장 사슬). 그런 코루틴에서 쓰면 진행이 메인 스레드를
 * 요구하게 되는데, Editor 화면 이탈 flush 는 메인 스레드를 막은 채 저장 사슬이 끝나기를 기다리므로
 * 교착한다(저장 사슬 잠금 구간은 메인에 기대지 않는다 — Library Spec LIB-INV12).
 *
 * 같은 뜻으로 `withContext(Dispatchers.Main.immediate)` 를 직접 쓰지 않는다 — 이 함수가 규칙의 코드상
 * 유일한 형태이고, 소스 게이트(`CompositionMainResumeSourceGateTest`)가 이 이름으로 둘러쌈을 판정한다.
 * 흐름 수집(`collectAsState` · `collectAsStateWithLifecycle`)은 이 함수 대신 수집 문맥 인자를
 * `Dispatchers.Main.immediate` 로 준다 — 수명 인지 수집도 수집 블록 자체는 호출자(composition) 문맥에서
 * 돌기 때문이다.
 *
 * 규칙의 정본: ui-assembly Spec UI-INV7. 결정 근거: ADR-0194.
 */
suspend fun <T> withMainResume(block: suspend CoroutineScope.() -> T): T =
    withContext(Dispatchers.Main.immediate, block)
