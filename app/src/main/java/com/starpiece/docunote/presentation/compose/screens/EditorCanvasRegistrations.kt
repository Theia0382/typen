package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.PlacementGhost
import com.starpiece.docunote.domain.document.body.BodyUnavailableException
import com.starpiece.docunote.domain.document.body.MediaBody
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.TextGeometryQuery
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.layout.ViewportHoldAnchor
import com.starpiece.docunote.presentation.compose.toolbar.DocumentColorSnapshot
import com.starpiece.docunote.presentation.compose.util.withMainResume
import com.starpiece.docunote.presentation.image.cache.ScreenOriginalBitmaps
import com.starpiece.docunote.presentation.logging.AndroidLogger
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.originalBitmapRetentionKeys
import com.starpiece.docunote.presentation.rendering.retentionBand
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.captureTextViewportAnchor
import com.starpiece.docunote.presentation.rendering.ViewportCalculator
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 편집 캔버스의 등록 효과 — 원본 상주 관리자에 가시 페이지 통지, 원본 비트맵 보존 범위 갱신, 스포이드 그림 provider 등록, 현재 페이지
 * 상향 통지, 명령 뒤 화면 유지 앵커 provider 등록, 뷰포트 이탈 캡처. 모두 효과라 화면에 노드를 만들지 않고, [EditorCanvas] 의
 * 같은 자리에서 불려 효과 등록 순서가 그대로다.
 *
 * 변환 · viewport 크기 · 사용자 변형 래치는 pan · pinch 프레임마다 바뀌므로 읽기 람다로 받아 효과 · provider 안에서 읽는 순간의
 * 값을 쓴다. 장수명 효과는 첫 구성의 람다를 계속 부르므로, 세 람다가 읽는 대상은 편집 캔버스 수명 동안 같은 State(중재기의 변환 ·
 * 래치, 캔버스의 viewport 크기)여야 한다. composable 인자는 효과가 뜬 뒤에도 최신 값을 보도록 홀더(`current*`)로 읽는다(Compose
 * stale closure 표준 함정 회피).
 */
