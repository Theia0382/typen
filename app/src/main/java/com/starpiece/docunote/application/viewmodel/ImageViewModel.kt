package com.starpiece.docunote.application.viewmodel

import android.content.ContentResolver
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.element.ContextMenuRequest
import com.starpiece.docunote.application.viewmodel.element.ElementTransformController
import com.starpiece.docunote.application.viewmodel.element.ElementTransformMode
import com.starpiece.docunote.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.docunote.domain.document.OverlayReorder
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.image.ImageByteSink
import com.starpiece.docunote.domain.image.ImageEngine
import com.starpiece.docunote.domain.image.ImagePlacement
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.layout.model.HandlePosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * 이미지 생성 상태 — 삽입(insertion) 라이프사이클 전용.
 *
 * 선택 / 이동 / 크기 조절 / 회전 등 *조작* 상태는 [ElementTransformController.mode]
 * ([ElementTransformMode]) 가 소유합니다. 본 enum 은 이미지 *삽입* 의 두 상태만 보유합니다 —
 * 삽입은 controller 책임이 아니므로 VM-local 로 분리합니다.
 */
enum class ImageInsertMode {
    /** 삽입 없음 (조작 상태는 [ElementTransformController.mode] 참조). */
    IDLE,

    /** 이미지 삽입 진행 중 (URI 로딩 → media/ 분리 → Document 추가). */
    INSERTING
}

