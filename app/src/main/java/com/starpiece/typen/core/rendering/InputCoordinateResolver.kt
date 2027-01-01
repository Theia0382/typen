package com.starpiece.typen.core.rendering

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.PageId
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.viewport.ViewportAnchor
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.ScreenPxProvider

/**
 * Screen-pixel -> page-local / content-global EMU 변환 interface.
 *
 * `EditorInputLayer` 가 의존하는 좌표 재해석 메서드만 분리한 ISP (Interface Segregation Principle) 정합 interface.
 *
 * # 책임
 *
 * 좌표 재해석 목적지를 제공한다:
 *
 * 1. **page-local EMU** ([screenPixelToPageLocalEMU]) — screen pixel 을 대상 [PageId]
 *    + page-local [PointEMU] ([PageLocalHit]) 로 환산한다. per-page banding + page bound clamp
 *    적용 (first-select / self-hit / Text / Handwriting 등 page 귀속 hit 소비자용). 문서 주축 누적
 *    extent 밖이면 null — "포인터가 문서 밖인가" 의 판정원이다. 문서 밖을 가장 가까운 끝 page 로
 *    귀속하는 변형은 [screenPixelToNearestPageLocalEMU] 다.
 * 2. **content-global unzoomed EMU** ([screenPixelToContentGlobalEMU] /
 *    [pageLocalToContentGlobalEMU]) — per-page banding 이전, clamp 이전의 단일 연속 좌표공간
 *    (문서 주축 누적 좌표 — 문서 주축 범위 밖까지 이어짐) 을 EMU 로 환산한다. page 경계에서 좌표공간이 전환되지 않아
 *    owner≠band element 이동 (frame-delta / total-delta / 각도) 이 원점·clamp 왜곡 없이 정합한다.
 * 3. **page 원점** ([pageOriginContentPx]) — 대상 [PageId] 의 좌상단이 content 공간에서 갖는
 *    위치([PointPx] — 주축 성분은 앞선 page 들의 주축 길이와 그 사이 간격의 누적, 교차축 성분은 문서 교차축 최대
 *    길이 중심축 정렬) 를 산출한다. owner≠band element 의 ephemeral 렌더 레이어(owner 원점 주입)와
 *    입력 레이어 (cross-page 재귀속 band 판정) 가 함께 소비한다. 두 원점의 차는
 *    [pageOriginDeltaEmu] 가 낸다. 뷰포트 writer 중 페이지 점프는 원점의 주축 성분만 쓰고(교차축
 *    위치 보존), 커서 추종 · 되돌림 노출은 2D 원점으로 사각형을 옮겨 양축으로 정렬한다.
 * 4. **뷰포트 앵커 캡처** ([captureViewportAnchor]) — viewport 중앙이 가리키는 문서 지점을
 *    [ViewportAnchor] 로 캡처한다([screenPixelToNearestPageLocalEMU] 를 화면 중앙 pivot 으로
 *    호출하는 얇은 합성).
 *
 * [pageLocalEmuToScreenPx] 는 page-local EMU anchor 를 viewport-local pixel 로 되돌리는 forward
 * 역이다.
 *
 * # 좌표 공간 용어 — 본 계약의 "screen"
 *
 * 본 interface 와 구현부가 `screen`/`screen space`/`ScreenPx` 로 부르는 공간은 **window 절대
 * 좌표가 아니라 viewport-local pixel**(캔버스 outer Box 국소 좌표)이다 — inverse 가 받는 pointer
 * event 좌표와 forward 가 내는 anchor 가 같은 이 공간에 속한다. window 좌표는 밴드(상태바 인셋
 * + AppBar) 및 좌측 패널 폭만큼 원점 기준이 다르다 — window 기준이 필요한 소비 지점(선택 element
 * context menu 의 Popup)에서는 그 provider 가 `anchorBounds.topLeft` 를 가산해 window 로
 * 재기준한다. 이 정의는 정본 좌표 공간 체인(Renderer Spec §1.5)의 screen px = viewport-local 과 같다 —
 * content px(변환 layer 안의 캔버스 좌표)는 그 pivot-aware 역변환([TransformState.screenToContent])의 결과다.
 *
 * # ISP 분리 근거
 *
 * 본 interface 는 좌표 재해석 + page 원점만 노출하며, viewport 산출 / transform clamp
 * 등 viewport 라이프사이클은 [ViewportCalculator] 가 담당한다. 소비자(입력 레이어 `EditorInputLayer`
 * + ephemeral 렌더 레이어)는 자신의 책임에 해당하는 interface 에만 의존한다 (ISP). 단일
 * [ViewportManagerImpl] 이 두 interface 를 함께 구현한다.
 *
 * @see ViewportManagerImpl
 * @see ViewportCalculator
 * @see PageLocalHit
 */
