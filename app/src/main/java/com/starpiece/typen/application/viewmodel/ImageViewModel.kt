package com.starpiece.typen.application.viewmodel

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starpiece.typen.BuildConfig
import com.starpiece.typen.application.viewmodel.element.BoundaryBlock
import com.starpiece.typen.application.viewmodel.element.ContextMenuRequest
import com.starpiece.typen.application.viewmodel.element.ElementTransformController
import com.starpiece.typen.application.viewmodel.element.ElementTransformMode
import com.starpiece.typen.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.typen.core.document.OverlayReorder
import com.starpiece.typen.core.document.body.ImageLod
import com.starpiece.typen.core.document.body.ImageLodEncoder
import com.starpiece.typen.core.document.body.MediaBody
import com.starpiece.typen.core.document.body.MediaBodyKey
import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.core.document.image.ImageStyle
import com.starpiece.typen.core.document.image.MediaBytes
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.ImageElement
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.layout.PageTextLayout
import com.starpiece.typen.core.layout.crop.CropRotationDrag
import com.starpiece.typen.core.rendering.image.ImageDownscale
import com.starpiece.typen.core.rendering.image.ImageIntake
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.image.ImageEngine
import com.starpiece.typen.domain.image.ImagePlacement
import com.starpiece.typen.platform.logging.api.Logger
import com.starpiece.typen.platform.logging.api.NoOpLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.starpiece.typen.core.document.body.BodyKey
import com.starpiece.typen.core.layout.ElementPagePlacement
import com.starpiece.typen.core.layout.crop.ImageCropGeometry

/**
 * 이미지 생성 상태 — 삽입(insertion) 라이프사이클 전용.
 *
 * 선택 / 이동 / 크기 조절 / 회전 등 *조작* 상태는 [ElementTransformController.mode]
 * ([ElementTransformMode]) 가 소유합니다. 본 enum 은 이미지 *삽입* 의 상태만 보유합니다 —
 * 삽입은 controller 책임이 아니므로 VM-local 로 분리합니다.
 *
 * 전이: `IDLE → INSERTING → PLACING → IDLE`. 배치 중 이미지를 다시 고르면
 * `PLACING → INSERTING → PLACING` 이고, 새 이미지를 읽지 못하면 원래 상태(대기 이미지가 있으면
 * `PLACING`, 없으면 `IDLE`)로 돌아갑니다.
 */
enum class ImageInsertMode {
    /** 삽입 없음 (조작 상태는 [ElementTransformController.mode] 참조). */
    IDLE,

    /** 고른 이미지를 읽는 중 (URI 로딩 → 원본 크기 환산 → LOD 인코딩 → 원본 키 발급 · 원본 고정). 고스트·확정은 무시된다. */
    INSERTING,

    /** 배치 모드 — 고른 이미지가 대기 중이고 사용자가 놓을 위치를 누르기를 기다린다. */
    PLACING
}

/**
 * 배치 준비([ImageViewModel.prepareImagePlacement])가 끝난 모양 — 편집 화면이 사용자에게 알릴지를 가른다.
 */
enum class PlacementPrepareResult {
    /** 대기 이미지가 새 이미지로 바뀌었다(배치 모드). */
    PREPARED,

    /**
     * 고른 이미지를 받아들이지 못했다 — 읽기 실패 · 빈 바이트 · 형식 판별 · 디코드 불가 · LOD 를 만들 수 없음. 이전 대기
     * 이미지는 그대로다.
     */
    UNREADABLE,

    /** 읽는 도중 취소됐다(배치 취소 · 화면 이탈). */
    CANCELLED
}

/**
 * 배치 모드의 대기 이미지 — 골랐지만 아직 문서에 넣지 않은 이미지.
 *
 * 원본 바이트는 현재 문서의 본문 저장소가 [body] 키로 쥔다(고를 때 고정) — 고스트와 확정 element 가 같은 키를 쓰므로
 * 고스트를 문서 밖에서도 같은 렌더러로 그릴 수 있다. 확정되지 않고 끝나면 대기 이미지와 고스트를 함께 놓아 키가
 * 어디에서도 도달 불가능해지게 한다 — 저장소는 키를 약하게 쥐므로 원본도 함께 풀린다.
 *
 * @property body 고른 이미지의 원본 키 — 새로 발급한 참조 키(`media/img-{uuid}.{ext}`).
 * @property lod 고른 순간 원본에서 만든 LOD.
 * @property mimeType MIME 타입 — 수용 포트가 받아들인 형식의 MIME
 *   ([com.starpiece.typen.core.document.format.MediaFormat.mimeType]).
 * @property natural 원본 크기 원점 사각형 — [ImagePlacement.naturalSize] 를 고른 시점에 한 번 구한 값.
 */
