package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import com.starpiece.docunote.application.viewmodel.LiveShapeState
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.presentation.compose.screens.model.elementHandleChrome
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.ResolvedHandleChrome
import com.starpiece.docunote.presentation.rendering.ShapeRenderer
import com.starpiece.docunote.presentation.rendering.util.CanvasTransformHelper

/**
 * ShapeLayer Composable - 도형 렌더링 레이어
 *
 * EditorCanvas Box 내에서 zIndex(2.5f)에 배치됩니다.
 * InkLayer(Z=2) 위, CursorLayer(Z=3) 아래.
 *
 * 책임 (SRP):
 * - liveShape 실시간 프리뷰 렌더링 (도형 그리기 중)
 * - 선택된 도형의 선택 영역 테두리 + 편집 핸들(리사이즈/회전 핸들) 렌더링
 * - 조작 중(이동 · 리사이즈 · 회전) 한정 본체(ephemeral-body) 렌더링 — 핸들과 동일한 ephemeral
 *   [selectedShapeElement] 소스로 본체를 함께 그려 조작 중 본체가 핸들을 즉시 따라오게 한다
 *   (dispatch 0 → Undo 무오염).
 *
 * 렌더링하지 않는 것:
 * - 조작 중이 아닐 때(선택만 된 상태 포함)의 도형 본체 (RenderingPipeline 경로에서 처리) —
 *   ephemeral-active 가 아닐 때만 RenderingPipeline 이 본체를 담당하므로 이중 렌더가 없다.
 *
 * 아키텍처:
 * ```
 * EditorInputLayer (Z=5)
 *   +-- 도형 그리기(ShapeDrawing 모드) -> EditorCanvas 콜백 -> ShapeViewModel.updateDrawing()
 *   +-- 선택/조작(TextInput 모드 hit-first) -> 제스처 엔진 -> ElementGrab / ElementTap
 *         -> ElementControllerSet.resolve(단일 hitTestOverlay) -> ElementTransformController
 *         (선택 진입은 ShapeViewModel.selectShape 콜백 경유 — 스타일 백업 wrap)
 *
 * ShapeLayer (Z=2.5, 순수 렌더링)
 *   +-- liveShapeState 프리뷰 렌더링 (ShapeViewModel.liveShapeState 관찰)
 *   +-- selectedShapeElement 테두리 + 핸들 렌더링
 *         (ShapeViewModel.selectedShapeElement = controller.selectedElement 관찰)
 *   +-- Canvas Transform 적용 (Content -> Screen 변환)
 * ```
 *
 * 선택된 도형 상태는 [com.starpiece.docunote.application.viewmodel.element.ElementTransformController]
 * 가 SSoT 로 소유하고, [com.starpiece.docunote.application.viewmodel.ShapeViewModel] 은
 * 이를 read-only StateFlow 로 노출합니다. 본 레이어는 그 StateFlow 를 관찰하여 렌더링만 합니다.
 *
 * 패턴 참조: InkPreviewLayer (presentation/compose/screens/layers/InkPreviewLayer.kt)
 * - Canvas.nativeCanvas 패턴으로 Android Canvas API 직접 사용
 * - TransformState 기반 Canvas Transform 적용 (Content -> Screen 변환)
 * - Box + fillMaxSize 구조
 *
 * Compose 최적화:
 * - liveShapeState / selectedShapeElement가 null이면 Canvas 그리기 연산 스킵
 * - ShapeRenderer의 Paint 풀링으로 GC 압력 제거
 * - 드래그 점마다 바뀌는 두 값(도형 미리보기 · 선택 도형)은 provider 로 받아 그리기 단계에서 읽는다 — 값이 바뀌면
 *   이 레이어(와 부모)가 다시 구성되지 않고 이 Canvas 만 다시 그린다
 *
 * @param liveShapeState 실시간 도형 프리뷰 상태 provider — 그리기 단계에서 부른다(null이면 그리기 중 아님).
 *   EditorCanvas 가 ShapeViewModel.liveShapeState 를 수집한 State 를 읽는 람다를 넘긴다.
 * @param liveShapeOwnerPageOriginContentPx [liveShapeState] 의
 *   [com.starpiece.docunote.application.viewmodel.LiveShapeState.ownerPageId](그리기 시작 시점
 *   각인된 owner)에 대한 페이지 원점(content pixel, X·Y) — EditorCanvas 가
 *   [com.starpiece.docunote.presentation.rendering.InputCoordinateResolver.pageOriginContentPx] 로
 *   해석해 하향 전달한다. **null(owner 미해결)이면 그 프레임 liveShape 프리뷰 블록이 그려지지
 *   않는다** — 타입으로 강제되는 skip 이며 원점 fallback(1페이지 밴드 오위치 재생산)을 두지 않는다.
 *   선택 도형 owner 항([ownerPageOriginContentPx])과 별도 항인 이유는 선택 도형이 InputMode 전환
 *   후에도 유지돼(EditorCanvas 의 ShapeLayer 배치 규약) "선택 도형 owner ≠ 그리는 밴드 owner" 가
 *   동시 성립할 수 있기 때문이다 — 단일 항 재사용은 값 충돌.
 * @param selectedShapeElement 선택된 도형 요소 provider — 그리기 단계에서 부른다(null이면 선택 없음).
 *   EditorCanvas 가 ShapeViewModel.selectedShapeElement(= ElementTransformController.selectedElement)를
 *   수집한 State 를 읽는 람다를 넘긴다.
 * @param shapeEphemeralActive ephemeral-body 게이팅 술어(EditorCanvas 가 선택 controller mode 의
 *   `isTransforming` 으로 산출한 값).
 *   true 인 동안에만 [selectedShapeElement] 를 ephemeral 소스로 본체까지 그립니다 — committed
 *   본체 skip 과 동일 술어 단일 참조(게이팅 SSoT). false 면 RenderingPipeline 이 본체를 담당.
 * @param ownerPageOriginContentPx 선택 도형 owner page 의 페이지 원점(content pixel, X·Y) —
 *   page-local geometry 를 content 좌표로 올리는 원점 offset. 선택 영역 본체/핸들 블록에 `translate(origin.x, origin.y)`
 *   단일 항으로 주입되어, owner 페이지의 ephemeral 렌더가 committed 경로
 *   ([com.starpiece.docunote.presentation.rendering.RenderingPipeline] per-page 원점 translate)와
 *   동일 좌표계로 정합한다. EditorCanvas 가 `ephemeralOwnerPageId ?: findOwnerPageId` 로 산출한
 *   effective owner 의 [com.starpiece.docunote.presentation.rendering.InputCoordinateResolver.pageOriginContentPx]
 *   를 하향 전달한다. **null(owner 미해결)이면 그 프레임 선택 영역 블록이 그려지지 않는다**
 *   (원점 fallback 금지 — [liveShapeOwnerPageOriginContentPx] 와 동일 규율).
 * @param mediaContext 렌더 매체 컨텍스트(EditorCanvas 의 remember(dpi) SSoT 하향 전달).
 *   ephemeral-body 의 [ShapeRenderer.render] 호출에 사용합니다.
 * @param shapeRenderer 도형 렌더러 (EditorDependencies에서 주입).
 *   render() / renderLiveShape() / renderHandles() 메서드를 호출합니다.
 * @param transformState 줌/패닝 변환 상태.
 *   Canvas Transform으로 Content -> Screen 좌표 변환에 사용합니다.
 * @param scaleProvider 표시 시점 viewport 배율(zoom) — draw 시점에 읽어(recomposition 없이) 선택
 *   핸들·테두리의 화면 dp 규격을 역보정한다(zoom 이 몇이든 화면에서 항상 같은 크기). 기본값을 두지
 *   않는다 — 배선을 잊으면 핸들이 zoom 에 비례해 확대되는, 본 파라미터가 고치려는 바로 그 증상이
 *   조용히 되살아난다.
 * @param modifier Compose Modifier (zIndex 등 외부에서 설정)
 *
 * @see com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer InkPreviewLayer 패턴 참조
 * @see com.starpiece.docunote.application.viewmodel.ShapeViewModel 상태 관리
 * @see com.starpiece.docunote.presentation.rendering.ShapeRenderer 렌더링 위임
 * @see com.starpiece.docunote.presentation.compose.screens.EditorCanvas 레이어 배치
 */