interface InputCoordinateResolver {

    /**
     * 이 산출점이 묶인 페이지 배열 축 — "어느 page 인가" 는 주축 소속 띠로, "page 사각형 밖인가" 는 주축이면
     * 소속 판정이 함께 내는 간격 표지([PageLocalHit.inPageGap])로, 교차축이면 소비자가 교차축 성분으로 판정한다.
     */
    val axis: PageFlowAxis

    /**
     * screen pixel 좌표(viewport-local)를 [PageLocalHit] (대상 [PageId] +
     * page-local [PointEMU]) 로 변환한다.
     *
     * 소속은 주축 소속 띠로 정한다 — page 주축 구간을 이웃한 page 와의 간격 중간점까지 넓힌 반열린 구간이라,
     * 간격 안의 포인터는 가까운 page 에 속하고 점은 그 page 변으로 clamp 되며 [PageLocalHit.inPageGap] 이 true 다.
     * 첫 page 띠는 문서 주축 시작 `0` 에서, 마지막 page 띠는 문서 주축 끝(주축 누적 길이)에서 끝난다.
     *
     * @param document 대상 [Document].
     * @param screenX pointer event X 좌표 (px, screen space).
     * @param screenY pointer event Y 좌표 (px, screen space).
     * @param dpi 매체 dpi.
     * @param transformStateProvider [TransformState] 를 제공하는 lambda.
     * @param transformOriginScreenXProvider 화면 변환 layer pivot X in screen
     *   pixels (Px = viewportWidth / 2). [TransformState.screenToContent] inverse 에 직접 공급.
     * @param transformOriginScreenYProvider 화면 변환 layer pivot Y in screen
     *   pixels (Py = viewportHeight / 2). [TransformState.screenToContent] inverse 에 직접 공급.
     * @return [PageLocalHit], 또는 null (문서 주축 범위 `[0, 주축 누적 길이)` 밖 — 페이지 사이 간격은 범위 안이다).
     *
     * @see PageLocalHit
     */
    fun screenPixelToPageLocalEMU(
        document: Document,
        screenX: Float,
        screenY: Float,
        dpi: Float,
        transformStateProvider: () -> TransformState = { TransformState.IDENTITY },
        transformOriginScreenXProvider: ScreenPxProvider = ScreenPxProvider { Px(0f) },
        transformOriginScreenYProvider: ScreenPxProvider = ScreenPxProvider { Px(0f) }
    ): PageLocalHit?

    /**
     * screen pixel 좌표를 **가장 가까운 page** 의 [PageLocalHit] 로 해상한다.
     *
     * 문서 주축 범위 안(페이지 사이 간격 포함)이면 [screenPixelToPageLocalEMU] 와 같은 결과다. 문서 주축 범위 밖(상하는
     * 첫 page 위 / 마지막 page 끝 이상)이면 주축 부호로 첫 page(주축 좌표 < 0) 또는 마지막 page(그
     * 밖)에 귀속하고, 점은 그 page 기준 owner page-local 좌표를 page 사각형으로 clamp 한 값이다
     * ([PageLocalHit.inPageGap] 은 false — 문서 밖은 간격이 아니다). 문서 주축 끝값 자체(반열린 구간 밖)도 마지막
     * page 로 귀속된다.
     *
     * "포인터가 문서 밖인가" 를 묻는 소비자는 [screenPixelToPageLocalEMU] 의 null 을 쓰고, 문서
     * 밖이어도 어느 page 에 붙여야 하는 소비자(뷰포트 이탈 캡처 · 조작 중 element 의 band 판정)는
     * 이 해상을 쓴다 — 끝 page 귀속 규칙이 한 산출점에 있다.
     *
     * @return [PageLocalHit], 또는 null(빈 [Document.pages]).
     *
     * @see screenPixelToPageLocalEMU
     */
    fun screenPixelToNearestPageLocalEMU(
        document: Document,
        screenX: Float,
        screenY: Float,
        dpi: Float,
        transformStateProvider: () -> TransformState = { TransformState.IDENTITY },
        transformOriginScreenXProvider: ScreenPxProvider = ScreenPxProvider { Px(0f) },
        transformOriginScreenYProvider: ScreenPxProvider = ScreenPxProvider { Px(0f) }
    ): PageLocalHit?

