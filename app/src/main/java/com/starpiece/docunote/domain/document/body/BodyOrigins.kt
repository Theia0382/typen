package com.starpiece.docunote.domain.document.body

import com.starpiece.docunote.domain.document.model.Document
import java.io.OutputStream

/**
 * 원본을 컨테이너에 쓰는 쪽의 포트 — 저장 · 복구 기록 · 이름 변경의 writer 와 편집 저장 경로가 쓴다.
 *
 * writer 는 키마다 원본을 어디서 얻을지([originOf])만 묻고 저장소의 구현 형을 보지 않는다. 저장 경로는 교체 전에 이력만
 * 쥔 원본을 메모리로 올리고([pinRetainedOutside]), 교체가 끝나면 저장소를 새 파일에 묶는다([rebindTo]).
 */
interface BodyOrigins {

    /**
     * 이 키 원본의 출처 — 메모리(고정 · 상주)에 있으면 [BodyOrigin.InMemory], 없으면 옛 컨테이너 항목의 부호화 바이트
     * [BodyOrigin.Stored]. 컨테이너를 읽을 수 있어 블로킹 IO 를 할 수 있다 — IO 스레드에서만 부른다.
     *
     * @throws BodyUnavailableException 원본을 얻을 수 없는 키인 경우.
     */
    fun originOf(key: StrokeBodyKey): BodyOrigin<StrokeBody>

    /**
     * 이 키 원본의 출처 — [originOf] (획)과 같은 규칙.
     *
     * @throws BodyUnavailableException 원본을 얻을 수 없는 키인 경우.
     */
    fun originOf(key: MediaBodyKey): BodyOrigin<MediaBody>

    /**
     * [kept] 에 없는데 아직 도달 가능한 컨테이너 출처 키의 원본을 메모리에 고정한다 — 저장이 컨테이너를 교체하면 그
     * 원본을 다시 읽을 곳이 사라지기 때문이다(Undo 이력만 쥔 옛 원본). 교체 전, 저장소 잠금 밖에서 부른다.
     *
     * @param kept 이번 저장이 새 컨테이너에 쓰는 문서의 키([bodyKeys]).
     * @throws BodyUnavailableException 올려야 할 원본을 읽을 수 없는 경우.
     */
    suspend fun pinRetainedOutside(kept: Set<BodyKey>)

    /**
     * [saved] 를 [path] 에 원자 교체로 썼다 — 이후 읽기는 그 파일에서 하고, [saved] 의 키는 그 컨테이너 출처가 된다.
     * 교체가 성공한 직후, 저장소 잠금 안에서 부른다.
     */
    fun rebindTo(path: String, saved: Document)
}

/** writer 가 원본 하나를 얻는 방법. */
sealed interface BodyOrigin<out B : Body> {

    /** 원본이 메모리에 있다 — writer 가 부호화해 쓴다. */
    class InMemory<out B : Body>(val body: B) : BodyOrigin<B>

    /** 원본이 옛 컨테이너에 부호화되어 있다 — writer 가 해석 없이 그대로 옮긴다. */
    class Stored(val encoded: EncodedBody) : BodyOrigin<Nothing>
}

/** 옛 컨테이너에 이미 부호화되어 있는 원본 바이트. */
interface EncodedBody {

    /** 획 레코드 부호 판(`.dnote` 형식 Spec 의 획 본문 부호) — 이미지 원본은 0. */
    val codecVersion: Int

    /** 바이트 길이. */
    val byteLength: Long

    /** 바이트의 CRC-32 — STORED 항목은 머리를 바이트보다 먼저 써야 해서 미리 안다. */
    val crc32: Long

    /**
     * 바이트를 [out] 에 쓴다.
     *
     * @throws BodyUnavailableException 바이트를 읽을 수 없거나 검증에 실패한 경우.
     */
    fun writeTo(out: OutputStream)
}