data class PendingImagePlacement(
    val body: MediaBodyKey,
    val lod: ImageLod,
    val mimeType: String,
    val natural: RectEMU
)

/**
 * 배치 고스트 — 대상 페이지와, 지금 놓으면 들어갈 이미지(문서 밖 임시 인스턴스).
 *
 * @property pageId 고스트가 놓인 페이지.
 * @property element 확정과 같은 산식([ImagePlacement.place])으로 만든 이미지 — 문서에는 없다.
 */
data class PlacementGhost(
    val pageId: PageId,
    val element: ImageElement
)

/**
 * 이미지 상태 관리 ViewModel — Page-First Domain Model.
 *
 * # 책임 분리
 *
 * 공통 조작(선택 / 이동 / 크기 조절 / 회전 / 삭제 / 순서 조정 + dispatch 환류 + 선택 상태)은
 * [ElementTransformController] 가 단일 소유(SSoT)하며, 본 ViewModel 은 controller 를 멤버로
 * 보유하고 공통 표면을 forwarding 합니다. ViewModel 잔존 책임은 이미지 *고유* 영역입니다:
 *
 * - **이미지 삽입 (생성)** — 배치 모드로 나뉜다. 준비([prepareImagePlacement] — SAF Content URI
 *   로딩 → 수용(형식 판별 · 픽셀 크기 · 필요하면 다시 부호화) → 원본 크기 환산 → LOD 생성 → 원본 키 발급 · 원본 고정,
 *   받아들이지 못하면 [PlacementPrepareResult.UNREADABLE]) → 배치
 *   (사용자가 누른 페이지·지점으로 [updatePlacementGhost] 고스트 갱신) → 확정([commitPlacement] —
 *   [ImagePlacement.place] 산출 → [ImageEngine.buildImage] → [EditorCommand.AddOverlay] dispatch →
 *   선택) 또는 취소([cancelPlacement] — 대기 이미지 · 고스트를 놓는다).
 * - **선택 이미지 스타일 변경** — style 교체 element 산출 + [ElementTransformController.replace]
 *   경유 단일 [EditorCommand.ReplaceOverlay] dispatch ([updateSelectedImageStyle]).
 *
 * # 상태 소유권
 *
 * 선택 상태([selectedImageId] / [selectedImageElement]) · 조작 mode([imageMode]) · 겹침 층 순서
 * 활성 집합([imageEnabledReorders]) · context menu 신호([contextMenuRequest]) 는 [ElementTransformController]
 * 가 소유하고 ViewModel 은 read-only forward 합니다. ViewModel 은 자체 선택 / 조작 MutableStateFlow
 * 를 보유하지 않습니다 (이중 소유 차단).
 *
 * # 조작 forwarding 규약
 *
 * - 선택 / 해제 ([selectImage] / [deselectImage]) 는 thin forward 입니다 (Image 는 Shape 와 달리
 *   선택 부가 hook 없음).
 * - 이동 / 크기 조절 / 회전은 ViewModel 메서드를 거치지 않습니다 — 입력 레이어가 [transformController] 를
 *   grab 에서 [ElementTransformController.beginTransform], 프레임마다 `move` / `resize` / `rotate`
 *   (ephemeral 갱신, dispatch 0), release 에서 [ElementTransformController.finishTransform] 으로 구동합니다.
 *   변환이 있었으면 `finishTransform` 이 단일 [EditorCommand.ReplaceOverlay](조작 중 owner 페이지가 바뀐
 *   이동은 [EditorCommand.RelocateOverlay])로 커밋하고, 변환이 없었으면 dispatch 하지 않습니다.
 * - 순서 조정 ([reorderSelectedImage]) 은 [ElementTransformController.reorder] 의 thin forward 로, 단일
 *   [EditorCommand.ReorderOverlay] dispatch 로 정합됩니다.
 *
 * # 수용 · 원본 키 발급 · 고정
 *
 * 고른 바이트는 [imageIntake] 가 받아들인다 — 형식을 바이트로 판별해 [com.starpiece.typen.core.document.format.MediaFormat]
 * 셋 중 하나면 그대로, 그 밖은 셋 중 하나로 다시 부호화한다(문서 선택기가 알려 준 MIME 은 쓰지 않는다). 받아들인 형식으로
 * 원본 키([BodyKey.newMedia] — `media/img-{uuid}.{ext}` 명명 규칙)를 발급하고, 원본을 현재 문서의 본문 저장소에
 * 고정하며([EditorViewModel.bodyPinning]), 그 자리에서 LOD 를 만든다.
 *
 * @property imageEngine 이미지 빌더 엔진 (DIP — interface 의존, builder-only 책임).
 * @property editorViewModel [EditorCommand] dispatch + [Document] 상태 SSoT.
 * @property contentResolver Content URI 의 바이트를 읽는다 (SAF).
 * @property imageIntake 고른 바이트를 `.typen` 이 담는 원본으로 받아들이는 포트 (형식 판별 · 다시 부호화).
 * @property imageLodEncoder 고른 이미지의 LOD 를 만드는 인코더.
 * @property placement 삽입 사각형을 페이지 안에 넣는 산식 — [ImagePlacement.place] 와 요소 변형 제어에 넘긴다.
 * @param cropGeometry 이미지 자르기 산식 — 요소 변형 제어에 넘긴다.
 * @property logger 이미지 준비 · 배치 진행과 실패를 남기는 로깅 포트.
 *
 * @see ImageElement
 * @see ElementTransformController
 * @see EditorCommand.AddOverlay
 * @see EditorViewModel
 */
