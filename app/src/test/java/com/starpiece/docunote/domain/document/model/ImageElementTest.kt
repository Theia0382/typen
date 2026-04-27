package com.starpiece.docunote.domain.document.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import org.junit.Test

/**
 * ImageElement 단위 테스트 (DOCUNOTE-22)
 *
 * 테스트 범위:
 * - 기본 생성 및 프로퍼티
 * - containsPoint(): 바운딩 박스 내부/외부, transform 적용 상태
 * - getHandleAt(): 각 핸들 위치 히트
 * - getHandlePositions(): 8방향 + 회전 핸들 좌표 정확성
 * - updateBounds(): geometry 기반 bounds 계산
 * - validate(): 필수 필드 검증
 * - getAspectRatio(): 종횡비 계산
 * - @Serializable 직렬화/역직렬화
 *
 * 테스트 전략:
 * - Real 객체 사용 (ImageElement는 data class)
 * - Google Truth 어설션
 */
class ImageElementTest : BaseTest() {

    companion object {
        private const val TEST_IMAGE_DATA = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="
        private const val TEST_MIME_TYPE = "image/png"
        private const val TEST_WIDTH = 800
        private const val TEST_HEIGHT = 600
    }

    /**
     * 표준 테스트용 ImageElement 생성
     * bounds = (100000, 100000, 500000, 400000)
     */
    private fun createTestImage(
        id: String = "test-image-id",
        imageData: String = TEST_IMAGE_DATA,
        mimeType: String = TEST_MIME_TYPE,
        originalWidth: Int = TEST_WIDTH,
        originalHeight: Int = TEST_HEIGHT,
        transform: ElementTransform = ElementTransform.IDENTITY,
        bounds: RectEMU = RectEMU(100000, 100000, 500000, 400000)
    ): ImageElement {
        return ImageElement(
            id = id,
            imageData = imageData,
            mimeType = mimeType,
            originalWidth = originalWidth,
            originalHeight = originalHeight,
            transform = transform,
            bounds = bounds
        )
    }

    // ========================================================================
    // 기본 생성 테스트
    // ========================================================================

    @Test
    fun `creation with default parameters generates UUID id`() {
        val image = ImageElement(
            imageData = TEST_IMAGE_DATA,
            mimeType = TEST_MIME_TYPE,
            originalWidth = TEST_WIDTH,
            originalHeight = TEST_HEIGHT
        )

        assertThat(image.id).isNotEmpty()
        assertThat(image.imageData).isEqualTo(TEST_IMAGE_DATA)
        assertThat(image.mimeType).isEqualTo(TEST_MIME_TYPE)
        assertThat(image.originalWidth).isEqualTo(TEST_WIDTH)
        assertThat(image.originalHeight).isEqualTo(TEST_HEIGHT)
        assertThat(image.transform).isEqualTo(ElementTransform.IDENTITY)
        assertThat(image.bounds).isEqualTo(RectEMU.empty())
    }

    @Test
    fun `creation with custom id preserves id`() {
        val image = createTestImage(id = "custom-id-123")

        assertThat(image.id).isEqualTo("custom-id-123")
    }

    @Test
    fun `parentParagraph is null by default`() {
        val image = createTestImage()

        assertThat(image.parentParagraph).isNull()
    }

    @Test
    fun `parentParagraph can be set`() {
        val image = createTestImage()
        val paragraph = Paragraph()
        image.parentParagraph = paragraph

        assertThat(image.parentParagraph).isEqualTo(paragraph)
    }

    // ========================================================================
    // validate() 테스트
    // ========================================================================

    @Test
    fun `validate returns true for valid image`() {
        val image = createTestImage()

        assertThat(image.validate()).isTrue()
    }

    @Test
    fun `validate returns false when imageData is empty`() {
        val image = createTestImage(imageData = "")

        assertThat(image.validate()).isFalse()
    }

    @Test
    fun `validate returns false when originalWidth is zero`() {
        val image = createTestImage(originalWidth = 0)

        assertThat(image.validate()).isFalse()
    }

    @Test
    fun `validate returns false when originalHeight is zero`() {
        val image = createTestImage(originalHeight = 0)

        assertThat(image.validate()).isFalse()
    }