/**
 * 이미지 상태 관리 ViewModel — Page-First Domain Model.
 *
 * # 책임 분리
 *
 * 공통 조작(선택 / 이동 / 크기 조절 / 회전 / 삭제 / 순서 조정 + dispatch 환류 + 선택 상태)은
 * [ElementTransformController] 가 단일 소유(SSoT)하며, 본 ViewModel 은 controller 를 멤버로
 * 보유하고 공통 표면을 forwarding 합니다. ViewModel 잔존 책임은 이미지 *고유* 영역입니다:
 *
 * - **이미지 삽입 (생성)** — SAF Content URI 로딩 → 픽셀 크기 추출 → referenceKey 발급 →
 *   [ImageEngine.buildImage] builder + [EditorCommand.AddOverlay] dispatch + [ImageByteSink]
 *   등록 ([insertImage] / [readBytesAndMetadata] / [generateReferenceKey]).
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
 * - 이동 / 크기 조절 / 회전 ([moveSelectedImage] / [resizeSelectedImage] / [rotateSelectedImage])
 *   은 toolbar / 단발 호출용 단일 변환으로, controller 의
 *   [ElementTransformController.beginTransform] → 변환 → [ElementTransformController.finishTransform]
 *   라이프사이클을 한 번에 수행하여 단일 [EditorCommand.ReplaceOverlay] dispatch 로 정합됩니다
 *   (drag-loop 의 프레임별 ephemeral 갱신은 입력 레이어가 controller 를 직접 호출).
 * - 순서 조정 ([reorderSelectedImage]) 은 [ElementTransformController.reorder] 의 thin forward 로, 단일
 *   [EditorCommand.ReorderOverlay] dispatch 로 정합됩니다.
 *
 * # referenceKey 발급 정책
 *
 * referenceKey 발급은 `media/img-{uuid}.{ext}` 명명 규칙 (`.dnote` §6.6.4)
 * 으로 ViewModel 안에서 자동 발급합니다.
 *
 * @property imageEngine 이미지 빌더 엔진 (DIP — interface 의존, builder-only 책임).
 * @property editorViewModel [EditorCommand] dispatch + [Document] 상태 SSoT.
 * @property contentResolver Content URI 해석용 (SAF).
 * @property dpi 화면 DPI (EMU 변환용).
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
    private val dpi: Float,
    /**
     * Image byte 등록 sink.
     *
     * SAF Content URI 의 raw byte 를 [insertImage] 안에서 read 하여 본 sink 에 등록.
     * 후속 .dnote 저장 시점에 [com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer]
     * 가 [com.starpiece.docunote.domain.image.ImageByteSourceResolver.resolveBytes] 로 lookup
     * 하여 ZIP `media/` entry 영속화.
     *
     * default 는 [ImageByteSink.NOOP] — wire 누락 시 silent discard (호환 fallback). 정상 wire
     * 시점에는 [com.starpiece.docunote.data.image.MediaBytesStore] singleton 인스턴스가
     * DI 로 주입됩니다.
     */
    private val imageByteSink: ImageByteSink = ImageByteSink.NOOP
) : ViewModel() {

    companion object {
        private const val TAG = "ImageViewModel"

        /** 다운샘플링 최대 dimension (LRU 캐시 정합 — Bitmap 크기 상한). */
        internal const val MAX_RENDER_DIMENSION = 2048
    }

    // ==================== 공통 조작 controller (VM-local 생성, Koin 무변경) ====================

    private val controller = ElementTransformController(
        editorViewModel = editorViewModel,
        rebuilder = ImageElementRebuilder(),
        elementType = ImageElement::class,
        scope = viewModelScope
    )

    /**
     * 공통 조작 controller — 입력 레이어의 조작 라이프사이클(drag-loop) 직접 구동 + 합성 site
     * 의 [com.starpiece.docunote.application.viewmodel.element.ElementControllerSet] 조립용.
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

    // ==================== 이미지 삽입 (생성, 고유) ====================

    /**
     * SAF Content URI 에서 이미지를 로딩하여 커서 표시 페이지(dispatch 시점 도메인 해상)에 삽입.
     *
     * 비동기 처리 흐름:
     * 1. insertMode = INSERTING.
     * 2. Content URI → InputStream → BitmapFactory inJustDecodeBounds (픽셀 크기 추출).
     * 3. referenceKey 발급 (`media/img-{uuid}.{ext}` — `.dnote` §6.6.4 규칙).
     * 4. ImageEngine.buildImage(referenceKey, mimeType, ImagePlacement.naturalSize(widthPixels,
     *    heightPixels, dpi)) — 원본 크기의 원점 사각형.
     * 5. `EditorCommand.AddOverlay(EditorCommand.AddOverlay.Target.CaretDisplayPage, element)`
     *    dispatch — 삽입 대상 페이지는 ViewModel 이 아니라 dispatch 시점 도메인이 커서 표시
     *    권위(`LayoutEngine.resolveCaretPosition`)로 해상한다. Page.overlays 추가 + 격상
     *    atomic transaction.
     * 6. insertMode = IDLE.
     *
     * # 실제 media/ 파트 저장 영역 외
     *
     * referenceKey 발급 + ImageElement 정합을 보장합니다.
     *
     * @param contentUri SAF 에서 반환된 Content URI.
     * @param onComplete 삽입 완료 시 호출되는 콜백 — 성공 여부([Boolean])를 전달한다. 호출자는
     *   이 값으로 성공 / 실패 문면을 분기해야 한다 (실패 시 "Image inserted" 로그를 남기지
     *   않기 위함).
     */
    fun insertImage(contentUri: Uri, onComplete: (success: Boolean) -> Unit = {}) {
        if (_insertMode.value != ImageInsertMode.IDLE) {
            Log.w(TAG, "insertImage() ignored: insertMode=${_insertMode.value}")
            return
        }

        _insertMode.value = ImageInsertMode.INSERTING

        viewModelScope.launch {
            var success = false
            try {
                // SAF Content URI 안 byte 를 IO thread 에서 read + metadata 추출. raw byte 는
                // imageByteSink 로 등록하여 후속 .dnote 저장 시점에 ZIP `media/` entry 로 영속화
                // 가능하도록 wire.
                val result = withContext(Dispatchers.IO) {
                    readBytesAndMetadata(contentUri)
                }

                if (result != null) {
                    val (mimeType, width, height, bytes) = result
                    val referenceKey = generateReferenceKey(mimeType)

                    // byte sink 등록. 본 등록은 EditorCommand.AddOverlay dispatch 직전에 수행하여
                    // 후속 렌더링 시점 (Compose Canvas / ImageRenderer) 에서
                    // imageByteSourceResolver.resolveBytes(referenceKey) 가 즉시 hit.
                    imageByteSink.storeBytes(referenceKey, bytes)

                    val element = imageEngine.buildImage(
                        referenceKey = referenceKey,
                        mimeType = mimeType,
                        bounds = ImagePlacement.naturalSize(width, height, dpi)
                    )

                    editorViewModel.dispatch(
                        EditorCommand.AddOverlay(
                            EditorCommand.AddOverlay.Target.CaretDisplayPage,
                            element
                        )
                    )
                    success = true

                    if (BuildConfig.DEBUG) {
                        Log.d(
                            TAG,
                            "insertImage: dispatched AddOverlay(target=caret-display, " +
                                "elementId=${element.id.raw}, referenceKey=$referenceKey, " +
                                "mime=$mimeType, size=${width}x${height}, " +
                                "bytes=${bytes.size}B sinked)"
                        )
                    }
                } else {
                    Log.e(TAG, "Failed to extract image metadata/bytes from URI: $contentUri")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Image insertion failed", e)
            } finally {
                _insertMode.value = ImageInsertMode.IDLE
                onComplete(success)
            }
        }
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
            Log.d(TAG, "selectImage: ${imageId.raw}")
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
            Log.d(TAG, "deselectImage")
        }
    }

    /**
     * 선택된 이미지 삭제 — [ElementTransformController.delete] 위임 (단일 RemoveOverlay dispatch +
     * deselect).
     */
    fun deleteSelectedImage() {
        controller.delete()
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "deleteSelectedImage")
        }
    }

    /**
     * 선택된 이미지를 겹침 층 안에서 [reorder] 방향으로 옮긴다 — [ElementTransformController.reorder]
     * 위임 (단일 ReorderOverlay dispatch).
     */
    fun reorderSelectedImage(reorder: OverlayReorder) {
        controller.reorder(reorder)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "reorderSelectedImage: $reorder")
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

    // ==================== 이미지 변환 ====================

    /**
     * 선택된 이미지 이동 — 단발 변환 (begin → move → finish) 으로 단일 ReplaceOverlay dispatch.
     *
     * toolbar / 비-drag 단일 호출용입니다. drag-loop 는 입력 레이어가 controller 를 프레임별로
     * 직접 호출합니다.
     */
    fun moveSelectedImage(deltaX: Long, deltaY: Long) {
        controller.beginTransform()
        controller.move(deltaX, deltaY)
        controller.finishTransform()
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "moveSelectedImage: delta=($deltaX, $deltaY)")
        }
    }

    /**
     * 선택된 이미지 크기 조절 — 단발 변환 (begin → resize → finish) 으로 단일 ReplaceOverlay
     * dispatch.
     *
     * grab 스냅샷은 [ElementTransformController.beginTransform] 이 선택 element 로 보관하므로,
     * 단발 호출의 [deltaX] / [deltaY] 가 grab-base total-delta 로 적용됩니다 (bounds 모서리 재산출
     * — 반대편 정점 고정 + 회전 이미지 로컬 역회전 + 회전보정 `(M−I)·중심차`, scale identity 유지).
     */
    fun resizeSelectedImage(handle: HandlePosition, deltaX: Long, deltaY: Long) {
        controller.beginTransform()
        controller.resize(handle, deltaX, deltaY)
        controller.finishTransform()
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "resizeSelectedImage: handle=$handle delta=($deltaX, $deltaY)")
        }
    }

    /**
     * 선택된 이미지 회전 — 단발 변환 (begin → rotate → finish) 으로 단일 ReplaceOverlay dispatch.
     */
    fun rotateSelectedImage(angleDelta: Float) {
        controller.beginTransform()
        controller.rotate(angleDelta)
        controller.finishTransform()
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "rotateSelectedImage: angleDelta=$angleDelta")
        }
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
            Log.d(TAG, "beginImageCrop")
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
            Log.d(TAG, "commitImageCrop")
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
            Log.d(TAG, "cancelImageCrop")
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
            referenceKey = element.referenceKey,
            mimeType = element.mimeType,
            transform = element.transform,
            style = style
        )
        controller.replace(updated)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "updateSelectedImageStyle: ${element.id.raw}")
        }
    }

    // ==================== Private helpers (이미지 삽입 고유) ====================

    /**
     * Content URI 에서 이미지의 MIME / 픽셀 크기 + raw byte payload 를 추출 (IO thread).
     *
     * SAF Content URI 의 raw byte 를 [contentResolver].`openInputStream`
     * + `readBytes()` 로 한 번에 read 하여:
     *
     * 1. **byte payload**: [imageByteSink] 등록용 (저장 시 .dnote `media/` ZIP entry 영속화).
     * 2. **metadata**: [BitmapFactory.Options.inJustDecodeBounds] 로 byte 위에 inJustDecode
     *    호출하여 픽셀 크기 추출 ([ImageElement.bounds] 산출용).
     *
     * 두 영역을 한 번의 read 로 결선 — single-pass `inJustDecodeBounds` + byte payload 를
     * 동시에 처리하여 중복 read 를 방지합니다.
     *
     * @return [ImageMetadataAndBytes] 또는 null (byte read 실패 / 픽셀 크기 부정합).
     */
    private fun readBytesAndMetadata(uri: Uri): ImageMetadataAndBytes? {
        try {
            val mimeType = contentResolver.getType(uri) ?: "image/png"

            // SAF Content URI → ByteArray.
            val bytes = contentResolver.openInputStream(uri)?.use { stream ->
                stream.readBytes()
            } ?: run {
                Log.e(TAG, "Failed to open input stream for URI: $uri")
                return null
            }

            if (bytes.isEmpty()) {
                Log.e(TAG, "Empty byte payload for URI: $uri")
                return null
            }

            // inJustDecodeBounds — byte 위에서 픽셀 크기 추출 (Bitmap 할당 0).
            val boundsOptions = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOptions)

            var width = boundsOptions.outWidth
            var height = boundsOptions.outHeight
            if (width <= 0 || height <= 0) {
                Log.e(TAG, "Invalid image dimensions: ${width}x${height} for URI: $uri")
                return null
            }

            // MAX_RENDER_DIMENSION 초과 시 비례 축소된 픽셀 크기 보고 (실제 디코딩 단계에서
            // inSampleSize 로 축소되므로 element 의 시각 크기도 축소된 dimension 기준).
            if (width > MAX_RENDER_DIMENSION || height > MAX_RENDER_DIMENSION) {
                val scale = minOf(
                    MAX_RENDER_DIMENSION.toFloat() / width,
                    MAX_RENDER_DIMENSION.toFloat() / height
                )
                width = (width * scale).toInt().coerceAtLeast(1)
                height = (height * scale).toInt().coerceAtLeast(1)
            }

            return ImageMetadataAndBytes(mimeType, width, height, bytes)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read bytes/metadata from URI: $uri", e)
            return null
        }
    }

    /**
     * referenceKey 발급 — `media/img-{uuid}.{ext}` 명명 규칙 (`.dnote` §6.6.4).
     */
    private fun generateReferenceKey(mimeType: String): String {
        val ext = when {
            mimeType.contains("jpeg") || mimeType.contains("jpg") -> "jpg"
            mimeType.contains("webp") -> "webp"
            else -> "png"
        }
        val uuid = UUID.randomUUID().toString()
        return "media/img-$uuid.$ext"
    }
}

