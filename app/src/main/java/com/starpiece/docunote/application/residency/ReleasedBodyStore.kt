package com.starpiece.docunote.application.residency

import com.starpiece.docunote.domain.document.body.BodyKey
import com.starpiece.docunote.domain.document.body.BodyOrigin
import com.starpiece.docunote.domain.document.body.BodyResidency
import com.starpiece.docunote.domain.document.body.BodyStore
import com.starpiece.docunote.domain.document.body.BodyUnavailableException
import com.starpiece.docunote.domain.document.body.BodyWeight
import com.starpiece.docunote.domain.document.body.MediaBody
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.document.body.StrokeBody
import com.starpiece.docunote.domain.document.body.StrokeBodyKey
import com.starpiece.docunote.domain.document.model.Document

/**
 * 편집 세션이 끝난 ViewModel 이 설치된 저장소 대신 쥐는 저장소 — 원본을 쥐지 않고, 닫힌 보유와 같게 응답한다.
 *
 * ViewModel 이 해제된 뒤에도 화면 쪽 내부 상태가 ViewModel 을 붙들 수 있어, 해제 때 설치된 저장소 참조를 이것으로 바꿔
 * 문서 원본을 놓는다. "닫힘" 응답이어야 하는 이유: 화면 이탈 뒤 늦게 도는 자동 저장은 저장소에서 보유를 얻다가 닫힌
 * 저장소면([share] 의 [IllegalStateException]) 저장을 건너뛴다 — 빈 저장소처럼 보유를 내주면 원본 없는 저장이 진행돼
 * 저장 실패로 기록된다. 화면 이탈 flush 는 해제 전에 미리 얻은 보유로 저장한다.
 */
internal object ReleasedBodyStore : BodyStore {

    override fun peek(key: StrokeBodyKey): StrokeBody? = null

    override fun peek(key: MediaBodyKey): MediaBody? = null

    override suspend fun require(key: StrokeBodyKey): StrokeBody = throw BodyUnavailableException(key.raw)

    override suspend fun require(key: MediaBodyKey): MediaBody = throw BodyUnavailableException(key.raw)

    override fun pin(key: StrokeBodyKey, body: StrokeBody) = released()

    override fun pin(key: MediaBodyKey, body: MediaBody) = released()

    override fun pinIfAbsent(key: MediaBodyKey, body: MediaBody) = released()

    override suspend fun load(keys: Collection<BodyKey>) = unavailable(keys)

    override suspend fun verify(keys: Collection<BodyKey>) = unavailable(keys)

    override fun evictExcept(keep: Set<BodyKey>): Int = 0

    override fun weightOf(key: BodyKey): BodyWeight = BodyWeight.NONE

    override fun pinnedBytes(): Long = 0

    override val pinTransitions = BodyResidency.NO_PIN_TRANSITIONS

    override fun residencyGeneration(): Long = 0

    override fun originOf(key: StrokeBodyKey): BodyOrigin<StrokeBody> = throw BodyUnavailableException(key.raw)

    override fun originOf(key: MediaBodyKey): BodyOrigin<MediaBody> = throw BodyUnavailableException(key.raw)

    override suspend fun pinRetainedOutside(kept: Set<BodyKey>) = throw BodyUnavailableException(RELEASED)

    override fun rebindTo(path: String, saved: Document) = Unit

    override fun share(): BodyStore = released()

    override fun close() = Unit

    private fun unavailable(keys: Collection<BodyKey>) {
        keys.firstOrNull()?.let { throw BodyUnavailableException(it.raw) }
    }

    private fun released(): Nothing = throw IllegalStateException("닫힌 본문 저장소 보유입니다 ($RELEASED)")

    private const val RELEASED = "편집 세션 해제"
}