    @Test
    fun `validate returns false when originalWidth is negative`() {
        val image = createTestImage(originalWidth = -1)

        assertThat(image.validate()).isFalse()
    }

    @Test
    fun `validate returns false when originalHeight is negative`() {
        val image = createTestImage(originalHeight = -1)

        assertThat(image.validate()).isFalse()
    }

    @Test
    fun `validate returns false when bounds is empty`() {
        val image = createTestImage(bounds = RectEMU.empty())

        assertThat(image.validate()).isFalse()
    }

    // ========================================================================
    // getAspectRatio() 테스트
    // ========================================================================

    @Test
    fun `getAspectRatio returns correct ratio for landscape`() {
        val image = createTestImage(originalWidth = 800, originalHeight = 600)

        val ratio = image.getAspectRatio()

        assertThat(ratio).isWithin(0.001f).of(800f / 600f)
    }

    @Test
    fun `getAspectRatio returns correct ratio for portrait`() {
        val image = createTestImage(originalWidth = 600, originalHeight = 800)

        val ratio = image.getAspectRatio()

        assertThat(ratio).isWithin(0.001f).of(600f / 800f)
    }

    @Test
    fun `getAspectRatio returns 1 for square`() {
        val image = createTestImage(originalWidth = 500, originalHeight = 500)

        val ratio = image.getAspectRatio()

        assertThat(ratio).isWithin(0.001f).of(1f)
    }

    @Test
    fun `getAspectRatio returns 1 when height is zero`() {
        val image = createTestImage(originalHeight = 0)

        val ratio = image.getAspectRatio()

        assertThat(ratio).isEqualTo(1f)
    }

    // ========================================================================
    // updateBounds() 테스트
    // ========================================================================

    @Test
    fun `updateBounds sets correct bounds`() {
        val image = ImageElement(
            imageData = TEST_IMAGE_DATA,
            mimeType = TEST_MIME_TYPE,
            originalWidth = TEST_WIDTH,
            originalHeight = TEST_HEIGHT
        )

        image.updateBounds(100, 200, 300, 400)

        assertThat(image.bounds).isEqualTo(RectEMU(100, 200, 300, 400))
    }

    @Test
    fun `updateBounds overwrites previous bounds`() {
        val image = createTestImage(bounds = RectEMU(0, 0, 100000, 100000))

        image.updateBounds(200000, 300000, 500000, 600000)

        assertThat(image.bounds).isEqualTo(RectEMU(200000, 300000, 500000, 600000))
    }

    @Test
    fun `updateBounds with zero dimensions creates empty bounds`() {
        val image = createTestImage()

        image.updateBounds(0, 0, 0, 0)

        assertThat(image.bounds.isEmpty()).isTrue()
    }

    // ========================================================================
    // containsPoint() 테스트
    // ========================================================================

    @Test
    fun `containsPoint returns true for point inside bounds`() {
        val image = createTestImage(bounds = RectEMU(100000, 100000, 500000, 400000))

        assertThat(image.containsPoint(300000, 250000)).isTrue()
    }

    @Test
    fun `containsPoint returns true for point on boundary`() {
        val image = createTestImage(bounds = RectEMU(100000, 100000, 500000, 400000))

        // 좌측 경계
        assertThat(image.containsPoint(100000, 250000)).isTrue()
        // 우측 경계
        assertThat(image.containsPoint(500000, 250000)).isTrue()
        // 상단 경계
        assertThat(image.containsPoint(300000, 100000)).isTrue()
        // 하단 경계
        assertThat(image.containsPoint(300000, 400000)).isTrue()
    }

    @Test
    fun `containsPoint returns false for point outside bounds`() {
        val image = createTestImage(bounds = RectEMU(100000, 100000, 500000, 400000))

        // 왼쪽 밖
        assertThat(image.containsPoint(50000, 250000)).isFalse()
        // 오른쪽 밖
        assertThat(image.containsPoint(600000, 250000)).isFalse()
        // 위쪽 밖
        assertThat(image.containsPoint(300000, 50000)).isFalse()
        // 아래쪽 밖
        assertThat(image.containsPoint(300000, 500000)).isFalse()
    }

