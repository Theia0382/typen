package com.starpiece.typen.presentation.compose.screens.input

import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.core.rendering.InputCoordinateResolver
import com.starpiece.typen.core.rendering.PageLocalHit
import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.ScreenPxProvider

/**
 * 화면 px 와 페이지 좌표 사이의 변환 — 편집 화면 입력 코드가 함께 쓰는 한 묶음.
 *
 * 변환 산식은 갖지 않는다. 모든 변환은 [InputCoordinateResolver] 에 넘기고, 이 타입은 그 호출에 늘 함께 필요한 값(문서 · 화면
 * 변환 상태 · 화면 변환 layer 의 pivot · dpi)을 쥔다.
 *
 * 문서와 변환 상태는 부를 때마다 provider 로 다시 읽는다 — 값으로 붙들면 끌기 도중의 문서 변경 · 확대 변화가 반영되지 않는다.
 * 한 번의 텍스트 조작만 예외로, 조작을 시작할 때 화면에 그려져 있던 문서로 좌표를 해석한다([readingFrom]).
 *
 * 입력 레이어의 포인터 좌표는 화면 공간(확대 · 이동이 적용된 뒤)이다 — 변환 layer 바깥 노드가 받는다.
 *
 * @property documentProvider 현재 문서. 읽는 자리에서 바로 부르고 지역 변수 · 필드에 담지 않는다.
 * @param transformStateProvider 현재 화면 변환 상태.
 * @param originXProvider 화면 변환 layer 의 pivot X (화면 px, viewport 폭의 절반).
 * @param originYProvider 화면 변환 layer 의 pivot Y (화면 px, viewport 높이의 절반).
 * @property dpi content px ↔ EMU 변환의 dpi (Editor 매체).
 */