@Composable
fun ShapeLayer(
    liveShapeState: () -> LiveShapeState?,
    liveShapeOwnerPageOriginContentPx: PointPx?,
    selectedShapeElement: () -> ShapeElement?,
    shapeEphemeralActive: Boolean,
    ownerPageOriginContentPx: PointPx?,
    mediaContext: RenderMediaContext,
    shapeRenderer: ShapeRenderer,
    transformState: TransformState = TransformState.IDENTITY,
    scaleProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // 실 draw 본체를 순수 함수([drawShapeLayerContent])에 위임한다 — @Composable plumbing 과
            // draw 로직을 분리(SRP)하여, owner 원점 주입 정합을 recording Canvas 로 구동·검증할 수
            // 있게 한다(가드가 replica 가 아닌 실 draw 경로를 구동해 관측한다).
            // handleChrome 해상은 draw 시점(DrawScope = Density)에서 scaleProvider() 를 읽어 수행한다 —
            // Composable 인자로 직접 읽으면 zoom 프레임마다 recomposition 이 발생하므로 lambda 로 미룬다.
            drawShapeLayerContent(
                canvas = drawContext.canvas.nativeCanvas,
                liveShapeState = liveShapeState(),
                liveShapeOwnerPageOriginContentPx = liveShapeOwnerPageOriginContentPx,
                selectedShapeElement = selectedShapeElement(),
                shapeEphemeralActive = shapeEphemeralActive,
                ownerPageOriginContentPx = ownerPageOriginContentPx,
                mediaContext = mediaContext,
                shapeRenderer = shapeRenderer,
                transformState = transformState,
                handleChrome = elementHandleChrome(this, scaleProvider(), mediaContext.dpi)
            )
        }
    }
}