@Composable
internal fun EditorCanvasRegistrations(
    editorViewModel: EditorViewModel,
    document: Document,
    dpi: Float,
    appliedAxis: PageFlowAxis,
    transformState: () -> TransformState,
    viewportSize: () -> IntSize,
    userHasTransformed: () -> Boolean,
    viewportCalculator: ViewportCalculator,
    inputCoordinateResolver: InputCoordinateResolver,
    layoutEngine: TextGeometryQuery,
    renderingPipeline: RenderingPipeline,
    mediaContext: RenderMediaContext,
    screenOriginalBitmaps: ScreenOriginalBitmaps,
    viewportPagesState: State<List<PageViewport>>,
    viewportPages: List<PageViewport>,
    visiblePageIds: Set<PageId>,
    currentVisiblePageId: PageId?,
    placementGhostState: State<PlacementGhost?>,
    viewportOriginOnScreen: IntArray,
    restoreAnchor: ViewportAnchor?,
    onDocumentColorSnapshotProviderChanged: ((suspend () -> DocumentColorSnapshot?)?) -> Unit,
    onCurrentPageChanged: (PageId) -> Unit,
    onViewportAnchorProviderChanged: ((() -> ViewportHoldAnchor?)?) -> Unit,
    onViewportAnchorCaptured: (ViewportAnchor?) -> Unit,
) {
    val currentDocument by rememberUpdatedState(document)
    val currentDpi by rememberUpdatedState(dpi)
    val currentAppliedAxis by rememberUpdatedState(appliedAxis)
    val currentInputCoordinateResolver by rememberUpdatedState(inputCoordinateResolver)
    val currentLayoutEngine by rememberUpdatedState(layoutEngine)
    val currentRestoreAnchor by rememberUpdatedState(restoreAnchor)
    val currentOnViewportAnchorCaptured by rememberUpdatedState(onViewportAnchorCaptured)

    LaunchedEffect(editorViewModel, visiblePageIds) { editorViewModel.onVisiblePagesChanged(visiblePageIds) }

    // 원본 비트맵 보존 범위 — 가시 페이지의 이미지 전부 + 화면 주축 구간을 양쪽으로 넓힌 띠에 걸친 이미지 + 배치 고스트의
    //   이미지. 보존 범위의 원본 비트맵은 캐시의 LRU 가 밀어내지 않아, 조금 스크롤했다 돌아와도 LOD 가 다시 보이지 않는다.
    //   변환 · viewport 크기 · 문서 · 가시 페이지 · 고스트가 바뀔 때마다 다시 계산하되 집합이 같으면 넘기지 않는다. 문서는
    //   편집마다 효과를 다시 띄우지 않게 키가 아니라 State 로 읽고, 가시 페이지는 콘텐츠 Canvas 가 그리는 목록을 그대로 읽는다.
    //   가시 페이지 State 와 고스트 State 는 문서 · ViewModel 이 바뀌면 새 인스턴스라 효과가 뜰 때의 인스턴스에 묶이지 않게
    //   홀더로 지금의 State 를 읽는다. 그리기 State 를 쓰지 않으므로 재구성 · 재기록을 만들지 않는다.
    val currentViewportPagesState by rememberUpdatedState(viewportPagesState)
    val currentPlacementGhostState by rememberUpdatedState(placementGhostState)
    LaunchedEffect(screenOriginalBitmaps, dpi, viewportCalculator) {
        val bitmaps = screenOriginalBitmaps
        snapshotFlow {
            val visiblePages = currentViewportPagesState.value
            val keys = viewportCalculator.visibleMainRangeContentPx(transformState(), viewportSize())?.let { visible ->
                val band = retentionBand(visible)
                originalBitmapRetentionKeys(
                    visiblePages = visiblePages,
                    bandPages = viewportCalculator.getPageViewportsInMainRange(currentDocument, band, dpi),
                    band = band,
                    axis = viewportCalculator.axis,
                    dpi = dpi,
                )
            } ?: emptySet()
            currentPlacementGhostState.value?.element?.body?.let { keys + it } ?: keys
        }
            .distinctUntilChanged()
            .collect { bitmaps.retain(it) }
    }

    // ============================================================================
    // 스포이드 그림 provider 등록 — 색상 팔레트 스포이드가 진입 순간 한 번 부르면 지금 viewport 로
    //   효과 없는 문서 그림과 고를 영역을 만들어 준다(captureDocumentColorSnapshot). 람다는 부를 때마다
    //   최신 문서 · 가시 페이지 · 변환 · viewport 크기 · 화면 원점을 읽어 새 그림을 만든다 — 그림은
    //   팔레트가 모드를 나갈 때 해제하므로 캐시하지 않는다. 컴포지션을 나가면 null 로 해제한다.
    //   팔레트의 코루틴(스포이드 항목 탭)에서 불린다 — 그림은 원본으로 그려야 색이 맞으므로, 보이는 페이지의 원본이
    //   메모리에 오를 때까지 기다린 뒤(원본을 읽지 못하면 null — 팔레트는 격자 카드에 머문다) main 에서 그린다.
    //   기다린 사이 화면이 바뀌었으면 그 시점의 값을 읽는다(current* 홀더).
    // ============================================================================
    val currentViewportPages by rememberUpdatedState(viewportPages)
    val currentMediaContext by rememberUpdatedState(mediaContext)
    val currentEditorViewModel by rememberUpdatedState(editorViewModel)
    val currentOnDocumentColorSnapshotProviderChanged by rememberUpdatedState(onDocumentColorSnapshotProviderChanged)
    val currentScreenOriginalBitmaps by rememberUpdatedState(screenOriginalBitmaps)
    DisposableEffect(Unit) {
        val provider: suspend () -> DocumentColorSnapshot? = provider@{
            val pages = currentViewportPages.mapTo(HashSet()) { it.page.id }
            try {
                withMainResume {
                    currentEditorViewModel.awaitOriginals(pages)
                    // 원본이 오른 뒤 보이는 이미지의 원본 비트맵 준비를 기다린다 — 준비 전이면 그림이 LOD 색을 담는다
                    currentScreenOriginalBitmaps.awaitDecoded(
                        visibleImageOriginals(currentViewportPages, currentMediaContext, currentAppliedAxis),
                        currentMediaContext.bodies
                    )
                }
            } catch (e: BodyUnavailableException) {
                return@provider null
            }
            captureDocumentColorSnapshot(
                document = currentDocument,
                viewportPages = currentViewportPages,
                transformState = transformState(),
                viewportSize = viewportSize(),
                viewportOriginOnScreen = IntOffset(viewportOriginOnScreen[0], viewportOriginOnScreen[1]),
                mediaContext = currentMediaContext,
                renderingPipeline = renderingPipeline,
                inputCoordinateResolver = currentInputCoordinateResolver,
            )
        }
        currentOnDocumentColorSnapshotProviderChanged(provider)
        onDispose { currentOnDocumentColorSnapshotProviderChanged(null) }
    }

    // 변화 기반 상향 통지 — 페이지 경계 교차 시에만 발화 (keyed LaunchedEffect). pan 프레임마다
    //   EditorScreen (3단 레이아웃 조상) 재구성을 유발하지 않는다 (120Hz 목표 보존).
    LaunchedEffect(currentVisiblePageId) {
        currentVisiblePageId?.let(onCurrentPageChanged)
    }

    // 명령 뒤 화면 유지 앵커 provider — 화면(EditorScreen)이 페이지 명령 dispatch 직전에 불러 그 순간의
    //   화면 중앙을 캡처한다(ADR-0234). 기준 페이지는 위 currentVisiblePageId(사이드바 하이라이트의
    //   원천)라 앵커 페이지가 하이라이트와 갈리지 않는다. 내용 앵커는 같은 세대 currentLayoutEngine
    //   으로 캡처한다(내용 앵커를 못 잡으면 page 앵커만). 등록 · 해제 형태는 스포이드 provider 와 같다. 버튼 tap
    //   시점에만 불리므로 프레임 경로 밖이다.
    val currentVisiblePageIdForHold by rememberUpdatedState(currentVisiblePageId)
    val currentOnViewportAnchorProviderChanged by rememberUpdatedState(onViewportAnchorProviderChanged)
    DisposableEffect(Unit) {
        val provider: () -> ViewportHoldAnchor? = provider@{
            val pageId = currentVisiblePageIdForHold ?: return@provider null
            val page = currentInputCoordinateResolver.captureViewportAnchorOn(
                document = currentDocument,
                pageId = pageId,
                transformState = transformState(),
                viewportSize = viewportSize(),
                dpi = currentDpi
            ) ?: return@provider null
            val text = captureTextViewportAnchor(currentDocument, currentLayoutEngine, page)
            ViewportHoldAnchor(page = page, text = text)
        }
        currentOnViewportAnchorProviderChanged(provider)
        onDispose { currentOnViewportAnchorProviderChanged(null) }
    }

    // 뷰포트 이탈 캡처 — `ON_PAUSE`(NavBackStackEntry 수명 — 앱 전환·Library 이동·구성 변경
    //   재생성·SAF 피커 진입에서 선행) 와 composition 이탈(`onDispose` — 뒤로 가기·재생성) 에서
    //   pull 캡처한다. transform 을 쓰지 않는다(writer 가 아니다) — 판정 결과만 상향 통지한다.
    //   fresh read: [transformState]/[viewportSize]/[userHasTransformed] 는 State 를 읽는 람다라 부를 때마다
    //   최신이고, [currentDocument]/[currentDpi]/[currentRestoreAnchor] 는 composable
    //   파라미터라 홀더로 읽는다(Compose stale closure 표준 함정 회피).
    val captureLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(captureLifecycleOwner) {
        fun captureAndDispatch(trigger: String) {
            val captured = currentInputCoordinateResolver.captureViewportAnchor(
                document = currentDocument,
                transformState = transformState(),
                viewportSize = viewportSize(),
                dpi = currentDpi
            )
            val decision = ViewportAnchorCaptureDecision.decide(
                userHasTransformed = userHasTransformed(),
                hasRestoreAnchor = currentRestoreAnchor != null,
                captured = captured
            )
            if (BuildConfig.DEBUG) {
                val (label, pageNumber) = when (decision) {
                    is ViewportAnchorCaptureOutcome.Record -> "Record" to (decision.anchor.pageIndex + 1)
                    ViewportAnchorCaptureOutcome.Retain -> "Retain" to currentRestoreAnchor?.pageIndex?.plus(1)
                    ViewportAnchorCaptureOutcome.Clear -> "Clear" to null
                }
                AndroidLogger.debug(
                    EDITOR_CANVAS_LOG_TAG,
                    "anchor capture decision=$label trigger=$trigger page#=${pageNumber ?: "-"}"
                )
            }
            when (decision) {
                is ViewportAnchorCaptureOutcome.Record -> currentOnViewportAnchorCaptured(decision.anchor)
                ViewportAnchorCaptureOutcome.Retain -> Unit
                ViewportAnchorCaptureOutcome.Clear -> currentOnViewportAnchorCaptured(null)
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                captureAndDispatch("pause")
            }
        }
        captureLifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            captureLifecycleOwner.lifecycle.removeObserver(observer)
            captureAndDispatch("dispose")
        }
    }
}

/**
 * 가시 페이지 이미지의 원본 — 원본이 메모리에 있는 것만. 스포이드 그림이 원본 비트맵 준비를 기다릴 대상이다. 가시 페이지의
 * 이미지 집합은 원본 비트맵 보존 범위와 같은 산출([originalBitmapRetentionKeys] 의 가시 페이지 몫)로 얻는다.
 */
private fun visibleImageOriginals(
    viewportPages: List<PageViewport>,
    mediaContext: RenderMediaContext,
    axis: PageFlowAxis,
): Map<MediaBodyKey, MediaBody> =
    originalBitmapRetentionKeys(viewportPages, emptyList(), 0f..0f, axis, mediaContext.dpi)
        .mapNotNull { key -> mediaContext.bodies.peek(key)?.let { key to it } }
        .toMap()