    /**
     * viewport 중앙이 가리키는 문서 지점을 [ViewportAnchor] 로 캡처한다(재열기 뷰포트 복원의
     * 저장 단위 — 배율은 담지 않는다).
     *
     * pivot = [ViewportPivot.center][com.starpiece.typen.core.rendering.ViewportPivot.center]
     * ([viewportSize]) — 렌더 forward([TransformState.contentToScreen]) 와 동일한 pivot 이다.
     * 이 pivot 좌표를 그대로 [screenPixelToNearestPageLocalEMU] 에 pointer 좌표(`screenX = pivot.x,
     * screenY = pivot.y`)로도, transformOrigin provider 로도 넘긴다 — 화면 중앙 자체를
     * 해상하는 것과 같으며 새 역변환 산식은 없다. 따라서 캡처 점도 그 해상의 page 사각형
     * clamp 를 그대로 받는다 — 화면 중앙이 크기가 작은 페이지 옆 교차축 회색 여백에 있으면 교차축
     * 성분은 그 페이지의 경계로 접힌다. 최근접 해상이라 화면 중앙이 문서 주축 범위의 끝값(문서 끝까지
     * 민 상태 — 반열린 소속 판정의 밖)이나 float 오차로 범위 밖에 놓여도 가까운 끝 page 로 귀속된다.
     * hit page 를 [document] 안 순번으로 찾아 [ViewportAnchor.pageIndex] 로 함께 담는다.
     *
     * [viewportSize] 의 width 또는 height <= 0(측정 전)이면 pivot 자체가 무의미하므로 null.
     *
     * @param document 대상 [Document].
     * @param transformState 캡처 시점의 [TransformState](fresh read — 호출자가 보장).
     * @param viewportSize viewport pixel 크기 -- 0 이면 null.
     * @param dpi 매체 dpi.
     * @return 캡처된 [ViewportAnchor], 또는 null(측정 전 / 빈 [Document.pages]).
     *
     * @see screenPixelToNearestPageLocalEMU
     * @see com.starpiece.typen.core.rendering.ViewportCalculator.computeInitialTransform
     */
    fun captureViewportAnchor(
        document: Document,
        transformState: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): ViewportAnchor?

    /**
     * viewport 중앙을 [pageId] 페이지의 page-local 점으로 표현한 [ViewportAnchor] 를 캡처한다 —
     * 페이지 명령(삭제 · LAYOUT 적용) 뒤 화면 유지의 앵커.
     *
     * [captureViewportAnchor] 는 화면 중앙을 품은(없으면 가장 가까운) 페이지를 스스로 고르지만, 이
     * 질의는 호출자가 지정한 페이지를 기준으로 삼는다 — 편집 화면은 사이드바 하이라이트의 원천인 뷰포트
     * 중앙 페이지를 넘기므로, 앵커 페이지가 두 소속 판정의 일치에 기대지 않고 하이라이트와 같은 값이
     * 된다. 점은 페이지 밖(좁은 페이지 옆 교차축 회색 등)일 수 있고 자르지 않는다(배치 쪽
     * [ViewportCalculator.computeAnchorCenteredTransform] 이 page 사각형으로 clamp 한다).
     *
     * @param document 대상 [Document].
     * @param pageId 앵커 기준 페이지.
     * @param transformState 캡처 시점의 [TransformState](fresh read — 호출자가 보장).
     * @param viewportSize viewport pixel 크기 -- width 또는 height <= 0 이면 null.
     * @param dpi 매체 dpi.
     * @return 캡처된 [ViewportAnchor], 또는 null(측정 전 / [pageId] 가 [document] 에 없음).
     */
    fun captureViewportAnchorOn(
        document: Document,
        pageId: PageId,
        transformState: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): ViewportAnchor?

