package com.starpiece.docunote.domain.document.body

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
     * 원본을 돌려준다. 메모리에 없으면 적재가 끝날 때까지 기다린다.
     *
     * @throws BodyUnavailableException 이 저장소가 원본을 얻을 수 없는 키인 경우.
     */
    suspend fun require(key: StrokeBodyKey): StrokeBody

    /**
     * 원본을 돌려준다. 메모리에 없으면 적재가 끝날 때까지 기다린다.
     *
     * @throws BodyUnavailableException 이 저장소가 원본을 얻을 수 없는 키인 경우.
     */
    suspend fun require(key: MediaBodyKey): MediaBody
}

/** 원본 본문을 고정하는 쪽의 포트 — 획 확정 · 이미지 배치 준비 · 컨테이너 읽기가 쓴다. */
interface BodyPinning {

    /**
     * 편집이 새로 만든 원본을 메모리에 고정한다. 고정은 [key] 인스턴스를 쥔 값이 있는 동안 남는다.
     *
     * @throws IllegalStateException [key] 가 이미 다른 원본 인스턴스로 고정된 경우(같은 키는 언제나 같은 원본이다).
     *   같은 인스턴스를 다시 고정하면 아무 일도 없다.
     */
    fun pin(key: StrokeBodyKey, body: StrokeBody)

    /**
     * 편집이 새로 만든 원본을 메모리에 고정한다.
     *
     * @throws IllegalStateException [key] 가 이미 다른 원본 인스턴스로 고정된 경우.
     */
    fun pin(key: MediaBodyKey, body: MediaBody)
}

/** 원본을 메모리에 올리는 쪽의 포트 — 상주 판단(Application)이 쓴다. */
interface BodyResidency {

    /**
     * 이 키들의 원본을 읽어 검증한다. 상주 저장소(편집 세션)면 메모리에 올려 두고(이미 있으면 그대로), 단발 연산
     * 저장소면 검증만 하고 남기지 않는다. 메모리에만 있는 저장소는 원본이 이미 있는지만 확인한다.
     *
     * @throws BodyUnavailableException 원본을 읽을 수 없거나 검증에 실패한 키가 있는 경우.
     */
    suspend fun load(keys: Collection<BodyKey>)
}

/**
 * 한 열기(편집 세션 또는 Library 단발 연산)의 본문 저장소 보유 하나. 닫는 책임은 받은 쪽에 있다.
 *
 * 저장소 하나를 여러 보유가 나눠 쥘 수 있다([share]) — 모든 보유가 닫혀야 저장소가 컨테이너를 놓는다. 닫힌 보유는
 * 컨테이너를 더 읽지 않는다 — [require] · [load] · [originOf] 가 컨테이너를 읽어야 하면 [BodyUnavailableException],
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