/**
 * [ShapeLayer] 의 실 draw 본체 — Android [android.graphics.Canvas] 위에 liveShape 프리뷰 +
 * 선택 도형의 owner 원점 정합 본체/핸들을 그린다.
 *
 * @Composable [ShapeLayer] 가 `drawContext.canvas.nativeCanvas` 로 이 함수를 호출하며, 렌더 정합
 * 가드는 동일 함수를 recording Canvas 로 구동해 owner 원점 주입을 검증한다(실 draw 경로 —
 * replica 아님).
 *
 * 선택 영역 블록은 [ownerPageOriginContentPx] 의 `translate(x, y)` 를, liveShape 프리뷰 블록은
 * [liveShapeOwnerPageOriginContentPx] 의 `translate(x, y)` 를 각자 별도 항으로 주입해
 * page-local geometry 를 owner page 의 content 원점으로 올린다. 본체(ephemeral-active)와 핸들이
 * 동일 translate 블록 안이므로 함께 정합한다. 두 owner 는 서로 다를 수 있어(선택 도형을 유지한 채
 * 다른 band 에 새 도형을 그리는 경우) 항을 분리한다 — 두 원점 인자 중 하나라도 null(owner
 * 미해결)이면 그 항이 속한 블록만 그 프레임 그려지지 않는다(원점 fallback 금지 — skip 이 타입으로
 * 강제된다). [transformState] = IDENTITY 바인딩이라 [CanvasTransformHelper.withViewportTransform]
 * 는 save/restore 없이 block 만 실행하므로, translate 격리는 블록 내부 [android.graphics.Canvas.save]/
 * [android.graphics.Canvas.restore] 로 보장한다(InkPreviewLayer 원점 translate 선례와 동형).
 */