    /**
     * screen pixel 좌표(viewport-local)를 **content-global unzoomed EMU** [PointEMU] 로
     * 변환한다 (inverse).
     *
     * [screenPixelToPageLocalEMU] 와 동일한 [TransformState.screenToContent] pivot 흡수를
     * 공유하되, **per-page banding (페이지 원점 감산) 이전 · per-page clamp 이전** 의 단일
     * 연속 content 좌표를 [com.starpiece.typen.document.Px.toEmu] 로 EMU 화한다. 반환 [PointEMU] 에는
     * [PageId] 가 없다 — pointer 가 어느 page band 에 있든 좌표공간이 전환되지 않는 연속
     * 좌표이므로 element 이동의 frame-delta / total-delta 를 원점·clamp 왜곡 없이 산출한다.
     *
     * # [screenPixelToPageLocalEMU] 와의 차이
     *
     * - **clamp 없음**: page bound `coerceIn` 을 적용하지 않는다 (X 가 page 폭을 넘어도 raw EMU
     *   유지). page-local 변환의 clamp 절단 왜곡을 제거한다.
     * - **pageId 없음**: per-page banding 을 하지 않으므로 소속 page 를 식별하지 않는다.
     * - **null 의미**: 빈 pages 만 null 이다. 문서 주축 누적 extent `[0, 주축 누적 길이 px)`(page 주축 길이와 그 사이
     *   간격의 합) 밖(상하는 첫 page 위 /
     *   마지막 page 아래)도 같은 연속 좌표(상하는 음수 Y / 문서 높이 이상 Y)를 낸다 — element 조작은 페이지 변을
     *   벽으로 삼아 닿은 축만 멈추므로 문서 밖으로 끌어도 다른 축은 손가락을 따라야 하고, 그 벽은 산식이
     *   적용한다. "포인터가 문서 밖인가" 는 [screenPixelToPageLocalEMU] 의 band null 이 판정한다.
     *
     * @param document 대상 [Document]. 빈 pages 는 null.
     * @param screenX pointer event X 좌표 (px, screen space).
     * @param screenY pointer event Y 좌표 (px, screen space).
     * @param dpi 매체 dpi.
     * @param transformStateProvider [TransformState] 를 제공하는 lambda. 매 호출 fresh read.
     * @param transformOriginScreenXProvider 화면 변환 layer pivot X in screen
     *   pixels (Px = viewportWidth / 2). [screenPixelToPageLocalEMU] 와 동일 pivot 공유.
     * @param transformOriginScreenYProvider 화면 변환 layer pivot Y in screen
     *   pixels (Py = viewportHeight / 2). [screenPixelToPageLocalEMU] 와 동일 pivot 공유.
     * @return content-global unzoomed [PointEMU], 또는 null (빈 pages).
     *
     * @see screenPixelToPageLocalEMU
     * @see pageLocalToContentGlobalEMU
     * @see com.starpiece.typen.document.Px.toEmu
     */
    fun screenPixelToContentGlobalEMU(
        document: Document,
        screenX: Float,
        screenY: Float,
        dpi: Float,
        transformStateProvider: () -> TransformState = { TransformState.IDENTITY },
        transformOriginScreenXProvider: ScreenPxProvider = ScreenPxProvider { Px(0f) },
        transformOriginScreenYProvider: ScreenPxProvider = ScreenPxProvider { Px(0f) }
    ): PointEMU?