    @Test
    fun `containsPoint returns true for corners`() {
        val image = createTestImage(bounds = RectEMU(100000, 100000, 500000, 400000))

        assertThat(image.containsPoint(100000, 100000)).isTrue() // 좌상단
        assertThat(image.containsPoint(500000, 100000)).isTrue() // 우상단
        assertThat(image.containsPoint(100000, 400000)).isTrue() // 좌하단
        assertThat(image.containsPoint(500000, 400000)).isTrue() // 우하단
    }

    @Test
    fun `containsPoint with identity transform works normally`() {
        val image = createTestImage(
            transform = ElementTransform.IDENTITY,
            bounds = RectEMU(100000, 100000, 500000, 400000)
        )

        assertThat(image.containsPoint(300000, 250000)).isTrue()
        assertThat(image.containsPoint(50000, 50000)).isFalse()
    }

    @Test
    fun `containsPoint with translate transform applies inverse`() {
        // bounds = (100000, 100000, 500000, 400000)
        // transform = offset (200000, 200000)
        // 원래 (300000, 250000)은 bounds 내부이지만,
        // 변환 후 시각적 위치는 (500000, 450000)
        // 역변환 후 (300000 - 200000, 250000 - 200000) = (100000, 50000) -> bounds 밖
        val image = createTestImage(
            transform = ElementTransform(offsetX = 200000, offsetY = 200000),
            bounds = RectEMU(100000, 100000, 500000, 400000)
        )

        // 변환 후 시각적 위치(500000, 450000)를 터치 -> 역변환 후 (300000, 250000) -> bounds 내부
        assertThat(image.containsPoint(500000, 450000)).isTrue()
        // 원래 (300000, 250000) 터치 -> 역변환 후 (100000, 50000) -> bounds 밖
        assertThat(image.containsPoint(300000, 250000)).isFalse()
    }

    // ========================================================================
    // getHandlePositions() 테스트
    // ========================================================================

    @Test
    fun `getHandlePositions returns 9 handles`() {
        val image = createTestImage(bounds = RectEMU(100000, 100000, 500000, 400000))

        val handles = image.getHandlePositions()

        assertThat(handles).hasSize(9)
    }

    @Test
    fun `getHandlePositions contains all expected handle types`() {
        val image = createTestImage(bounds = RectEMU(100000, 100000, 500000, 400000))

        val handles = image.getHandlePositions()

        assertThat(handles.keys).containsExactly(
            HandlePosition.TOP_LEFT,
            HandlePosition.TOP_CENTER,
            HandlePosition.TOP_RIGHT,
            HandlePosition.MIDDLE_LEFT,
            HandlePosition.MIDDLE_RIGHT,
            HandlePosition.BOTTOM_LEFT,
            HandlePosition.BOTTOM_CENTER,
            HandlePosition.BOTTOM_RIGHT,
            HandlePosition.ROTATION
        )
    }

    @Test
    fun `getHandlePositions returns correct coordinates for corners`() {
        val image = createTestImage(bounds = RectEMU(100000, 100000, 500000, 400000))

        val handles = image.getHandlePositions()

        assertThat(handles[HandlePosition.TOP_LEFT]).isEqualTo(PointEMU(100000, 100000))
        assertThat(handles[HandlePosition.TOP_RIGHT]).isEqualTo(PointEMU(500000, 100000))
        assertThat(handles[HandlePosition.BOTTOM_LEFT]).isEqualTo(PointEMU(100000, 400000))
        assertThat(handles[HandlePosition.BOTTOM_RIGHT]).isEqualTo(PointEMU(500000, 400000))
    }

    @Test
    fun `getHandlePositions returns correct coordinates for edge midpoints`() {
        // bounds centerX = (100000 + 500000) / 2 = 300000
        // bounds centerY = (100000 + 400000) / 2 = 250000
        val image = createTestImage(bounds = RectEMU(100000, 100000, 500000, 400000))

        val handles = image.getHandlePositions()

        assertThat(handles[HandlePosition.TOP_CENTER]).isEqualTo(PointEMU(300000, 100000))
        assertThat(handles[HandlePosition.BOTTOM_CENTER]).isEqualTo(PointEMU(300000, 400000))
        assertThat(handles[HandlePosition.MIDDLE_LEFT]).isEqualTo(PointEMU(100000, 250000))
        assertThat(handles[HandlePosition.MIDDLE_RIGHT]).isEqualTo(PointEMU(500000, 250000))
    }

