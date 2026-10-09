package com.starpiece.docunote.presentation.rendering

import com.starpiece.docunote.domain.document.body.BodyLookup
import com.starpiece.docunote.domain.document.body.BodyUnavailableException
import com.starpiece.docunote.domain.document.body.StrokePointSource
import com.starpiece.docunote.domain.document.body.StrokePoints
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement

/**
 * 매체가 원본 대신 LOD 를 그려도 되는가 — 화면만 된다. PDF · 썸네일은 언제나 원본으로 그린다. 매체 종류마다 정한다(새
 * 매체는 이 분기를 채워야 컴파일된다).
 */
internal val RenderTarget.allowsLod: Boolean
    get() = when (this) {
        RenderTarget.Screen -> true
        RenderTarget.Pdf, RenderTarget.Thumbnail -> false
    }

/**
 * [element] 를 그릴 점 열 — 원본이 [bodies] 에 있으면 원본, 없으면 [lodAllowed] 일 때 그 획의 LOD.
 *
 * @throws BodyUnavailableException 원본이 없고 LOD 를 쓸 수 없는 경우.
 */
internal fun strokePointsToDraw(element: StrokeElement, bodies: BodyLookup, lodAllowed: Boolean): StrokePointSource {
    val body = bodies.peek(element.body)
    return when {
        body != null -> StrokePoints.of(body, element.origin)
        lodAllowed -> StrokePoints.of(element.lod, element.origin)
        else -> throw BodyUnavailableException(element.body.raw)
    }
}

/**
 * [pages] 의 모든 획 · 이미지 원본을 [bodies] 에서 확보한다 — 원본으로만 그리는 매체(PDF · 썸네일)가 렌더 전에 부른다.
 * 렌더 도중 원본이 없어 출력을 반쯤 쓰다 실패하지 않게, 얻을 수 없는 원본이 있으면 렌더 전에 실패한다. 종류 분기에
 * 포괄 갈래가 없어 새 종류는 원본 확보 여부를 정해야 컴파일된다.
 *
 * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
 * @throws com.starpiece.docunote.domain.document.body.BodyUnavailableException 얻을 수 없는 원본이 있는 경우.
 */
internal suspend fun requireBodies(bodies: BodyLookup, pages: List<Page>) {
    for (page in pages) {
        for (element in page.overlays) {
            when (element) {
                is StrokeElement -> bodies.require(element.body)
                is ImageElement -> bodies.require(element.body)
                is ShapeElement -> Unit
            }
        }
    }
}