    /**
     * screen pixel 좌표(viewport-local)를 **[ownerPageId] 기준** page-local unclamped EMU
     * [PointEMU] 로 변환한다 (inverse).
     *
     * [screenPixelToPageLocalEMU] 와 달리 band-search 로 소속 page 를 판정하지 않고 [ownerPageId]
     * 의 page 원점을 직접 기준으로 삼는다. page bound clamp 도 적용하지 않으므로, pointer 가
     * [ownerPageId] page 밖 (음수 / page 폭·높이 초과) 을 가리켜도 좌표를 절단 없이 산출한다 —
     * owner page 밖 (cross-band / page 위 돌출) 으로 뻗은 핸들 grab 좌표의 목적지다.
     *
     * # 산식 — 기존 두 변환의 순수 합성 (신규 산식 없음)
     *
     * [screenPixelToContentGlobalEMU] (연속 content-global 공간) 에서 [ownerPageId] 의 원점
     * ([pageOriginContentPx]) 을 EMU 로 감산한다 (두 축 모두 convert-then-subtract):
     *
     * ```
     * ownerLocal.x = global.x - toEmu(pageOriginContentPx(ownerPageId).x)
     * ownerLocal.y = global.y - toEmu(pageOriginContentPx(ownerPageId).y)
     * ```
     *
     * [pageLocalToContentGlobalEMU]([ownerPageId], ownerLocal) 의 역이다 — 그 forward 의 교차축
     * (EMU 가산 한 단계) 은 정확히, 주축 (px 누적 뒤 EMU 환산) 은 round-trip 항등 (round 오차 이내) 으로
     * 되돌린다(축 역할은 [axis] — 상하 모드는 교차축 X · 주축 Y).
     *
     * # [screenPixelToPageLocalEMU] 와의 in-page 동치
     *
     * pointer 가 [ownerPageId] band 안이면 그쪽 clamp 가 no-op 이라 산출값이
     * [screenPixelToPageLocalEMU] 의 `point` 와 in-page 동치하다. 교차축은 두 변환이 같은
     * convert-then-subtract 순서(`toEmu(unzoomed) − toEmu(origin)`) 를 공유하므로
     * **정확 등호**다. 주축은 본 합성이 convert-then-subtract (`toEmu(global) −
     * toEmu(pageStartPx)`) 인 반면 page-local 은 subtract-then-convert
     * (`toEmu(unzoomed − cumulativeStart)`) 이고, [com.starpiece.typen.document.Px.toEmu] 가
     * `.toLong()` 절삭이라 두 순서가 절삭 차(float32 정밀도상 page 주축 시작이 클수록 커지는 수 EMU
     * 규모, 정확 등호 아님)를 낸다. handle radius ≫ 그 차 라 hit 판정에는 무해하다.
     *
     * # null 의미
     *
     * 빈 pages 이거나 [ownerPageId] 가 [Document.pages] 에 없으면 null. 문서 주축 누적 extent
     * `[0, 주축 누적 길이 px)`(page 주축 길이와 그 사이 간격의 합) 밖(상하는 첫 page 위 / 마지막 page 아래)도 [screenPixelToContentGlobalEMU] 와 같이
     * 좌표를 낸다 — 선택 element 의 핸들이 문서 밖으로 돌출해도 잡히고, 그리기 drag 가 문서 밖으로
     * 나가도 끝점 · 획이 이어진다.
     *
     * @param document 대상 [Document]. 빈 pages 는 null.
     * @param screenX pointer event X 좌표 (px, screen space).
     * @param screenY pointer event Y 좌표 (px, screen space).
     * @param ownerPageId page-local 원점 기준으로 삼을 [PageId] (선택 element 의 owner page).
     * @param dpi 매체 dpi.
     * @param transformStateProvider [TransformState] 를 제공하는 lambda. 매 호출 fresh read.
     * @param transformOriginScreenXProvider 화면 변환 layer pivot X in screen pixels
     *   (Px = viewportWidth / 2). [screenPixelToContentGlobalEMU] 와 동일 pivot 공유.
     * @param transformOriginScreenYProvider 화면 변환 layer pivot Y in screen pixels
     *   (Py = viewportHeight / 2). [screenPixelToContentGlobalEMU] 와 동일 pivot 공유.
     * @return [ownerPageId] 기준 page-local unclamped [PointEMU], 또는 null (빈 pages /
     *   [ownerPageId] 미발견).
     *
     * @see screenPixelToContentGlobalEMU
     * @see pageOriginContentPx
     * @see screenPixelToPageLocalEMU
     */
    fun screenPixelToOwnerPageLocalEMU(
        document: Document,
        screenX: Float,
        screenY: Float,
        ownerPageId: PageId,
        dpi: Float,
        transformStateProvider: () -> TransformState = { TransformState.IDENTITY },
        transformOriginScreenXProvider: ScreenPxProvider = ScreenPxProvider { Px(0f) },
        transformOriginScreenYProvider: ScreenPxProvider = ScreenPxProvider { Px(0f) }
    ): PointEMU?

