package com.starpiece.docunote.application.viewmodel

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.image.ImageEngine
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.cos
import kotlin.math.sin

/**
 * 이미지 모듈의 상태 머신 (DOCUNOTE-22 Stage 5)
 *
 * 도형 모듈의 ShapeMode와 유사하나 DRAWING 상태 대신 INSERTING 상태를 가집니다.
 * 이미지는 그리기 과정 없이 갤러리에서 선택 후 즉시 삽입되는 원샷 동작입니다.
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
    /** 이미지 삽입 진행 중 (URI 로딩 -> Base64 -> Document 추가) */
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
 * 이미지 상태 관리 ViewModel (DOCUNOTE-22 Stage 5)
 *
 * Application Layer에서 UI(ImageLayer, EditorCanvas)와
 * Domain Layer(ImageEngine)를 연결합니다.
 *
 * 패턴 참조: ShapeViewModel (application/viewmodel/ShapeViewModel.kt)
 *
 * 책임:
 * - 이미지 모드(ImageMode) 상태 머신 관리
 * - 이미지 삽입 흐름 (SAF URI -> Bitmap 로딩 -> Base64 -> Document 추가)
 * - 이미지 선택/편집 흐름 (selectImage -> move/resize/rotate -> deselectImage)
 * - 히트 테스트 위임 (ImageEngine.findImageAt)
 *
 * 상태 머신:
 *   IDLE -> INSERTING -> IDLE (삽입 완료/실패)
 *   IDLE -> SELECTED (selectImage)
 *   SELECTED -> IDLE (deselectImage/deleteSelectedImage)
 *   SELECTED -> MOVING/RESIZING/ROTATING -> SELECTED (finishTransform)
 *
 * Architecture:
 * - Presentation Layer ViewModel
 * - ImageEngine 인터페이스에 의존 (DIP)
 * - TextEditorEngine에 의존 (현재 Paragraph 접근)
 *
 * @property imageEngine 이미지 CRUD 엔진 (DIP: 인터페이스에 의존)
 * @property textEditorEngine 텍스트 편집 엔진 (커서 위치 및 Document 접근)
 * @property contentResolver Content URI 해석용 (SAF)
 * @property dpi 화면 DPI (EMU 변환용)
 */
