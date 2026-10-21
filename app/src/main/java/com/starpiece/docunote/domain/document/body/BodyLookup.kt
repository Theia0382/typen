package com.starpiece.docunote.domain.document.body

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 원본 본문을 읽는 쪽의 포트 — 렌더 · 지우개 · 저장 · PDF · 썸네일이 쓴다.
 *
 * 키는 그 키를 만든 저장소에서만 찾을 수 있다 — 키가 인스턴스 정체성이라 다른 열기의 저장소로 찾으면 언제나
 * 없다. 그래서 문서 값과 그 저장소는 한 쌍으로만 쓴다.
 */
interface BodyLookup {

    /** 원본이 지금 메모리에 있으면 돌려주고, 없으면 `null`. IO 를 하지 않는다 — 렌더 프레임에서 불러도 된다. */
    fun peek(key: StrokeBodyKey): StrokeBody?

    /** 원본이 지금 메모리에 있으면 돌려주고, 없으면 `null`. IO 를 하지 않는다. */
    fun peek(key: MediaBodyKey): MediaBody?

    /**
     * 원본을 돌려준다. 메모리에 없으면 읽어 오되 메모리에 남기지 않는다 — 돌려받은 쪽이 쥐는 동안만 산다. 컨테이너 원본을
     * 상주로 올려 두는 것은 [BodyResidency.load] 뿐이다(고정은 [BodyPinning.pin] · [BodyOrigins.pinRetainedOutside]).
     *
     * @throws BodyUnavailableException 이 저장소가 원본을 얻을 수 없는 키인 경우.
     */
    suspend fun require(key: StrokeBodyKey): StrokeBody

    /**
     * 원본을 돌려준다 — [require] (획)과 같은 규칙.
     *
     * @throws BodyUnavailableException 이 저장소가 원본을 얻을 수 없는 키인 경우.
     */
    suspend fun require(key: MediaBodyKey): MediaBody
}

/** 원본 본문을 고정하는 쪽의 포트 — 획 확정 · 이미지 배치 준비 · element 붙여넣기 · 컨테이너 읽기가 쓴다. */
interface BodyPinning {

    /**
     * 편집이 새로 만든 원본을 메모리에 고정한다. 고정은 [key] 인스턴스를 쥔 값이 있는 동안 남는다.
     *
     * @throws IllegalStateException [key] 가 이미 다른 원본 인스턴스로 고정된 경우(같은 키는 언제나 같은 원본이다).
     *   같은 인스턴스를 다시 고정하면 고정 상태는 그대로다([BodyResidency.residencyGeneration] 은 이 호출도 센다).
     */
    fun pin(key: StrokeBodyKey, body: StrokeBody)

    /**
     * 편집이 새로 만든 원본을 메모리에 고정한다.
     *
     * @throws IllegalStateException [key] 가 이미 다른 원본 인스턴스로 고정된 경우.
     */
    fun pin(key: MediaBodyKey, body: MediaBody)

    /**
     * [key] 의 원본이 메모리에 없을 때만(고정 · 상주 어느 쪽에도) [body] 를 고정한다 — 이미 있으면 아무것도 하지 않는다.
     * 있는지 보는 것과 고정하는 것을 저장소 잠금 안에서 한 번에 한다. 같은 키는 언제나 같은 원본이라 이미 있는 쪽을 그대로
     * 두며, 상주 원본을 고정으로 끌어올리지 않는다. 고정했을 때만 [BodyResidency.residencyGeneration] 을 1 올린다(그대로 두면
     * 올리지 않는다).
     *
     * 이미 있는 키를 다시 쓰는 쪽(같은 문서 안 이미지 붙여넣기)이 쓴다 — "없으면 고정" 을 [BodyLookup.peek] 뒤 [pin] 으로
     * 나눠 부르면 그 사이 상주 적재가 같은 키를 다른 인스턴스로 올려 [pin] 이 실패할 수 있다.
     */
    fun pinIfAbsent(key: MediaBodyKey, body: MediaBody)
}

/** 원본을 메모리에 올리고 내리는 쪽의 포트 — 상주 판단(Application)과 열기 검증이 쓴다. */
interface BodyResidency {

    /**
     * 이 키들의 원본을 읽어 검증한다. 상주 저장소(편집 세션)면 메모리에 올려 두고(이미 있으면 그대로), 단발 연산
     * 저장소면 [verify] 와 같다. 메모리에만 있는 저장소는 원본이 이미 있는지만 확인한다. 호출마다 [residencyGeneration] 을 1
     * 올린다 — 남긴 것이 없어도, 이미 다 있어도, 실패해도.
     *
     * @throws BodyUnavailableException 원본을 읽을 수 없거나 검증에 실패한 키가 있는 경우.
     */
    suspend fun load(keys: Collection<BodyKey>)

    /**
     * 이 키들의 원본을 읽어 검증만 한다 — 메모리에 남기지 않는다. 이미 메모리에 있는 원본은 읽지 않고 통과한다.
     *
     * @throws BodyUnavailableException 원본을 읽을 수 없거나 검증에 실패한 키가 있는 경우.
     */
    suspend fun verify(keys: Collection<BodyKey>)