    /**
     * Page-local EMU 좌표를 **content-global unzoomed EMU** [PointEMU] 로 변환한다 (forward).
     *
     * [screenPixelToContentGlobalEMU] 의 좌표공간과 동일한 content-global 목적지로, grab 시점의
     * anchor (grab point / rotation center) 를 content-global 로 seed 하는 1회성 변환이다. 축 역할은
     * [axis] 다(상하 모드는 주축 Y · 교차축 X). 주축은 page 원점 주축 성분([com.starpiece.typen.document.Emu.toPx]
     * 로 환산한 선행 page 주축 길이와 그 사이 간격의 누적) 을 pixel 로 가산한 뒤 [com.starpiece.typen.document.Px.toEmu] 로 되돌린다 —
     * [screenPixelToContentGlobalEMU] inverse 의 누적 감산과 동일 누적 순서라 round-trip 정합한다.
     * 교차축은 page 원점 교차축 성분을 EMU 로 환산한 값을 [localPoint] 에 그대로 가산한다 — 주축과 같은
     * px 왕복 형태를 쓰면 교차축 길이가 같은 문서에서도 `toEmu(toPx(v))` 절삭 왕복이 끼어
     * 비트 동일 보존이 깨지므로, 교차축은 EMU 가산 한 단계로 절삭 왕복을 피한다.
     *
     * # [pageId] 인자 계약
     *
     * [localPoint] 의 소속 page 를 명시 전달한다. pageId 와 point 는 같은 좌표계 쌍이어야 한다 —
     * 선택 element 재-grab(핸들·본체 공통)은 owner 쌍, first-select 는 band 쌍을 넘긴다. point 과
     * pageId 짝이 어긋나면 다른 page 의 원점이 가산되어 좌표가 두 page 원점 차만큼 어긋난다.
     *
     * @param document 누적 산출 대상 [Document].
     * @param pageId [localPoint] 가 속한 page 의 [PageId].
     * @param localPoint page-local EMU 좌표 [PointEMU].
     * @param dpi 매체 dpi.
     * @return content-global unzoomed [PointEMU].
     *
     * @see screenPixelToContentGlobalEMU
     * @see com.starpiece.typen.document.Emu.toPx
     */
    fun pageLocalToContentGlobalEMU(
        document: Document,
        pageId: PageId,
        localPoint: PointEMU,
        dpi: Float
    ): PointEMU

    /**
     * [pageId] page 의 좌상단이 content 좌표에서 갖는 위치(page 원점) 를 반환한다.
     *
     * 주축 성분은 앞선 page 들의 주축 길이와 그 사이 간격([PageGap.contentPx])의 누적, 교차축 성분은 문서 교차축 최대 길이 중심축 정렬
     * (`(L − l)/2`, L = 문서 교차축 최대 길이, l = [pageId] page 의 교차축 길이) 이다 — 상하는 x 가
     * 최대 폭 중심축 · y 가 높이와 간격의 누적이다. [ViewportManagerImpl] 내부의 page-local↔content 원점 SSoT
     * ([pageLocalToContentGlobalEMU] 와 공유하는 누적 산출점) 를 그대로 위임 노출한다 —
     * ephemeral element 레이어 (ShapeLayer/ImageLayer) 가 owner page 의 원점을 content 공간에서
     * 산출하기 위한 단일 진입점이다. owner page 가 **viewport 밖** (스크롤로 부분 이탈) 이어도
     * 전체 [Document.pages] 누적 기반이라 항상 해결된다 — 가시 page 한정
     * [PageViewport.pageOriginContentPx][com.starpiece.typen.core.rendering.PageViewport]
     * 와 달리 비가시 owner 에도 유효하다.
     *
     * @param document 누적 산출 대상 [Document].
     * @param pageId 원점을 구할 page 의 [PageId].
     * @param dpi 매체 dpi.
     * @return [pageId] 의 page 원점 [PointPx], 또는 null ([pageId] 가 [Document.pages] 에 없음).
     *
     * @see pageLocalToContentGlobalEMU
     */
    fun pageOriginContentPx(document: Document, pageId: PageId, dpi: Float): PointPx?

