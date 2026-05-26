package com.starpiece.docunote.application.viewmodel

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.image.ImageByteSink
import com.starpiece.docunote.domain.image.ImageEngine
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.cos
import kotlin.math.sin

/**
 * 이미지 모듈의 상태 머신 — Page-First Domain Model v2 정합 (DOCUNOTE-158 Stage 3).
 *
 * 상태 전이:
 * - IDLE -> INSERTING: insertImage()
 * - INSERTING -> IDLE: 삽입 완료/실패
 * - IDLE -> SELECTED: selectImage()
 * - SELECTED -> IDLE: deselectImage() / deleteSelectedImage()
 * - SELECTED -> MOVING: moveSelectedImage() (드래그 진행 중)
 * - SELECTED -> RESIZING: resizeSelectedImage() (드래그 진행 중)
 * - SELECTED -> ROTATING: rotateSelectedImage() (드래그 진행 중)
 * - MOVING/RESIZING/ROTATING -> SELECTED: 드래그 완료 (finishTransform)
 */
enum class ImageMode {
    /** 초기 상태: 이미지 조작 없음 */
    IDLE,
    /** 이미지 삽입 진행 중 (URI 로딩 → media/ 분리 → Document 추가) */
    INSERTING,
    /** 이미지 선택됨 (핸들 표시) */
    SELECTED,
    /** 선택된 이미지 이동 중 */
    MOVING,
    /** 선택된 이미지 크기 조절 중 */
    RESIZING,
    /** 선택된 이미지 회전 중 */
    ROTATING
}

/**
 * 이미지 상태 관리 ViewModel — Page-First Domain Model v2 정합 (DOCUNOTE-158 Stage 3).
 *
 * # 책임
 *
 * - SAF Content URI 로딩 → 픽셀 크기 추출 → [ImageElement] 산출 + [EditorViewModel] 위임
 *   (Page.overlays 추가는 [EditorCommand.AddOverlay] dispatch 로 통합 — 격상 atomic
 *   transaction 트리거 가능).
 * - 이미지 모드 ([ImageMode]) 상태 머신 관리.
 * - 이미지 선택 / 이동 / 크기 조절 / 회전 / 삭제 — Document immutable copy-on-write 로 새
 *   인스턴스 산출 후 [EditorViewModel.setDocument] 갱신 (HandwritingViewModel.eraseStrokeElementsAt
 *   패턴 정합).
 * - 히트 테스트 — Document 안 모든 [Page.overlays] 의 [ImageElement] 를 traversal.
 *
 * # v1 → v2 마이그레이션 (DOCUNOTE-158 Stage 3 — Tier B-2)
 *
 * - v1 `ImageElement: ParagraphElement` (Paragraph.elements 보유) → v2 [ImageElement] :
 *   [com.starpiece.docunote.domain.document.model.PageElement] (Page.overlays 보유) 정합.
 * - v1 `imageData: String` (Base64 inline) 폐기 → v2 [ImageElement.referenceKey]
 *   (`.dnote` media/ 파트 entry key) 단일화 (DOCUNOTE-120 패턴, .dnote v2.1 §6.6.4).
 * - v1 `originalWidth` / `originalHeight` 필드 폐기 → builder 가 픽셀 크기 + DPI 를 받아
 *   EMU 변환된 bounds 만 산출.
 * - v1 `TextEditorEngine` 직접 의존 → [EditorViewModel] 만 의존 (단일 dispatch 진입점).
 * - v1 `Paragraph.addElement` / `Paragraph.removeElement` 직접 mutation → [EditorCommand.AddOverlay]
 *   dispatch (격상 atomic transaction 트리거 가능 — EphemeralPage → PermanentPage 시 PageId 승계 I-FP3).
 * - v1 `String` imageId → v2 [ElementId] 정합.
 *
 * # referenceKey 발급 정책 (DOCUNOTE-120 패턴 정합)
 *
 * 본 Stage 의 referenceKey 발급은 `media/img-{uuid}.{ext}` 명명 규칙 (`.dnote` v2.1 §6.6.4)
 * 으로 ViewModel 안에서 자동 발급합니다. 실제 media/ 파트 저장 (Bitmap byte → ZIP entry
 * 기록) 은 후속 이슈 영역이며, 본 Stage 는 *referenceKey 정합 + ImageElement v2 정합* 만
 * 보장합니다 — 즉, ImageBitmapCache 는 referenceKey 키로 Bitmap 을 보유하지만 실제 byte
 * source 매핑은 후속 이슈에서 LibraryRepository / DnoteDocumentSerializer 정합 후 결선
 * 됩니다.
 *
 * @property imageEngine 이미지 빌더 엔진 (DIP — interface 의존, builder-only 책임).
 * @property editorViewModel [EditorCommand] dispatch + [Document] 상태 SSoT.
 * @property contentResolver Content URI 해석용 (SAF).
 * @property dpi 화면 DPI (EMU 변환용).
 *
 * @see ImageElement
 * @see EditorCommand.AddOverlay
 * @see EditorViewModel
 */
