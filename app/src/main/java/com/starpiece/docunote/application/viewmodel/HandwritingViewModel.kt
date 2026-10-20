package com.starpiece.docunote.application.viewmodel

import androidx.lifecycle.ViewModel
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.document.body.StrokePointSource
import com.starpiece.docunote.domain.document.body.StrokePoints
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.NewStroke
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.handwriting.brush.StrokeInkExtent
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.sqrt

/**
 * 진행 중 stroke 상태 — owner 귀속(그린 밴드)과 점 목록의 원자 결합 payload.
 *
 * [ownerPageId] 는 [HandwritingViewModel.startLiveStroke] 시점의 first-hit band(펜이 닿은 page)로
 * 1회 각인되며, 진행 중 프리뷰([com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer])
 * 의 owner 페이지 원점 해석과 종료 커밋([HandwritingViewModel.endLiveStroke] 의
 * [EditorCommand.AddOverlay] target)이 모두 이 단일 값을 소비한다(owner=band 각인 SSoT).
 *
 * @property ownerPageId stroke 를 그리기 시작한 owner page(그린 밴드).
 * @property points page-local EMU 좌표 + 필압 정보가 담긴 누적 [StrokePoint] list. 전부
 *   [ownerPageId] 기준 연속 사상이다 — 호출자([com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer])
 *   가 owner band 를 벗어난 프레임도 무clamp 로 그대로 넘긴다(페이지 밖·음수 좌표 허용). 첫 점은
 *   페이지 사각형 안(시작 게이트)이고, 표시는 committed·프리뷰 모두 owner page 사각형으로 잘린다.
 *   값은 [LiveStrokePoints] 다 — 점을 덧붙여도 이미 내보낸 목록은 바뀌지 않는다.
 */
data class LiveStrokeState(
    val ownerPageId: PageId,
    val points: List<StrokePoint>
)

/**
 * ERASER drag 진행 중 시각 커서 — owner 귀속과 **실제 히트 반경(EMU)** 을 원자 결합해 운반한다.
 *
 * [radiusEmu] 는 [HandwritingViewModel.eraseStrokeElementsAt] 에 그대로 전달되는 바로 그 값이다 —
 * 시각 원과 실제 지워지는 범위가 산식 공유가 아니라 **동일 값 소비**로 일치하도록 보장한다(SSoT,
 * 산식 이중화 0). 이 값은 지우개 원 자체의 반경이다 — 지우기는 이 원이 획의 보이는 잉크에 닿는지를 보며, 획
 * 잉크 반폭만큼의 여유는 판정이 획마다 안에서 더한다. [ownerPageId] 는 ERASER drag 를 시작한 first-hit band 로 고정되며, drag 가 그
 * band 를 벗어난 프레임에서는 이 상태가 갱신되지 않고 [HandwritingViewModel.clearEraserCursor]
 * 로 숨겨진다 (owner page-local 절대 EMU 계약 준수 — 다른 page 의 page-local 좌표를 이 owner 의
 * 원점 위에 얹어 그리면 커서가 이전 page 상단으로 튄다).
 *
 * @property ownerPageId ERASER drag 를 시작한 owner page(그린 밴드).
 * @property center 지우개 중심(owner page-local EMU).
 * @property radiusEmu 실제 히트 반경(EMU) — 시각 원의 반경으로도 그대로 소비된다.
 */
data class EraserCursorState(
    val ownerPageId: PageId,
    val center: PointEMU,
    val radiusEmu: Long
)

