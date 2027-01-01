package com.starpiece.typen.application.viewmodel.element

import com.starpiece.typen.document.Emu
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.document.OverlayReorder
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.Vec2
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.ElementPagePlacement
import com.starpiece.typen.document.PageSides
import com.starpiece.typen.document.WallSlide
import com.starpiece.typen.document.CropRotationDrag
import com.starpiece.typen.document.ImageCropGeometry
import com.starpiece.typen.document.HandlePosition
import com.starpiece.typen.domain.editor.EditorCommand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlin.reflect.KClass
import com.starpiece.typen.document.ImageCrop
import com.starpiece.typen.document.ElementTransform

/**
 * element(Image/Shape) 공통 조작 SSoT — 선택 상태 + 조작 라이프사이클 + dispatch 환류.
 *
 * 제네릭 [E] 로 타입을 고정하여 두 ViewModel 이 각자 인스턴스를 보유합니다(타입 고정
 * renderer / StateFlow 정합 — ShapeRenderer 는 ShapeElement, ImageRenderer 는 ImageElement).
 * 공통화되는 것은 *코드(구현)* 이지 *인스턴스* 가 아닙니다.
 *
 * # 책임 (SRP)
 *
 * - **선택 상태**: [selectedId] / [selectedElement] (핸들 SSoT) 보유.
 * - **조작 라이프사이클**: [beginTransform] (grab 스냅샷) → [move] / [resize] / [rotate]
 *   (ephemeral 미리보기, dispatch 0) → [finishTransform] (same-page ReplaceOverlay / cross-page
 *   RelocateOverlay 단일 dispatch) / [cancelTransform] (원복, dispatch 0).
 * - **dispatch 환류**: [finishTransform] / [delete] / [reorder] 가 [EditorViewModel.dispatch] 로
 *   [EditorCommand.ReplaceOverlay] / [EditorCommand.RelocateOverlay] / [EditorCommand.RemoveOverlay] /
 *   [EditorCommand.ReorderOverlay] 를 발행. owner pageId 는 [Document.findOwnerPageId] 로 식별.
 * - **순서 조정 활성 집합**: [enabledReorders] — 선택·조작 mode·document 를 결합해 겹침 층 순서
 *   4연산의 활성 여부를 낸다(판정 자체는 [Document.enabledReorders] 위임).
 * - **선택 핸들 document 재정합**: document StateFlow emit 시 [selectedElement] 를 되돌려진 진실로
 *   재동기화(mode-게이트 reconcile-on-emit) — Undo/Redo 로 document 가 되돌아갈 때 핸들 stale 방지.
 *   관찰자는 클래스 말미 `init` 블록에 정의됩니다.
 * - **context menu 신호**: [contextMenuRequest] StateFlow 로 longpress 신호 출력.
 *
 * # element 산출 산술은 controller 책임 아님
 *
 * [PageElement] 는 `transform` 속성을 갖지 않고 자식 구체 타입은 auto `copy()` 가 없으므로,
 * move / resize / rotate 의 element 재구성은 전량 [rebuilder] 전략에 위임합니다(controller 의
 * 직접 책임 = delta 흐름 제어 · ephemeral StateFlow 갱신 · dispatch 환류 · 라이프사이클).
 *
 * # hit 판정은 controller 책임 아님
 *
 * per-type narrowing hit test 표면을 보유하지 않습니다 — hit 단일 권위는 [ElementControllerSet]
 * 의 단일 `hitTestOverlay` 호출 + type-dispatch 입니다(합성 순서 정합). controller 는
 * [ElementControllerSet] 이 type-dispatch 후 호출하는 [select] 진입점만 노출합니다.
 *
 * # 조작 중 재정합 보류
 *
 * 변환 활성([ElementTransformMode.isTransforming] — CROPPING 포함, 아래 관찰자가 이 술어를
 * 읽습니다) 중에는 document 재정합 관찰자가 skip 하고 직전 ephemeral([selectedElement] 의
 * value) 을 base 로 산출합니다 — 조작 중에 도착한 다른 문서 변경이 미커밋 ephemeral 을 덮지
 * 않게 하려는 것입니다(live preview 무간섭). [finishTransform] 가 변환 발생 시 단일 dispatch
 * 하며, owner 미식별(engine NoOp) 시에는 document 가 무변동이므로 ephemeral 을 grab
 * 스냅샷으로 원복하여 핸들 SSoT 를 desync 시키지 않습니다. IDLE/SELECTED 에서는 관찰자가
 * document 를 권위 source 로 삼아 핸들을 재정합합니다(위 책임 목록 참조).
 *
 * @property editorViewModel dispatch + document StateFlow SSoT.
 * @property rebuilder element-고유 변환 산술 전략 (Shape = geometry / Image = scale).
 * @property elementType [findElement] 조회 시 [Document] 의 element 를 자기 타입으로 narrowing
 *           하기 위한 [KClass].
 * @property placement 도형 · 이미지의 페이지 안 배치 · 벽 규칙 산식.
 * @property cropGeometry 이미지 자르기 산식.
 * @param scope StateFlow `stateIn` 용 [CoroutineScope] (ViewModel 의 `viewModelScope` 전달).
 */
