package com.starpiece.docunote.application.residency

import com.starpiece.docunote.domain.document.body.BodyKey
import com.starpiece.docunote.domain.document.body.bodyKeys
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId

/**
 * 상주 계획이 보는 문서의 원본 구성 — 페이지 순서대로 페이지 id 와 그 페이지 overlay 의 원본 키 집합.
 *
 * 두 구성은 페이지 id 순서와 페이지별 키 집합(키 인스턴스 정체성)이 같으면 같다 — 텍스트 · 서식만 바뀐 문서는 같은 구성이라
 * 상주 계획을 다시 세우지 않는다. 획 · 이미지가 더해지거나 빠지거나 페이지 순서가 바뀌면 다른 구성이다.
 */
internal class BodyLayout private constructor(val pages: List<PageBodies>) {

    override fun equals(other: Any?): Boolean = other is BodyLayout && other.pages == pages

    override fun hashCode(): Int = pages.hashCode()

    /**
     * 페이지 하나 몫.
     *
     * @property keys 그 페이지 overlay 의 원본 키 집합([com.starpiece.docunote.domain.document.model.Page.bodyKeys]).
     * @property overlays 다음 구성을 만들 때 같은 목록 인스턴스면 [keys] 를 재사용하기 위한 것 — 같음 비교에 쓰지 않는다.
     */
    class PageBodies(val id: PageId, val keys: Set<BodyKey>, internal val overlays: List<PageElement>) {

        override fun equals(other: Any?): Boolean = other is PageBodies && other.id == id && other.keys == keys

        override fun hashCode(): Int = 31 * id.hashCode() + keys.hashCode()
    }

    companion object {

        /**
         * [document] 의 원본 구성. [previous] 에 같은 id 이고 overlay 목록이 같은 인스턴스인 페이지가 있으면 그 키 집합을 다시
         * 만들지 않고 쓴다 — 텍스트 편집은 overlay 목록을 그대로 넘기므로 키 집합 비교가 정체성 비교로 끝난다.
         */
        fun of(document: Document, previous: BodyLayout?): BodyLayout {
            val before = previous?.pages?.associateBy { it.id }.orEmpty()
            return BodyLayout(
                document.pages.map { page ->
                    val same = before[page.id]?.takeIf { it.overlays === page.overlays }
                    PageBodies(page.id, same?.keys ?: page.bodyKeys(), page.overlays)
                }
            )
        }
    }
}