/**
 * 손글씨 입력 및 지우개 ViewModel — Page-First Domain Model.
 *
 * # 책임
 *
 * - 손글씨 [StrokeElement] 산출 + [EditorViewModel] 위임 (Page.overlays 추가는
 *   [EditorCommand.AddOverlay] dispatch 로 통합 — 격상 atomic transaction 트리거 가능).
 * - 진행 중 stroke 의 owner page(그린 밴드) + point 원자 결합 상태 누적 ([liveStroke],
 *   [LiveStrokeState]) — `StateFlow<LiveStrokeState?>` 기반 immutable 누적.
 * - 지우개 처리 (선분-원 교차 감지) — Page.overlays 안 [StrokeElement] 삭제.
 *
 * # 도메인 모델
 *
 * - [StrokeElement] (PageElement sealed 자식 1/3) 를 산출하여 [Page.overlays] 에 추가.
 * - [EditorViewModel] 만 의존 (단일 dispatch 진입점).
 * - [EditorCommand.AddOverlay] dispatch (atomic transaction 트리거 가능 — EphemeralPage →
 *   PermanentPage 시 PageId 승계 I-FP3).
 * - 지우개: page-level [Page.overlays] 안 [StrokeElement] 직접 삭제.
 *
 * # StrokeSerializerUtil 폐기
 *
 * 본 ViewModel 은 직렬화 utility 를 직접 호출하지 않습니다 — 모든 .dnote 직렬화는
 * [com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer] 의 overlay 직렬화기가 처리합니다
 * (획은 원본 저장소에서 점을 찾아 `"stroke"` 갈래로 쓴다).
 *
 * # Compose live preview
 *
 * 사용자 펜 입력 중 [liveStroke] 에 owner page(그린 밴드)와 point list 가 [LiveStrokeState] 로
 * 원자 결합되어 누적됩니다. owner 는 [startLiveStroke] 시점의 first-hit band 로 1회 각인되며,
 * 진행 중 프리뷰([com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer])
 * 의 owner 페이지 원점 해석과 종료 커밋([endLiveStroke] 의 [EditorCommand.AddOverlay] target)이
 * 모두 이 단일 상태를 소비합니다(owner=band 각인 SSoT). endStroke 시점에 누적된 point list 가
 * 즉시 새 [StrokeElement] 로 packing 되어 [EditorCommand.AddOverlay] 로 dispatch 되며,
 * [liveStroke] 는 `null` 로 reset 됩니다 — Builder 패턴 회피 + Compose State 친화적 흐름.
 *
 * # 지우개 알고리즘 보존
 *
 * 2-단계 교차 감지 (Bounding Box 빠른 필터 + 선분-원 정밀 검사).
 * 좌표는 모두 Page-local EMU. 대상은 Page.overlays 안 [StrokeElement].
 *
 * @property editorViewModel [EditorCommand] dispatch + [Document] / [Cursor] 상태 SSoT.
 * @property logger 획 · 지우개 진행과 실패를 남기는 로깅 포트.
 *
 * @see StrokeElement
 * @see EditorCommand.AddOverlay
 * @see EditorViewModel
 */