/**
 * 이미지 메타데이터 + raw byte payload (내부 전용) — Content URI 디코딩 결과.
 *
 * `ImageMetadata` (mime / width / height 만) 를 격상하여 raw byte 까지 함께
 * 반환 — [ImageViewModel.insertImage] 가 [ImageByteSink.storeBytes] 로 등록.
 *
 * @property mimeType MIME 타입.
 * @property width 픽셀 너비 (다운샘플링 후).
 * @property height 픽셀 높이 (다운샘플링 후).
 * @property bytes raw byte payload (PNG / JPEG / WebP encoding) — `inJustDecodeBounds` 가
 *   소비한 byte 와 동일 (byte 는 idempotent — 다중 호출 안전).
 */
private data class ImageMetadataAndBytes(
    val mimeType: String,
    val width: Int,
    val height: Int,
    val bytes: ByteArray
) {
    /**
     * data class 의 기본 equals 는 [ByteArray] 를 reference 비교하므로 의도한 값 비교를 위해
     * 명시적으로 override.
     */
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ImageMetadataAndBytes) return false
        return mimeType == other.mimeType &&
            width == other.width &&
            height == other.height &&
            bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = mimeType.hashCode()
        result = 31 * result + width
        result = 31 * result + height
        result = 31 * result + bytes.contentHashCode()
        return result
    }
}