    /**
     * 두 page 원점의 차 `origin(from) − origin(to)` 를 EMU 로 산출한다 — 조작 중 element 를 다른
     * page 소유로 옮길 때 절대 위치를 보존하는 변형 오프셋 보정량이다.
     *
     * 환산 순서는 [pageLocalToContentGlobalEMU] 와 같은 역할 기준이다 — 교차축은 각 원점을 EMU 로
     * 바꾼 뒤 차, 주축은 px 차를 구한 뒤 EMU 로 바꾼다. 입력 계층은 이 값을 받아 쓰기만 하며 좌표
     * 환산 순서를 스스로 두지 않는다.
     *
     * @param document 원점 조회 대상 [Document].
     * @param fromPageId 차의 피감수 page.
     * @param toPageId 차의 감수 page.
     * @param dpi 매체 dpi.
     * @return `origin(from) − origin(to)` (EMU), 또는 null(어느 한쪽이 [Document.pages] 에 없음).
     *
     * @see pageOriginContentPx
     */
    fun pageOriginDeltaEmu(document: Document, fromPageId: PageId, toPageId: PageId, dpi: Float): PointEMU?

    /**
     * Page-local EMU anchor 를 viewport-local pixel [Offset] 으로 변환한다 (forward, owner
     * element 를 lookup 해 소유 page 를 구한 뒤 pageId 키 overload([pageLocalEmuToScreenPx] 의
     * PageId 인자 버전)에 위임한다).
     *
     * [screenPixelToPageLocalEMU] 의 단계별 정확한 역이다 — context menu 등 page-local EMU
     * anchor 를 보유한 신호를 viewport-local 위치 (Popup anchor) 로 변환하는 단일 진입점이다.
     *
     * # 변환 단계 ([screenPixelToPageLocalEMU] 역순)
     *
     * 1. `pageId = document.findOwnerPageId(elementId)` — anchor 가 속한 page 식별
     *    (신호에 pageId 가 없으므로 owner lookup 으로 보완).
     * 2. `localPixel = Emu(anchor).toPx(dpi)` — page-local EMU -> page-local pixel.
     * 3. `origin = pageOriginContentPx(pageId)` — owner page 원점 가산
     *    (`contentX = localPixelX + origin.x`, `contentY = localPixelY + origin.y`).
     * 4. `transformState.contentToScreen(contentX, contentY, Px, Py)` — pivot-aware forward.
     *
     * # pivot 공유 (round-trip 전제)
     *
     * [screenPixelToPageLocalEMU] inverse 가 소비하는 `transformOriginScreenX/Yprovider` 와
     * **동일한 pivot 값** (`Px = viewportWidth / 2`, `Py = viewportHeight / 2`,
     * [com.starpiece.typen.core.rendering.ViewportPivot.center]) 을 공유해야 forward∘inverse
     * round-trip 이 성립한다. 호출부는 inverse call site 와 동일 provider 를 주입한다.
     *
     * # clamp 미적용 — 정의역은 owner page 좌표계 (page 경계 내부로 제한되지 않음)
     *
     * forward 는 page bound clamp 를 적용하지 않는다 ([screenPixelToPageLocalEMU] 의 inverse
     * clamp 와 비대칭). 회전 핸들 오프셋·회전 적용 결과처럼 owner page bounds 밖(음수 / page
     * 폭·높이 초과)의 anchor 도 절단 없이 그대로 허용한다 — 정의역은 owner page 좌표계이며 page
     * 경계 내부로 제한되지 않는다.
     *
     * @param document owner page lookup 대상 [Document].
     * @param elementId anchor 소유 element 의 [ElementId] (owner pageId lookup 용).
     * @param anchor page-local EMU anchor [PointEMU].
     * @param dpi 매체 dpi.
     * @param transformStateProvider [TransformState] 를 제공하는 lambda (매 호출 fresh read).
     * @param transformOriginScreenXProvider 화면 변환 layer pivot X in screen pixels
     *   (Px = viewportWidth / 2). inverse 와 동일 값 공유.
     * @param transformOriginScreenYProvider 화면 변환 layer pivot Y in screen pixels
     *   (Py = viewportHeight / 2). inverse 와 동일 값 공유.
     * @return viewport-local pixel [Offset], 또는 null (owner page 미발견 / pages empty).
     *
     * @see screenPixelToPageLocalEMU
     * @see TransformState.contentToScreen
     */
    fun pageLocalEmuToScreenPx(
        document: Document,
        elementId: ElementId,
        anchor: PointEMU,
        dpi: Float,
        transformStateProvider: () -> TransformState = { TransformState.IDENTITY },
        transformOriginScreenXProvider: ScreenPxProvider = ScreenPxProvider { Px(0f) },
        transformOriginScreenYProvider: ScreenPxProvider = ScreenPxProvider { Px(0f) }
    ): Offset?

