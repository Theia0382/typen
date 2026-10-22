package com.starpiece.docunote.presentation.compose.screens.layers

import com.starpiece.docunote.application.viewmodel.element.BoundaryBlock
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.PageSide
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * 경계 막힘 하이라이트가 그릴 한 변.
 *
 * @property pageId 막은 페이지.
 * @property side 막힌 변.
 * @property contactBounds 접촉 경계 — 켜져 있으면 최신 값, 페이드 중이면 꺼지기 직전 값 ([pageId] page-local EMU).
 * @property alpha 이 시각의 알파 배율 (0 초과 1 이하).
 */
internal data class BoundaryEdge(val pageId: PageId, val side: PageSide, val contactBounds: RectEMU, val alpha: Float)

/**
 * 경계 막힘 하이라이트의 페이드 정책 — 켜져 있으면(꺼진 시각 없음) 1, 꺼진 뒤 [BoundaryHighlightStyle.FADE_MS] 동안 1 에서
 * 0 으로 선형, 그 뒤 0. 경과가 0 이하(꺼진 시각보다 이른 프레임 시각)면 1 이다.
 *
 * 프레임워크 · 클록과 무관한 순수 함수라 독립 리터럴로 단위 테스트한다 — 레이어의 프레임 클록 루프(구동 층)는 이 값을 쓰기만
 * 한다(정책 층 · 구동 층 분리).
 *
 * @param sinceOffMs 꺼진 뒤 경과 시간 (ms). 켜져 있으면 null.
 * @return 알파 배율 (0..1).
 */
internal fun boundaryFadeFactor(sinceOffMs: Long?): Float {
    if (sinceOffMs == null || sinceOffMs <= 0L) return 1f
    if (sinceOffMs >= BoundaryHighlightStyle.FADE_MS) return 0f
    return 1f - sinceOffMs.toFloat() / BoundaryHighlightStyle.FADE_MS.toFloat()
}

/**
 * 막힘 상태 목록을 변 단위로 추적한다 — (페이지, 변) 마다 마지막 접촉 경계와 꺼진 시각을 쥔다.
 *
 * 켜진 변은 최신 접촉 경계로 즉시 알파 1 이다. 목록에서 빠진 변은 꺼진 시각을 기록하고 마지막 경계에 남아 [boundaryFadeFactor]
 * 대로 옅어지며, 다 옅어지면 지운다. 꺼진 변이 다시 켜지면 즉시 알파 1 이다. 같은 (페이지, 변)이 한 목록에 둘 이상이면 접촉
 * 경계의 합집합을 쓴다(목록 순서와 무관하다). 시각은 프레임 클록의 나노초다.
 */
internal class BoundaryHighlightTracker {

    private data class Key(val pageId: PageId, val side: PageSide)

    private class Entry(val contactBounds: RectEMU, val offAtNanos: Long?)

    private val entries = LinkedHashMap<Key, Entry>()

    /** 지금 켜진 변(페이지, 변) — 켜짐 · 꺼짐 전이를 남기는 로그용. */
    val activeSides: List<Pair<PageId, PageSide>>
        get() = entries.filter { it.value.offAtNanos == null }.keys.map { it.pageId to it.side }

    /** [nowNanos] 시각의 막힘 상태 목록 [blocks] 를 반영한다. */
    fun update(blocks: List<BoundaryBlock>, nowNanos: Long) {
        val active = LinkedHashMap<Key, RectEMU>()
        for (block in blocks) {
            for (side in PageSide.entries) {
                if (side !in block.sides) continue
                val key = Key(block.pageId, side)
                active[key] = active[key]?.union(block.contactBounds) ?: block.contactBounds
            }
        }
        for ((key, entry) in entries) {
            if (key !in active && entry.offAtNanos == null) entries[key] = Entry(entry.contactBounds, nowNanos)
        }
        for ((key, bounds) in active) entries[key] = Entry(bounds, null)
        entries.entries.removeAll { alphaAt(it.value, nowNanos) <= 0f }
    }

    /** [nowNanos] 시각에 그릴 변 — 알파가 0 인 변은 빠진다. */
    fun edges(nowNanos: Long): List<BoundaryEdge> = entries.mapNotNull { (key, entry) ->
        val alpha = alphaAt(entry, nowNanos)
        if (alpha <= 0f) null else BoundaryEdge(key.pageId, key.side, entry.contactBounds, alpha)
    }

    /** [nowNanos] 시각에 아직 옅어지는 중인 변이 있는가 — 레이어는 이 동안만 프레임 클록을 돌린다. */
    fun isFading(nowNanos: Long): Boolean =
        entries.values.any { it.offAtNanos != null && alphaAt(it, nowNanos) > 0f }

    private fun alphaAt(entry: Entry, nowNanos: Long): Float =
        boundaryFadeFactor(entry.offAtNanos?.let { (nowNanos - it) / NANOS_PER_MILLI })

    private companion object {
        const val NANOS_PER_MILLI = 1_000_000L
    }
}