    @Test
    fun `getHandlePositions returns rotation handle above top center`() {
        // ROTATION_HANDLE_OFFSET = 180000
        // rotation handle = (centerX, top - 180000) = (300000, 100000 - 180000) = (300000, -80000)
        val image = createTestImage(bounds = RectEMU(100000, 100000, 500000, 400000))

        val handles = image.getHandlePositions()

        val rotationHandle = handles[HandlePosition.ROTATION]!!
        assertThat(rotationHandle.x).isEqualTo(300000) // centerX
        assertThat(rotationHandle.y).isEqualTo(100000 - 180000) // top - ROTATION_HANDLE_OFFSET
    }

    @Test
    fun `getHandlePositions does not contain LINE_START or LINE_END`() {
        val image = createTestImage()

        val handles = image.getHandlePositions()

        assertThat(handles.keys).doesNotContain(HandlePosition.LINE_START)
        assertThat(handles.keys).doesNotContain(HandlePosition.LINE_END)
    }

    // ========================================================================
    // getHandleAt() 테스트
    // ========================================================================

    @Test
    fun `getHandleAt returns TOP_LEFT for point near top-left corner`() {
        val image = createTestImage(bounds = RectEMU(100000, 100000, 500000, 400000))

        val handle = image.getHandleAt(100000, 100000)

        assertThat(handle).isEqualTo(HandlePosition.TOP_LEFT)
    }

    @Test
    fun `getHandleAt returns BOTTOM_RIGHT for point near bottom-right corner`() {
        val image = createTestImage(bounds = RectEMU(100000, 100000, 500000, 400000))

        val handle = image.getHandleAt(500000, 400000)

        assertThat(handle).isEqualTo(HandlePosition.BOTTOM_RIGHT)
    }

    @Test
    fun `getHandleAt returns ROTATION for point near rotation handle`() {
        // rotation handle = (300000, -80000)
        val image = createTestImage(bounds = RectEMU(100000, 100000, 500000, 400000))

        val handle = image.getHandleAt(300000, -80000)

        assertThat(handle).isEqualTo(HandlePosition.ROTATION)
    }

    @Test
    fun `getHandleAt returns null for point far from any handle`() {
        val image = createTestImage(bounds = RectEMU(100000, 100000, 500000, 400000))

        // 이미지 중앙은 어떤 핸들과도 먼 위치
        val handle = image.getHandleAt(300000, 250000)

        assertThat(handle).isNull()
    }

    @Test
    fun `getHandleAt returns handle within default radius`() {
        val image = createTestImage(bounds = RectEMU(100000, 100000, 500000, 400000))

        // DEFAULT_HANDLE_RADIUS = 91440 (~1mm)
        // 좌상단 핸들(100000, 100000)에서 반경 내 (100000 + 50000, 100000 + 50000)
        val handle = image.getHandleAt(150000, 150000)

        // 50000 * sqrt(2) ~ 70710 < 91440 이므로 탐지 가능
        assertThat(handle).isEqualTo(HandlePosition.TOP_LEFT)
    }

    @Test
    fun `getHandleAt returns null outside default radius`() {
        val image = createTestImage(bounds = RectEMU(100000, 100000, 500000, 400000))

        // 좌상단 핸들(100000, 100000)에서 반경 밖 (200000, 200000)
        // 거리 = sqrt((100000)^2 + (100000)^2) = ~141421 > 91440
        val handle = image.getHandleAt(200000, 200000)

        assertThat(handle).isNull()
    }

    @Test
    fun `getHandleAt with custom radius detects farther points`() {
        val image = createTestImage(bounds = RectEMU(100000, 100000, 500000, 400000))

        // 좌상단에서 거리 ~141421, 반경 200000으로 확대
        val handle = image.getHandleAt(200000, 200000, handleRadius = 200000)

        assertThat(handle).isEqualTo(HandlePosition.TOP_LEFT)
    }

    // ========================================================================
    // 직렬화/역직렬화 테스트
    // ========================================================================