internal fun drawShapeLayerContent(
    canvas: android.graphics.Canvas,
    liveShapeState: LiveShapeState?,
    liveShapeOwnerPageOriginContentPx: PointPx?,
    selectedShapeElement: ShapeElement?,
    shapeEphemeralActive: Boolean,
    ownerPageOriginContentPx: PointPx?,
    mediaContext: RenderMediaContext,
    shapeRenderer: ShapeRenderer,
    transformState: TransformState,
    handleChrome: ResolvedHandleChrome
) {
    // 1. liveShape 실시간 프리뷰 렌더링 (Canvas Transform 적용)
    // 사용자가 터치/드래그로 도형을 그리고 있는 동안의 실시간 프리뷰입니다.
    // LiveShapeState의 좌표는 owner page-local 절대 EMU 이므로, translate(origin.x, origin.y) 로
    // owner page 의 content 원점을 먼저 올린 뒤 ShapeRenderer 내부에서 EMU -> Pixel 변환 후
    // Canvas Transform으로 Content -> Screen 변환합니다. InkLayer 패턴과 동일한 방식입니다.
    // 진입 조건은 liveShapeState 와 원점이 모두 non-null 일 때만 — 원점 미해결(null) 시
    // 블록 자체가 진입하지 않는다(fallback 대입 경로가 없다. 두 표현식 동기화 규율에 맡기지 않는다).
    if (liveShapeState != null && liveShapeOwnerPageOriginContentPx != null) {
        // CanvasTransformHelper 공유 확장 함수 사용
        // Content -> Screen 변환. transformState = IDENTITY 바인딩 (sub-Box graphicsLayer
        // 가 단일 transform 권위) 이므로 isIdentity short-circuit 으로 no-op 이며,
        // center-pivot 항 (pivotScreen = 0f) 은 IDENTITY 경로에서 실행되지 않는다.
        CanvasTransformHelper.withViewportTransform(
            canvas = canvas,
            transformState = transformState,
            pivotScreenX = 0f,
            pivotScreenY = 0f
        ) {
            // owner 원점 주입 — page-local geometry 를 owner page 의 content 원점으로
            // 올린다. IDENTITY 바인딩이라 withViewportTransform 자체 save/restore 가 미실행되므로,
            // translate 누출을 막기 위해 블록 내부에서 save/restore 로 격리한다(선택 블록과 동형).
            canvas.save()
            canvas.translate(liveShapeOwnerPageOriginContentPx.x, liveShapeOwnerPageOriginContentPx.y)
            shapeRenderer.renderLiveShape(
                canvas = canvas,
                type = liveShapeState.shapeType,
                start = liveShapeState.start,
                end = liveShapeState.end,
                style = liveShapeState.style,
                mediaContext = mediaContext
            )
            canvas.restore()
        }
    }

    // 2. 선택된 도형의 선택 영역 테두리 + 편집 핸들 렌더링 (Canvas Transform 적용)
    // 선택된 도형의 bounds 4변 테두리와 꼭짓점/중점 리사이즈 핸들 + 회전 핸들을 표시합니다.
    // 핸들 좌표는 HandlePosition.boundsHandlePositions()에서 EMU로 제공되므로,
    // ShapeRenderer.renderHandles() 내부에서 EMU -> Pixel 변환 후
    // Canvas Transform으로 Content -> Screen 변환합니다.
    // 진입 조건은 selectedShapeElement 와 원점이 모두 non-null 일 때만 — 원점 미해결(null)
    // 시 블록 자체가 진입하지 않는다(owner 미해결 프레임의 1페이지 밴드 오위치 재생산 차단).
    if (selectedShapeElement != null && ownerPageOriginContentPx != null) {
        // transformState = IDENTITY 바인딩 → isIdentity short-circuit no-op.
        // center-pivot 항 (pivotScreen = 0f) 은 IDENTITY 경로 미실행 (이중 적용 차단).
        CanvasTransformHelper.withViewportTransform(
            canvas = canvas,
            transformState = transformState,
            pivotScreenX = 0f,
            pivotScreenY = 0f
        ) {
            // owner 원점 주입 — page-local geometry 를 owner page 의 content 원점으로
            // 올린다. IDENTITY 바인딩이라 withViewportTransform 자체 save/restore 가 미실행되므로,
            // translate 누출을 막기 위해 블록 내부에서 save/restore 로 격리한다.
            canvas.save()
            canvas.translate(ownerPageOriginContentPx.x, ownerPageOriginContentPx.y)
            // ephemeral-body — ephemeral-active(조작 mode) 동안에만 본체를 ephemeral 소스로
            // 그린다. 게이팅 술어(shapeEphemeralActive) 는 committed renderViewport 의 skip 과
            // 동일 술어 단일 참조다. 놓는 재구성에서 게이트가 꺼지면 이미 커밋된 문서의 본체를
            // committed 경로가 합성 순서 자리에서 그린다(이중 렌더 없음).
            if (shapeEphemeralActive) {
                shapeRenderer.render(canvas, selectedShapeElement, mediaContext)
            }
            shapeRenderer.renderHandles(canvas, selectedShapeElement, handleChrome, mediaContext)
            canvas.restore()
        }
    }
}