class ElementTransformController<E : PageElement>(
    private val editorViewModel: EditorViewModel,
    private val rebuilder: ElementRebuilder<E>,
    private val elementType: KClass<E>,
    private val placement: ElementPagePlacement,
    private val cropGeometry: ImageCropGeometry,
    scope: CoroutineScope
) {

    // ==================== 상태 4축 (소유권 controller) ====================

    private val _selectedId = MutableStateFlow<ElementId?>(null)
    /** 선택된 element 의 [ElementId] (없으면 null). */
    val selectedId: StateFlow<ElementId?> = _selectedId.asStateFlow()

    private val _selectedElement = MutableStateFlow<E?>(null)
    /**
     * 핸들 SSoT — 변환 활성(MOVING/RESIZING/ROTATING) 중에는 ephemeral 미리보기 override 채널이며,
     * IDLE/SELECTED 에서는 [editorViewModel] 의 document StateFlow emit 시 [selectedId] 기준으로
     * 재정합됩니다(Undo/Redo 로 document 가 되돌아갈 때 핸들 stale 방지). element 가 document 에서
     * 사라지면 선택을 해제합니다. 재정합 관찰자는 클래스 말미 `init` 블록에 정의됩니다.
     */
    val selectedElement: StateFlow<E?> = _selectedElement.asStateFlow()

    private val _mode = MutableStateFlow(ElementTransformMode.IDLE)
    /** 공통 조작 상태 머신 (IDLE / SELECTED / MOVING / RESIZING / ROTATING / CROPPING). */
    val mode: StateFlow<ElementTransformMode> = _mode.asStateFlow()

    /**
     * 선택 element 가 겹침 층 안에서 지금 받을 수 있는 [OverlayReorder] 집합 — INSERT 탭 순서
     * 섹션 · 컨텍스트 메뉴 순서 4항목의 활성 판정 SSoT.
     *
     * 선택 없음 → `null`(섹션 자체가 노출되지 않는다). [mode] 가 미커밋 ephemeral 을 유통
     * 중([ElementTransformMode.isTransforming] — MOVING/RESIZING/ROTATING/CROPPING 세션
     * 전체) → 빈 집합(조작 중에는 순서 조정을 비활성으로 둔다). 그 밖에는 겹침 층 안 이웃
     * 유무를 [Document.enabledReorders] 에 위임한다. [_selectedId]·[_mode]·
     * [editorViewModel] 의 document 를 모두 읽으므로 선언 위치는 그 뒤여야 한다(Eagerly
     * 초기값 산출이 미초기화 프로퍼티에 접근하지 않도록).
     */
    val enabledReorders: StateFlow<Set<OverlayReorder>?> = combine(
        editorViewModel.document,
        _selectedId,
        _mode
    ) { document, selectedId, mode ->
        computeEnabledReorders(document, selectedId, mode)
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = computeEnabledReorders(
            document = editorViewModel.document.value,
            selectedId = _selectedId.value,
            mode = _mode.value
        )
    )

    // ==================== ephemeral owner (cross-page 재귀속 SSoT) ====================

    private val _ephemeralOwnerPageId = MutableStateFlow<PageId?>(null)
    /**
     * 조작 중 선택 element 의 **ephemeral owner** [PageId] — cross-page 재귀속(mid-drag
     * band-crossing) 의 owner override 채널.
     *
     * ephemeral element 의 **effective 위치**(base geometry + transform.offset)는 항상 이 owner
     * page 를 (0,0) 기준으로 하는 page-local 절대 EMU 이며, 렌더 레이어(ShapeLayer/ImageLayer)가 이
     * owner 의 페이지 원점(`pageOriginContentPx`)을 주입해 committed clip 정책과 정합시킨다. 값은 committed owner(문서 진실)를 앞서갈 수 있는 조작-중 override 이며,
     * 소비자는 `ephemeralOwnerPageId.value ?: document.findOwnerPageId(id)` 로 idle fallback 을
     * 결합한다.
     *
     * # 라이프사이클
     *
     * - **[select]**: 선택 element 의 committed owner 로 seed (동일 type element 간 전환 시 이전
     *   선택의 stale owner 잔류 차단 — [select] 가 동일 type 을 deselect 하지 않으므로 필수).
     * - **[beginTransform]** (grab): committed owner 로 (재)seed.
     * - **[rebaseOwner]** (mid-drag 재귀속): 포인터가 넘어간 band 로 갱신 + effective 위치를 새 owner
     *   page-local 로 정합(transform.offset 누적, base geometry 불변)한 뒤 새 owner 페이지 안으로 들임.
     * - **commit 인계**(ephemeral-active 창 종료): [finishTransform] 은 ephemeral owner 를 지우지
     *   않는다. 커밋 dispatch 는 동기로 끝나고(editor Spec §11.6 `I-EE9`), 그동안 관찰자는 mode 가
     *   아직 조작 중이라 그 emit 을 건너뛴다. release 직후 ephemeral owner 는 커밋 뒤 committed
     *   owner 와 같은 값이다(relocate 는 대상 페이지로 옮겨 붙인다). 관찰자는 다음 document emit
     *   에서 committed owner 로 재동기화한다.
     * - **[cancelTransform]**: committed owner 로 원복(document 무변동).
     * - **[deselect]**: null.
     */
    val ephemeralOwnerPageId: StateFlow<PageId?> = _ephemeralOwnerPageId.asStateFlow()

    // ==================== context menu 신호 ====================

    private val _contextMenuRequest = MutableStateFlow<ContextMenuRequest?>(null)
    /**
     * longpress 검출 시 emit 되는 context menu 요청 신호. 소비는 Editor 화면이다(EditorScreen 이
     * 수집해 액션 hub 로 잇고, EditorCanvas 가 메뉴를 표시한다).
     */
    val contextMenuRequest: StateFlow<ContextMenuRequest?> = _contextMenuRequest.asStateFlow()

    // ==================== 자르기 모드 회전 핸들 표시 ====================

    private val _cropRotationDrag = MutableStateFlow<CropRotationDrag?>(null)
    /**
     * 자르기 모드에서 회전 핸들을 끄는 동안의 핸들 표시 입력 — grab 시점 crop rect 반높이(끄는 동안 crop rect 가 줄어도
     * 핸들이 포인터 반지름에 남게). 끌지 않을 때 · 자르기 모드 밖에서는 null(회전 핸들은 crop rect 상단 중앙 위 정지 자리).
     * 핸들의 화면 회전은 element 변환이 준다(자르기 모드 회전이 element 회전을 바꾼다).
     *
     * 끌기를 시작하고 끝낼 때 바뀌는 값이다 — 소비자(편집 화면 이미지 레이어)는 State 를 한 번 수집하고 그리기 단계에서만 읽는다.
     * 끌기가 끝나는 모든 길(release · mid-drag 취소 · 세션 커밋 · 세션 취소 · 선택 바뀜)에서 null 로 돌아간다.
     */
    val cropRotationDrag: StateFlow<CropRotationDrag?> = _cropRotationDrag.asStateFlow()

    // ==================== 경계 막힘 ====================

    private val _boundaryBlock = MutableStateFlow<BoundaryBlock?>(null)
    /**
     * 조작이 owner 페이지 벽에 막힌 동안의 막힘 상태(막히지 않으면 null) — 편집 화면 경계 막힘 레이어가 그리기 단계에서 읽는다.
     *
     * 막힌 변은 포인터를 그대로 따른 후보(벽 적용 전)가 넘는 벽의 변이다([ElementPagePlacement] 가 판정): 이동([move] ·
     * [rebaseOwner])은 clamp 전 위치([dragIntent])의 잉크 경계로 [ElementPagePlacement.blockedSides], 리사이즈 · crop 마크
     * ([resize] · [crop])는 벽 따라 미끄러짐 결과의 [com.starpiece.typen.document.WallSlide.blocked], 자르기 모드
     * crop rect 이동([translateCrop])은 페이지 영역이 결과를 바꿨을 때만 source 안만 지킨 자리의 잉크 경계로
     * [ElementPagePlacement.blockedSides] 다(source 끝에만 막히면 null). 회전은 조작 중 막지 않으므로 null 이다.
     *
     * 막힌 동안 결과가 벽을 따라 움직이면 접촉 경계가 프레임마다 바뀐다. grab · release · 취소 · 선택 바뀜 · crop 세션 종료에서
     * null 로 돌아간다(꺼지는 표시의 페이드는 레이어 몫).
     */
    val boundaryBlock: StateFlow<BoundaryBlock?> = _boundaryBlock.asStateFlow()

    // ==================== grab 스냅샷 (라이프사이클 내부 상태) ====================

    /**
     * grab 시점(beginTransform) element 스냅샷.
     *
     * - resize total-delta 의 base ([rebuilder.rebuildResized] 의 grabSnapshot 인자).
     * - cancel 원복의 base ([cancelTransform] 가 본 스냅샷으로 ephemeral 원복).
     * - 리사이즈·crop page 변 정지 판정의 기준 ([fitTotalDelta] 의 reference — 후보가 이 스냅샷보다
     *   owner 페이지 밖으로 더 넘치는가).
     */
    private var grabSnapshot: E? = null

    /**
     * 리사이즈·crop 벽 따라 미끄러짐의 직전 프레임 결과 — [fitTotalDelta] 가 다음 프레임의
     * [ElementPagePlacement.wallSlideDelta] `previous` 로 넘긴다(접촉 이력 · 이동 한도의 기준). 수명은 [grabSnapshot]
     * 과 같다 — grab 에서 비우고 release · 취소에서 버린다.
     */
    private var lastWallSlide: WallSlide? = null

    /**
     * crop 세션 진입 시점([enterCropMode]) element 스냅샷 — crop 세션의 커밋 dirty-guard 와
     * 세션-전체 취소([cancelCrop]) 의 base.
     *
     * [grabSnapshot] 이 crop 핸들 drag 1회의 grab-base(매 release 마다 갱신)인 것과 달리, 본
     * 스냅샷은 crop 세션 전체(enter→여러 핸들 drag→commit/cancel)의 시작 상태를 붙잡아, 세션
     * 종료 시 «무변경이면 dispatch 0» dirty-guard 와 세션 취소 원복의 기준이 됩니다.
     */
    private var cropSessionBase: E? = null

    /**
     * 이동 drag 의 **clamp 전 위치** — 포인터를 그대로 따른 element.
     *
     * [move] 는 frame 증분을 이 위치에 누적하고, 이 위치를 owner 페이지 사각형 안으로 들인 결과를
     * ephemeral([selectedElement])로 낸다. clamp 된 ephemeral 에 증분을 누적하면 벽에 붙은 뒤 손가락을
     * 되돌리는 순간 element 가 곧바로 벽에서 떨어져 잡은 지점과 손가락이 어긋나므로, 누적은 여기에
     * 한다 — 손가락이 잡은 지점으로 돌아와야 element 가 벽에서 떨어진다.
     *
     * [beginTransform] 에서 선택 element 로 seed 한다. 비어 있으면(grab 없이 호출된 [move]) 현재
     * ephemeral 에서 시작한다. 이동이 아닌 조작([resize]·[rotate]·[crop])과 조작 종료([finishTransform]
     * — crop 핸들 release 포함 · [cancelTransform]·[deselect]·[select])에서 비운다.
     */
    private var dragIntent: E? = null

    // ==================== 공통 표면 ====================

    /**
     * element 선택 — [ElementControllerSet] 이 type-dispatch 후 호출.
     *
     * document 에서 [id] 의 element 를 조회하여 [selectedElement] / [selectedId] set + mode =
     * SELECTED. element 가 존재하지 않으면 no-op.
     */
    fun select(id: ElementId) {
        val document = editorViewModel.document.value
        val element = findElement(document, id) ?: return
        _selectedId.value = id
        _selectedElement.value = element
        // ephemeral owner 를 새 선택 element 의 committed owner 로 seed — [select] 는 동일 type 의
        // 이전 선택을 deselect 하지 않으므로(ElementControllerSet cross-type 만 해제), seed 없이는
        // 이전 element 의 stale ephemeral owner 가 잔류해 owner 원점 오배치를 유발한다.
        _ephemeralOwnerPageId.value = document.findOwnerPageId(id)
        _mode.value = ElementTransformMode.SELECTED
        dragIntent = null
        _cropRotationDrag.value = null
        _boundaryBlock.value = null
    }

    /**
     * 선택 해제 — 상태 초기화 (mode = IDLE).
     *
     * 선택 없는 element 는 context menu 신호를 가질 수 없다는 불변식을 이 함수가 단독 소유한다 —
     * [requestContextMenu] 가 신호를 세워도 이 호출 한 번으로 함께 지워진다.
     */
    fun deselect() {
        _selectedId.value = null
        _selectedElement.value = null
        _ephemeralOwnerPageId.value = null
        _mode.value = ElementTransformMode.IDLE
        grabSnapshot = null
        lastWallSlide = null
        dragIntent = null
        // crop 세션 base 도 대칭 정리 — 배선상 deselect 전 commitCrop 이 선행하나, 세션이 commit/
        // cancel 을 거치지 않고 이탈해도 stale element 참조가 dangling 하지 않도록 정리한다.
        cropSessionBase = null
        _cropRotationDrag.value = null
        _boundaryBlock.value = null
        _contextMenuRequest.value = null
    }

    /**
     * 선택 element 기준 handle grab 판정.
     *
     * 회전 element 는 [rebuilder.inverseTransformPoint] 로 원본 geometry 공간으로 역변환한 후
     * [HandlePosition.findHandleAt] 로 핸들 판정합니다 (회전 역변환 내부 처리). 선택 element 가
     * 없으면 null.
     *
     * **mode 분기 (crop 핸들 hit 분리)**: [ElementTransformMode.CROPPING] 중에는 crop rect 8방향 crop 핸들 + 회전
     * 핸들([HandlePosition.cropModeHandlePositions])을, 그 외 mode 에서는 bounds 8방향 + 회전
     * [HandlePosition.boundsHandlePositions] (resize 핸들) 을 판정합니다 — 이미지의 crop rect 가 이미지 축에 나란하지 않으면
     * (`ImageCrop.isAlignedToImageAxes` 거짓) 변 중점 4개를 뺀 꼭짓점 4 + 회전이다(그림과 같은 술어 · 같은 집합). crop mode 에선 resize 핸들이 미노출되어 hit
     * 반경 중첩 충돌이 원천 차단됩니다. 두 집합의 회전 핸들은 같은 자리([HandlePosition.rotationHandlePosition] — 상단
     * 중앙 위)이고, crop mode 에서 잡은 회전 핸들은 [rotate] 가 crop rect 를 돌리는(이미지는 화면에 고정) 쪽으로 가른다.
     *
     * [hitRadiusEmu] 와 [rotationHandleOffsetEmu] 는 화면에서 항상 같은 크기로 보이고 잡히는 hit
     * 반경·회전 오프셋 화면 dp 규격(핸들 hit 24 dp·회전 오프셋 40 dp)을 호출 레이어가 표시 시점
     * 배율(scale)로 역보정해 EMU 화한 값입니다 — 저배율에서 반경이 화면상 커지고 고배율에서
     * 작아지도록, EMU 공간에서는 배율에 반비례합니다. 좌표는 EMU 공간이지만 화면 잡기 면적·회전
     * 핸들 위치는 px 기준이므로, 역보정 책임은 scale 을 보유한 입력 레이어에 있고 controller 는
     * 역보정된 값을 그대로 [HandlePosition.findHandleAt] · [HandlePosition.boundsHandlePositions] ·
     * [HandlePosition.cropModeHandlePositions] 로 전달합니다. 두 인자 모두 기본값을 두지 않습니다 — 한쪽이 배선을 잊어도 컴파일이 통과하면
     * "보이는 자리 ≠ 잡히는 자리" 회귀가 조용히 되살아납니다.
     *
     * @param point grab 판정 좌표 (Page-local EMU, 화면 공간).
     * @param hitRadiusEmu 핸들 판정 반경(EMU) — 화면 24 dp 를 표시 시점 배율로 역보정한 값.
     * @param rotationHandleOffsetEmu 회전 핸들이 bounds 상단에서 떨어지는 오프셋(EMU) — 화면
     *   40 dp 를 표시 시점 배율로 역보정한 값. 두 mode 의 회전 핸들이 모두 이 오프셋을 쓴다.
     * @return grab 된 [HandlePosition], 없으면 null.
     */
    fun findHandleAt(
        point: PointEMU,
        hitRadiusEmu: Emu,
        rotationHandleOffsetEmu: Emu
    ): HandlePosition? {
        val element = _selectedElement.value ?: return null
        val cropping = _mode.value == ElementTransformMode.CROPPING
        // hit 역변환 pivot 은 rebuilder 가 element transform pivot(이미지·도형 공히 crop rect 중심 = bounds.center)으로
        // 강결합한다 — 프리뷰·committed·핸들 렌더가 모두 동일 pivot 이라 핸들 마커와 hit 판정이 어긋나지 않는다.
        // cropping 은 판정 대상 핸들 집합(crop 8방향+회전 vs bounds 꼭짓점 · 변 중점 · 회전)만 가른다.
        val localPoint = rebuilder.inverseTransformPoint(element, point)
        val handles = if (cropping) {
            HandlePosition.cropModeHandlePositions(element.bounds, rotationHandleOffsetEmu)
        } else {
            // 기운 crop 의 이미지는 변 중점을 빼고 판정한다 — 그림(ImageRendererImpl.renderHandles)과 같은 술어 · 같은 집합.
            HandlePosition.boundsHandlePositions(
                element.bounds,
                rotationHandleOffsetEmu,
                includeEdgeMidpoints = ImageCrop.isAlignedToImageAxes(rebuilder.currentCrop(element))
            )
        }
        return HandlePosition.findHandleAt(localPoint.x, localPoint.y, handles, hitRadiusEmu)
    }

    /**
     * 선택 element 기준 body(내부 면적) grab 판정.
     *
     * [findHandleAt] 와 동일 소스([selectedElement] 의 value 라이브 geometry) + 동일 역변환
     * ([rebuilder.inverseTransformPoint]) 을 공유합니다 — handle 은 핸들 좌표 거리 판정,
     * body 는 [RectEMU.contains] 내부 판정으로만 갈립니다(DRY, 단일 page-agnostic 소스).
     *
     * pageId 를 일절 참조하지 않아 **page-keyed lookup 은 수행하지 않습니다**(handle 동형) — 대신
     * [point] 가 [selectedElement] 의 `bounds` 와 같은 좌표계라는 전제를 호출부가 책임집니다.
     * **전제**: [point] 는 element 의 **owner page-local 절대 EMU** 좌표입니다(band 좌표가 아님).
     * 어댑터(입력 코드의 hit 해상 `InputHitResolver`)가 down 좌표를 owner page 기준으로 unclamped
     * 재해석해 넘기므로, 이 함수는 세로(다른 band)·수평(같은 band, page 밖) 어느 page-out 돌출에도
     * band 원점 혼입 없이 판정합니다.
     *
     * 선택 element context menu 의 Popup anchor 는 element bounds(owner-local 절대 EMU)에서 직접
     * 산출되어 이 함수를 경유하지 않습니다. ephemeral owner override 가 활성인 구간(조작 중
     * cross-page 재귀속이 일어난 구간)에는 [selectedElement] 의 effective 위치가 [ephemeralOwnerPageId]
     * 기준 page-local 이고([rebaseOwner] 가 transform.offset 으로 재기준), 호출부도 같은
     * [ephemeralOwnerPageId] 로 [point] 를 사상하므로 그 구간에서도 정합합니다.
     *
     * 선택 element 가 없으면 false — 미선택 element 의 첫 body-tap 선택은 본 경로 미적용
     * (입력 레이어의 pageId-keyed resolve 경유). handle 과 달리 radius 가 불필요합니다(bounds
     * 내부 판정).
     *
     * @param point 판정 좌표 (선택 element 의 owner page-local 절대 EMU).
     * @return 선택 element 의 (역변환된) bounds 내부이면 true.
     */
    fun containsBody(point: PointEMU): Boolean {
        val element = _selectedElement.value ?: return false
        // body 판정도 findHandleAt 과 동일 pivot 규약을 공유한다 — rebuilder 가 element transform
        // pivot(이미지·도형 공히 crop rect 중심 = bounds.center)으로 역변환한다(DRY, 단일
        // page-agnostic 소스).
        val localPoint = rebuilder.inverseTransformPoint(element, point)
        return element.bounds.contains(localPoint.x, localPoint.y)
    }

    /**
     * 선택 element 의 회전/리사이즈 pivot (Page-local EMU) — [rebuilder.rotationCenter] 위임.
     *
     * 입력 레이어가 rotation handle drag 의 grab 이후 sweep 각도(grab 지점과 현재 포인터가 이 중심에서 이루는
     * 각도 차)를 산출하기 위한 중심점입니다. 선택 element 가 없으면 null.
     */
    fun rotationCenter(): PointEMU? {
        val element = _selectedElement.value ?: return null
        return rebuilder.rotationCenter(element)
    }

    /**
     * 이동 — [rebuilder.rebuildMoved] 위임, ephemeral 갱신 (dispatch 0).
     *
     * frame-증분 [deltaX] / [deltaY] 를 clamp 전 위치([dragIntent])에 누적하고(additive = total
     * 동치), 그 위치의 잉크 경계([PageElement.inkBoundsEmu] — 표시 rect 를 선 잉크 돌출만큼 넓힌 경계)를 owner 페이지 사각형 안으로 축별 평행 이동한 결과를 ephemeral 로
     * 냅니다 — 페이지 변에 닿은 축만 멈추고 다른 축은 포인터를 따릅니다. 페이지보다 큰 축은 페이지를
     * 덮는 범위에서만 움직입니다([ElementPagePlacement.translationInto]).
     */
    fun move(deltaX: Emu, deltaY: Emu) {
        val current = _selectedElement.value ?: return
        _mode.value = ElementTransformMode.MOVING
        val intent = rebuilder.rebuildMoved(dragIntent ?: current, deltaX, deltaY)
        dragIntent = intent
        val placed = placedInOwnerPage(intent)
        _selectedElement.value = placed
        _boundaryBlock.value = translationBlock(intent, placed)
    }

    /**
     * cross-page 재귀속 — ephemeral element 의 owner 를 [newOwner] band 로 옮기고, [deltaXEmu] ·
     * [deltaYEmu] 를 [rebuilder.rebuildMoved] 로 transform.offset 에 누적해 effective 위치를 새 owner
     * page-local 로 정합시킨다 (base geometry/vertices 불변, dispatch 0).
     *
     * 이동 drag 중 포인터가 다른 band 로 넘어갈 때 입력 레이어가 호출한다
     * ([deltaXEmu] = `toEmu(origin(oldOwner).x) - toEmu(origin(newOwner).x)`, [deltaYEmu] =
     * `toEmu(origin(oldOwner).y - origin(newOwner).y)`). transform.offset 에 두 delta 를 더하는
     * 것은 절대 content 위치를 바꾸지 않는 순수 좌표계 이동이다(page 간 상수 원점 차분과 상쇄) —
     * anchor(content-global) 재-seed 가 불필요하다. 그 뒤의 새 페이지 안 clamp 만이 element 를 실제로
     * 움직인다.
     *
     * offset 누적은 [move] 와 동일한 [rebuilder.rebuildMoved] 에 위임한다(DRY). clamp 전 위치
     * ([dragIntent])를 같은 Δ 로 재기준한 뒤 **새 owner 페이지 사각형 안으로 다시 들인다** — 새 페이지로
     * 넘어가는 순간 element 가 그 페이지 안에 놓인다(포인터 기준 페이지 전환). 선택 element 가 없으면
     * no-op. mode 는 진행 중인 조작 상태를 그대로 유지한다.
     *
     * @param newOwner 재귀속 대상 band [PageId].
     * @param deltaXEmu transform.offset 에 누적해 effective 위치를 새 owner page-local 로 옮길 X 변위 (EMU).
     * @param deltaYEmu transform.offset 에 누적해 effective 위치를 새 owner page-local 로 옮길 Y 변위 (EMU).
     */
    fun rebaseOwner(newOwner: PageId, deltaXEmu: Emu, deltaYEmu: Emu) {
        val current = _selectedElement.value ?: return
        val intent = rebuilder.rebuildMoved(dragIntent ?: current, deltaXEmu, deltaYEmu)
        dragIntent = intent
        _ephemeralOwnerPageId.value = newOwner
        val placed = placedInOwnerPage(intent)
        _selectedElement.value = placed
        _boundaryBlock.value = translationBlock(intent, placed)
    }

    /**
     * 크기 조절 — [rebuilder.rebuildResized] 위임 (grab-base total-delta), ephemeral 갱신
     * (dispatch 0).
     *
     * grab 시점 스냅샷([beginTransform] 보관) 을 base 로 grab 이후 누적 total-delta 를 재적용
     * 합니다. Image resize 는 bounds 를 가법적으로 재산출(scale identity)하므로 곱산 drift 가 없으며,
     * grab-base 는 drift 차단이 아니라 Shape resize 와의 시그니처 규약 통일 목적입니다.
     *
     * 결과의 잉크 경계가 owner 페이지 밖으로 더 넘치면 page 변에서 벽을 따라 미끄러집니다([fitTotalDelta]) —
     * 벽 쪽으로 미는 성분만 멈추고 다른 성분은 포인터를 그대로 따릅니다(따라가는 성분은 포인터 반대로 가지
     * 않습니다 — 예외는 이동 한도로 뒤처진 모양이 규칙 결과를 따라잡는 동안뿐입니다). 도형이 납작해져 뒤집히는
     * 구간도 그대로 통과하고, 두 벽에 모두 막히면 그 모서리에서 멈춥니다.
     *
     * @param handle 드래그 중인 핸들.
     * @param totalDeltaX grab 이후 누적 X 변위 (EMU).
     * @param totalDeltaY grab 이후 누적 Y 변위 (EMU).
     */
    fun resize(handle: HandlePosition, totalDeltaX: Emu, totalDeltaY: Emu) {
        val snapshot = grabSnapshot ?: _selectedElement.value ?: return
        _mode.value = ElementTransformMode.RESIZING
        dragIntent = null
        _selectedElement.value = fitTotalDelta(totalDeltaX, totalDeltaY, snapshot) { dx, dy ->
            rebuilder.rebuildResized(snapshot, handle, dx, dy)
        }
    }

    /**
     * 회전 — grab 시점 element 에서 결과 회전을 다시 계산해 ephemeral 을 갱신합니다 (dispatch 0).
     *
     * 결과 회전 = grab 시점 회전 + [pointerSweepDegrees]. [snap] 이면 화면상 각도(고유 축 + 회전)를 가까운 목표에
     * 붙이고([ElementTransform.snappedRotation] — 고유 축은 [rebuilder.baseAxisDegrees]), 결과를 [0, 360) 으로 접습니다
     * ([ElementTransform.normalizeRotation]). 매 프레임 grab 스냅샷([grabSnapshot])에서 다시 계산하므로 스냅 결과가 다음 프레임의
     * 입력이 되지 않습니다 — 직전 ephemeral 에 누적하면 한번 목표에 붙은 각도가 다음 프레임에도 허용각 안에 남아
     * 떨어지지 않습니다. grab 없이 불리면(스냅샷 없음) 현재 ephemeral 을 base 로 씁니다.
     *
     * 결과 회전이 접은 grab 시점 회전과 같으면 새 element 를 만들지 않고 grab 스냅샷 인스턴스를 그대로 둡니다 —
     * [finishTransform] 이 같은 인스턴스를 보고 커밋을 생략해, 원래 각도로 돌아와 놓은 회전이 Undo 항목을 남기지
     * 않습니다. 비교 기준을 접은 값으로 두므로, 450 처럼 접히지 않은 회전으로 저장된 element 를 화면상 같은 각도로
     * 놓아도 커밋하지 않습니다.
     *
     * # 자르기 모드
     *
     * [ElementTransformMode.CROPPING] 이면 crop rect 를 돌리고 이미지 내용(source rect)은 화면에 고정한다([rotateCropRect])
     * — mode 는 CROPPING 그대로이고, 커밋은 세션 종료([commitCrop])가 맡는다. 스냅은 이미지 축(이미지 가장자리 방향의
     * 90° 배수)에 붙는다.
     *
     * @param pointerSweepDegrees grab 이후 포인터가 회전 중심 둘레로 쓸고 간 각도(도, 시계 방향).
     * @param snap 회전 스냅을 적용하는가(설정 켬이고 Shift 를 누르지 않음 — 입력 레이어가 판정).
     * @return 적용한 결과 회전(도, [0, 360)) — 자르기 모드면 crop rect 의 결과 회전(= element 회전). 선택 element 가
     *   없으면 null(아무것도 바꾸지 않음).
     */
    fun rotate(pointerSweepDegrees: Double, snap: Boolean): Float? {
        val base = grabSnapshot ?: _selectedElement.value ?: return null
        if (_mode.value == ElementTransformMode.CROPPING) return rotateCropRect(base, pointerSweepDegrees, snap)
        _mode.value = ElementTransformMode.ROTATING
        dragIntent = null
        _boundaryBlock.value = null
        val baseRotation = rebuilder.rotationDegrees(base)
        val rotation = resultRotation(baseRotation, pointerSweepDegrees, if (snap) rebuilder.baseAxisDegrees(base) else null)
        _selectedElement.value =
            if (rotation == ElementTransform.normalizeRotation(baseRotation.toDouble())) base else rebuilder.rebuildRotated(base, rotation)
        return rotation
    }

    /**
     * 결과 회전(저장 값) — grab 시점 회전 + sweep 을 스냅([snapBaseAxisDegrees] 가 null 이 아니면
     * [ElementTransform.snappedRotation] — 붙는 목표는 `회전 + 기준 축` 의 90° 배수)하고 [0, 360) 으로 접는다. 일반 회전과
     * 자르기 모드 회전이 함께 쓴다(산출 규칙 한 곳).
     */
    private fun resultRotation(baseRotation: Float, pointerSweepDegrees: Double, snapBaseAxisDegrees: Double?): Float {
        val raw = baseRotation + pointerSweepDegrees
        val snapped = if (snapBaseAxisDegrees != null) ElementTransform.snappedRotation(raw, snapBaseAxisDegrees) else raw
        return ElementTransform.normalizeRotation(snapped)
    }

    /**
     * 자르기 모드 회전 — crop rect 를 crop rect 중심 둘레로 돌리고(element 회전), 이미지 내용(source rect)은 화면에
     * 고정한다. crop rect 는 그 각도에서 source 안에 드는 크기로 맞춘다(grab 시점 crop rect 크기가 상한). mode(CROPPING)는
     * 그대로다.
     *
     * 매 프레임 grab 스냅샷([base])에서 다시 계산한다(일반 회전과 같은 원리 — 스냅 결과를 다음 프레임 입력으로 쓰지
     * 않는다):
     * 1. 결과 회전([resultRotation]) — 스냅은 이미지 축에 붙는다: 기준 축이 `−(이미지 위 변의 화면 각도)` 라 crop rect 의
     *    회전(= crop rect 위 변의 화면 각도)이 이미지 위 변 방향의 90° 배수에 붙는다
     *    ([ImageCropGeometry.sourceScreenAngleDegrees] — 구 문서 비균일 scale 이면 로컬 각도에 회전을 더한 값과 다르다).
     *    돌아 있지 않은 이미지면 화면 축과 같다.
     * 2. 적용 각도 δ = 결과 회전(저장 Float) − grab 회전(저장 Float) — 화면에 실제로 걸리는 회전의 차라 source 반대 회전이
     *    정확히 상쇄한다(360° 배수 차는 회전이 흡수한다).
     * 3. source 를 화면에 고정하는 로컬 배치([ImageCropGeometry.sourceForCropRectRotation] — `S⁻¹ · R(−δ) · S`)를 구하고
     *    crop rect 를 맞춘다([ImageCropGeometry.fitCropRect]). 스냅이 켜져 있으면 crop 평행사변형을
     *    [ImageCropGeometry.cropForImageAxis] 로 구한다 — 이미지 축은 Float crop 에서 다시 구한 각도라 붙은 결과가 잡음만큼
     *    기울어 있고, 이를 정확히 축 정렬로 접어 다시 잡아 같은 축에 붙이면 grab 인스턴스가 되게 한다.
     * 4. 회전을 먼저 반영한 element 에 crop 을 굽는다 — [ElementRebuilder.rebuildCropped] 는 crop rect 중심이 움직일 때
     *    (최소 크기 갈래) 넘겨받은 element 의 선형부로 offset 을 보정하므로, 새 회전으로 보정해야 source 가 화면에 남는다.
     *
     * 적용 각도가 사실상 0(360° 배수)이면 grab 스냅샷 인스턴스를 그대로 둔다 — 원래 각도로 돌아온 회전이 세션 변경을
     * 남기지 않게. [cropRotationDrag] 를 이 끌기의 표시 입력(grab 시점 반높이)으로 갱신한다.
     *
     * @return crop rect 의 결과 회전(도, [0, 360)).
     */
    private fun rotateCropRect(base: E, pointerSweepDegrees: Double, snap: Boolean): Float {
        dragIntent = null
        _boundaryBlock.value = null
        val source = cropGeometry.sourcePlacement(base.bounds, rebuilder.currentCrop(base))
        val baseRotation = rebuilder.rotationDegrees(base)
        val baseTransform = rebuilder.transform(base)
        val imageAxis = -cropGeometry.sourceScreenAngleDegrees(source, baseTransform)
        val rotation = resultRotation(baseRotation, pointerSweepDegrees, if (snap) imageAxis else null)
        val applied = rotation.toDouble() - baseRotation.toDouble()
        val wrapped = applied - 360.0 * kotlin.math.round(applied / 360.0)
        _cropRotationDrag.value = CropRotationDrag(grabHalfHeightEmu = Emu(base.bounds.height / 2))
        _selectedElement.value = if (kotlin.math.abs(wrapped) <= CROP_RECT_ROTATION_EPSILON_DEGREES) {
            base
        } else {
            val center = Vec2(
                (base.bounds.left + base.bounds.right) / 2.0,
                (base.bounds.top + base.bounds.bottom) / 2.0
            )
            val fixedSource = cropGeometry.sourceForCropRectRotation(source, center, baseTransform, applied)
            val fitted = cropGeometry.fitCropRect(base.bounds, fixedSource)
            // 스냅이 켜져 있으면 결과는 이미지 축에 붙었거나(잡음만큼 기움) 허용각 밖이다 — 접기는 앞의 경우만 건드린다.
            val crop = if (snap) {
                cropGeometry.cropForImageAxis(fitted, fixedSource)
            } else {
                cropGeometry.cropFor(fitted, fixedSource)
            }
            rebuilder.rebuildCropped(rebuilder.rebuildRotated(base, rotation), fitted, crop)
        }
        return rotation
    }

    // ==================== crop 편집 (이미지 전용, 공유 controller 코드) ====================

    /**
     * crop 편집 진입 — 선택 element 를 crop mode 로 전환합니다 (dispatch 0).
     *
     * 진입 시점 element 를 [cropSessionBase] 로 붙잡아 세션 종료의 dirty-guard / 세션 취소
     * 원복 base 로 삼고, mode 를 [ElementTransformMode.CROPPING] 으로 전이합니다. ephemeral
     * ([selectedElement]) 은 committed-form(진입 시점 그대로) 을 유지하며, crop 핸들 drag 전까지
     * 아무 변화도 커밋하지 않습니다. 선택 element 가 없으면 no-op.
     *
     * crop 은 move 전용 cross-page 재귀속([rebaseOwner]) 경로를 배선하지 않으므로 세션 내내
     * owner 가 불변 — 항상 same-page 커밋([commitCrop] 의 단일 ReplaceOverlay)입니다.
     *
     * 이미 자르기 중이면 무동작입니다 — 진행 중 세션의 진입 시점([cropSessionBase])을 덮지 않아, 세션 취소는 처음 진입
     * 시점으로 원복하고 세션 커밋의 변경 판정도 처음 진입 시점과 비교합니다.
     */
    fun enterCropMode() {
        if (_mode.value == ElementTransformMode.CROPPING) return
        val element = _selectedElement.value ?: return
        cropSessionBase = element
        _mode.value = ElementTransformMode.CROPPING
    }

    /**
     * crop 핸들 drag — grab 시점([beginTransform] 이 보관한 [grabSnapshot]) 기준 grab-base
     * total-delta 로 crop rect 를 조정하고 ephemeral 을 committed-form 으로 갱신합니다 (dispatch 0).
     *
     * 산식은 [ImageCropGeometry] (crop 산식 SSoT) 에 위임합니다:
     * 1. `source = sourcePlacement(base.bounds, base.crop)` — source rect 의 element 로컬 배치.
     * 2. `newRect = adjustCropRect(base.bounds, handle, Δ, source)` — 핸들 쪽 변 · 꼭짓점을 옮기되 움직이는 꼭짓점이
     *    source 안에 남고(기운 source 면 그 변에서 멈춤) 최소 크기 이상인 가장 가까운 자리.
     * 3. `newCrop = cropFor(newRect, source)` — crop 평행사변형(source 분율), 항등이면 null.
     * 4. ephemeral = committed-form([rebuilder.rebuildCropped]: bounds=newRect, style.crop=newCrop,
     *    crop 외 필드 base 보존).
     *
     * 입력은 content-global 두 hit 점 [grab] (핸들 grab 시점) · [cur] (현재 프레임) 입니다. 두 점을
     * 각각 [rebuilder.inverseTransformPoint] (hit 판정과 동일 inverse SSoT) 로 element 로컬 공간에
     * 역변환한 뒤 **차분**해 crop rect 이동 delta 로 사용합니다. 두 점 차분에서 offset·pivot 병진이
     * 상쇄되어 선형부 `S⁻¹·R⁻¹` 만 남으므로(legacy scale≠1 de-scale · 회전 de-rotate 동시 정합),
     * pivot 규약(`bounds.center`)과 무관하게 정합합니다 — resize 후 crop(배율) / rotate 후 crop(회전)이
     * 화면 delta 를 로컬 공간으로 정확히 사상합니다. 두 점 차분은 pivot 결정과 독립입니다.
     *
     * base 는 [grabSnapshot] (핸들 grab 시점) 이며, 없으면 현재 ephemeral 로 폴백합니다. 선택
     * element 가 없으면 no-op.
     *
     * crop rect 를 넓혀 결과의 잉크 경계가 base 보다 owner 페이지 밖으로 더 넘치면 page 축 변위(`cur − grab`)에서
     * 벽 쪽으로 미는 성분만 멈추고 다른 성분은 포인터를 따라 벽을 따라 미끄러집니다([fitTotalDelta]) — 좁히는
     * 방향은 막지 않습니다. grab 시점에 이미 page 밖이던 이미지의 crop rect 를 줄여 여전히 밖이면 세션
     * 커밋([commitCrop])이 page 안으로 평행 이동합니다.
     *
     * @param handle drag 중인 crop 핸들 (CROP_\* — 부호로 이동 경계 결정).
     * @param grab 핸들 grab 시점 content-global hit 점 (EMU).
     * @param cur 현재 프레임 content-global hit 점 (EMU).
     */
    fun crop(handle: HandlePosition, grab: PointEMU, cur: PointEMU) {
        val base = grabSnapshot ?: _selectedElement.value ?: return
        _mode.value = ElementTransformMode.CROPPING
        dragIntent = null
        // crop rect 를 넓혀 owner 페이지 밖으로 더 넘치는 변위는 page 축(content-global 차 cur − grab)에서 벽 쪽으로
        // 미는 성분만 멈춘다([fitTotalDelta]) — 좁히는 방향은 그대로다.
        _selectedElement.value = fitTotalDelta(Emu(cur.x - grab.x), Emu(cur.y - grab.y), base) { dx, dy ->
            croppedCandidate(base, handle, grab, PointEMU(grab.x + dx.value, grab.y + dy.value))
        }
    }

    /** [crop] 의 산식 — [base] 에 [grab]→[cur] 핸들 변위를 적용한 crop 후보 (committed-form). */
    private fun croppedCandidate(base: E, handle: HandlePosition, grab: PointEMU, cur: PointEMU): E {
        // 두 hit 점을 각각 element 로컬 공간으로 역변환 후 차분 — 선형부 S⁻¹R⁻¹ 만 남긴다(offset·pivot
        // 병진 상쇄). hit 판정과 동일한 inverseTransformPoint 를 재사용하므로 crop delta 와 hit-test 가
        // 동일 inverse 규약을 공유한다(drift 0). raw 화면 차 cur−grab 는 legacy scale≠1 de-scale ·
        // 회전 de-rotate 를 놓쳐 crop rect 가 과/오이동한다.
        val localGrab = rebuilder.inverseTransformPoint(base, grab)
        val localCur = rebuilder.inverseTransformPoint(base, cur)
        val totalDx = Emu(localCur.x - localGrab.x)
        val totalDy = Emu(localCur.y - localGrab.y)
        // source 를 element 로컬에 둔 채 crop rect 의 변 · 꼭짓점만 옮긴다 — 기운 source 면 움직이는 꼭짓점이 source 변에
        // 닿는 자리에서 멈춘다(source rect 끝 포화).
        val source = cropGeometry.sourcePlacement(base.bounds, rebuilder.currentCrop(base))
        val newRect = cropGeometry.adjustCropRect(base.bounds, handle, totalDx, totalDy, source)
        return rebuilder.rebuildCropped(base, newRect, cropGeometry.cropFor(newRect, source))
    }

    /**
     * crop rect 이동 — 자르기 모드에서 crop rect 안을 끌 때 crop rect 를 크기 그대로 옮긴다 (dispatch 0, mode 유지).
     *
     * source rect 는 화면에 고정이다 — crop rect 가 옮겨지면 [rebuilder.rebuildCropped] 가 crop rect 중심 이동분을 offset 에
     * 굽는다. 허용 자리는 ① crop rect 네 꼭짓점이 source 안 ② 잉크 경계가 owner 페이지 안(페이지보다 큰 축은 페이지를
     * 덮는 범위 — [ElementPagePlacement.translationRegion]) 의 교집합이고, 포인터 목표의 **가장 가까운 자리**에 둔다 —
     * 닿은 변(source 변 · 페이지 변)을 따라 다른 성분은 포인터를 따른다. 교집합이 비면 ① 만 쓰고(페이지 안은 세션
     * 커밋의 평행 이동이 들인다), owner 페이지를 찾지 못하면 ① 만 쓴다. 자르기는 페이지 전환을 배선하지 않는다.
     *
     * 두 hit 점을 element 로컬로 역변환해 차분하므로(crop 마크와 같음) element 회전 · legacy scale 과 정합한다. base 는
     * grab 스냅샷(없으면 현재 ephemeral). 옮긴 자리가 base 와 같으면 base 인스턴스를 그대로 둔다.
     *
     * CROPPING 이 아니면 no-op ([commitCrop] · [cancelCrop] 과 같은 오호출 방어).
     *
     * @param grab 본체 grab 시점 content-global hit 점 (EMU).
     * @param cur 현재 프레임 content-global hit 점 (EMU).
     */
    fun translateCrop(grab: PointEMU, cur: PointEMU) {
        if (_mode.value != ElementTransformMode.CROPPING) return
        val base = grabSnapshot ?: _selectedElement.value ?: return
        dragIntent = null
        val localGrab = rebuilder.inverseTransformPoint(base, grab)
        val localCur = rebuilder.inverseTransformPoint(base, cur)
        val source = cropGeometry.sourcePlacement(base.bounds, rebuilder.currentCrop(base))
        val transform = rebuilder.transform(base)
        val page = ownerPageRect()
        val pageRegion = page?.let {
            placement.translationRegion(
                visible = base.inkBoundsEmu(),
                page = it,
                xAxis = transform.linear(Vec2(1.0, 0.0)),
                yAxis = transform.linear(Vec2(0.0, 1.0))
            )
        }
        val totalDx = Emu(localCur.x - localGrab.x)
        val totalDy = Emu(localCur.y - localGrab.y)
        val newRect = cropGeometry.translateCropRect(base.bounds, totalDx, totalDy, source, pageRegion)
        val result = if (newRect == base.bounds) {
            base
        } else {
            rebuilder.rebuildCropped(base, newRect, cropGeometry.cropFor(newRect, source))
        }
        _selectedElement.value = result
        // 페이지 영역이 결과를 바꿨을 때만 페이지 벽에 막힌 것이다 — source 안만 지킨 자리와 같으면(source 끝에만 막힘 · 두
        // 영역의 교집합이 비어 source 만 쓴 경우 포함) 막힘이 아니다. 막혔으면 source 안만 지킨 자리가 벽 적용 전 후보다.
        _boundaryBlock.value = page?.let {
            val sourceOnly = cropGeometry.translateCropRect(base.bounds, totalDx, totalDy, source, null)
            if (sourceOnly == newRect) {
                null
            } else {
                val candidate = rebuilder.rebuildCropped(base, sourceOnly, cropGeometry.cropFor(sourceOnly, source))
                ownerBlock(placement.blockedSides(candidate.inkBoundsEmu(), it), result)
            }
        }
    }

    /**
     * crop 세션 커밋 — 세션 내 변경이 있으면 단일 [EditorCommand.ReplaceOverlay] 로 커밋하고
     * mode 를 SELECTED 로 되돌립니다 (single-commit-on-exit).
     *
     * # 단일 Undo entry
     *
     * 세션 안 조작 — crop 마크 drag([crop]) · crop rect 회전([rotate] 의 자르기 모드) · crop rect 이동([translateCrop]) — 은
     * 여러 번 발생해도 매번 dispatch 0 이고, [finishTransform] 은 CROPPING 중 defer(early-return) 하므로, 세션 전체가
     * 종료 시점의 본 커밋 1회로만 도메인에 반영됩니다 — 다중 조작 세션이 단일 ReplaceOverlay(= Undo entry 1) 로
     * 통합됩니다. crop 은
     * 항상 same-page 이므로 [replace] 의 same-page ReplaceOverlay 경로를 재사용합니다.
     *
     * # dirty-guard (무변경 = dispatch 0)
     *
     * [ImageElement] 등 element 는 `equals()` 미오버라이드 plain class(reference 동등)이므로 element
     * 전체 `==` 는 서로 다른 인스턴스면 항상 spurious dispatch 를 유발합니다. 따라서 crop 세션이 실제로
     * 바꾸는 필드(`bounds` + `style.crop` + `transform`)만 value 비교합니다 — `bounds`([RectEMU]),
     * [rebuilder.currentCrop] ([ImageCrop]), [rebuilder.transform] (모두 data class value 동등). crop 편집은 border 등 다른
     * style 필드를 건드리지 않으므로(rebuildCropped 가 withCrop=copy 로 보존) 이 비교가 바뀐 필드 전체 비교와 동치입니다.
     * crop rect 회전은 element 회전 · crop 평행사변형 · crop rect 크기를 바꾸고, 회전 핸들을 놓는 순간의 페이지 안 평행
     * 이동은 offset 만 바꿀 수 있어 transform 을 함께 봅니다 — 옮겨진 뒤 원래 각도로 돌아와도 커밋합니다. 돌렸다가 원래
     * 각도 · 크기 · 자리로 돌아오면 값이 같아 dispatch 0 입니다. 무변경 세션(핸들 미조정 enter→commit)은 dispatch 0.
     *
     * # 놓는 순간 page 안 평행 이동
     *
     * 변경이 있는 세션을 커밋할 때 crop rect 의 잉크 경계를 owner 페이지 사각형 안으로 평행 이동해 커밋합니다
     * ([replace] 가 커밋 직전에 집행) — crop rect 를 넓히는 조작은 [crop] 이 page 변에서 멈추지만, grab 시점에 이미
     * page 밖이던 이미지를 줄인 crop rect 는 여전히 밖일 수 있어 여기서 들어옵니다. 무변경 세션은 dispatch 0 그대로입니다.
     *
     * CROPPING 이 아니면 no-op (오호출 방어).
     */
    fun commitCrop() {
        if (_mode.value != ElementTransformMode.CROPPING) return
        val base = cropSessionBase
        val ephemeral = _selectedElement.value
        if (base != null && ephemeral != null) {
            val changed = ephemeral.bounds != base.bounds ||
                rebuilder.currentCrop(ephemeral) != rebuilder.currentCrop(base) ||
                rebuilder.transform(ephemeral) != rebuilder.transform(base)
            if (changed) {
                // 줄인 crop rect 가 page 밖에 남았으면(grab 시점에 이미 밖이던 이미지) replace 가 page 안으로 평행
                // 이동해 커밋한다.
                replace(ephemeral)
            }
        }
        _mode.value = ElementTransformMode.SELECTED
        cropSessionBase = null
        grabSnapshot = null
        lastWallSlide = null
        _cropRotationDrag.value = null
        _boundaryBlock.value = null
    }

    /**
     * crop 세션-전체 취소 — 진입 시점([cropSessionBase]) 으로 ephemeral 을 원복하고 mode 를
     * SELECTED 로 되돌립니다 (dispatch 0).
     *
     * crop 핸들 drag 도중 2-finger conflict 등으로 발생하는 mid-drag 취소([cancelTransform] 의
     * CROPPING 분기 — 현재 핸들 drag 만 원복, 세션 유지)와 달리, 본 메서드는 세션 전체를 취소하여
     * 진입 시점 상태로 되돌립니다.
     *
     * CROPPING 이 아니면 no-op ([commitCrop] 과 대칭 오호출 방어) — 세션 밖 stray/중복 호출이 mode 를
     * SELECTED 로 뒤집어 IDLE↔SELECTED 불일치를 만드는 것을 차단합니다.
     */
    fun cancelCrop() {
        if (_mode.value != ElementTransformMode.CROPPING) return
        cropSessionBase?.let { _selectedElement.value = it }
        _mode.value = ElementTransformMode.SELECTED
        cropSessionBase = null
        grabSnapshot = null
        lastWallSlide = null
        _cropRotationDrag.value = null
        _boundaryBlock.value = null
    }

    /**
     * 선택 element 를 완성된 새 인스턴스로 교체 — [EditorCommand.ReplaceOverlay] 단일 dispatch +
     * 핸들 캐시 동기 갱신.
     *
     * drag 라이프사이클을 거치지 않는 단발 element 교체(예: 스타일 변경) 의 진입점입니다. owner
     * pageId 는 [Document.findOwnerPageId] 로 식별하며, null 이면 no-op (선택 ↔ document race
     * 보존 — 핸들 캐시도 무갱신).
     *
     * # 커밋 직전 page 안 평행 이동
     *
     * dispatch 직전 [updated] 의 잉크 경계를 dispatch 대상 owner 페이지 사각형 안으로 축별 평행 이동합니다 —
     * 두께 · cap · join · 이미지 테두리 추가로 잉크가 벽 밖이 되었거나, 잉크가 이미 밖이던 element 는 어떤
     * 스타일 변경에서든 페이지 안으로 들어옵니다(색만 바꿔도). 이미 안이면 같은 인스턴스를 커밋합니다. 기준
     * 사각형은 dispatch 대상과 같은 owner 에서 얻습니다 — 출처를 둘로 만들지 않습니다.
     *
     * dispatch 는 동기로 끝난다(editor Spec §11.6 `I-EE9`) — 반환 시점에 document 는 이미 평행 이동한
     * 인스턴스를 담는다. 조작 mode 가 아닐 때(스타일 변경 등) 관찰자는 그 element 로 재정합을 마쳤고,
     * [commitCrop] 처럼 CROPPING 중에 불리면 관찰자는 그 emit 을 건너뛴다. 어느 쪽이든 뒤이은
     * [selectedElement] 대입(다음 줄)이 핸들을 커밋한 인스턴스에 맞춘다.
     *
     * @param updated 교체할 완성 element (id 는 기존 선택 element 와 동일).
     */
    fun replace(updated: E) {
        val document = editorViewModel.document.value
        val ownerPageId = document.findOwnerPageId(updated.id) ?: return
        // dispatch 대상과 같은 owner 의 페이지 사각형으로 커밋 직전 평행 이동 — 스타일 변경으로 잉크가 벽 밖이
        // 되었거나 잉크가 이미 밖이던 element 를 페이지 안으로 들인다.
        val placed = document.findPage(ownerPageId)?.pageSettings?.pageSize?.toRectEMU()
            ?.let { page -> placedIn(updated, page) }
            ?: updated
        editorViewModel.dispatch(EditorCommand.ReplaceOverlay(ownerPageId, placed))
        _selectedElement.value = placed
    }

    /**
     * 선택 element 삭제 — [EditorCommand.RemoveOverlay] dispatch (즉시) + [deselect].
     *
     * owner pageId 는 [Document.findOwnerPageId] 로 식별하며, null 이면 no-op (선택 ↔ document
     * race 보존).
     */
    fun delete() {
        val id = _selectedId.value ?: return
        val ownerPageId = editorViewModel.document.value.findOwnerPageId(id)
        if (ownerPageId != null) {
            editorViewModel.dispatch(EditorCommand.RemoveOverlay(ownerPageId, id))
        }
        deselect()
    }

    /**
     * 선택 element 를 겹침 층 안에서 [reorder] 방향으로 옮긴다 — 단일
     * [EditorCommand.ReorderOverlay] dispatch.
     *
     * 선택 없음이거나 [mode] 가 미커밋 ephemeral 을 유통 중
     * ([ElementTransformMode.isTransforming])이면 no-op ([enabledReorders] 가 이미 이 두 경우를
     * 빈 결과로 UI 에 알리므로 여기서는 방어만 한다). owner pageId 는 [Document.findOwnerPageId]
     * 로 식별하며, null 이면 no-op (선택 ↔ document race 보존).
     */
    fun reorder(reorder: OverlayReorder) {
        if (_mode.value.isTransforming) return
        val id = _selectedId.value ?: return
        val ownerPageId = editorViewModel.document.value.findOwnerPageId(id) ?: return
        editorViewModel.dispatch(EditorCommand.ReorderOverlay(ownerPageId, id, reorder))
    }

    // ==================== 라이프사이클 ====================

    /**
     * drag 시작(onDragStart) — grab 시점 element 스냅샷 보관 (resize total-delta base + cancel
     * 원복 base 겸용).
     *
     * 선택 element 가 없으면 no-op.
     */
    fun beginTransform() {
        grabSnapshot = _selectedElement.value
        lastWallSlide = null
        dragIntent = _selectedElement.value
        _boundaryBlock.value = null
        // grab seed — ephemeral owner 를 committed owner 로 (재)고정 (재귀속의 시작 owner).
        _ephemeralOwnerPageId.value = _selectedElement.value?.let {
            editorViewModel.document.value.findOwnerPageId(it.id)
        }
    }

    /**
     * drag 완료(onDragEnd) — 실제 변환(move/resize/rotate)이 발생한 경우에만 ephemeral element 를
     * 단일 dispatch 로 commit, mode = SELECTED.
     *
     * # same-page vs cross-page commit
     *
     * committed owner([Document.findOwnerPageId])와 [ephemeralOwnerPageId] 를 비교하여:
     * - **same-page** (owner 불변 — move/resize/rotate) → [EditorCommand.ReplaceOverlay] 단일
     *   dispatch.
     * - **cross-page** (mid-drag band-crossing 으로 owner 재귀속됨) → [EditorCommand.RelocateOverlay]
     *   단일 dispatch. [EditorCommand.ReplaceOverlay] 는 대상 page 에 id 부재 시 NoOp 이라 owner page
     *   를 가로질러 relocate 하지 못하므로, remove→add 를 단일 원자 transaction 으로 수행하는 relocate
     *   command 로 commit 한다(single Undo entry + element-부재 중간상태 원천 제거).
     *
     * # 놓는 순간 page 안 평행 이동
     *
     * dispatch 직전 커밋할 element 의 잉크 경계를 ephemeral owner(relocate 면 도착 페이지) 사각형 안으로
     * 축별 평행 이동하고 ephemeral 도 그 인스턴스로 갱신합니다. 회전은 조작 중 clamp 하지 않으므로(회전
     * 각도 산출이 grab 시점 회전 중심을 pivot 으로 쓴다) 여기서 페이지 안으로 들어옵니다. 이동·리사이즈는
     * 조작 중에 이미 들어와 있어 이동량이 0 이고 같은 인스턴스를 그대로 커밋합니다 — grab 시점에 이미 밖이던
     * element 를 줄인 경우만 여기서 들어옵니다.
     *
     * # dirty-guard (변환 0 = dispatch 0)
     *
     * grab 후 한 번도 [move] / [resize] / [rotate] 가 호출되지 않은 경우 mode 는 SELECTED 로 남아
     * 있습니다(이동 0 tap-select 경로). 이때 ephemeral 은 grab 시점 그대로이므로 dispatch 를
     * 생략합니다 — 내용 동일 element 의 ReplaceOverlay 가 독립 Undo entry 를 쌓는 것을 차단
     * (ReplaceOverlay 는 id 존재 시 내용 동일해도 Success + bufferable=false 라 매 호출 1 entry).
     * MOVING / RESIZING / ROTATING 일 때만 변환이 있었으므로 dispatch 합니다. 다만 커밋할 element 가
     * grab 스냅샷과 **같은 인스턴스**면 생략합니다 — [rotate] 는 결과 회전이 grab 시점과 같으면 스냅샷 인스턴스를
     * 그대로 두므로(스냅으로 원래 각도에 돌아와 놓은 회전), 놓는 순간 평행 이동도 없으면 문서가 바뀌지 않습니다.
     * 이동 · 리사이즈는 매 프레임 새 인스턴스를 만들어 이 비교에 걸리지 않습니다.
     *
     * # owner page 식별 실패 시 핸들 무변동
     *
     * owner pageId 는 [Document.findOwnerPageId] 로 식별하며, null 이면 dispatch 0 (선택 ↔
     * document race 보존). 이 경우 engine 이 실행되지 않아 document 가 무변동이므로, 커밋되지 않은
     * ephemeral 미리보기를 grab 스냅샷으로 원복하여 핸들 SSoT 를 grab 시점(= document 와 정합되는
     * 마지막 상태) 으로 되돌립니다 — 미커밋 미리보기에 핸들이 고정되는 desync 차단.
     *
     * # ephemeral owner 인계 (clear 하지 않음)
     *
     * [ephemeralOwnerPageId] 는 여기서 clear 하지 않습니다 — 커밋 dispatch 는 동기로 끝나고
     * (editor Spec §11.6 `I-EE9`), 그동안 관찰자는 mode 가 아직 조작 중이라 그 emit 을 건너뜁니다. release
     * 직후 ephemeral owner 는 커밋 뒤 committed owner 와 같은 값이므로, ephemeral owner 를 유지한
     * 채 다음 committed document emit 에서 재정합 관찰자가 committed owner 로 재동기화(인계) 합니다.
     *
     * # crop 세션 안 release defer (single-commit-on-exit)
     *
     * CROPPING 중 release — crop 마크 · 회전 핸들 · crop rect 끌기 모두([ElementTransformMode.CROPPING] 은
     * [isTransforming] 에 포함) — 는
     * 여기서 dispatch 하지 않고 defer(early-return) 합니다 — crop 세션 커밋은 세션 종료 시 [commitCrop]
     * 이 same-page ReplaceOverlay 로 단독 담당하므로, 다중 핸들 release 마다 커밋되면 세션이 여러 Undo
     * entry 로 쪼개집니다. defer 로 crop 세션이 단일 Undo entry 로 통합됩니다. 회전 핸들 release 만은 돌린 crop rect 의
     * 잉크 경계를 owner 페이지 안으로 평행 이동해 ephemeral 에 둡니다(일반 회전의 놓는 순간과 같은 규칙 — 회전은 조작 중
     * clamp 하지 않는다. crop 마크 · crop rect 이동은 조작 중에 이미 페이지 안이라 하지 않는다).
     */
    fun finishTransform() {
        if (_mode.value == ElementTransformMode.CROPPING) {
            // crop 세션 안 release(crop 마크 · 회전 핸들 · crop rect) — 커밋은 commitCrop(세션 종료) 이 전담.
            // 회전 핸들 release 면 돌린 crop rect 의 잉크 경계를 owner 페이지 안으로 평행 이동한다(일반 회전과 같은 규칙 —
            // crop rect 와 이미지가 함께 옮겨진다, dispatch 없음). grabSnapshot 은 다음 crop 핸들 grab 을 위해 해제.
            if (_cropRotationDrag.value != null) {
                _selectedElement.value?.let { _selectedElement.value = placedInOwnerPage(it) }
            }
            grabSnapshot = null
            lastWallSlide = null
            dragIntent = null
            _cropRotationDrag.value = null
            _boundaryBlock.value = null
            return
        }
        val transformed = _mode.value.isTransforming
        if (transformed) {
            // 놓는 순간 잉크 경계를 (ephemeral) owner 페이지 안으로 평행 이동 — 회전은 조작 중 clamp 하지
            // 않으므로 여기서 들어오고, 이동·리사이즈는 이미 들어와 있어 같은 인스턴스다.
            val element = _selectedElement.value?.let { placedInOwnerPage(it) }
            if (element != null && element !== grabSnapshot) {
                _selectedElement.value = element
                val committedOwner = editorViewModel.document.value.findOwnerPageId(element.id)
                if (committedOwner != null) {
                    val ephemeralOwner = _ephemeralOwnerPageId.value
                    if (ephemeralOwner != null && ephemeralOwner != committedOwner) {
                        // cross-page 재귀속 발생 — element 가 committed owner 를 가로질러 새 band 로
                        // 넘어갔다. ReplaceOverlay 는 대상 page 에 id 부재 시 NoOp 이라 relocate 불가
                        // 하므로, remove→add 를 단일 원자 dispatch 하는 RelocateOverlay 로 commit 한다
                        // (single Undo entry, element-부재 중간상태 원천 제거).
                        editorViewModel.dispatch(
                            EditorCommand.RelocateOverlay(committedOwner, ephemeralOwner, element)
                        )
                    } else {
                        // same-page 이동/resize/rotate — ReplaceOverlay 단일 dispatch.
                        editorViewModel.dispatch(EditorCommand.ReplaceOverlay(committedOwner, element))
                    }
                } else {
                    // owner 미식별(NoOp) — document 무변동이므로 ephemeral 을 grab 시점으로 원복.
                    grabSnapshot?.let { _selectedElement.value = it }
                }
            }
            _mode.value = ElementTransformMode.SELECTED
        }
        grabSnapshot = null
        lastWallSlide = null
        dragIntent = null
        _boundaryBlock.value = null
    }

    /**
     * drag 취소(onDragCancel — 2-finger 등) — grab 스냅샷으로 ephemeral 원복, dispatch 0.
     *
     * 선택은 유지(mode = SELECTED) 하되 변환 미리보기만 원복합니다.
     *
     * # crop mid-drag 취소 (세션 유지)
     *
     * CROPPING 중 끌기(crop 마크 · 회전 핸들 · crop rect) 도중 취소가 발화하면, 그 끌기만 [grabSnapshot] 으로
     * 원복하되 mode 는 CROPPING 을 유지하여 crop 세션([cropSessionBase]) 을 이탈시키지 않습니다
     * (세션 전체 취소는 [cancelCrop]). 이 분기가 없으면 아래 공통 경로가 mode 를 SELECTED 로
     * 뒤집어 mid-drag 취소가 crop 세션을 이탈시키고 [cropSessionBase] 가 dangling 으로 남습니다.
     */
    fun cancelTransform() {
        if (_mode.value == ElementTransformMode.CROPPING) {
            grabSnapshot?.let { _selectedElement.value = it }
            grabSnapshot = null
            lastWallSlide = null
            dragIntent = null
            _cropRotationDrag.value = null
            _boundaryBlock.value = null
            return
        }
        val snapshot = grabSnapshot
        if (snapshot != null) {
            _selectedElement.value = snapshot
            // geometry 를 grab 시점(committed owner)으로 원복했으므로 ephemeral owner 도 committed
            // owner 로 원복 — 재귀속(rebaseOwner)이 앞서갔을 수 있으므로 document 무변동 진실로 되돌린다.
            _ephemeralOwnerPageId.value =
                editorViewModel.document.value.findOwnerPageId(snapshot.id)
            _mode.value = ElementTransformMode.SELECTED
        }
        grabSnapshot = null
        lastWallSlide = null
        dragIntent = null
        _boundaryBlock.value = null
    }

    // ==================== context menu 신호 트리거 ====================

    /**
     * context menu 요청 — longpress 검출 시 입력 레이어가 호출.
     *
     * @param elementId 메뉴 대상 element.
     */
    fun requestContextMenu(elementId: ElementId) {
        _contextMenuRequest.value = ContextMenuRequest(elementId)
    }

    /** context menu 요청 해제 (소비 측이 메뉴를 닫을 때 호출 — 항목 실행 뒤 · 밖 tap · back). */
    fun dismissContextMenu() {
        _contextMenuRequest.value = null
    }

    // ==================== Private helpers ====================

    /**
     * [enabledReorders] 산출 술어 — 선택 없음 `null`, 조작 중(
     * [ElementTransformMode.isTransforming]) 빈 집합, 그 밖은 [Document.enabledReorders] 위임.
     *
     * [combine] 블록과 `stateIn` 초기값 산출이 같은 판정을 공유하도록 분리한다(선언 순서상
     * `stateIn` 초기값이 [combine] 최초 emit 보다 먼저 산출되므로, 로직이 두 곳에 흩어지면
     * SSoT 가 깨진다).
     */
    private fun computeEnabledReorders(
        document: Document,
        selectedId: ElementId?,
        mode: ElementTransformMode
    ): Set<OverlayReorder>? = when {
        selectedId == null -> null
        mode.isTransforming -> emptySet()
        else -> document.enabledReorders(selectedId)
    }

    /**
     * [element] 의 잉크 경계([PageElement.inkBoundsEmu])를 ephemeral owner 페이지 사각형 안으로 축별 평행 이동한 element.
     *
     * 이미 들어 있으면 같은 인스턴스를 돌려줍니다. owner 페이지를 문서에서 찾지 못하면 옮기지
     * 않습니다(owner 미식별 — [finishTransform] 이 dispatch 0 으로 처리하는 경로).
     */
    private fun placedInOwnerPage(element: E): E {
        val ownerRect = ownerPageRect() ?: return element
        return placedIn(element, ownerRect)
    }

    /** [element] 의 잉크 경계를 [page] 사각형 안으로 축별 평행 이동한 element — 이미 안이면 같은 인스턴스. */
    private fun placedIn(element: E, page: RectEMU): E {
        val shift = placement.translationInto(element.inkBoundsEmu(), page)
        if (shift.x == 0L && shift.y == 0L) return element
        return rebuilder.rebuildMoved(element, Emu(shift.x), Emu(shift.y))
    }

    /**
     * grab-base total-delta 조작(리사이즈·crop)의 page 변 정지 — [build] 로 만든 후보의 잉크 경계가
     * [reference](grab 시점 element)보다 owner 페이지 밖으로 더 넘치면, 벽 쪽으로 미는 성분만 멈추고 다른 성분은
     * 포인터 변위([dx], [dy])를 그대로 따르는 변위의 후보를 쓴다 — 벽에 닿은 뒤 벽을 따라 미끄러진다
     * ([ElementPagePlacement.wallSlideDelta] 위임). 직전 프레임 결과([lastWallSlide])를 넘겨 접촉 동안 멈춘 성분을
     * 유지하고, 결과 이동을 포인터 이동의 두 배로 묶는다.
     *
     * page 안 조작은 항등이다. 회전 없는 도형은 닿은 축만 멈추고 다른 축은 포인터를 따른다. 회전 도형 · 이미지
     * 꼭짓점 · 회전 이미지 crop 도 벽에 닿은 꼭짓점을 벽 쪽으로 더 세게 미는 성분만 멈추고, 도형이 납작해져
     * 뒤집히는 구간도 그대로 통과하며, 두 벽에 모두 막히면 그 모서리에서 멈춘다.
     *
     * 허용 판정은 [ElementPagePlacement.overflowNotIncreased] — grab 시점에 이미 page 밖이던 element 도
     * 넘친 양을 줄이는 조작은 막지 않는다. `build.at(0, 0)` 은 grab 시점과 같은 기하라 허용된다 — 예외는
     * scale≠1 로 저장된 이미지의 리사이즈다. 리사이즈가 scale 을 identity 로 되돌리므로
     * ([ImageElementRebuilder.rebuildResized]) `build.at(0, 0)` 부터 grab 시점과 기하가 다르고, 그 결과가
     * 더 넘치면 solver 가 허용되는 변위를 찾지 못할 수 있다 — 그때는 원점 변위(넘친 채)를 돌려주고, 놓는
     * 순간의 평행 이동([finishTransform])이 page 안으로 들인다. owner 페이지를 찾지 못하면 줄이지 않는다.
     */
    private fun fitTotalDelta(dx: Emu, dy: Emu, reference: E, build: CandidateAt<E>): E {
        val ownerRect = ownerPageRect()
        if (ownerRect == null) {
            _boundaryBlock.value = null
            return build.at(dx, dy)
        }
        val slide = placement.wallSlideDelta(
            dx, dy, reference.inkBoundsEmu(), ownerRect, { x, y -> build.at(x, y).inkBoundsEmu() }, lastWallSlide
        )
        lastWallSlide = slide
        val result = build.at(Emu(slide.delta.x), Emu(slide.delta.y))
        _boundaryBlock.value = ownerBlock(slide.blocked, result)
        return result
    }

    /**
     * 변위 → 후보 element — [fitTotalDelta] 의 후보 함수. 함수 타입 대신 함수형 인터페이스라 [Emu] 인자가 감싸지지 않는다.
     */
    private fun interface CandidateAt<E> {
        /** 변위 ([dx], [dy]) (EMU) 를 grab 시점 element 에 적용한 후보. */
        fun at(dx: Emu, dy: Emu): E
    }

    /**
     * 이동의 막힘 상태 — clamp 전 위치 [intent] 의 잉크 경계가 ephemeral owner 페이지 벽에 막히는 변으로
     * ([ElementPagePlacement.blockedSides]), 접촉 경계는 페이지 안으로 들인 결과 [placed] 다. owner 페이지가 없으면 null.
     */
    private fun translationBlock(intent: E, placed: E): BoundaryBlock? {
        val ownerRect = ownerPageRect() ?: return null
        return ownerBlock(placement.blockedSides(intent.inkBoundsEmu(), ownerRect), placed)
    }

    /** 막힌 변 [sides] 와 결과 [result] 로 만든 ephemeral owner 의 막힘 상태 — 막힌 변이 없거나 owner 가 없으면 null. */
    private fun ownerBlock(sides: PageSides, result: E): BoundaryBlock? {
        if (sides.isEmpty) return null
        val ownerId = _ephemeralOwnerPageId.value ?: return null
        return BoundaryBlock(ownerId, sides, result.inkBoundsEmu())
    }

    /** ephemeral owner 페이지 사각형 (page-local EMU) — owner 미설정·문서에 없으면 null. */
    private fun ownerPageRect(): RectEMU? {
        val ownerId = _ephemeralOwnerPageId.value ?: return null
        val page = editorViewModel.document.value.findPage(ownerId) ?: return null
        return page.pageSettings.pageSize.toRectEMU()
    }

    /**
     * Document traversal 로 [id] 의 [E] 조회 (없으면 null).
     */
    private fun findElement(document: Document, id: ElementId): E? {
        for (page in document.pages) {
            for (overlay in page.overlays) {
                if (overlay.id == id && elementType.javaObjectType.isInstance(overlay)) {
                    @Suppress("UNCHECKED_CAST")
                    return overlay as E
                }
            }
        }
        return null
    }

    // ==================== document 재정합 관찰자 ====================

    /**
     * document StateFlow 재정합 — Undo/Redo 등으로 document 가 갱신될 때 선택 핸들을 되돌려진
     * 진실로 재동기화합니다(stale 핸들 방지).
     *
     * - **변환 활성**([ElementTransformMode.isTransforming] — MOVING/RESIZING/ROTATING/CROPPING)
     *   중에는 ephemeral 미리보기가 우선이므로 재정합을 건너뜁니다(live preview 무간섭). 물리
     *   동시 입력 시 미커밋 ephemeral 이 document 로 덮이는 꼬임을 차단합니다.
     * - **IDLE/SELECTED** 에서는 document 를 권위 source 로 삼아 [selectedId] 로 재해결하여
     *   [selectedElement] 를 갱신하고 [ephemeralOwnerPageId] 를 committed owner 로 재동기화합니다
     *   (cross-page relocate commit 인계 지점 — ephemeral owner override 를 되돌려진 진실로 정합).
     *   element 가 document 에서 사라지면(예: Undo of insert) 선택을 해제합니다.
     *
     * 포인터 입력에서 오는 release 의 커밋 emit 은 mode 가 아직 조작 중일 때 도착해 건너뛰어집니다.
     * 다른 즉시 실행 구간 안에서 불려 커밋이 mode 전이 뒤에 반영되더라도, 커밋된 element 는
     * ephemeral 과 같은 인스턴스로 교체·부착되므로 재정합 결과가 같습니다 — 되돌아가는 재정합이
     * 없습니다(flicker 0). 핸들을 실제로 이동시키는 emit 은 Undo 등 그 뒤의 문서 변경뿐입니다.
     *
     * 본 관찰자는 상태 property 선언 이후(클래스 말미)에 배치되어, 첫 emit 동기 전달 시 미초기화
     * property 접근을 차단합니다.
     */
    init {
        editorViewModel.document
            .onEach { document ->
                if (_mode.value.isTransforming) {
                    return@onEach
                }
                val id = _selectedId.value ?: return@onEach
                val resolved = findElement(document, id)
                if (resolved == null) {
                    deselect()
                } else {
                    _selectedElement.value = resolved
                    // ephemeral owner override 를 committed owner(문서 진실)로 재동기화 —
                    // cross-page relocate commit 인계 및 idle stale owner 잔류 차단.
                    _ephemeralOwnerPageId.value = document.findOwnerPageId(id)
                }
            }
            .launchIn(scope)
    }

    private companion object {
        /** 자르기 모드 crop rect 회전에서 적용 각도를 0 으로 볼 한계(도) — 저장 값의 부동소수 잡음이 미세 회전이 되지 않게. */
        const val CROP_RECT_ROTATION_EPSILON_DEGREES: Double = 1e-6
    }
}
