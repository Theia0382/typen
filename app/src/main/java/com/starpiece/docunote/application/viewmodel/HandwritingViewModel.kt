package com.starpiece.docunote.application.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * 손글씨 입력 및 지우개 ViewModel — Page-First Domain Model v2 정합 (DOCUNOTE-158 Stage 2).
 *
 * # 책임
 *
 * - 손글씨 [StrokeElement] 산출 + [EditorViewModel] 위임 (Page.overlays 추가는
 *   [EditorCommand.AddOverlay] dispatch 로 통합 — 격상 atomic transaction 트리거 가능).
 * - 실시간 stroke point 누적 ([liveStrokePoints]) — UDQ-8 = B 정합 (Compose
 *   State<List<StrokePoint>> 기반 immutable 누적).
 * - Document 의 모든 [StrokeElement] 집계 ([allStrokeElements]) — UI 렌더링 source.
 * - 지우개 처리 (선분-원 교차 감지) — Page.overlays 안 [StrokeElement] 삭제.
 *
 * # v1 → v2 마이그레이션 (DOCUNOTE-158 Stage 2 — Tier B-1)
 *
 * - v1 의 `Stroke` (`handwriting/model/Stroke.kt`) / `DrawingElement`
 *   (`document/model/DrawingElement.kt`) → v2 [StrokeElement] (PageElement sealed 자식 1/3).
 * - v1 의 `TextEditorEngine` 직접 의존 → [EditorViewModel] 만 의존 (단일 dispatch 진입점).
 * - v1 의 `Paragraph.addElement` / `Paragraph.removeElement` 직접 mutation → [EditorCommand.AddOverlay]
 *   dispatch (격상 atomic transaction 트리거 가능 — EphemeralPage → PermanentPage 시 PageId 승계 I-FP3).
 * - 지우개 영역 (paragraph-level) → page-level [Page.overlays] 안 [StrokeElement] 직접 삭제.
 *
 * # UDQ-2 = A 정합 (StrokeSerializerUtil 폐기)
 *
 * 본 ViewModel 은 직렬화 utility 를 직접 호출하지 않습니다 — 모든 .dnote 직렬화는
 * [com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer] 의 PageElement
 * polymorphic 직렬화 (`@SerialName("stroke")` discriminator) 가 자동 처리합니다.
 *
 * # UDQ-8 = B 정합 (Compose live preview)
 *
 * 사용자 펜 입력 중 [liveStrokePoints] 에 immutable List<StrokePoint> 가 누적됩니다.
 * endStroke 시점에 누적된 List 가 즉시 새 [StrokeElement] 로 packing 되어
 * [EditorCommand.AddOverlay] 로 dispatch 되며, [liveStrokePoints] 는 reset 됩니다 —
 * Builder 패턴 회피 + Compose State 친화적 흐름.
 *
 * # 지우개 알고리즘 보존
 *
 * 2-단계 교차 감지 (Bounding Box 빠른 필터 + 선분-원 정밀 검사) 는 v1 동작 그대로 보존.
 * 좌표는 모두 Page-local EMU. v2 차이는 *대상 데이터 구조* 만 — Paragraph.elements
 * (v1) → Page.overlays (v2).
 *
 * @property editorViewModel [EditorCommand] dispatch + [Document] / [Cursor] 상태 SSoT.
 *
 * @see StrokeElement
 * @see EditorCommand.AddOverlay
 * @see EditorViewModel
 */