class HandwritingViewModel(
    private val editorViewModel: EditorViewModel,
    private val logger: Logger = NoOpLogger,
) : ViewModel() {

    /**
     * 진행 중 stroke 상태 (`StateFlow<`[LiveStrokeState]`?>`).
     *
     * 사용자 펜 입력 중 [LiveStrokeState] 로 owner page 와 point list 가 원자 결합되어
     * 누적됩니다 — `null` 은 진행 중 stroke 없음을 뜻합니다. UI
     * ([com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer]) 가
     * collectAsStateWithLifecycle() 로 구독하여 live preview 를 매 프레임 리렌더링합니다.
     *
     * endStroke 시점에 [LiveStrokeState.points] 가 새 [StrokeElement] 로 packing 되어
     * [EditorCommand.AddOverlay] dispatch 후 상태가 즉시 `null` 로 reset 됩니다 (Builder 패턴 회피).
     */
    private val _liveStroke = MutableStateFlow<LiveStrokeState?>(null)
    val liveStroke: StateFlow<LiveStrokeState?> = _liveStroke.asStateFlow()

    /**
     * ERASER drag 진행 중 시각 커서 (`StateFlow<`[EraserCursorState]`?>`).
     *
     * [liveStroke] 와 수명이 독립이다 — ERASER 는 stroke 상태를 쓰지 않는 별도 조작이므로 두
     * 상태가 병행한다. `null` 은 진행 중 ERASER drag 없음(또는 drag 가 owner band 를 이탈한
     * 프레임)을 뜻한다. UI
     * ([com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer]) 가
     * collectAsStateWithLifecycle() 로 구독하여 커서를 매 프레임 리렌더링한다.
     */
    private val _eraserCursor = MutableStateFlow<EraserCursorState?>(null)
    val eraserCursor: StateFlow<EraserCursorState?> = _eraserCursor.asStateFlow()

    private val _strokeReleases = MutableStateFlow(0L)
    /**
     * 획 **놓음** 횟수 — 진행 중 획이 확정([endLiveStroke] — 점이 모자라 폐기돼도 포함)되거나 취소([cancelLiveStroke])될 때마다
     * 1 늘어난다. 진행 중 획이 없으면 늘지 않는다. 판정이 그리기가 아니라고 정해 거둔 획([withdrawLiveStroke])은 늘리지 않는다.
     *
     * Editor 화면이 이 값의 증가를 관찰해 IME 세션을 끈다(펜 스트로크 놓음). [liveStroke] 의 non-null → null 전이는 놓음과
     * 거둠을 가르지 못하고, 한 프레임 안에 시작 · 확정된 획의 전이를 composition 이 보지 못할 수 있어 이 횟수를 따로 둔다.
     */
    val strokeReleases: StateFlow<Long> = _strokeReleases.asStateFlow()

    private val _eraserReleases = MutableStateFlow(0L)
    /**
     * 지우개 커서 **소멸** 횟수 — 보이던 커서가 [clearEraserCursor] 로 사라질 때마다(손 뗌 · 취소 · owner band 이탈 프레임) 1
     * 늘어난다. 커서가 없으면 늘지 않는다. 판정이 지우기가 아니라고 정해 거둔 커서([withdrawEraserCursor])는 늘리지 않는다.
     *
     * Editor 화면이 이 값의 증가를 관찰해 IME 세션을 끈다(지우개 커서 소멸).
     */
    val eraserReleases: StateFlow<Long> = _eraserReleases.asStateFlow()

    /**
     * 진행 중 stroke 시작 — UI 펜 입력 (touch down) 진입점.
     *
     * @param ownerPageId stroke 를 그리기 시작한 owner page(그린 밴드) — first-hit band 를
     *   [LiveStrokeState.ownerPageId] 로 1회 각인한다(owner=band 각인). [endLiveStroke] 는 이
     *   각인값만을 dispatch target 으로 소비한다.
     * @param point page-local EMU 좌표 + 필압 정보가 담긴 [StrokePoint].
     */
    fun startLiveStroke(ownerPageId: PageId, point: StrokePoint) {
        _liveStroke.value = LiveStrokeState(ownerPageId = ownerPageId, points = LiveStrokePoints.of(point))

        if (BuildConfig.DEBUG) {
            logger.debug(
                TAG,
                "startLiveStroke at (${point.x}, ${point.y}) pressure=${point.pressure}, " +
                    "owner=${ownerPageId.raw}"
            )
        }
    }

    /**
     * 진행 중 stroke 점 추가 — UI 펜 입력 (touch move) 진입점.
     *
     * 새 [LiveStrokeState] 를 내보내되(owner 는 보존) 점 목록은 [LiveStrokePoints] 로 덧붙인다 — 목록 전체를
     * 복사하지 않고, 이미 내보낸 목록은 바뀌지 않는다. 상태가 `null`(진행 중 stroke 없음)이면 no-op —
     * [startLiveStroke] 없는 point 축적을 구조적으로 불가능화한다.
     *
     * @param point 추가할 [StrokePoint].
     */
    fun continueLiveStroke(point: StrokePoint) {
        // 점 목록의 생산자는 이 클래스뿐(startLiveStroke · continueLiveStroke)이라 언제나 LiveStrokePoints 다.
        _liveStroke.value = _liveStroke.value?.let { it.copy(points = (it.points as LiveStrokePoints) + point) }
    }

    /**
     * 진행 중 stroke 종료 — [StrokeElement] 산출 + [EditorCommand.AddOverlay] dispatch.
     *
     * # live preview 종료
     *
     * 누적된 [_liveStroke] 의 [LiveStrokeState.points] 로 [StrokeElement] 와 그 원본을 산출해 원본을 현재 문서의 본문
     * 저장소에 고정한 뒤([EditorViewModel.bodyPinning]), [EditorCommand.AddOverlay] 를 [LiveStrokeState.ownerPageId](그리기 시작 시점 각인값) target
     * 으로 [editorViewModel.dispatch] 위임합니다. EphemeralPage 가 대상이면 LayoutEngine 의
     * 격상 atomic transaction (I-FP3 PageId 승계) 이 자동 트리거됩니다. dispatch 직후 [_liveStroke]
     * 가 `null` 로 reset 됩니다. 호출자가 별도 pageId 를 전달하지 않으므로 각인된 상태와 어긋나는
     * 제3의 owner 표면이 타입 수준에서 성립하지 않습니다.
     *
     * 진행 중 stroke 가 있었으면 최소 point 수 미만으로 폐기돼도 [strokeReleases] 를 1 늘린다(손을 뗀 획이다).
     *
     * @param penType 펜 종류 (StrokeElement.penType 으로 사용).
     * @param color 펜 색상 (ARGB Int).
     * @param baseWidth 펜 기본 굵기 (Points 단위).
     * @return 산출된 [StrokeElement] (caller 가 logging / 추가 후처리에 사용 가능).
     *         진행 중 stroke 가 없거나 최소 point 수 (2) 미만이면 null 반환 + dispatch 안 함.
     */
    fun endLiveStroke(
        penType: PenType,
        color: Int,
        baseWidth: Float
    ): StrokeElement? {
        val state = _liveStroke.value ?: return null
        val points = state.points
        if (points.size < MIN_VALID_POINT_COUNT) {
            // 무효 stroke (탭 / 매우 짧은 stroke) — 폐기. 손을 뗀 획이므로 놓음으로 센다.
            _liveStroke.value = null
            _strokeReleases.value += 1
            if (BuildConfig.DEBUG) {
                logger.debug(TAG, "endLiveStroke: discarded (point count=${points.size})")
            }
            return null
        }

        // 원본에는 정확한 크기의 새 목록을 넣는다 — 진행 중 목록의 저장소(여분 용량)를 원본이 쥐지 않게.
        val created = buildStrokeElement((points as LiveStrokePoints).toCommittedList(), penType, color, baseWidth)
        val element = created.element
        // 원본을 문서에 넣기 전에 고정한다 — 문서 값이 키를 쥐는 순간부터 원본을 찾을 수 있어야 한다.
        editorViewModel.bodyPinning.pin(element.body, created.body)
        editorViewModel.dispatch(
            EditorCommand.AddOverlay(EditorCommand.AddOverlay.Target.Page(state.ownerPageId), element)
        )

        // Reset live preview state.
        _liveStroke.value = null
        _strokeReleases.value += 1

        if (BuildConfig.DEBUG) {
            logger.debug(
                TAG,
                "endLiveStroke: dispatched AddOverlay(target=page(${state.ownerPageId.raw}), " +
                    "elementId=${element.id.raw}, points=${created.body.points.size})"
            )
        }
        return element
    }

    /**
     * 진행 중 stroke 취소 — UI 펜 입력 (touch cancel) 진입점. 진행 중 획이 있었으면 [strokeReleases] 를 1 늘린다.
     */
    fun cancelLiveStroke() {
        if (_liveStroke.value != null) {
            _strokeReleases.value += 1
        }
        _liveStroke.value = null
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "cancelLiveStroke")
        }
    }

    /**
     * 진행 중 stroke 거둠 — 손가락 펜 켬의 손가락 판정이 tap · long-press 로 나 그리던 점을 지울 때의 진입점.
     *
     * 문서에 아무것도 더하지 않고 [liveStroke] 만 비운다. 그리기가 아니었으므로 놓음이 아니다 — [strokeReleases] 를 늘리지
     * 않아 IME 세션을 끄지 않는다(같은 gesture 의 tap · long-press 가 세션을 켠다).
     */
    fun withdrawLiveStroke() {
        _liveStroke.value = null
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "withdrawLiveStroke")
        }
    }

    /**
     * ERASER 시각 커서 갱신 — UI ERASER drag (first frame / drag frame) 진입점.
     *
     * caller([EditorInputLayer])는 같은 입력 프레임의 [eraseStrokeElementsAt] 과 **같은 인자**로 본 메서드를
     * 호출해 시각 커서가 실제 지우기 호출과 좌표·페이지·반경까지 완전 동치가 되도록 한다(SSoT —
     * [EraserCursorState] KDoc 참조). 손가락 지우개(손가락 펜 켬)는 판정(잉크 · 점 · tap · long-press)이 나기 전까지 지우기를
     * 미루므로 그동안은 커서가 지우기보다 먼저 불리고, 지우기는 판정이 잉크 · 점으로 날 때 같은 인자로 재생된다(tap · long-press 면
     * 버리고 커서를 [withdrawEraserCursor] 로 거둔다). drag 가 owner band 를 벗어난 프레임(다른 page 를 hit)에서는
     * caller 가 본 메서드 대신 [clearEraserCursor] 를 호출한다.
     *
     * @param ownerPageId ERASER drag 를 시작한 owner page(그린 밴드) — drag 내내 고정값.
     * @param center 지우개 중심(owner page-local EMU).
     * @param radiusEmu 실제 히트 반경(EMU) — [eraseStrokeElementsAt] 에 전달되는 바로 그 값.
     */
    fun updateEraserCursor(ownerPageId: PageId, center: PointEMU, radiusEmu: Long) {
        _eraserCursor.value = EraserCursorState(ownerPageId = ownerPageId, center = center, radiusEmu = radiusEmu)
    }

    /**
     * ERASER 시각 커서 숨김 — UI ERASER drag 종료(touch up) / 2-finger 진입 / owner band 이탈
     * 프레임 진입점.
     *
     * band 이탈 프레임에서 직전 유효 위치를 보존하지 않고 즉시 숨기는 이유: 정지한 잔상이 "실제
     * 지워지는 대상이 있는 위치" 라는 커서의 시각=히트 정합 주장을 오히려 훼손하기 때문이다.
     *
     * 보이던 커서를 숨겼으면 [eraserReleases] 를 1 늘린다 — 커서가 없을 때의 호출은 소멸이 아니다.
     */
    fun clearEraserCursor() {
        // 상태 전이 시에만 로그 · 소멸 횟수 — 이미 null 인 상태에서의 중복 호출(이탈 프레임 연속·finally
        //   defensive 호출 등)은 소멸이 아니다. 대입은 무조건 유지한다.
        if (_eraserCursor.value != null) {
            _eraserReleases.value += 1
            if (BuildConfig.DEBUG) {
                logger.debug(TAG, "clearEraserCursor")
            }
        }
        _eraserCursor.value = null
    }

    /**
     * ERASER 시각 커서 거둠 — 손가락 펜 켬의 손가락 지우개 판정이 tap · long-press 로 나 커서를 내릴 때의 진입점.
     *
     * 지우기가 아니었으므로 소멸이 아니다 — [eraserReleases] 를 늘리지 않아 IME 세션을 끄지 않는다.
     */
    fun withdrawEraserCursor() {
        _eraserCursor.value = null
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "withdrawEraserCursor")
        }
    }

    /**
     * 지정 위치의 지우개 범위 내 [StrokeElement] 를 삭제합니다.
     *
     * # 알고리즘
     *
     * 지우개 원이 획의 **보이는 잉크**에 닿으면 그 획을 지운다 — 중심선이 아니라 잉크 가장자리가 기준이다.
     * 잉크 반폭은 렌더와 같은 굵기 산식에서 온다([StrokeInkExtent]).
     *
     * 1. **Bounding Box 빠른 필터링**: 지우개 영역을 그 획의 잉크 반폭 상한만큼 넓혀 [StrokeElement] 를 사전 필터.
     * 2. **선분-원 정밀 검사**: 각 선분마다 판정 반경 = 지우개 반경 + 그 선분 양끝 잉크 반폭 중 큰 값으로 교차 확인.
     * 3. 교차하는 [StrokeElement] 삭제 (해당 [Page.overlays] 에서 제거).
     *
     * [eraserRadius] 는 지우개 원 자체의 반경이다(시각 커서가 그리는 원과 같은 값). 잉크 반폭 여유는 획마다
     * 이 함수 안에서 더하므로 호출자는 지우개 반경만 넘긴다.
     *
     * # RemoveOverlay dispatch 와 Undo 단위
     *
     * 본 메서드는 [EditorViewModel.setDocument] 를 직접 부르지 않고, 교차한 각 [StrokeElement] 에 대해
     * [EditorCommand.RemoveOverlay] 를 dispatch 합니다 — 지운 획은 화면에서 바로 사라집니다. Undo 기록은 지우개 group 이
     * 한 번의 문지르기를 1 단위로 합칩니다(ADR-0297): 교차가 있을 때만 첫 dispatch 직전 [EditorViewModel.beginEraseGroup]
     * 으로 group 을 열고(이미 열려 있으면 그대로), 문지르기 끝에 입력 어댑터가 [endErasing] 으로 확정합니다. 교차가 없으면
     * group 을 열지 않아 Undo 이력에 흔적이 남지 않습니다. 모든 mutation 은 EditorEngine 의 4-step atomic transaction 을
     * 거치며 Undo / Redo / autoSave / version 통합이 자동 보장됩니다 (Editor spec §5.4 dispatch 정책).
     *
     * 본문은 코루틴 없이 호출 스레드(메인)에서 바로 실행된다 — 열기 · 지우기 명령 · 끝 확정이 호출 순서대로 일어난다.
     *
     * @param pageId 대상 [Page.id].
     * @param eraserCenterX 지우개 중심 X 좌표 (Page-local EMU).
     * @param eraserCenterY 지우개 중심 Y 좌표 (Page-local EMU).
     * @param eraserRadius 지우개 반경 (EMU).
     * @throws IllegalArgumentException eraserRadius 가 음수인 경우.
     */
    fun eraseStrokeElementsAt(
        pageId: PageId,
        eraserCenterX: Long,
        eraserCenterY: Long,
        eraserRadius: Long
    ) {
        require(eraserRadius >= 0) { "Eraser radius must be non-negative: $eraserRadius" }

        try {
            val document = editorViewModel.document.value
            val page = document.pages.firstOrNull { it.id == pageId }
            if (page == null) {
                logger.warning(TAG, "Page not found: ${pageId.raw}")
                return
            }

            // 1. 지우개 범위 내 StrokeElement 찾기.
            val elementsToRemove = page.overlays
                .filterIsInstance<StrokeElement>()
                .filter { element ->
                    intersectsWithEraser(element, eraserCenterX, eraserCenterY, eraserRadius)
                }

            if (elementsToRemove.isEmpty()) {
                return
            }

            // 2. 이 문지르기의 첫 지움이면 지우개 Undo group 을 연다 — 이미 열려 있으면 그대로(ADR-0297).
            editorViewModel.beginEraseGroup()

            // 3. 각 element 별 RemoveOverlay dispatch — 화면에서 바로 사라지고, Undo 기록은 group 이 문지르기 1 단위로 합친다.
            for (element in elementsToRemove) {
                editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, element.id))
            }

            if (BuildConfig.DEBUG) {
                logger.debug(TAG, "Erased ${elementsToRemove.size} stroke elements")
                logger.debug(TAG, "  - Page ID: ${pageId.raw}")
                logger.debug(
                    TAG,
                    "  - Eraser center: ($eraserCenterX, $eraserCenterY) EMU"
                )
                logger.debug(TAG, "  - Eraser radius: $eraserRadius EMU")
            }
        } catch (e: Exception) {
            logger.error(TAG, "Failed to erase stroke elements", e)
        }
    }

    /**
     * 지우개 문지르기 끝 — 이 문지르기에서 지운 획이 있었으면 그 전체를 Undo 1 단위로 확정한다(ADR-0297).
     *
     * 입력 어댑터가 지우개 경로가 끝나는 모든 경로(손 뗌 · 시스템 터치 취소 · 두 번째 손가락 양보 · 손가락 펜 tap ·
     * long-press · 입력 코루틴 취소)에서 한 번 부른다. 취소로 끝나도 지운 획은 되살리지 않고 한 단위로 남긴다. 지운 획이
     * 없으면 아무것도 하지 않는다.
     */
    fun endErasing() {
        editorViewModel.commitEraseGroup()
    }

    // ==================== Private helpers ====================

    /**
     * 누적된 point list 로부터 새 획(element 와 그 원본)을 산출합니다.
     *
     * [StrokeElement.Companion.create] factory 에 위임 (SSoT).
     */
    private fun buildStrokeElement(
        points: List<StrokePoint>,
        penType: PenType,
        color: Int,
        baseWidth: Float
    ): NewStroke = StrokeElement.create(points, penType, color, baseWidth)

    /**
     * [StrokeElement] 의 보이는 잉크가 지우개 원과 닿는지 확인합니다 (2-단계 교차 감지).
     *
     * `bounds` 는 점 좌표의 범위라 잉크 두께가 없다 — 사전 필터는 지우개 쪽을 잉크 반폭 상한만큼 넓혀 맞춘다.
     */
    private fun intersectsWithEraser(
        element: StrokeElement,
        centerX: Long,
        centerY: Long,
        radius: Long
    ): Boolean {
        // 1. Bounding Box 빠른 필터링 — 지우개 반경 + 잉크 반폭 상한.
        val bounds = element.bounds
        val reach = radius + StrokeInkExtent.maxHalfWidthEmu(element.penType, element.baseWidth)
        val eraserBounds = RectEMU(
            left = centerX - reach,
            top = centerY - reach,
            right = centerX + reach,
            bottom = centerY + reach
        )

        if (!bounds.intersects(eraserBounds)) {
            return false
        }

        // 2. 선분-원 정밀 검사.
        return strokeIntersectsCircle(element, centerX, centerY, radius)
    }

    /**
     * [StrokeElement] 의 선분 중 하나라도 보이는 잉크가 지우개 원과 닿는지 확인합니다.
     *
     * 선분마다 판정 반경 = [radius] + 양끝 점 잉크 반폭 중 큰 값. 굵기가 점마다 다른 압력 펜 획에서 선분 안쪽
     * 반폭은 양끝 사이 값이므로 큰 쪽을 쓰면 잉크보다 넓게 잡는 쪽이다.
     *
     * 점은 원본이 메모리에 있으면 원본, 없으면 그 획의 LOD 다([strokePointsOf]).
     */
    private fun strokeIntersectsCircle(
        element: StrokeElement,
        centerX: Long,
        centerY: Long,
        radius: Long
    ): Boolean {
        val points = strokePointsOf(element)
        if (points.size < 2) return false

        for (i in 0 until points.size - 1) {
            val inkHalfWidth = maxOf(
                StrokeInkExtent.halfWidthEmu(element.penType, element.baseWidth, points.pressure(i)),
                StrokeInkExtent.halfWidthEmu(element.penType, element.baseWidth, points.pressure(i + 1))
            )

            if (segmentIntersectsCircle(
                    points.xEmu(i), points.yEmu(i),
                    points.xEmu(i + 1), points.yEmu(i + 1),
                    centerX, centerY,
                    radius + inkHalfWidth
                )
            ) {
                return true
            }
        }

        return false
    }

    /**
     * [element] 의 점 열(page-local 절대 EMU) — 원본이 메모리에 있으면 원본, 없으면 LOD.
     */
    private fun strokePointsOf(element: StrokeElement): StrokePointSource =
        editorViewModel.bodies.peek(element.body)?.let { StrokePoints.of(it, element.origin) }
            ?: StrokePoints.of(element.lod, element.origin)

    /**
     * 선분-원 교차 알고리즘.
     *
     * # 산술 path (Double widening)
     *
     * EMU 좌표 영역 안 `dx, dy ≤ ~10^7` (A4 width = 7,560,000 EMU). 따라서
     * `b = 2 * (dx * fx + dy * fy) ≤ ~10^14`, `b * b ≤ ~10^28` 영역 — Long
     * `MAX_VALUE = 9.2 × 10^18` 초과 — Long * Long overflow 위험 영역.
     *
     * 본 알고리즘은 sqrt 단계 안 Float / Double widening 이 본래 필수이므로,
     * 산술 영역 자체를 Double 로 격상하여 overflow 안전성과 정밀도를 동시 확보합니다.
     * 기존 `sqrt(discriminant.toFloat())` 의 Float precision (~7 digits) 보다
     * Double precision (~15 digits) 안 정확 산술 보존.
     *
     * 수학적 동치 보존 — discriminant / sqrt / t1 / t2 / range 비교 path 동일.
     */
    private fun segmentIntersectsCircle(
        x1: Long, y1: Long,
        x2: Long, y2: Long,
        cx: Long, cy: Long,
        radius: Long
    ): Boolean {
        val dx = (x2 - x1).toDouble()
        val dy = (y2 - y1).toDouble()
        val fx = (x1 - cx).toDouble()
        val fy = (y1 - cy).toDouble()
        val r = radius.toDouble()

        val a = dx * dx + dy * dy
        val b = 2.0 * (dx * fx + dy * fy)
        val c = fx * fx + fy * fy - r * r

        val discriminant = b * b - 4.0 * a * c

        if (discriminant < 0.0) {
            return false
        }

        if (a == 0.0) {
            return c <= 0.0
        }

        val sqrtDiscriminant = sqrt(discriminant)
        val t1 = (-b - sqrtDiscriminant) / (2.0 * a)
        val t2 = (-b + sqrtDiscriminant) / (2.0 * a)

        return (t1 in 0.0..1.0) || (t2 in 0.0..1.0) || (t1 < 0.0 && t2 > 1.0)
    }

    private companion object {
        const val TAG = "HandwritingViewModel"

        /**
         * 최소 유효 point 개수 — Catmull-Rom 보간이 의미를 가지는 최소치.
         */
        const val MIN_VALID_POINT_COUNT = 2
    }
}