class ImageViewModel(
    private val imageEngine: ImageEngine,
    private val editorViewModel: EditorViewModel,
    private val contentResolver: ContentResolver,
    private val dpi: Float,
    /**
     * Image byte 등록 sink — DOCUNOTE-158 Iteration 13 Stage 5 (RC-IMAGE-5 + RC-IMAGE-7).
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
        private const val MAX_RENDER_DIMENSION = 2048
    }

    // ==================== StateFlow ====================

    private val _imageMode = MutableStateFlow(ImageMode.IDLE)
    val imageMode: StateFlow<ImageMode> = _imageMode.asStateFlow()

    private val _selectedImageId = MutableStateFlow<ElementId?>(null)
    val selectedImageId: StateFlow<ElementId?> = _selectedImageId.asStateFlow()

    private val _selectedImageElement = MutableStateFlow<ImageElement?>(null)
    val selectedImageElement: StateFlow<ImageElement?> = _selectedImageElement.asStateFlow()

    /**
     * Document 의 모든 [ImageElement] 집계 (UI 렌더링 source) — HandwritingViewModel.allStrokeElements
     * 패턴 정합.
     */
    val allImageElements: StateFlow<List<ImageElement>> = editorViewModel.document
        .map { document -> collectAllImageElements(document) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = collectAllImageElements(editorViewModel.document.value)
        )

    // ==================== 이미지 삽입 ====================

    /**
     * SAF Content URI 에서 이미지를 로딩하여 [targetPageId] Page.overlays 에 삽입.
     *
     * 비동기 처리 흐름:
     * 1. imageMode = INSERTING.
     * 2. Content URI → InputStream → BitmapFactory inJustDecodeBounds (픽셀 크기 추출).
     * 3. referenceKey 발급 (`media/img-{uuid}.{ext}` — `.dnote` v2.1 §6.6.4 규칙).
     * 4. ImageEngine.buildImage(referenceKey, mimeType, widthPixels, heightPixels, dpi).
     * 5. EditorCommand.AddOverlay dispatch — Page.overlays 추가 + 격상 atomic transaction.
     * 6. imageMode = IDLE.
     *
     * # 실제 media/ 파트 저장 영역 외
     *
     * 본 Stage 의 v2 정합은 *referenceKey 발급 + ImageElement v2 정합* 만 보장합니다.
     * 실제 Bitmap byte 의 `.dnote` media/ 파트 저장은 후속 이슈 (LibraryRepository /
     * DnoteDocumentSerializer media/ 정합) 영역입니다.
     *
     * @param contentUri SAF 에서 반환된 Content URI.
     * @param targetPageId 이미지가 추가될 [Page.id].
     * @param onComplete 삽입 완료 / 실패 시 호출되는 콜백.
     */
    fun insertImage(contentUri: Uri, targetPageId: PageId, onComplete: () -> Unit = {}) {
        if (_imageMode.value != ImageMode.IDLE) {
            Log.w(TAG, "insertImage() ignored: mode=${_imageMode.value}")
            return
        }

        _imageMode.value = ImageMode.INSERTING

        viewModelScope.launch {
            try {
                // DOCUNOTE-158 Iteration 13 Stage 5 (RC-IMAGE-5 / UDQ_ITER13-7 = A):
                //   SAF Content URI 안 byte 를 IO thread 에서 read + metadata 추출. raw byte 는
                //   imageByteSink 로 등록하여 후속 .dnote 저장 시점에 ZIP `media/` entry 로 영속화
                //   가능하도록 wire.
                val result = withContext(Dispatchers.IO) {
                    readBytesAndMetadata(contentUri)
                }

                if (result != null) {
                    val (mimeType, width, height, bytes) = result
                    val referenceKey = generateReferenceKey(mimeType)

                    // Stage 5 (RC-IMAGE-5) — byte sink 등록. 본 등록은 EditorCommand.AddOverlay
                    // dispatch 직전에 수행하여 후속 렌더링 시점 (Compose Canvas / ImageRenderer)
                    // 에서 imageByteSourceResolver.resolveBytes(referenceKey) 가 즉시 hit.
                    imageByteSink.storeBytes(referenceKey, bytes)

                    val element = imageEngine.buildImage(
                        referenceKey = referenceKey,
                        mimeType = mimeType,
                        widthPixels = width,
                        heightPixels = height,
                        dpi = dpi
                    )

                    editorViewModel.dispatch(EditorCommand.AddOverlay(targetPageId, element))

                    if (BuildConfig.DEBUG) {
                        Log.d(
                            TAG,
                            "insertImage: dispatched AddOverlay(pageId=${targetPageId.raw}, " +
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
                _imageMode.value = ImageMode.IDLE
                onComplete()
            }
        }
    }

    // ==================== 이미지 선택/해제 ====================

    /**
     * 이미지 선택 — Document traversal 로 [ImageElement] 조회 후 SELECTED 모드로 전환.
     */
    fun selectImage(imageId: ElementId) {
        val element = findImageElement(editorViewModel.document.value, imageId) ?: return
        _selectedImageId.value = imageId
        _selectedImageElement.value = element
        _imageMode.value = ImageMode.SELECTED
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "selectImage: ${imageId.raw}")
        }
    }

    fun deselectImage() {
        _selectedImageId.value = null
        _selectedImageElement.value = null
        _imageMode.value = ImageMode.IDLE
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "deselectImage")
        }
    }

    /**
     * 선택된 이미지 삭제 — [EditorCommand.RemoveOverlay] dispatch (DOCUNOTE-179 Stage 4).
     *
     * # DOCUNOTE-179 Stage 4 — RemoveOverlay dispatch 정합
     *
     * 본 메서드는 [EditorViewModel.setDocument] 직접 우회 path 를 폐기하고
     * [EditorCommand.RemoveOverlay] dispatch 로 통합 (Editor spec v0.6 §5.4 dispatch 정책).
     * EditorEngine 의 4-step atomic transaction 을 거치며 Undo / Redo / autoSave / version
     * 통합이 자동 보장됩니다.
     *
     * owner pageId 식별 path — selected image 가 어떤 [PermanentPage] 의 [Page.overlays]
     * 에 속하는지 [Document.pages] traversal 로 식별. EphemeralPage 는 invariant I-EP1
     * (overlays 항상 empty) 로 매칭 불가하므로 자연 PermanentPage 만 hit.
     */
    fun deleteSelectedImage() {
        val imageId = _selectedImageId.value ?: return
        val ownerPageId = findOwnerPageId(editorViewModel.document.value, imageId) ?: return
        editorViewModel.dispatch(EditorCommand.RemoveOverlay(ownerPageId, imageId))
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "deleteSelectedImage: dispatched RemoveOverlay(pageId=${ownerPageId.raw}, elementId=${imageId.raw})")
        }
        deselectImage()
    }

    /**
     * [elementId] 가 속한 [PermanentPage] 의 [PageId] 를 식별합니다 — RemoveOverlay dispatch
     * 의 owner pageId 인자 산출용.
     *
     * @return 매칭 [Page.id], 없으면 null (overlay 가 더 이상 존재하지 않음).
     */
    private fun findOwnerPageId(document: Document, elementId: ElementId): PageId? {
        for (page in document.pages) {
            if (page.overlays.any { it.id == elementId }) {
                return page.id
            }
        }
        return null
    }

    // ==================== 이미지 변환 ====================

    /**
     * 선택된 이미지 이동 — ElementTransform 결합 후 immutable copy-on-write.
     *
     * **타입** (DOCUNOTE-163 Phase 1 Stage 3, D3 + D9=A 정합): [deltaX] / [deltaY] Long 격상
     * ([ElementTransform.offsetX] / [ElementTransform.offsetY] Long 정합 +
     * [com.starpiece.docunote.presentation.compose.editor.model.ElementDragHandler] callback Long 정합).
     */
    fun moveSelectedImage(deltaX: Long, deltaY: Long) {
        val imageId = _selectedImageId.value ?: return
        val element = findImageElement(editorViewModel.document.value, imageId) ?: return
        _imageMode.value = ImageMode.MOVING

        val moveTransform = ElementTransform(offsetX = deltaX, offsetY = deltaY)
        val combined = element.transform.combine(moveTransform)
        val updated = ImageElement(
            id = element.id,
            bounds = element.bounds,
            zOrder = element.zOrder,
            referenceKey = element.referenceKey,
            mimeType = element.mimeType,
            transform = combined
        )
        replaceImageElement(updated)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "moveSelectedImage: ${imageId.raw} delta=($deltaX, $deltaY)")
        }
    }

    /**
     * 선택된 이미지 크기 조절 — v1 ImageViewModel.resizeSelectedImage 알고리즘 (deltaXSign /
     * deltaYSign 보정 + 회전 역회전 + 종횡비 유지) 보존, ElementTransform.scaleX/scaleY 결합.
     *
     * **타입** (DOCUNOTE-163 Phase 1 Stage 3, D3 + D9=A 정합): [deltaX] / [deltaY] Long 격상
     * ([com.starpiece.docunote.presentation.compose.editor.model.ElementDragHandler] callback Long 정합).
     */
    fun resizeSelectedImage(handle: HandlePosition, deltaX: Long, deltaY: Long) {
        val imageId = _selectedImageId.value ?: return
        val element = findImageElement(editorViewModel.document.value, imageId) ?: return
        _imageMode.value = ImageMode.RESIZING

        // 1. 회전된 이미지의 경우, 화면 공간 delta 를 로컬 geometry 공간으로 역회전.
        // DOCUNOTE-163 Phase 1 Stage 3 (D3 + D9=A 정합) — Long 산술 자연 처리.
        val rotation = element.transform.rotation
        val localDeltaX: Long
        val localDeltaY: Long
        if (rotation != 0f) {
            val rad = -Math.toRadians(rotation.toDouble())
            localDeltaX = (deltaX * cos(rad) - deltaY * sin(rad)).toLong()
            localDeltaY = (deltaX * sin(rad) + deltaY * cos(rad)).toLong()
        } else {
            localDeltaX = deltaX
            localDeltaY = deltaY
        }

        // 2. delta 방향 보정 (deltaXSign / deltaYSign 으로 핸들 방향 통일).
        val effectiveDx: Long = localDeltaX * handle.deltaXSign
        val effectiveDy: Long = localDeltaY * handle.deltaYSign

        // 3. 종횡비 유지 스케일 계산.
        val (scaleX, scaleY) = calculateAspectRatioScale(handle, effectiveDx, effectiveDy, element)

        val scaleTransform = ElementTransform(scaleX = scaleX, scaleY = scaleY)
        val combined = element.transform.combine(scaleTransform)
        val updated = ImageElement(
            id = element.id,
            bounds = element.bounds,
            zOrder = element.zOrder,
            referenceKey = element.referenceKey,
            mimeType = element.mimeType,
            transform = combined
        )
        replaceImageElement(updated)
        if (BuildConfig.DEBUG) {
            Log.d(
                TAG,
                "resizeSelectedImage: ${imageId.raw} handle=$handle " +
                    "delta=($deltaX, $deltaY) scale=($scaleX, $scaleY)"
            )
        }
    }

    /**
     * 선택된 이미지 회전 — ElementTransform.rotation 결합 후 immutable copy-on-write.
     */
    fun rotateSelectedImage(angleDelta: Float) {
        val imageId = _selectedImageId.value ?: return
        val element = findImageElement(editorViewModel.document.value, imageId) ?: return
        _imageMode.value = ImageMode.ROTATING

        val rotateTransform = ElementTransform(rotation = angleDelta)
        val combined = element.transform.combine(rotateTransform)
        val updated = ImageElement(
            id = element.id,
            bounds = element.bounds,
            zOrder = element.zOrder,
            referenceKey = element.referenceKey,
            mimeType = element.mimeType,
            transform = combined
        )
        replaceImageElement(updated)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "rotateSelectedImage: ${imageId.raw} angleDelta=$angleDelta")
        }
    }

    /**
     * 드래그 완료 시 호출 (MOVING / RESIZING / ROTATING → SELECTED).
     */
    fun finishTransform() {
        if (_selectedImageId.value != null) {
            _imageMode.value = ImageMode.SELECTED
        }
    }

    // ==================== 히트 테스트 ====================

    /**
     * 지정 좌표의 이미지 검색 (탭 히트 테스트) — Document traversal + bounds 포함 검사.
     *
     * Z-order 상위 (최신 추가) 우선.
     *
     * **타입** (DOCUNOTE-163 Phase 2 Stage 9, D3 정합): [x] / [y] [Long] — page-local EMU
     * 좌표는 [RectEMU.left]/[RectEMU.right]/[RectEMU.top]/[RectEMU.bottom] Long 영역과 동형
     * (Phase 1 Stage 1 PointEMU/RectEMU Long 격상 정합).
     *
     * @param x X 좌표 (page-local EMU, [Long]).
     * @param y Y 좌표 (page-local EMU, [Long]).
     * @return 해당 위치의 [ImageElement.id], 없으면 null.
     */
    fun findImageAt(x: Long, y: Long): ElementId? {
        val document = editorViewModel.document.value
        return document.pages
            .asReversed()
            .asSequence()
            .flatMap { page -> page.overlays.asReversed().asSequence() }
            .filterIsInstance<ImageElement>()
            .firstOrNull { element ->
                val bounds = element.bounds
                x in bounds.left..bounds.right && y in bounds.top..bounds.bottom
            }
            ?.id
    }

    // ==================== Private helpers ====================

    /**
     * Document 의 모든 [Page.overlays] 안 [ImageElement] 를 수집합니다.
     */
    private fun collectAllImageElements(document: Document): List<ImageElement> {
        val result = mutableListOf<ImageElement>()
        for (page in document.pages) {
            for (overlay in page.overlays) {
                if (overlay is ImageElement) {
                    result.add(overlay)
                }
            }
        }
        return result
    }

    /**
     * Document traversal 로 [ImageElement] 조회.
     */
    private fun findImageElement(document: Document, imageId: ElementId): ImageElement? {
        for (page in document.pages) {
            for (overlay in page.overlays) {
                if (overlay is ImageElement && overlay.id == imageId) {
                    return overlay
                }
            }
        }
        return null
    }

    /**
     * Page.overlays 안 [ImageElement] 를 새 인스턴스로 교체 — immutable copy-on-write.
     */
    private fun replaceImageElement(updated: ImageElement) {
        val document = editorViewModel.document.value
        val newDocument = mapOverlay(document, updated.id) { updated } ?: return
        editorViewModel.setDocument(
            document = newDocument,
            cursor = editorViewModel.cursor.value,
            selection = editorViewModel.selection.value
        )
        _selectedImageElement.value = updated
    }

    private fun mapOverlay(
        document: Document,
        elementId: ElementId,
        transformer: (ImageElement) -> ImageElement
    ): Document? {
        var changed = false
        val newPages = document.pages.map { page ->
            val matched = page.overlays.firstOrNull {
                it is ImageElement && it.id == elementId
            } as? ImageElement
            if (matched == null) {
                page
            } else {
                changed = true
                val newOverlays = page.overlays.map { overlay ->
                    if (overlay.id == elementId && overlay is ImageElement) {
                        transformer(overlay)
                    } else {
                        overlay
                    }
                }
                buildPageWithOverlays(page, newOverlays)
            }
        }
        if (!changed) return null
        return Document(id = document.id, pages = newPages, metadata = document.metadata)
    }

    private fun buildPageWithOverlays(
        page: Page,
        newOverlays: List<com.starpiece.docunote.domain.document.model.PageElement>
    ): Page {
        return when (page) {
            is PermanentPage -> PermanentPage(
                id = page.id,
                pageSettings = page.pageSettings,
                overlays = newOverlays,
                flow = page.flow,
                ephemeralPageIds = page.ephemeralPageIds
            )
            else -> page
        }
    }

    /**
     * Content URI 에서 이미지의 MIME / 픽셀 크기 + raw byte payload 를 추출 (IO thread).
     *
     * # DOCUNOTE-158 Iteration 13 Stage 5 (RC-IMAGE-5 + UDQ_ITER13-7 = A)
     *
     * Pre-144 정합 회복 — SAF Content URI 의 raw byte 를 [contentResolver].`openInputStream`
     * + `readBytes()` 로 한 번에 read 하여:
     *
     * 1. **byte payload**: [imageByteSink] 등록용 (저장 시 .dnote `media/` ZIP entry 영속화).
     * 2. **metadata**: [BitmapFactory.Options.inJustDecodeBounds] 로 byte 위에 inJustDecode
     *    호출하여 픽셀 크기 추출 ([ImageElement.bounds] 산출용).
     *
     * 두 영역을 한 번의 read 로 결선 — Stage 1 의 single-pass `inJustDecodeBounds` 는 bytes
     * 를 별도 read 하는 path 가 누락되어 있었으나, 본 Stage 에서 byte 영역 함께 회복.
     *
     * @return [ImageMetadataAndBytes] 또는 null (byte read 실패 / 픽셀 크기 부정합).
     */
    private fun readBytesAndMetadata(uri: Uri): ImageMetadataAndBytes? {
        try {
            val mimeType = contentResolver.getType(uri) ?: "image/png"

            // SAF Content URI → ByteArray (UDQ_ITER13-7 = A — Pre-144 정합).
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
     * referenceKey 발급 — `media/img-{uuid}.{ext}` 명명 규칙 (`.dnote` v2.1 §6.6.4).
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

    /**
     * 종횡비 유지 스케일 계산 — v1 ImageViewModel.calculateAspectRatioScale 알고리즘 보존.
     *
     * **타입** (DOCUNOTE-163 Phase 1 Stage 3, D3 + D9=A 정합): [effectiveDx] / [effectiveDy]
     * Long 격상 ([resizeSelectedImage] cascade — boundsWidth/Height Float 산식에 자연 합산).
     */
    private fun calculateAspectRatioScale(
        handle: HandlePosition,
        effectiveDx: Long,
        effectiveDy: Long,
        image: ImageElement
    ): Pair<Float, Float> {
        val boundsWidth = (image.bounds.right - image.bounds.left).toFloat()
        val boundsHeight = (image.bounds.bottom - image.bounds.top).toFloat()
        if (boundsWidth == 0f || boundsHeight == 0f) return Pair(1f, 1f)

        return when (handle) {
            HandlePosition.TOP_LEFT, HandlePosition.TOP_RIGHT,
            HandlePosition.BOTTOM_LEFT, HandlePosition.BOTTOM_RIGHT -> {
                val scaleByX = (boundsWidth + effectiveDx) / boundsWidth
                val scaleByY = (boundsHeight + effectiveDy) / boundsHeight
                val uniformScale = maxOf(scaleByX, scaleByY, 0.1f)
                Pair(uniformScale, uniformScale)
            }
            HandlePosition.TOP_CENTER, HandlePosition.BOTTOM_CENTER -> {
                val scaleY = ((boundsHeight + effectiveDy) / boundsHeight).coerceAtLeast(0.1f)
                Pair(scaleY, scaleY)
            }
            HandlePosition.MIDDLE_LEFT, HandlePosition.MIDDLE_RIGHT -> {
                val scaleX = ((boundsWidth + effectiveDx) / boundsWidth).coerceAtLeast(0.1f)
                Pair(scaleX, scaleX)
            }
            else -> Pair(1f, 1f)
        }
    }
}

/**
 * 이미지 메타데이터 + raw byte payload (내부 전용) — Content URI 디코딩 결과.
 *
 * # DOCUNOTE-158 Iteration 13 Stage 5 (RC-IMAGE-5)
 *
 * Stage 1 의 `ImageMetadata` (mime / width / height 만) 를 격상하여 raw byte 까지 함께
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
