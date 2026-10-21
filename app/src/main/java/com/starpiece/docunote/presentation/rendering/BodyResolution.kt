package com.starpiece.docunote.presentation.rendering

import com.starpiece.docunote.domain.document.body.Body
import com.starpiece.docunote.domain.document.body.BodyKey
import com.starpiece.docunote.domain.document.body.BodyLookup
import com.starpiece.docunote.domain.document.body.BodyUnavailableException
import com.starpiece.docunote.domain.document.body.MediaBody
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.document.body.StrokeBody
import com.starpiece.docunote.domain.document.body.StrokeBodyKey
import com.starpiece.docunote.domain.document.body.StrokePointSource
import com.starpiece.docunote.domain.document.body.StrokePoints
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.layout.model.PointEMU
import java.util.IdentityHashMap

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
 * 매체가 원본 이미지 비트맵을 그리기 밖에서 디코드하는가 — 화면만 그렇다. 화면은 원본 비트맵이 준비되기 전이면 LOD 를
 * 그리고 준비되면 다시 그린다(디코드가 그 프레임에 실리지 않게). PDF · 썸네일은 매체 스레드에서 그 자리에서 디코드해
 * 원본으로 그린다. 매체 종류마다 정한다(새 매체는 이 분기를 채워야 컴파일된다).
 */
internal val RenderTarget.decodesOriginalOffDraw: Boolean
    get() = when (this) {
        RenderTarget.Screen -> true
        RenderTarget.Pdf, RenderTarget.Thumbnail -> false
    }

/**
 * [element] 를 그릴 점 열 — 원본이 [bodies] 에 있으면 원본, 없으면 [lodAllowed] 일 때 그 획의 LOD.
 *
 * @throws BodyUnavailableException 원본이 없고 LOD 를 쓸 수 없는 경우.
 */
internal fun strokePointsToDraw(element: StrokeElement, bodies: BodyLookup, lodAllowed: Boolean): StrokePointSource =
    strokePointsToDraw(element, bodies.peek(element.body), lodAllowed)

/**
 * [element] 를 그릴 점 열 — 이미 조회한 원본 [body] 가 있으면 원본, 없으면 [lodAllowed] 일 때 그 획의 LOD. 원본 조회 결과를
 * 다른 값(재사용 키 등)과 함께 쓰는 호출자가 조회를 한 번만 하도록 받는다 — 두 번 조회하면 그 사이 원본이 올라오거나 내려가
 * 둘이 갈릴 수 있다.
 *
 * [origin] 은 점에 더할 원점이다. 기본값(그 획의 원점)이면 page-local 절대 EMU 를 낸다. `PointEMU(0, 0)` 이면 획 원점 기준
 * 상대 EMU 를 낸다 — 위치와 무관한 경로를 만들어 다시 쓰는 화면 강조 글로우만 쓰며, 그때는 원점을 따로 px 로 바꿔 그릴 때
 * 더한다(그 밖의 그리기 · 판정 · 출력은 절대 EMU 에 한 번 변환한다).
 *
 * @throws BodyUnavailableException 원본이 없고 LOD 를 쓸 수 없는 경우.
 */
internal fun strokePointsToDraw(
    element: StrokeElement,
    body: StrokeBody?,
    lodAllowed: Boolean,
    origin: PointEMU = element.origin
): StrokePointSource = when {
    body != null -> StrokePoints.of(body, origin)
    lodAllowed -> StrokePoints.of(element.lod, origin)
    else -> throw BodyUnavailableException(element.body.raw)
}

/**
 * [page] 의 획 · 이미지 원본을 [bodies] 에서 확보해 쥔 조회 — 원본으로만 그리는 매체(PDF · 썸네일)가 페이지를 그리기 전에
 * 부른다. 렌더 도중 원본이 없어 출력을 반쯤 쓰다 실패하지 않게, 얻을 수 없는 원본이 있으면 그 페이지를 그리기 전에 실패한다.
 *
 * 돌려준 조회는 그 페이지의 원본만 [BodyLookup.peek] 으로 돌려주고(밖의 키는 `null`), [BodyLookup.require] 는 [bodies] 에
 * 넘긴다. 단발 연산 저장소는 읽은 원본을 남기지 않으므로 이 조회가 페이지 원본을 쥔 유일한 곳이고, 페이지를 그린 뒤 이
 * 조회를 놓으면 그 페이지의 원본은 회수될 수 있다 — 페이지 단위 매체의 메모리가 한 페이지분으로 묶인다. 종류 분기에 포괄
 * 갈래가 없어 새 종류는 원본 확보 여부를 정해야 컴파일된다.
 *
 * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
 * @throws BodyUnavailableException 얻을 수 없는 원본이 있는 경우.
 */
internal suspend fun pageScopedBodies(bodies: BodyLookup, page: Page): BodyLookup {
    val held = IdentityHashMap<BodyKey, Body>()
    for (element in page.overlays) {
        when (element) {
            is StrokeElement -> held[element.body] = bodies.require(element.body)
            is ImageElement -> held[element.body] = bodies.require(element.body)
            is ShapeElement -> Unit
        }
    }
    return PageScopedBodies(held, bodies)
}

/**
 * [pages] 를 차례로 [renderPage] 에 넘긴다 — 페이지마다 [pageScopedBodies] 로 그 페이지의 원본만 쥔 조회를 함께 넘기고, 다음
 * 페이지로 가기 전에 놓는다. 원본으로 그리는 여러 페이지 매체(PDF)의 페이지 루프다.
 *
 * @throws BodyUnavailableException 어느 페이지의 원본을 얻을 수 없는 경우 — 그 페이지를 [renderPage] 에 넘기기 전에.
 */
internal suspend fun renderPagesScoped(
    pages: List<Page>,
    bodies: BodyLookup,
    renderPage: (page: Page, index: Int, scoped: BodyLookup) -> Unit,
) {
    for ((index, page) in pages.withIndex()) {
        renderPage(page, index, pageScopedBodies(bodies, page))
    }
}

/** 한 페이지의 원본을 쥔 조회 — 쥔 원본만 [peek] 으로 돌려주고, [require] 는 쥔 것이 없으면 [fallback] 에 넘긴다. */
private class PageScopedBodies(
    private val held: IdentityHashMap<BodyKey, Body>,
    private val fallback: BodyLookup,
) : BodyLookup {
    override fun peek(key: StrokeBodyKey): StrokeBody? = held[key] as StrokeBody?
    override fun peek(key: MediaBodyKey): MediaBody? = held[key] as MediaBody?
    override suspend fun require(key: StrokeBodyKey): StrokeBody = peek(key) ?: fallback.require(key)
    override suspend fun require(key: MediaBodyKey): MediaBody = peek(key) ?: fallback.require(key)
}