class HandwritingViewModel(
    private val editorViewModel: EditorViewModel
) : ViewModel() {

    /**
     * 실시간 stroke point 누적 (UDQ-8 = B — Compose State<List<StrokePoint>>).
     *
     * 사용자 펜 입력 중 누적되는 immutable [StrokePoint] List. UI (InkLayer / EditorCanvas)
     * 가 collectAsState() 로 구독하여 live preview path 를 매 프레임 리렌더링합니다.
     *
     * endStroke 시점에 본 List 가 새 [StrokeElement] 로 packing 되어 [EditorCommand.AddOverlay]
     * dispatch 후 즉시 reset 됩니다 (Builder 패턴 회피).
     */
    private val _liveStrokePoints = MutableStateFlow<List<StrokePoint>>(emptyList())
    val liveStrokePoints: StateFlow<List<StrokePoint>> = _liveStrokePoints.asStateFlow()

    /**
     * Document 의 모든 [StrokeElement] 집계 (UI 렌더링 source).
     *
     * [editorViewModel.document] 의 모든 [Page.overlays] 를 traversal 하여 [StrokeElement] 만
     * 추출한 List. Document 인스턴스 변경 시 (immutable copy-on-write) 자동으로 재계산.
     */
    val allStrokeElements: StateFlow<List<StrokeElement>> = editorViewModel.document
        .map { document -> collectAllStrokeElements(document) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = collectAllStrokeElements(editorViewModel.document.value)
        )

    /**
     * 진행 중 stroke 시작 — UI 펜 입력 (touch down) 진입점.
     *
     * @param point page-local EMU 좌표 + 필압 정보가 담긴 [StrokePoint].
     */
    fun startLiveStroke(point: StrokePoint) {
        _liveStrokePoints.value = listOf(point)

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "startLiveStroke at (${point.x}, ${point.y}) pressure=${point.pressure}")
        }
    }

    /**
     * 진행 중 stroke 점 추가 — UI 펜 입력 (touch move) 진입점.
     *
     * Compose State immutable 누적 패턴 — 새 List 인스턴스로 갱신.
     *
     * @param point 추가할 [StrokePoint].
     */
    fun continueLiveStroke(point: StrokePoint) {
        _liveStrokePoints.value = _liveStrokePoints.value + point
    }

    /**
     * 진행 중 stroke 종료 — [StrokeElement] 산출 + [EditorCommand.AddOverlay] dispatch.
     *
     * # UDQ-8 = B 정합
     *
     * 누적된 [_liveStrokePoints] 의 immutable List 를 사용해 [StrokeElement] 를 산출하고,
     * [EditorCommand.AddOverlay] 를 [editorViewModel.dispatch] 로 위임합니다. EphemeralPage
     * 가 대상이면 LayoutEngine 의 격상 atomic transaction (I-FP3 PageId 승계) 이 자동
     * 트리거됩니다. dispatch 직후 [_liveStrokePoints] 가 reset 됩니다.
     *
     * @param targetPageId stroke 가 추가될 [Page.id]. 호출자 (UI) 가 사용자 입력 좌표
     *                     를 기반으로 Page를 사전 식별하여 전달합니다 (보통 cursor.pageId 또는
     *                     첫 PermanentPage).
     * @param penType 펜 종류 (StrokeElement.penType 으로 사용).
     * @param color 펜 색상 (ARGB Int).
     * @param baseWidth 펜 기본 굵기 (Points 단위).
     * @return 산출된 [StrokeElement] (caller 가 logging / 추가 후처리에 사용 가능).
     *         최소 point 수 (2) 미만이면 null 반환 + dispatch 안 함.
     */
    fun endLiveStroke(
        targetPageId: PageId,
        penType: PenType,
        color: Int,
        baseWidth: Float
    ): StrokeElement? {
        val points = _liveStrokePoints.value
        if (points.size < MIN_VALID_POINT_COUNT) {
            // 무효 stroke (탭 / 매우 짧은 stroke) — 폐기.
            _liveStrokePoints.value = emptyList()
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "endLiveStroke: discarded (point count=${points.size})")
            }
            return null
        }

        val element = buildStrokeElement(points, penType, color, baseWidth)
        editorViewModel.dispatch(EditorCommand.AddOverlay(targetPageId, element))

        // Reset live preview state.
        _liveStrokePoints.value = emptyList()

        if (BuildConfig.DEBUG) {
            Log.d(
                TAG,
                "endLiveStroke: dispatched AddOverlay(pageId=${targetPageId.raw}, " +
                    "elementId=${element.id.raw}, points=${element.points.size})"
            )
        }
        return element
    }

    /**
     * 진행 중 stroke 취소 — UI 펜 입력 (touch cancel) 진입점.
     */
    fun cancelLiveStroke() {
        _liveStrokePoints.value = emptyList()
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "cancelLiveStroke")
        }
    }

    /**
     * [StrokeElement] 직접 추가 — 외부에서 사전 산출된 element 를 dispatch 합니다 (테스트 용).
     *
     * @param targetPageId [Page.id].
     * @param element 추가할 [StrokeElement].
     */
    fun addStrokeElement(targetPageId: PageId, element: StrokeElement) {
        editorViewModel.dispatch(EditorCommand.AddOverlay(targetPageId, element))

        if (BuildConfig.DEBUG) {
            Log.d(
                TAG,
                "addStrokeElement: dispatched AddOverlay(pageId=${targetPageId.raw}, " +
                    "elementId=${element.id.raw})"
            )
        }
    }

    /**
     * 지정 위치의 지우개 범위 내 [StrokeElement] 를 삭제합니다 (DOCUNOTE-51 알고리즘 보존).
     *
     * # 알고리즘 (v1 동작 보존)
     *
     * 1. **Bounding Box 빠른 필터링**: 지우개 영역과 교차하는 [StrokeElement] 사전 필터.
     * 2. **선분-원 정밀 검사**: 각 stroke 의 선분과 지우개 원 교차 확인.
     * 3. 교차하는 [StrokeElement] 삭제 (해당 [Page.overlays] 에서 제거).
     *
     * # v2 정합 — Page.overlays 직접 mutation
     *
     * 본 메서드는 EditorEngine 을 우회하여 Document 의 [Page.overlays] 를 직접 *조회* +
     * immutable copy 산출합니다 — 삭제용 [EditorCommand] 가 후속 issue 에서 도입되면
     * dispatch 위임으로 정합화. 본 Stage 의 v2 마이그레이션은 *조회 / 검증 알고리즘* 의
     * entity 정합만 보장하며, 삭제 mutation 은 [EditorViewModel.setDocument] 로 새 Document
     * 인스턴스를 산출하여 갱신합니다 (immutable copy-on-write 패턴).
     *
     * @param pageId 대상 [Page.id].
     * @param eraserCenterX 지우개 중심 X 좌표 (Page-local EMU).
     * @param eraserCenterY 지우개 중심 Y 좌표 (Page-local EMU).
     * @param eraserRadius 지우개 반경 (EMU).
     * @throws IllegalArgumentException eraserRadius 가 음수인 경우.
     */
    fun eraseStrokeElementsAt(
        pageId: PageId,
        eraserCenterX: Int,
        eraserCenterY: Int,
        eraserRadius: Int
    ) {
        require(eraserRadius >= 0) { "Eraser radius must be non-negative: $eraserRadius" }

        viewModelScope.launch {
            try {
                val document = editorViewModel.document.value
                val page = document.pages.firstOrNull { it.id == pageId }
                if (page == null) {
                    if (BuildConfig.DEBUG) {
                        Log.w(TAG, "Page not found: ${pageId.raw}")
                    }
                    return@launch
                }

                // 1. 지우개 범위 내 StrokeElement 찾기.
                val elementsToRemove = page.overlays
                    .filterIsInstance<StrokeElement>()
                    .filter { element ->
                        intersectsWithEraser(element, eraserCenterX, eraserCenterY, eraserRadius)
                    }

                if (elementsToRemove.isEmpty()) {
                    return@launch
                }

                // 2. 새 Document 산출 (immutable copy) — 해당 Page 의 overlays 에서 삭제.
                val toRemoveIds: Set<ElementId> = elementsToRemove.map { it.id }.toSet()
                val newPages = document.pages.map { p ->
                    if (p.id != pageId) {
                        p
                    } else {
                        val newOverlays = p.overlays.filter { overlay ->
                            overlay.id !in toRemoveIds
                        }
                        when (p) {
                            is PermanentPage -> PermanentPage(
                                id = p.id,
                                pageSettings = p.pageSettings,
                                overlays = newOverlays,
                                flow = p.flow,
                                ephemeralPageIds = p.ephemeralPageIds
                            )
                            // EphemeralPage 의 overlays 는 spec invariant I-EP1 로 항상 empty 이므로
                            // 본 분기는 도달 불가 (defensive: 원본 page 그대로 보존).
                            else -> p
                        }
                    }
                }
                // Document 는 immutable class (data class 가 아님) — 직접 생성자 호출.
                val newDocument = Document(
                    id = document.id,
                    pages = newPages,
                    metadata = document.metadata
                )

                // 3. EditorViewModel 의 Document 갱신 — cursor / selection 은 보존.
                editorViewModel.setDocument(
                    document = newDocument,
                    cursor = editorViewModel.cursor.value,
                    selection = editorViewModel.selection.value
                )

                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Erased ${elementsToRemove.size} stroke elements")
                    Log.d(TAG, "  - Page ID: ${pageId.raw}")
                    Log.d(
                        TAG,
                        "  - Eraser center: ($eraserCenterX, $eraserCenterY) EMU"
                    )
                    Log.d(TAG, "  - Eraser radius: $eraserRadius EMU")
                }
            } catch (e: Exception) {
                if (BuildConfig.DEBUG) {
                    Log.e(TAG, "Failed to erase stroke elements", e)
                }
            }
        }
    }

    // ==================== Private helpers ====================

    /**
     * Document 의 모든 [Page.overlays] 안 [StrokeElement] 를 수집합니다.
     */
    private fun collectAllStrokeElements(document: Document): List<StrokeElement> {
        val result = mutableListOf<StrokeElement>()
        for (page in document.pages) {
            for (overlay in page.overlays) {
                if (overlay is StrokeElement) {
                    result.add(overlay)
                }
            }
        }
        return result
    }

    /**
     * 누적된 point list 로부터 immutable [StrokeElement] 를 산출합니다.
     *
     * # bounds 산출 정책 (I-PE1 invariant 보장)
     *
     * 누적된 point 의 (x, y) min/max 로부터 [RectEMU] 를 산출하며, 단일 점 / 정지 stroke
     * 의 경우 [BOUNDS_EPSILON_EMU] 만큼의 padding 을 자동 적용합니다.
     */
    private fun buildStrokeElement(
        points: List<StrokePoint>,
        penType: PenType,
        color: Int,
        baseWidth: Float
    ): StrokeElement {
        val xs = points.map { it.x }
        val ys = points.map { it.y }
        val minX = xs.min()
        val maxX = xs.max()
        val minY = ys.min()
        val maxY = ys.max()

        val bounds = RectEMU(
            left = minX,
            top = minY,
            right = if (maxX > minX) maxX else minX + BOUNDS_EPSILON_EMU,
            bottom = if (maxY > minY) maxY else minY + BOUNDS_EPSILON_EMU
        )

        return StrokeElement(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = DEFAULT_Z_ORDER,
            penType = penType,
            color = color,
            baseWidth = baseWidth,
            points = points
        )
    }

    /**
     * [StrokeElement] 가 지우개 범위와 교차하는지 확인합니다 (2-단계 교차 감지).
     */
    private fun intersectsWithEraser(
        element: StrokeElement,
        centerX: Int,
        centerY: Int,
        radius: Int
    ): Boolean {
        // 1. Bounding Box 빠른 필터링.
        val bounds = element.bounds
        val eraserBounds = RectEMU(
            left = centerX - radius,
            top = centerY - radius,
            right = centerX + radius,
            bottom = centerY + radius
        )

        if (!bounds.intersects(eraserBounds)) {
            return false
        }

        // 2. 선분-원 정밀 검사.
        return strokeIntersectsCircle(element, centerX, centerY, radius)
    }

    /**
     * [StrokeElement] 가 지우개 원과 교차하는지 확인합니다.
     */
    private fun strokeIntersectsCircle(
        element: StrokeElement,
        centerX: Int,
        centerY: Int,
        radius: Int
    ): Boolean {
        val points = element.points
        if (points.size < 2) return false

        for (i in 0 until points.size - 1) {
            val p1 = points[i]
            val p2 = points[i + 1]

            if (segmentIntersectsCircle(
                    p1.x, p1.y,
                    p2.x, p2.y,
                    centerX, centerY,
                    radius
                )
            ) {
                return true
            }
        }

        return false
    }

    /**
     * 선분-원 교차 알고리즘 (DOCUNOTE-51 기존 알고리즘 보존).
     */
    private fun segmentIntersectsCircle(
        x1: Int, y1: Int,
        x2: Int, y2: Int,
        cx: Int, cy: Int,
        radius: Int
    ): Boolean {
        val dx = x2 - x1
        val dy = y2 - y1
        val fx = x1 - cx
        val fy = y1 - cy

        val a = dx.toLong() * dx + dy.toLong() * dy
        val b = 2 * (dx.toLong() * fx + dy.toLong() * fy)
        val c = fx.toLong() * fx + fy.toLong() * fy - radius.toLong() * radius

        val discriminant = b * b - 4 * a * c

        if (discriminant < 0) {
            return false
        }

        if (a == 0L) {
            return c <= 0
        }

        val sqrtDiscriminant = sqrt(discriminant.toFloat()).toLong()
        val t1 = (-b - sqrtDiscriminant) / (2 * a)
        val t2 = (-b + sqrtDiscriminant) / (2 * a)

        return (t1 in 0..1) || (t2 in 0..1) || (t1 < 0 && t2 > 1)
    }

    private companion object {
        const val TAG = "HandwritingViewModel"

        /**
         * 최소 유효 point 개수 — Catmull-Rom 보간이 의미를 가지는 최소치.
         */
        const val MIN_VALID_POINT_COUNT = 2

        /**
         * bounds padding (EMU) — I-PE1 invariant 보장을 위한 epsilon.
         */
        const val BOUNDS_EPSILON_EMU = 1

        /**
         * 신규 [StrokeElement] 의 default zOrder.
         */
        const val DEFAULT_Z_ORDER = 0
    }
}
