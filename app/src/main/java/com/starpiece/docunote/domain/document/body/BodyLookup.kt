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

/** 한 열기(편집 세션 또는 Library 단발 연산)의 본문 저장소. 닫는 책임은 연 쪽에 있다. */
interface BodyStore : BodyLookup, BodyPinning, AutoCloseable

/** 저장소가 [keyRaw] 키의 원본을 얻을 수 없다. */
class BodyUnavailableException(val keyRaw: String) :
    RuntimeException("본문 저장소가 원본을 얻을 수 없는 키입니다 (key=$keyRaw)")