class ImageViewModel(
    private val imageEngine: ImageEngine,
    private val editorViewModel: EditorViewModel,
    private val contentResolver: ContentResolver,
    private val imageIntake: ImageIntake,
    private val imageLodEncoder: ImageLodEncoder,
    private val placement: ElementPagePlacement,
    cropGeometry: ImageCropGeometry,
    private val logger: Logger = NoOpLogger,
) : ViewModel() {

    companion object {
        private const val TAG = "ImageViewModel"
    }

    // ==================== 공통 조작 controller (VM-local 생성, Koin 무변경) ====================

    private val controller = ElementTransformController(
        editorViewModel = editorViewModel,
        rebuilder = ImageElementRebuilder(),
        elementType = ImageElement::class,
        placement = placement,
        cropGeometry = cropGeometry,
        scope = viewModelScope
    )

    /**
     * 공통 조작 controller — 입력 레이어의 조작 라이프사이클(drag-loop) 직접 구동 + 합성 site
     * 의 [com.starpiece.typen.application.viewmodel.element.ElementControllerSet] 조립용.
     *
     * Image 는 선택 부가 hook 이 없어 [selectImage] 가 raw `select` 의 thin forward 이나, 합성
     * site 의 콜백 일관성(Shape 와 동형) 을 위해 set 조립 시 [selectImage] / [deselectImage] 를
     * 콜백으로 주입합니다.
     */
    val transformController: ElementTransformController<ImageElement> get() = controller

    // ==================== 조작 상태 (controller 소유, read-only forward) ====================

    /** 선택된 이미지의 [ElementId] (없으면 null) — controller 소유. */
    val selectedImageId: StateFlow<ElementId?> = controller.selectedId

    /** 선택된 이미지 element (핸들 SSoT, 없으면 null) — controller 소유. */
    val selectedImageElement: StateFlow<ImageElement?> = controller.selectedElement

    /** 공통 조작 상태 머신 (IDLE / SELECTED / MOVING / RESIZING / ROTATING / CROPPING) — controller 소유. */
    val imageMode: StateFlow<ElementTransformMode> = controller.mode

    /**
     * 자르기 모드에서 회전 핸들을 끄는 동안의 핸들 표시 입력 (끌지 않을 때 null) — controller 소유. 끌기를 시작하고 끝낼 때
     * 바뀌는 값이라 소비자는 그리기 단계에서만 읽는다(화면 구성을 다시 하지 않게).
     */
    val cropRotationDrag: StateFlow<CropRotationDrag?> = controller.cropRotationDrag

    /**
     * 선택 이미지 조작(이동 · 리사이즈 · crop 마크 · crop rect 이동)이 owner 페이지 벽에 막힌 동안의 막힘 상태(없으면 null) —
     * controller 소유. 편집 화면 경계 막힘 레이어가 그리기 단계에서 읽는다.
     */
    val imageBoundaryBlock: StateFlow<BoundaryBlock?> = controller.boundaryBlock

    /**
     * 선택 이미지가 겹침 층 안에서 지금 받을 수 있는 [OverlayReorder] 집합 (없으면 `null`) —
     * controller 소유. INSERT 탭 순서 섹션 · 컨텍스트 메뉴 순서 4항목의 활성 판정에 쓴다.
     */
    val imageEnabledReorders: StateFlow<Set<OverlayReorder>?> = controller.enabledReorders

    /**
     * 선택 이미지의 ephemeral owner [PageId] (없으면 null) — controller 소유.
     *
     * cross-page 재귀속 override 채널로, ephemeral 렌더 레이어가 owner page 의 원점 주입에
     * 사용한다. idle fallback 은 소비자가 `?: document.findOwnerPageId(id)` 로 결합한다.
     */
    val imageEphemeralOwnerPageId: StateFlow<PageId?> = controller.ephemeralOwnerPageId

    /**
     * longpress context menu 요청 신호 — controller 소유. 소비는 Editor 화면이다(EditorScreen 이
     * 수집해 액션 hub 로 잇고, EditorCanvas 가 메뉴를 표시한다).
     */
    val contextMenuRequest: StateFlow<ContextMenuRequest?> = controller.contextMenuRequest

    // ==================== 삽입(생성) 상태 (VM-local) ====================

    private val _insertMode = MutableStateFlow(ImageInsertMode.IDLE)
    /** 이미지 *삽입* 상태 — 조작 상태는 [imageMode] 참조. */
    val insertMode: StateFlow<ImageInsertMode> = _insertMode.asStateFlow()

    private val _pendingPlacement = MutableStateFlow<PendingImagePlacement?>(null)

    /**
     * 배치 모드의 대기 이미지 (없으면 null) — 배치 모드의 유일 권위다: 배치 모드 = 이 값이 null 이 아님.
     *
     * ViewModel 상태라 구성 변경(재생성)에는 이어지고, 프로세스가 종료되면 새 ViewModel 이 null 로
     * 시작해 배치 모드도 저절로 끝난다.
     */
    val pendingPlacement: StateFlow<PendingImagePlacement?> = _pendingPlacement.asStateFlow()

    private val _placementGhost = MutableStateFlow<PlacementGhost?>(null)

    /** 배치 고스트 (없으면 null) — 사용자가 페이지를 누르고 있는 동안만 있다. */
    val placementGhost: StateFlow<PlacementGhost?> = _placementGhost.asStateFlow()

    /** 진행 중인 이미지 읽기 — [cancelPlacement] 가 취소한다. Main 에서만 읽고 쓴다. */
    private var loadJob: Job? = null

    /**
     * 이미지 읽기 세대 — 읽기를 시작하거나 취소할 때마다 올린다. 취소된 읽기의 마무리(`finally`)가 늦게
     * 돌아도 그 사이 새로 시작한 읽기의 상태를 덮어쓰지 않도록, 마무리는 자기 세대가 현재일 때만 상태를
     * 바꾼다. Main 에서만 읽고 쓴다.
     */
    private var loadGeneration = 0L

    // ==================== 이미지 삽입 (생성, 고유) ====================

    /**
     * 고른 이미지로 배치 모드에 들어간다 — SAF Content URI 의 바이트를 읽어 [imageIntake] 로 받아들이고, 원본 크기를
     * 환산하고 LOD 를 만들어 [pendingPlacement] 에 둔다. 원본은 현재 문서의 본문 저장소에 고정한다. 문서는 바꾸지
     * 않는다.
     *
     * [insertMode] 가 [ImageInsertMode.INSERTING] 이면(이미 읽는 중) 무시한다([onComplete] 도 부르지 않는다). 배치 모드
     * 중에 다시 부르면 새 이미지를 **읽는 데 성공한 뒤에** 대기 이미지를 교체한다(이전 대기 이미지는 놓는다) — 새
     * 이미지를 읽지 못하면 이전 대기 이미지를 그대로 둔다.
     *
     * 고른 순간 LOD 를 만들 수 없으면([ImageLod.Undecodable] — 크기는 읽혀도 전체 디코드가 실패한 손상 · 메모리 부족)
     * 받아들이지 못한 것으로 본다 — 방금 고른 이미지를 디코드 불가 자리 표시로 넣지 않는다. 이때 원본 키를 발급하지
     * 않으므로 원본도 고정되지 않는다.
     *
     * 비동기 처리 흐름:
     * 1. insertMode = INSERTING (고스트 해제).
     * 2. Content URI → 바이트 → [ImageIntake.accept](형식 판별 · 필요하면 다시 부호화) (IO thread).
     * 3. 원본 크기 [ImagePlacement.naturalSize](긴 변 상한 [ImageDownscale.targetSize] 적용 픽셀) · LOD 생성
     *    ([imageLodEncoder] — IO thread, 디코드 불가면 여기서 끝) · 원본 키 발급([BodyKey.newMedia] — 받아들인 형식) ·
     *    원본 고정.
     * 4. [pendingPlacement] 교체.
     * 5. insertMode = PLACING (대기 이미지가 없으면 IDLE).
     *
     * @param contentUri SAF 에서 반환된 Content URI.
     * @param onComplete 읽기가 끝나면 결과([PlacementPrepareResult])를 전달한다 — 성공 [PlacementPrepareResult.PREPARED],
     *   받아들이지 못함 · 예외 [PlacementPrepareResult.UNREADABLE], 취소 [PlacementPrepareResult.CANCELLED].
     */
    fun prepareImagePlacement(contentUri: Uri, onComplete: (PlacementPrepareResult) -> Unit = {}) {
        if (_insertMode.value == ImageInsertMode.INSERTING) {
            logger.warning(TAG, "prepareImagePlacement() ignored: insertMode=${_insertMode.value}")
            return
        }

        _insertMode.value = ImageInsertMode.INSERTING
        _placementGhost.value = null
        val generation = ++loadGeneration

        loadJob = viewModelScope.launch {
            var result = PlacementPrepareResult.UNREADABLE
            try {
                val accepted = withContext(Dispatchers.IO) {
                    readBytes(contentUri)?.let { imageIntake.accept(MediaBytes(it)) }
                }

                if (accepted != null) {
                    // 긴 변 상한을 넘으면 줄인 픽셀 크기로 원본 크기를 정한다 — 비트맵 디코드도 같은 산식(ImageDownscale)으로
                    // 같은 목표 크기를 만들므로, 원본 크기 환산에 넣는 픽셀 값과 디코드한 비트맵의 픽셀 크기가 같다.
                    val target = ImageDownscale.targetSize(accepted.pixelSize)
                    val natural = ImagePlacement.naturalSize(target.width, target.height)
                    val body = MediaBody(accepted.bytes)
                    // LOD 는 원본이 생기는 순간 만든다 — 디코드 · 인코드라 IO 에서.
                    val lod = withContext(Dispatchers.IO) { imageLodEncoder.encode(body) }
                    if (lod is ImageLod.Undecodable) {
                        // 크기는 읽혔지만 전체 디코드가 실패했다 — 키를 발급하지 않아 원본도 고정되지 않는다.
                        logger.error(TAG, "Picked image is undecodable (LOD): $contentUri")
                        return@launch
                    }
                    val key = BodyKey.newMedia(accepted.format)
                    editorViewModel.bodyPinning.pin(key, body)

                    val previous = _pendingPlacement.value
                    _pendingPlacement.value = PendingImagePlacement(key, lod, accepted.format.mimeType, natural)
                    result = PlacementPrepareResult.PREPARED

                    if (BuildConfig.DEBUG) {
                        logger.debug(
                            TAG,
                            "prepareImagePlacement: pending referenceKey=${key.raw}, mime=${accepted.format.mimeType}, " +
                                "size=${target.width}x${target.height}, natural=${natural.width}x${natural.height}EMU, " +
                                "bytes=${accepted.bytes.size}B, lod=${lod::class.simpleName}, replaced=${previous?.body?.raw}"
                        )
                    }
                } else {
                    logger.error(TAG, "Failed to read or accept image from URI: $contentUri")
                }
            } catch (e: CancellationException) {
                result = PlacementPrepareResult.CANCELLED
                throw e
            } catch (e: Exception) {
                logger.error(TAG, "Image placement preparation failed", e)
            } finally {
                if (generation == loadGeneration) {
                    _insertMode.value =
                        if (_pendingPlacement.value != null) ImageInsertMode.PLACING else ImageInsertMode.IDLE
                    loadJob = null
                }
                onComplete(result)
            }
        }
    }

    /**
     * 배치 고스트를 [pageId] 의 [center] 에 둔다 — 확정과 같은 산식([ImagePlacement.place])으로 지금
     * 놓으면 들어갈 사각형을 구한다. [pageId] 가 현재 문서에 없으면 고스트를 거둔다.
     *
     * 배치 모드([ImageInsertMode.PLACING])가 아니면 무시한다.
     *
     * @param pageId 포인터가 놓인 페이지.
     * @param center 고스트 중심 — [pageId] 기준 page-local EMU. 페이지 밖(음수 포함)이어도 된다.
     * @param layoutEngine 현 편집 세대의 [PageTextLayout] — 본문 영역 산출에만 쓰고 보관하지 않는다.
     */
    fun updatePlacementGhost(pageId: PageId, center: PointEMU, layoutEngine: PageTextLayout) {
        val pending = _pendingPlacement.value ?: return
        if (_insertMode.value != ImageInsertMode.PLACING) return

        val bounds = placementBounds(pending, pageId, center, layoutEngine)
        _placementGhost.value = bounds?.let {
            PlacementGhost(pageId, imageEngine.buildImage(pending.body, pending.lod, pending.mimeType, it))
        }
    }

    /** 배치 고스트만 거둔다 — 배치 모드는 유지한다(두 번째 손가락 승격 · 입력 코루틴 취소). */
    fun clearPlacementGhost() {
        _placementGhost.value = null
    }

    /**
     * 대기 이미지를 [pageId] 의 [center] 에 확정한다 — **떼는 순간의 현재 문서로** 대상 페이지와 배치를
     * 다시 구해 [EditorCommand.AddOverlay] (`Target.Page(pageId)`) 하나로 넣고(Undo 1 단위), 배치 모드를
     * 끝낸 뒤 새 이미지를 선택한다. 끄는 도중 Undo 등으로 문서가 바뀌어도 고스트와 결과가 어긋나지 않는다.
     *
     * [pageId] 가 현재 문서에 없으면 확정하지 않고 고스트만 거둔다(배치 모드 유지 — 사용자가 다시
     * 누른다). 배치 모드([ImageInsertMode.PLACING])가 아니면 무시한다.
     *
     * 입력 콜백(Main)에서 불리며, dispatch 는 반환 전에 결과를 반영하므로(editor Spec §11.6 `I-EE9`)
     * 뒤이은 선택이 새 이미지를 찾는다.
     *
     * @param pageId 떼는 순간 고스트가 놓인 페이지.
     * @param center 고스트 중심 — [pageId] 기준 page-local EMU.
     * @param layoutEngine 현 편집 세대의 [PageTextLayout] — 본문 영역 산출에만 쓰고 보관하지 않는다.
     */
    fun commitPlacement(pageId: PageId, center: PointEMU, layoutEngine: PageTextLayout) {
        val pending = _pendingPlacement.value ?: return
        if (_insertMode.value != ImageInsertMode.PLACING) return

        val bounds = placementBounds(pending, pageId, center, layoutEngine) ?: run {
            logger.warning(TAG, "commitPlacement: page ${pageId.raw} not found — ghost cleared, placement kept")
            _placementGhost.value = null
            return
        }
        val element = imageEngine.buildImage(pending.body, pending.lod, pending.mimeType, bounds)

        editorViewModel.dispatch(
            EditorCommand.AddOverlay(EditorCommand.AddOverlay.Target.Page(pageId), element)
        )
        _pendingPlacement.value = null
        _placementGhost.value = null
        _insertMode.value = ImageInsertMode.IDLE

        if (BuildConfig.DEBUG) {
            logger.debug(
                TAG,
                "commitPlacement: dispatched AddOverlay(target=page ${pageId.raw}, " +
                    "elementId=${element.id.raw}, referenceKey=${pending.body.raw}, bounds=$bounds)"
            )
        }

        controller.select(element.id)
    }

    /**
     * 배치 모드를 취소한다 — 진행 중인 읽기를 취소하고, 대기 이미지와 고스트를 함께 놓는다. 그 이미지의
     * 바이트는 문서에 한 번도 들어가지 않았으므로 이 두 참조가 마지막이다 — 놓는 즉시 도달 불가능해지고
     * 다음 GC 에서 해제된다. 문서는 바뀌지 않는다. 대기 이미지도 읽기도 없으면 아무 일도 하지 않는다.
     */
    fun cancelPlacement() {
        loadGeneration++
        loadJob?.cancel()
        loadJob = null
        _pendingPlacement.value = null
        _placementGhost.value = null
        _insertMode.value = ImageInsertMode.IDLE
    }

    /**
     * 편집 화면을 떠나 ViewModel 이 버려질 때(AppBar 뒤로가기 등 배치 취소 입력을 거치지 않는 이탈) 대기
     * 이미지와 고스트를 놓는다.
     */
    override fun onCleared() {
        cancelPlacement()
        super.onCleared()
    }

    /**
     * 현재 문서의 [pageId] 페이지에 [pending] 을 [center] 중심으로 놓을 사각형 — 없는 페이지면 null.
     */
    private fun placementBounds(
        pending: PendingImagePlacement,
        pageId: PageId,
        center: PointEMU,
        layoutEngine: PageTextLayout
    ): RectEMU? {
        val page = editorViewModel.document.value.findPage(pageId) ?: return null
        return ImagePlacement.place(
            natural = pending.natural,
            center = center,
            page = page.pageSettings.pageSize.toRectEMU(),
            contentArea = layoutEngine.computeContentArea(page.pageSettings),
            placement = placement
        )
    }

    // ==================== 이미지 선택/해제 (controller forward) ====================

    /**
     * 이미지 선택 — [ElementTransformController.select] forward.
     *
     * crop 편집 중(CROPPING) 타 element 로 전환하는 경우 [ElementTransformController.commitCrop] 을
     * 선행해 진행 중 crop 세션을 단일 ReplaceOverlay 로 커밋한 뒤 선택을 전환한다 (crop 종료 트리거
     * 집합 중 '타 element select'). CROPPING 이 아니면 commitCrop 은 no-op 이라 일반 선택은 무영향.
     */
    fun selectImage(imageId: ElementId) {
        controller.commitCrop()
        controller.select(imageId)
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "selectImage: ${imageId.raw}")
        }
    }

    /**
     * 이미지 선택 해제 — [ElementTransformController.deselect] forward.
     *
     * crop 편집 중(CROPPING) 선택 해제(빈 영역 tap / cross-type 전환)는
     * [ElementTransformController.commitCrop] 을 선행해 진행 중 crop 세션을 커밋한 뒤 해제한다
     * (crop 종료 트리거 집합 중 'deselect'). CROPPING 이 아니면 commitCrop 은 no-op.
     */
    fun deselectImage() {
        controller.commitCrop()
        controller.deselect()
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "deselectImage")
        }
    }

    /**
     * 선택된 이미지 삭제 — [ElementTransformController.delete] 위임 (단일 RemoveOverlay dispatch +
     * deselect).
     */
    fun deleteSelectedImage() {
        controller.delete()
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "deleteSelectedImage")
        }
    }

    /**
     * 선택된 이미지를 겹침 층 안에서 [reorder] 방향으로 옮긴다 — [ElementTransformController.reorder]
     * 위임 (단일 ReorderOverlay dispatch).
     */
    fun reorderSelectedImage(reorder: OverlayReorder) {
        controller.reorder(reorder)
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "reorderSelectedImage: $reorder")
        }
    }

    /**
     * context menu 신호 소거 — [ElementTransformController.dismissContextMenu] 위임
     * ([contextMenuRequest] 를 null 로 set).
     *
     * 메뉴 닫기 트리거 (액션 완료 / 외부 tap / back / 선택 해제) 가 controller 의 신호 소거를 VM
     * 메서드 경유로 호출하도록 캡슐화한다 — UI 가 [transformController] 를 직접 노출받지 않고
     * VM 표면 (삭제 메서드와 동일 일관성) 으로 닫기를 위임한다.
     */
    fun dismissContextMenu() {
        controller.dismissContextMenu()
    }

    // ==================== 이미지 crop 편집 (진입/종료 forward) ====================

    /**
     * crop 편집 진입 — [ElementTransformController.enterCropMode] forward.
     *
     * 선택 이미지를 [ElementTransformMode.CROPPING] 으로 전환합니다 (dispatch 0). 진입 후 crop 핸들
     * drag 는 입력 레이어가 controller 를 프레임별로 직접 구동하며(`controller.crop`), 세션 커밋은
     * [commitImageCrop] 이 단독으로 담당합니다(single-commit-on-exit). 선택 이미지가 없으면 no-op.
     */
    fun beginImageCrop() {
        controller.enterCropMode()
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "beginImageCrop")
        }
    }

    /**
     * crop 편집 커밋 — [ElementTransformController.commitCrop] forward.
     *
     * crop 세션 종료 트리거 중 **패널 crop 토글 off** 가 본 메서드를 호출합니다. 나머지 종료
     * 트리거(deselect / 타 element select)는 [selectImage] / [deselectImage] 가
     * [ElementTransformController.commitCrop] 을 직접 선행 호출하므로 본 메서드를 경유하지 않습니다.
     * 세션 내 변경이 있으면 단일 [EditorCommand.ReplaceOverlay] 로 커밋하고 mode 를 SELECTED 로
     * 되돌립니다 — 다중 핸들 drag 세션이 단일 Undo entry 로 통합됩니다. CROPPING 이 아니면 no-op.
     */
    fun commitImageCrop() {
        controller.commitCrop()
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "commitImageCrop")
        }
    }

    /**
     * crop 편집 세션-전체 취소 — [ElementTransformController.cancelCrop] forward.
     *
     * 진입 시점 상태로 ephemeral 을 원복하고 mode 를 SELECTED 로 되돌립니다
     * (dispatch 0). crop 핸들 drag 도중의 mid-drag 취소(세션 유지)와 달리 세션 전체를 취소합니다.
     */
    fun cancelImageCrop() {
        controller.cancelCrop()
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "cancelImageCrop")
        }
    }

    // ==================== 이미지 편집 (스타일, 고유) ====================

    /**
     * 선택된 이미지 스타일 변경 — 이미지 고유 액션.
     *
     * controller 가 보유한 선택 element([ElementTransformController.selectedElement]) 의 style 만
     * 새 값으로 교체한 element 를 산출하여 [ElementTransformController.replace] 로 단일
     * [EditorCommand.ReplaceOverlay] dispatch + 핸들 캐시 동기 갱신합니다. 선택 element 가 없으면
     * no-op.
     *
     * # 내용-동일 dirty-guard (변경 0 = dispatch 0)
     *
     * 선택 element 의 현재 style 과 [style] 이 내용 동일이면 dispatch 를 생략합니다 —
     * ReplaceOverlay 는 내용 동일에도 Success + bufferable=false 라 매 호출 1 Undo entry 가
     * 쌓이므로(같은 값 재탭 / 무이동 Slider commit) mutator 선두에서 차단합니다.
     * 비교는 [ImageStyle] data class 구조적 equality (`element.style == style`) 만 사용합니다 —
     * [ImageElement] 는 plain class 라 element 전체 비교는 reference equality 가 되어 무의미하므로
     * 금지합니다.
     *
     * # 선택 snapshot 의 document 재정합
     *
     * mutator base 인 [ElementTransformController.selectedElement] 는 select/replace 가 동기
     * 갱신하는 snapshot 이되, document StateFlow emit 시 mode-게이트 재정합 관찰자가 Undo/Redo 로
     * 되돌려진 진실로 핸들을 재동기화합니다(변환 활성 중에는 ephemeral 우선). 따라서 Undo 적용
     * 후에도 base 가 stale 로 남지 않으며, Shape/Image 양측이 동일 controller 코드로 정합됩니다.
     */
    fun updateSelectedImageStyle(style: ImageStyle) {
        val element = controller.selectedElement.value ?: return
        if (element.style == style) return // 내용-동일 dirty-guard — Undo entry 무오염.
        val updated = ImageElement(
            id = element.id,
            bounds = element.bounds,
            zOrder = element.zOrder,
            body = element.body,
            mimeType = element.mimeType,
            lod = element.lod,
            transform = element.transform,
            style = style
        )
        controller.replace(updated)
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "updateSelectedImageStyle: ${element.id.raw}")
        }
    }

    // ==================== Private helpers (이미지 삽입 고유) ====================

    /**
     * Content URI 의 바이트를 한 번에 읽는다 (IO thread). 스트림을 열지 못하거나 비어 있으면 null — 읽기 예외는 호출자
     * ([prepareImagePlacement])의 실패 처리로 간다.
     */
    private fun readBytes(uri: Uri): ByteArray? {
        val bytes = contentResolver.openInputStream(uri)?.use { stream -> stream.readBytes() } ?: run {
            logger.error(TAG, "Failed to open input stream for URI: $uri")
            return null
        }
        if (bytes.isEmpty()) {
            logger.error(TAG, "Empty byte payload for URI: $uri")
            return null
        }
        return bytes
    }
}