    /**
     * 컨테이너에서 올려 둔 원본 가운데 [keep] 에 없는 것을 내린다 — 고정 원본은 건드리지 않는다(내린 원본은 다시 읽을 수
     * 있지만 고정 원본은 읽을 곳이 없다). IO 를 하지 않는다. 하나 이상 내렸으면 [residencyGeneration] 을 1 올린다.
     *
     * @param keep 남길 키 — 키는 인스턴스 정체성으로 비교된다.
     * @return 내린 원본 수.
     */
    fun evictExcept(keep: Set<BodyKey>): Int

    /** [key] 원본의 메모리 무게 추정과 고정 여부 — 원본을 읽지 않는다. 이 저장소가 모르는 키는 [BodyWeight.NONE]. */
    fun weightOf(key: BodyKey): BodyWeight

    /** 지금 고정된 원본 전체의 메모리 무게 추정 합 — 문서 밖에서만 쥐어진 고정 원본까지 센다. IO 를 하지 않는다. */
    fun pinnedBytes(): Long

    /**
     * 문서 값을 바꾸지 않고 원본의 고정 ↔ 상주 구분이 바뀐 횟수 — 저장의 끌어올림([BodyOrigins.pinRetainedOutside]) ·
     * 재결선([BodyOrigins.rebindTo])이 올린다. 상주 계획은 이 값이 바뀌면 다시 계획한다. [load] · [evictExcept] ·
     * [BodyPinning.pin] · [BodyPinning.pinIfAbsent] 는 올리지 않는다 — 앞 둘은 계획 자신의 동작이고, 편집이 고정한 원본은 그
     * 키가 문서에 들어오는 변경(획 확정 · 이미지 배치 · 붙여넣기)이 계획에 넣는다(배치 전 대기 중인 이미지의 고정은 그 변경까지
     * 계획에 반영되지 않는다). 그런 전환이 없는 저장소는 [NO_PIN_TRANSITIONS] 를 낸다.
     */
    val pinTransitions: StateFlow<Long>

    /**
     * 끌어올림 · 재결선([pinTransitions] 가 센다) 밖에서 고정 · 상주 맵이 바뀌었을 수 있는 호출의 횟수 — [load] 는 호출마다,
     * [evictExcept] 는 하나 이상 내렸을 때, [BodyPinning.pin] 은 호출마다, [BodyPinning.pinIfAbsent] 는 고정했을 때, 끌어올림은
     * 상주 원본을 고정으로 옮겼을 때 1 씩 올린다. 읽기(`peek` · `require` · [verify] · 출처 조회 · 무게)와 재결선은 올리지
     * 않는다. 상주 계획은 이 값과 [pinTransitions] 로 자기 기억이 저장소와 맞는지 본다 — 자기 호출 수와 [evictExcept]
     * 반환값만으로 자기 몫을 셀 수 있어야 하므로 증가는 호출 단위로 정확하다. 맵이 없는 저장소(해제된 세션의 대체 저장소)는
     * 언제나 0.
     */
    fun residencyGeneration(): Long

    companion object {
        /** 고정 전환이 일어나지 않는 저장소의 [pinTransitions] — 언제나 0. */
        val NO_PIN_TRANSITIONS: StateFlow<Long> = MutableStateFlow(0L).asStateFlow()
    }
}

/**
 * 원본 하나의 메모리 무게 추정 — 상주 계획의 입력.
 *
 * @property bytes 메모리 무게 추정(바이트). 메모리에 있으면 [Body.memoryWeight], 컨테이너에만 있으면 저장소의 추정.
 * @property pinned 고정 원본인가 — 고정 원본은 내릴 수 없다.
 */
data class BodyWeight(val bytes: Long, val pinned: Boolean) {
    companion object {
        /** 저장소가 모르는 키의 무게. */
        val NONE = BodyWeight(0, pinned = false)
    }
}

/**
 * 한 열기(편집 세션 또는 Library 단발 연산)의 본문 저장소 보유 하나. 닫는 책임은 받은 쪽에 있다.
 *
 * 저장소 하나를 여러 보유가 나눠 쥘 수 있다([share]) — 모든 보유가 닫혀야 저장소가 컨테이너를 놓는다. 닫힌 보유는
 * 컨테이너를 더 읽지 않는다 — [require] · [load] · [verify] · [originOf] 가 컨테이너를 읽어야 하면 [BodyUnavailableException],
 * [share] 는 [IllegalStateException] 이다. 같은 저장소의 다른 보유는 계속 쓸 수 있고, 메모리에 있는 원본은 닫힌 보유에서도
 * [peek] 된다. 보유를 나누지 않는 저장소([MemoryBodyStore] — [share] 가 자기 자신이다)는 닫아도 달라지는 것이 없다.
 */
interface BodyStore : BodyLookup, BodyPinning, BodyResidency, BodyOrigins, AutoCloseable {

    /**
     * 같은 저장소의 보유를 하나 더 얻는다 — 받은 쪽이 닫는다.
     *
     * @throws IllegalStateException 이 보유가 이미 닫힌 경우. 보유를 나누지 않는 [MemoryBodyStore] 는 던지지 않는다.
     */
    fun share(): BodyStore
}

/** 저장소가 [keyRaw] 키의 원본을 얻을 수 없다. */
class BodyUnavailableException(val keyRaw: String) :
    RuntimeException("본문 저장소가 원본을 얻을 수 없는 키입니다 (key=$keyRaw)")