    @Test
    fun `serialization roundtrip preserves all fields`() {
        val original = createTestImage(
            id = "serialization-test-id",
            imageData = TEST_IMAGE_DATA,
            mimeType = "image/jpeg",
            originalWidth = 1024,
            originalHeight = 768,
            transform = ElementTransform(offsetX = 50000, offsetY = 30000, rotation = 45f, scaleX = 2f, scaleY = 1.5f),
            bounds = RectEMU(100000, 200000, 500000, 600000)
        )

        val json = Json.encodeToString<ParagraphElement>(original)
        val deserialized = Json.decodeFromString<ParagraphElement>(json)

        assertThat(deserialized).isInstanceOf(ImageElement::class.java)
        val restored = deserialized as ImageElement
        assertThat(restored.id).isEqualTo(original.id)
        assertThat(restored.imageData).isEqualTo(original.imageData)
        assertThat(restored.mimeType).isEqualTo(original.mimeType)
        assertThat(restored.originalWidth).isEqualTo(original.originalWidth)
        assertThat(restored.originalHeight).isEqualTo(original.originalHeight)
        assertThat(restored.transform).isEqualTo(original.transform)
        assertThat(restored.bounds).isEqualTo(original.bounds)
    }

    @Test
    fun `serialization as ParagraphElement includes type discriminator`() {
        val image = createTestImage()

        val json = Json.encodeToString<ParagraphElement>(image)

        // DOCUNOTE-128: ParagraphElement 하위 타입 SerialName 통일 - 소문자 짧은 이름 ("image").
        // 기존 "ImageElement" 에서 변경됨 (v0.x 프리알파, 사용자 데이터 0건).
        assertThat(json).contains("\"type\":\"image\"")
    }

    @Test
    fun `serialization excludes parentParagraph`() {
        val image = createTestImage()
        val paragraph = Paragraph()
        image.parentParagraph = paragraph

        val json = Json.encodeToString<ParagraphElement>(image)
        val restored = Json.decodeFromString<ParagraphElement>(json) as ImageElement

        // @Transient parentParagraph는 직렬화에서 제외
        assertThat(restored.parentParagraph).isNull()
    }

    @Test
    fun `serialization with default transform`() {
        val image = ImageElement(
            imageData = TEST_IMAGE_DATA,
            mimeType = TEST_MIME_TYPE,
            originalWidth = TEST_WIDTH,
            originalHeight = TEST_HEIGHT,
            bounds = RectEMU(0, 0, 100000, 100000)
        )

        val json = Json.encodeToString<ParagraphElement>(image)
        val restored = Json.decodeFromString<ParagraphElement>(json) as ImageElement

        assertThat(restored.transform).isEqualTo(ElementTransform.IDENTITY)
    }

    // ========================================================================
    // data class 동등성 테스트
    // ========================================================================

    @Test
    fun `data class equality for identical images`() {
        val image1 = ImageElement(
            id = "same-id",
            imageData = TEST_IMAGE_DATA,
            mimeType = TEST_MIME_TYPE,
            originalWidth = TEST_WIDTH,
            originalHeight = TEST_HEIGHT,
            bounds = RectEMU(0, 0, 100000, 100000)
        )
        val image2 = ImageElement(
            id = "same-id",
            imageData = TEST_IMAGE_DATA,
            mimeType = TEST_MIME_TYPE,
            originalWidth = TEST_WIDTH,
            originalHeight = TEST_HEIGHT,
            bounds = RectEMU(0, 0, 100000, 100000)
        )

        assertThat(image1).isEqualTo(image2)
    }

    @Test
    fun `data class inequality for different ids`() {
        val image1 = createTestImage(id = "id-1")
        val image2 = createTestImage(id = "id-2")

        assertThat(image1).isNotEqualTo(image2)
    }

    @Test
    fun `copy creates independent instance with modified field`() {
        val original = createTestImage()
        val copied = original.copy(mimeType = "image/webp")

        assertThat(copied.mimeType).isEqualTo("image/webp")
        assertThat(copied.imageData).isEqualTo(original.imageData)
        assertThat(copied.id).isEqualTo(original.id)
    }

    // ========================================================================
    // 상수 테스트
    // ========================================================================

    @Test
    fun `MAX_IMAGE_SIZE_BYTES is 5MB`() {
        assertThat(ImageElement.MAX_IMAGE_SIZE_BYTES).isEqualTo(5L * 1024 * 1024)
    }

    @Test
    fun `MAX_RENDER_DIMENSION is 2048`() {
        assertThat(ImageElement.MAX_RENDER_DIMENSION).isEqualTo(2048)
    }
}