    /**
     * Page-local EMU anchor 를 viewport-local pixel [Offset] 으로 변환한다 (forward, [pageId]
     * 를 직접 받는 key overload — owner element 를 보유하지 않는 신호(단어 선택 range 등, page
     * 소속만 알고 있는 anchor)를 위한 진입점이다).
     *
     * elementId 키 overload 와 변환 단계·pivot 공유·clamp 미적용 계약이 동일하다 — 차이는 owner
     * lookup(`document.findOwnerPageId`) 생략뿐이다. 두 overload 는 이 [pageId] 키 overload를
     * 유일한 forward 산출점으로 공유한다 (elementId 키 overload는 owner lookup 후 본 메서드에
     * 위임).
     *
     * @param document [pageId] 소속 확인 대상 [Document].
     * @param pageId anchor 가 속한 page 의 [PageId].
     * @param anchor page-local EMU anchor [PointEMU].
     * @param dpi 매체 dpi.
     * @param transformStateProvider [TransformState] 를 제공하는 lambda (매 호출 fresh read).
     * @param transformOriginScreenXProvider 화면 변환 layer pivot X in screen pixels
     *   (Px = viewportWidth / 2). inverse 와 동일 값 공유.
     * @param transformOriginScreenYProvider 화면 변환 layer pivot Y in screen pixels
     *   (Py = viewportHeight / 2). inverse 와 동일 값 공유.
     * @return viewport-local pixel [Offset], 또는 null ([pageId] 가 [Document.pages] 에 없음).
     *
     * @see screenPixelToPageLocalEMU
     * @see TransformState.contentToScreen
     */
    fun pageLocalEmuToScreenPx(
        document: Document,
        pageId: PageId,
        anchor: PointEMU,
        dpi: Float,
        transformStateProvider: () -> TransformState = { TransformState.IDENTITY },
        transformOriginScreenXProvider: ScreenPxProvider = ScreenPxProvider { Px(0f) },
        transformOriginScreenYProvider: ScreenPxProvider = ScreenPxProvider { Px(0f) }
    ): Offset?
}

/**
 * screen-pixel -> page-local EMU 변환 결과.
 *
 * [InputCoordinateResolver.screenPixelToPageLocalEMU] 가 산출하는 hit 결과 -- 어느 [PageId]
 * 의 어느 page-local [PointEMU] 에 hit 했는지 표현한다.
 *
 * @property pageId hit page 의 [PageId].
 * @property point page-local [PointEMU] 좌표 (page 좌상단 = `(0, 0)` 기준, 0 이상의 [Long]).
 * @property inPageGap 포인터가 이웃한 두 page 사이 간격 안이었는지. true 면 [pageId] 는 간격 중간점 기준 가까운
 *   page 이고 [point] 는 그 page 의 주축 변으로 clamp 한 점이다 — 페이지 사각형 밖(주축)이라는 판정을 소속
 *   판정과 같은 자리에서 낸 값이라, 소비자는 주축을 다시 환산해 비교하지 않는다.
 */
data class PageLocalHit(
    val pageId: PageId,
    val point: PointEMU,
    val inPageGap: Boolean = false
)