class ImageViewModel(
    private val imageEngine: ImageEngine,
    private val textEditorEngine: TextEditorEngine,
    private val contentResolver: ContentResolver,
    private val dpi: Float
) : ViewModel() {

    companion object {
        private const val TAG = "ImageViewModel"
    }

    // ==================== StateFlow ====================

    private val _imageMode = MutableStateFlow(ImageMode.IDLE)
    /**
     * 현재 이미지 모드 (읽기 전용)
     *
     * ImageLayer, EditorCanvas에서 collectAsState()로 수집하여
     * 모드에 따른 조건부 렌더링을 수행합니다.
     */
    val imageMode: StateFlow<ImageMode> = _imageMode.asStateFlow()

    private val _selectedImageId = MutableStateFlow<String?>(null)
    /**
     * 현재 선택된 이미지 ID (읽기 전용)
     *
     * null이면 선택된 이미지 없음. ImageLayer에서 선택 표시 렌더링에 사용합니다.
     */
    val selectedImageId: StateFlow<String?> = _selectedImageId.asStateFlow()

    private val _selectedImageElement = MutableStateFlow<ImageElement?>(null)
    /**
     * 선택된 이미지 요소 (읽기 전용)
     *
     * 핸들 렌더링 및 이미지 정보 표시에 사용합니다.
     * selectImage()에서 설정, deselectImage()에서 null로 초기화됩니다.
     */
    val selectedImageElement: StateFlow<ImageElement?> = _selectedImageElement.asStateFlow()

    // ==================== 이미지 삽입 ====================

    /**
     * SAF Content URI에서 이미지를 로딩하여 현재 Paragraph에 삽입
     *
     * 비동기 처리 흐름:
     * 1. imageMode = INSERTING
     * 2. Content URI -> InputStream -> BitmapFactory (다운샘플링)
     * 3. Bitmap -> Base64 인코딩
     * 4. ImageEngine.insertImage() -> Document에 추가
     * 5. imageMode = IDLE
     *
     * @param contentUri SAF에서 반환된 Content URI
     */
    fun insertImage(contentUri: Uri) {
        if (_imageMode.value != ImageMode.IDLE) {
            Log.w(TAG, "insertImage() ignored: mode=${_imageMode.value}")
            return
        }

        _imageMode.value = ImageMode.INSERTING

        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    loadAndEncodeImage(contentUri)
                }

                if (result != null) {
                    val (base64Data, mimeType, width, height) = result
                    val currentParagraph = textEditorEngine.getCursorPosition().paragraph

                    imageEngine.insertImage(
                        imageData = base64Data,
                        mimeType = mimeType,
                        originalWidth = width,
                        originalHeight = height,
                        targetParagraph = currentParagraph,
                        dpi = dpi
                    )

                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Image inserted: size=${width}x${height}, mime=$mimeType")
                    }
                } else {
                    Log.e(TAG, "Failed to load image from URI: $contentUri")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Image insertion failed", e)
            } finally {
                _imageMode.value = ImageMode.IDLE
            }
        }
    }

    // ==================== 이미지 선택/해제 ====================

    /**
     * 이미지 선택
     *
     * ImageEngine에서 이미지를 조회하여 선택 상태로 전환합니다.
     *
     * 상태 전이: IDLE -> SELECTED
     *
     * @param imageId 선택할 이미지 ID
     */
    fun selectImage(imageId: String) {
        val image = imageEngine.getImage(imageId) ?: return
        _selectedImageId.value = imageId
        _selectedImageElement.value = image
        _imageMode.value = ImageMode.SELECTED
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "selectImage: $imageId")
        }
    }

    /**
     * 이미지 선택 해제
     *
     * 모든 선택 상태를 초기화하고 IDLE 모드로 전환합니다.
     *
     * 상태 전이: SELECTED -> IDLE
     */
    fun deselectImage() {
        _selectedImageId.value = null
        _selectedImageElement.value = null
        _imageMode.value = ImageMode.IDLE
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "deselectImage")
        }
    }

    /**
     * 선택된 이미지 삭제
     *
     * 현재 선택된 이미지를 ImageEngine을 통해 Document에서 제거하고,
     * 선택 상태를 해제합니다.
     *
     * 상태 전이: SELECTED -> IDLE
     */
    fun deleteSelectedImage() {
        val imageId = _selectedImageId.value ?: return
        if (imageEngine.deleteImage(imageId)) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "deleteSelectedImage: $imageId")
            }
            deselectImage()
        } else {
            Log.w(TAG, "deleteSelectedImage: failed for $imageId")
        }
    }

    // ==================== 이미지 변환 ====================

    /**
     * 선택된 이미지 이동 (동기 호출 -- C-01 교훈: 드래그 성능)
     *
     * ElementTransform을 이용하여 이미지를 이동합니다.
     * 터치 드래그 이벤트에서 delta 값을 전달받아 처리합니다.
     *
     * 상태 전이: SELECTED -> MOVING
     *
     * @param deltaX X 이동량 (EMU)
     * @param deltaY Y 이동량 (EMU)
     */
    fun moveSelectedImage(deltaX: Int, deltaY: Int) {
        val imageId = _selectedImageId.value ?: return
        _imageMode.value = ImageMode.MOVING
        val moveTransform = ElementTransform(offsetX = deltaX, offsetY = deltaY)
        if (imageEngine.applyTransform(imageId, moveTransform)) {
            refreshSelectedImage()
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "moveSelectedImage: $imageId delta=($deltaX, $deltaY)")
            }
        } else {
            Log.w(TAG, "moveSelectedImage: failed for $imageId")
        }
    }

    /**
     * 선택된 이미지 크기 조절 (동기 호출, DOCUNOTE-114 Critical #18 수정)
     *
     * 종횡비 유지 리사이즈: 대각선 핸들은 종횡비를 유지합니다.
     * 중간 핸들도 종횡비를 유지합니다 (이미지 특성상).
     *
     * 버그 수정 내용 (Critical #18):
     * 1. delta 방향 보정: [HandlePosition.deltaXSign]/[HandlePosition.deltaYSign] 사용
     *    - 기존: 핸들 방향에 무관하게 raw delta 적용 -> 좌상단 핸들 드래그 시 반대 방향 리사이즈
     * 2. 회전 시 delta 역회전: 화면 공간 delta를 로컬 geometry 공간으로 변환
     *    - ShapeViewModel.calculateResizedGeometry() 패턴 참조
     * 3. 회전 리사이즈 시 밀림 보정: 중심 이동에 의한 시각적 밀림을 offset으로 보정
     *    - ShapeViewModel.resizeSelectedShape()의 dc * (R(theta) - I) 보정 패턴 참조
     *
     * 상태 전이: SELECTED -> RESIZING
     *
     * @param handle 드래그 중인 핸들 위치
     * @param deltaX X 변화량 (EMU, 화면 공간)
     * @param deltaY Y 변화량 (EMU, 화면 공간)
     */
    fun resizeSelectedImage(handle: HandlePosition, deltaX: Int, deltaY: Int) {
        val imageId = _selectedImageId.value ?: return
        val image = _selectedImageElement.value ?: return
        _imageMode.value = ImageMode.RESIZING

        // 1. 회전된 이미지의 경우, 화면 공간 delta를 로컬 geometry 공간으로 역회전
        val rotation = image.transform.rotation
        val localDeltaX: Int
        val localDeltaY: Int
        if (rotation != 0f) {
            val rad = -Math.toRadians(rotation.toDouble())
            localDeltaX = (deltaX * cos(rad) - deltaY * sin(rad)).toInt()
            localDeltaY = (deltaX * sin(rad) + deltaY * cos(rad)).toInt()
        } else {
            localDeltaX = deltaX
            localDeltaY = deltaY
        }

        // 2. delta 방향 보정: 핸들의 deltaXSign/deltaYSign으로 방향 통일
        val effectiveDx = localDeltaX * handle.deltaXSign
        val effectiveDy = localDeltaY * handle.deltaYSign

        // 3. 종횡비 유지 스케일 계산 (보정된 delta 사용)
        val (scaleX, scaleY) = calculateAspectRatioScale(handle, effectiveDx, effectiveDy, image)

        // 4. scale 적용 전 bounds 중심 기록 (밀림 보정용)
        val oldCenterX = image.bounds.centerX
        val oldCenterY = image.bounds.centerY

        val scaleTransform = ElementTransform(scaleX = scaleX, scaleY = scaleY)
        if (imageEngine.applyTransform(imageId, scaleTransform)) {
            // 5. 회전된 이미지: scale 변경에 의한 시각적 밀림 보정
            // scale 적용 후 bounds 중심이 이동하면, 그 이동량을 회전 행렬로 보정합니다.
            // compensation = dc * (R(theta) - I)
            // 이미지의 bounds는 변하지 않지만 (scale은 transform에 누적됨),
            // 시각적으로 scale 변화가 중심 기준이 아닌 경우 밀림이 발생합니다.
            if (rotation != 0f) {
                // 이미지는 scale 기반이므로 bounds 자체는 변하지 않으나,
                // 시각적 크기 변화에 의한 중심 오프셋을 계산합니다.
                // bounds width/height에 scale 변화량을 적용하여 시각적 중심 이동 추정
                val boundsWidth = (image.bounds.right - image.bounds.left).toDouble()
                val boundsHeight = (image.bounds.bottom - image.bounds.top).toDouble()
                val dcx = boundsWidth * (scaleX - 1.0) / 2.0
                val dcy = boundsHeight * (scaleY - 1.0) / 2.0

                if (dcx != 0.0 || dcy != 0.0) {
                    val rad = Math.toRadians(rotation.toDouble())
                    val cosR = cos(rad)
                    val sinR = sin(rad)
                    val compX = (dcx * (cosR - 1.0) - dcy * sinR).toInt()
                    val compY = (dcx * sinR + dcy * (cosR - 1.0)).toInt()
                    if (compX != 0 || compY != 0) {
                        imageEngine.applyTransform(
                            imageId,
                            ElementTransform(offsetX = compX, offsetY = compY)
                        )
                    }
                }
            }
            refreshSelectedImage()
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "resizeSelectedImage: $imageId handle=$handle delta=($deltaX, $deltaY) " +
                    "local=($localDeltaX, $localDeltaY) effective=($effectiveDx, $effectiveDy) " +
                    "scale=($scaleX, $scaleY)")
            }
        } else {
            Log.w(TAG, "resizeSelectedImage: failed for $imageId")
        }
    }

    /**
     * 선택된 이미지 회전 (동기 호출)
     *
     * ElementTransform의 rotation을 이용하여 이미지를 회전합니다.
     *
     * 상태 전이: SELECTED -> ROTATING
     *
     * @param angleDelta 회전 각도 변화량 (도 단위, 시계 방향 양수)
     */
    fun rotateSelectedImage(angleDelta: Float) {
        val imageId = _selectedImageId.value ?: return
        _imageMode.value = ImageMode.ROTATING
        val rotateTransform = ElementTransform(rotation = angleDelta)
        if (imageEngine.applyTransform(imageId, rotateTransform)) {
            refreshSelectedImage()
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "rotateSelectedImage: $imageId angleDelta=$angleDelta")
            }
        } else {
            Log.w(TAG, "rotateSelectedImage: failed for $imageId")
        }
    }

    /**
     * 드래그 완료 시 호출 (MOVING/RESIZING/ROTATING -> SELECTED)
     *
     * 드래그 종료 후 모드를 SELECTED로 복원합니다.
     */
    fun finishTransform() {
        if (_selectedImageId.value != null) {
            _imageMode.value = ImageMode.SELECTED
        }
    }

    // ==================== 히트 테스트 ====================

    /**
     * 지정 좌표의 이미지 검색 (탭 히트 테스트)
     *
     * Document 전체에서 해당 EMU 좌표를 포함하는 이미지를 검색합니다.
     * 여러 이미지가 겹치는 경우 Z-order 상위(나중에 추가된) 이미지를 반환합니다.
     *
     * @param x X좌표 (EMU)
     * @param y Y좌표 (EMU)
     * @return 해당 위치의 ImageElement, 없으면 null
     */
    fun findImageAt(x: Int, y: Int): ImageElement? {
        return imageEngine.findImageAt(x, y)
    }

    // ==================== Private ====================

    /**
     * 선택된 이미지 상태 갱신
     *
     * 이미지 수정(이동, 크기 조절, 회전) 후
     * StateFlow를 업데이트하여 UI 재구성을 트리거합니다.
     */
    private fun refreshSelectedImage() {
        val imageId = _selectedImageId.value ?: return
        _selectedImageElement.value = imageEngine.getImage(imageId)
    }

    /**
     * Content URI에서 이미지를 로딩하고 Base64로 인코딩
     *
     * IO 스레드에서 실행됩니다.
     *
     * @return ImageLoadResult 또는 null
     */
    private fun loadAndEncodeImage(uri: Uri): ImageLoadResult? {
        try {
            // 1. MIME 타입 확인
            val mimeType = contentResolver.getType(uri) ?: "image/png"

            // 2. 원본 크기 확인 (inJustDecodeBounds)
            val boundsOptions = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOptions)
            }

            val origWidth = boundsOptions.outWidth
            val origHeight = boundsOptions.outHeight
            if (origWidth <= 0 || origHeight <= 0) {
                Log.e(TAG, "Invalid image dimensions: ${origWidth}x${origHeight}")
                return null
            }

            // 3. 다운샘플링 계산
            val inSampleSize = calculateInSampleSize(
                origWidth, origHeight,
                ImageElement.MAX_RENDER_DIMENSION,
                ImageElement.MAX_RENDER_DIMENSION
            )

            // 4. 다운샘플링 적용하여 Bitmap 디코딩
            val decodeOptions = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bitmap = contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return null

            // 5. 크기 제한 체크
            val bitmapBytes = bitmap.byteCount
            if (bitmapBytes > ImageElement.MAX_IMAGE_SIZE_BYTES * 2) {
                // 메모리가 너무 크면 추가 축소
                val scaleFactor = Math.sqrt(
                    ImageElement.MAX_IMAGE_SIZE_BYTES.toDouble() / bitmapBytes
                ).toFloat()
                val scaledWidth = (bitmap.width * scaleFactor).toInt().coerceAtLeast(1)
                val scaledHeight = (bitmap.height * scaleFactor).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(bitmap, scaledWidth, scaledHeight, true)
                bitmap.recycle()
                return encodeBitmapToResult(scaled, mimeType)
            }

            return encodeBitmapToResult(bitmap, mimeType)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load image from URI: $uri", e)
            return null
        }
    }

    /**
     * Bitmap을 Base64로 인코딩하여 결과 반환
     *
     * @param bitmap 인코딩할 Bitmap
     * @param mimeType MIME 타입 (압축 형식 결정에 사용)
     * @return ImageLoadResult
     */
    private fun encodeBitmapToResult(bitmap: Bitmap, mimeType: String): ImageLoadResult {
        val outputStream = ByteArrayOutputStream()
        val format = when {
            mimeType.contains("jpeg") || mimeType.contains("jpg") -> Bitmap.CompressFormat.JPEG
            mimeType.contains("webp") -> Bitmap.CompressFormat.WEBP_LOSSY
            else -> Bitmap.CompressFormat.PNG
        }
        bitmap.compress(format, 85, outputStream)
        val base64 = Base64.encodeToString(outputStream.toByteArray(), Base64.NO_WRAP)
        val width = bitmap.width
        val height = bitmap.height
        bitmap.recycle()
        return ImageLoadResult(base64, mimeType, width, height)
    }

    /**
     * inSampleSize 계산 (2의 거듭제곱)
     *
     * 원본 크기가 요구 크기보다 클 때 2의 거듭제곱 비율로 축소합니다.
     * BitmapFactory의 inSampleSize는 2의 거듭제곱만 정확하게 작동합니다.
     *
     * @param srcWidth 원본 너비
     * @param srcHeight 원본 높이
     * @param reqWidth 요구 최대 너비
     * @param reqHeight 요구 최대 높이
     * @return inSampleSize (1, 2, 4, 8, ...)
     */
    private fun calculateInSampleSize(
        srcWidth: Int, srcHeight: Int,
        reqWidth: Int, reqHeight: Int
    ): Int {
        var inSampleSize = 1
        if (srcHeight > reqHeight || srcWidth > reqWidth) {
            val halfHeight = srcHeight / 2
            val halfWidth = srcWidth / 2
            while (halfHeight / inSampleSize >= reqHeight &&
                   halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    /**
     * 종횡비 유지 스케일 계산 (DOCUNOTE-114 Critical #18 수정)
     *
     * 이미지 리사이즈 시 종횡비를 유지하도록 스케일 팩터를 계산합니다.
     * 대각선 핸들과 중간 핸들 모두 종횡비를 유지합니다 (이미지 특성).
     *
     * effectiveDx/effectiveDy는 이미 방향 보정(deltaXSign/deltaYSign)이 적용된 값입니다.
     * 따라서 모든 핸들에서 양수 delta = 확대, 음수 delta = 축소로 통일됩니다.
     *
     * @param handle 드래그 중인 핸들 위치
     * @param effectiveDx 방향 보정된 X 변화량 (EMU). 양수 = 확대
     * @param effectiveDy 방향 보정된 Y 변화량 (EMU). 양수 = 확대
     * @param image 대상 ImageElement
     * @return (scaleX, scaleY) 쌍
     */
    private fun calculateAspectRatioScale(
        handle: HandlePosition,
        effectiveDx: Int,
        effectiveDy: Int,
        image: ImageElement
    ): Pair<Float, Float> {
        val boundsWidth = (image.bounds.right - image.bounds.left).toFloat()
        val boundsHeight = (image.bounds.bottom - image.bounds.top).toFloat()
        if (boundsWidth == 0f || boundsHeight == 0f) return Pair(1f, 1f)

        // effectiveDx/effectiveDy는 방향 보정 완료 → 양수 = 확대
        return when (handle) {
            HandlePosition.TOP_LEFT, HandlePosition.TOP_RIGHT,
            HandlePosition.BOTTOM_LEFT, HandlePosition.BOTTOM_RIGHT -> {
                // 대각선: delta 중 큰 쪽 기준으로 종횡비 유지
                val scaleByX = (boundsWidth + effectiveDx) / boundsWidth
                val scaleByY = (boundsHeight + effectiveDy) / boundsHeight
                val uniformScale = maxOf(scaleByX, scaleByY, 0.1f)
                Pair(uniformScale, uniformScale)
            }
            HandlePosition.TOP_CENTER, HandlePosition.BOTTOM_CENTER -> {
                // 상/하 중간 핸들: Y축 기준 종횡비 유지
                val scaleY = ((boundsHeight + effectiveDy) / boundsHeight).coerceAtLeast(0.1f)
                Pair(scaleY, scaleY) // 종횡비 유지
            }
            HandlePosition.MIDDLE_LEFT, HandlePosition.MIDDLE_RIGHT -> {
                // 좌/우 중간 핸들: X축 기준 종횡비 유지
                val scaleX = ((boundsWidth + effectiveDx) / boundsWidth).coerceAtLeast(0.1f)
                Pair(scaleX, scaleX) // 종횡비 유지
            }
            else -> Pair(1f, 1f)
        }
    }
}

/**
 * 이미지 로딩 결과 (내부 전용)
 *
 * Content URI에서 Bitmap을 로딩/인코딩한 결과를 담습니다.
 *
 * @property base64Data Base64 인코딩된 이미지 데이터
 * @property mimeType MIME 타입 ("image/png", "image/jpeg", "image/webp")
 * @property width 다운샘플링 후 너비 (px)
 * @property height 다운샘플링 후 높이 (px)
 */
private data class ImageLoadResult(
    val base64Data: String,
    val mimeType: String,
    val width: Int,
    val height: Int
)