internal class ScreenPageMapping(
    val documentProvider: () -> Document,
    private val resolver: InputCoordinateResolver,
    private val transformStateProvider: () -> TransformState,
    private val originXProvider: ScreenPxProvider,
    private val originYProvider: ScreenPxProvider,
    val dpi: Float
) {
    /**
     * 화면 px 지점이 속한 페이지와 page-local 점. 점은 페이지 사각형 안으로 접힌다. 문서 주축 범위 밖이면 null 이고, 페이지 사이
     * 간격 · 교차축 회색은 null 이 아니다([isOutsidePageRect] 가 가른다).
     */
    fun pageLocalAt(px: PointPx): PageLocalHit? = resolver.screenPixelToPageLocalEMU(
        document = documentProvider(),
        screenX = px.x,
        screenY = px.y,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = originXProvider,
        transformOriginScreenYProvider = originYProvider
    )

    /** 화면 px 지점의 [owner] 페이지 기준 page-local 점 — 자르지 않는다(페이지 밖이면 음수 등 그대로). owner 를 못 찾으면 null. */
    fun ownerLocalAt(px: PointPx, owner: PageId): PointEMU? = resolver.screenPixelToOwnerPageLocalEMU(
        document = documentProvider(),
        screenX = px.x,
        screenY = px.y,
        ownerPageId = owner,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = originXProvider,
        transformOriginScreenYProvider = originYProvider
    )

    /** 화면 px 지점의 content-global EMU 점 — 페이지로 나누지 않은 연속 공간. 빈 문서면 null. */
    fun contentGlobalAt(px: PointPx): PointEMU? = resolver.screenPixelToContentGlobalEMU(
        document = documentProvider(),
        screenX = px.x,
        screenY = px.y,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = originXProvider,
        transformOriginScreenYProvider = originYProvider
    )

    /** page-local 점의 content-global EMU 점. */
    fun contentGlobalOf(pageId: PageId, local: PointEMU): PointEMU = resolver.pageLocalToContentGlobalEMU(
        document = documentProvider(),
        pageId = pageId,
        localPoint = local,
        dpi = dpi
    )

    /** page-local 점의 화면 px 위치. 페이지를 못 찾으면 null. */
    fun screenPxOf(pageId: PageId, local: PointEMU): PointPx? = resolver.pageLocalEmuToScreenPx(
        document = documentProvider(),
        pageId = pageId,
        anchor = local,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = originXProvider,
        transformOriginScreenYProvider = originYProvider
    )?.toPointPx()

    /** 두 페이지 원점의 차 `origin(from) − origin(to)` (EMU). 원점을 못 구하면 null. */
    fun originDelta(from: PageId, to: PageId): PointEMU? = resolver.pageOriginDeltaEmu(documentProvider(), from, to, dpi)

    /**
     * content-global EMU 점이 놓인 band(주축 누적으로 고른 page) — [InputCoordinateResolver.screenPixelToNearestPageLocalEMU]
     * 를 IDENTITY transform 으로 불러(content pixel 이 곧 content-global) 그 `pageId` 를 돌려준다. band 는
     * 주축 위치로만 정해지므로 교차축이 크기가 작은 페이지 옆 회색이어도 그 줄의 페이지다. 점이 문서 주축 범위
     * 밖이면 가까운 끝 페이지(주축 시작 앞 → 첫 page, 끝 뒤 → 마지막 page)다 — 이동 중 포인터가 한 프레임에
     * 첫 page band 를 건너뛰어 문서 밖으로 나가도 포인터가 있는 쪽 페이지로 옮겨 간다. 끝 page 귀속 규칙은
     * 최근접 해상 한 곳에 있다(뷰포트 이탈 캡처와 공유). 빈 문서면 null.
     */
    fun pageBandOf(global: PointEMU): PageId? = resolver.screenPixelToNearestPageLocalEMU(
        document = documentProvider(),
        screenX = Emu(global.x).toPx(dpi).value,
        screenY = Emu(global.y).toPx(dpi).value,
        dpi = dpi,
        transformStateProvider = { TransformState.IDENTITY },
        transformOriginScreenXProvider = { Px(0f) },
        transformOriginScreenYProvider = { Px(0f) }
    )?.pageId

    /**
     * hit 이 성립한 지점이 그 페이지 사각형 밖인지 — 두 축을 서로 다른 출처로 판정한다.
     *
     * - **주축**: 소속 판정이 함께 낸 간격 표지([PageLocalHit.inPageGap]) — 이웃한 page 사이 간격 안이면 밖이다. 주축
     *   성분을 owner 역변환으로 다시 환산해 비교하지 않는다 — owner 역변환과 소속 판정의 환산 순서 차로 page 경계에서
     *   수 EMU 어긋나 경계 탭 판정이 바뀐다.
     * - **교차축**: [ownerLocalAt](clamp 없음)의 교차축 성분([InputCoordinateResolver.axis] — 상하 = X, 좌우 = Y)을 그
     *   페이지의 교차축 길이와 비교한다(교차축 회색).
     *
     * [Document.findPage] 가 null 이거나(production 도달 불가 — [hit] 의 page 는 같은 문서에서 나온 소속 page 다) [ownerLocalAt] 이
     * null(빈 pages · owner 미발견)이면 false 다 — 호출부는 hit 이 성립한 뒤에만 부르므로 production 에서는 도달하지 않는다.
     *
     * @param px [hit] 을 낸 화면 px 지점.
     * @see isPageLocalOutsideSpan
     */
    fun isOutsidePageRect(px: PointPx, hit: PageLocalHit): Boolean {
        if (hit.inPageGap) return true
        val local = ownerLocalAt(px, hit.pageId) ?: return false
        val axis = resolver.axis
        // nullable 갈래는 원시 EMU 수로 지난다 — `Emu?` 는 입력 경로에서 객체로 감싸진다.
        return isPageLocalOutsideSpan(
            localEmu = axis.cross(Emu(local.x), Emu(local.y)),
            spanEmu = Emu(
                documentProvider().findPage(hit.pageId)?.pageSettings?.pageSize
                    ?.let { axis.cross(it.widthEmu, it.heightEmu).value } ?: return false
            )
        )
    }

    /** 화면에서 [screenPx] 길이로 보이는 page-local EMU 길이 — 지금 표시 배율로 환산한다. */
    fun lengthToEmu(screenPx: Px): Emu = TransformState.screenLengthToPageLocalEmu(screenPx, transformStateProvider().scale, dpi)

    /**
     * 문서만 [basis] 로 고정한 변환 — 한 번의 텍스트 조작(tap · 해제 tap · long-press · 다중 tap)이 화면에 그려져 있던 문서로 누른
     * 지점을 해석할 때만 쓴다. 끌기처럼 여러 프레임에 걸치는 조작에는 쓰지 않는다.
     */
    fun readingFrom(basis: Document): ScreenPageMapping =
        ScreenPageMapping({ basis }, resolver, transformStateProvider, originXProvider, originYProvider, dpi)
}

/**
 * 페이지 사각형 한 축 술어 — page-local 한 축 성분이 `[0, spanEmu]`(그 축의 페이지 길이) 밖이면 true.
 * 경계값(`0`·`spanEmu` 자신)은 안. 페이지 원점 차감은 [ScreenPageMapping.ownerLocalAt] 이 끝낸 뒤다 — 이 술어는 그 결과를
 * 길이와 비교만 한다.
 */
internal fun isPageLocalOutsideSpan(localEmu: Emu, spanEmu: Emu): Boolean =
    localEmu < Emu.ZERO || localEmu > spanEmu
