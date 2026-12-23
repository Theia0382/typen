package com.starpiece.typen

import com.starpiece.typen.domain.document.body.Body
import com.starpiece.typen.domain.document.body.BodyKey
import com.starpiece.typen.domain.document.body.BodyKeys
import com.starpiece.typen.domain.document.body.BodyLookup
import com.starpiece.typen.domain.document.body.BodyOrigin
import com.starpiece.typen.domain.document.body.BodyResidency
import com.starpiece.typen.domain.document.body.BodyStore
import com.starpiece.typen.domain.document.body.BodyUnavailableException
import com.starpiece.typen.domain.document.body.BodyWeight
import com.starpiece.typen.domain.document.body.ImageLod
import com.starpiece.typen.domain.document.body.LodFactory
import com.starpiece.typen.domain.document.body.MediaBody
import com.starpiece.typen.domain.document.body.MediaBodyKey
import com.starpiece.typen.domain.document.body.MemoryBodyStore
import com.starpiece.typen.domain.document.body.StrokeBody
import com.starpiece.typen.domain.document.body.StrokeBodyKey
import com.starpiece.typen.domain.document.body.StrokePoints
import com.starpiece.typen.domain.document.body.memoryWeight
import com.starpiece.typen.domain.document.format.MediaFormat
import com.starpiece.typen.domain.document.model.Document
import com.starpiece.typen.domain.document.model.ElementId
import com.starpiece.typen.domain.document.model.ImageElement
import com.starpiece.typen.domain.document.model.StrokeElement
import com.starpiece.typen.domain.handwriting.model.PenType
import com.starpiece.typen.domain.handwriting.model.StrokePoint
import com.starpiece.typen.domain.image.AcceptedImage
import com.starpiece.typen.domain.image.ImageIntake
import com.starpiece.typen.domain.image.PixelSize
import com.starpiece.typen.domain.image.model.ImageStyle
import com.starpiece.typen.domain.image.model.MediaBytes
import com.starpiece.typen.domain.layout.model.ElementTransform
import com.starpiece.typen.domain.layout.model.RectEMU
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

/**
 * 테스트 공용 본문 저장소 — 테스트 생성 도우미([testStroke] · [testImage] · [testMedia])가 원본을 여기에 고정하고, 원본이
 * 필요한 생산 API(저장 · 직렬화 · 렌더 · 설치)에 테스트가 이 저장소를 넘긴다.
 *
 * 생산 코드에서 문서 값과 저장소는 열기마다 한 쌍이다. 테스트는 여러 문서 값을 손으로 만들어 섞어 쓰므로, 이 저장소는
 * 자기에게 고정된 원본에 더해 테스트가 읽어 들인 문서의 저장소([adopt])도 찾는다 — 읽은 문서를 다시 쓰는 왕복
 * 테스트가 그 원본을 찾을 수 있게. 테스트 JVM 은 여러 클래스가 이어 쓰므로 더한 저장소는 [BaseTest] 가 클래스마다
 * 놓는다([releaseAdopted]) — [adopt] 를 거치는 도우미를 부르는 테스트 클래스는 [BaseTest] 를 상속한다.
 */
object TestBodies {

    private val own = MemoryBodyStore()
    private val adopted = CopyOnWriteArrayList<BodyLookup>()
    private val generation = AtomicLong()

    /** 테스트 공용 저장소. 고정은 자기 맵에, 조회는 자기 맵 → [adopt] 한 저장소 순서. */
    val store: BodyStore = object : BodyStore {
        override fun peek(key: StrokeBodyKey): StrokeBody? = own.peek(key) ?: adopted.firstNotNullOfOrNull { it.peek(key) }
        override fun peek(key: MediaBodyKey): MediaBody? = own.peek(key) ?: adopted.firstNotNullOfOrNull { it.peek(key) }
        override suspend fun require(key: StrokeBodyKey): StrokeBody = peek(key) ?: throw BodyUnavailableException(key.raw)
        override suspend fun require(key: MediaBodyKey): MediaBody = peek(key) ?: throw BodyUnavailableException(key.raw)
        override fun pin(key: StrokeBodyKey, body: StrokeBody) = own.pin(key, body).also { generation.incrementAndGet() }
        override fun pin(key: MediaBodyKey, body: MediaBody) = own.pin(key, body).also { generation.incrementAndGet() }
        override fun pinIfAbsent(key: MediaBodyKey, body: MediaBody) {
            if (peek(key) == null) pin(key, body)
        }
        override suspend fun load(keys: Collection<BodyKey>) {
            // 포트 계약 — 호출마다 세대 1(던져도).
            generation.incrementAndGet()
            requirePresent(keys)
        }
        override suspend fun verify(keys: Collection<BodyKey>) = requirePresent(keys)
        override fun evictExcept(keep: Set<BodyKey>): Int = 0
        override fun weightOf(key: BodyKey): BodyWeight =
            peekAny(key)?.let { BodyWeight(it.memoryWeight(), pinned = true) } ?: BodyWeight.NONE
        override fun pinnedBytes(): Long = own.pinnedBytes()
        override val pinTransitions = BodyResidency.NO_PIN_TRANSITIONS
        override fun residencyGeneration(): Long = generation.get()
        override fun originOf(key: StrokeBodyKey): BodyOrigin<StrokeBody> =
            BodyOrigin.InMemory(peek(key) ?: throw BodyUnavailableException(key.raw))
        override fun originOf(key: MediaBodyKey): BodyOrigin<MediaBody> =
            BodyOrigin.InMemory(peek(key) ?: throw BodyUnavailableException(key.raw))
        override suspend fun pinRetainedOutside(kept: Set<BodyKey>) = Unit
        override fun rebindTo(path: String, saved: Document) = Unit
        override fun share(): BodyStore = this
        override fun close() = Unit

        private fun requirePresent(keys: Collection<BodyKey>) {
            keys.firstOrNull { peekAny(it) == null }?.let { throw BodyUnavailableException(it.raw) }
        }

        private fun peekAny(key: BodyKey): Body? = when (key) {
            is StrokeBodyKey -> peek(key)
            is MediaBodyKey -> peek(key)
        }
    }

    /** 테스트가 읽어 들인 문서의 저장소를 [store] 의 조회 대상에 더한다. */
    fun adopt(bodies: BodyLookup) {
        if (bodies !== store) adopted += bodies
    }

    /** [adopt] 한 저장소를 모두 놓는다. 고정한 원본은 키를 약하게 참조하므로 따로 비우지 않는다. */
    fun releaseAdopted() = adopted.clear()
}

/**
 * 테스트용 이미지 원본 — 원본 키와 원본. 만들 때 [TestBodies.store] 에 고정한다.
 *
 * 같은 [TestMedia] 를 쓴 이미지 element 들은 키 하나(= 원본 하나)를 공유한다. 같은 [referenceKey] 로 [testMedia] 를 두 번
 * 부르면 항목 이름이 같은 다른 원본 키 둘이 된다(다른 열기의 키처럼).
 *
 * @property key 원본 키 — `raw` 가 [referenceKey].
 * @property body 원본.
 */
class TestMedia(val key: MediaBodyKey, val body: MediaBody) {
    /** `.typen` media 항목 이름. */
    val referenceKey: String get() = key.raw

    /** 원본 바이트. */
    val bytes: MediaBytes get() = body.bytes
}

/**
 * 테스트용 이미지 원본을 만들어 [TestBodies.store] 에 고정한다.
 *
 * 바이트 내용을 보지 않는 테스트는 기본 바이트(디코딩되지 않는 수기 4바이트)를 쓴다. 바이트를 단언하거나 디코딩하는
 * 테스트는 [bytes] 를 넘긴다.
 *
 * @param referenceKey `.typen` media 항목 이름.
 * @param bytes 원본 바이트 (호출마다 새 배열 — 소유권이 [MediaBytes] 로 넘어간다).
 */
fun testMedia(referenceKey: String, bytes: ByteArray = byteArrayOf(1, 2, 3, 4)): TestMedia {
    val key = BodyKeys.interner().media(referenceKey)
    val body = MediaBody(MediaBytes(bytes))
    TestBodies.store.pin(key, body)
    return TestMedia(key, body)
}

/**
 * 테스트용 획 element — 절대 EMU 점으로 만들고 원본을 [TestBodies.store] 에 고정한다. 원본은 생산
 * [StrokeBody.fromAbsolute](원점 = bounds 좌상단), LOD 는 생산 [LodFactory] 로 만든다. 매개변수는 element 의 머리와 절대 점이다.
 */
fun testStroke(
    id: ElementId,
    bounds: RectEMU,
    zOrder: Int,
    penType: PenType,
    color: Int,
    baseWidth: Float,
    points: List<StrokePoint>,
): StrokeElement {
    val body = StrokeBody.fromAbsolute(points, StrokeElement.originOf(bounds))
    val key = BodyKeys.newStroke()
    TestBodies.store.pin(key, body)
    return StrokeElement(
        id = id,
        bounds = bounds,
        zOrder = zOrder,
        penType = penType,
        color = color,
        baseWidth = baseWidth,
        body = key,
        lod = LodFactory.strokeLod(body),
    )
}

/**
 * 테스트용 이미지 element — [media] 의 원본 키를 쓴다. LOD 는 기본값 [ImageLod.Undecodable](테스트 바이트는 디코딩되지
 * 않는다).
 */
fun testImage(
    id: ElementId,
    bounds: RectEMU,
    zOrder: Int,
    media: TestMedia,
    mimeType: String,
    transform: ElementTransform = ElementTransform.IDENTITY,
    style: ImageStyle = ImageStyle.DEFAULT,
    lod: ImageLod = ImageLod.Undecodable,
): ImageElement = ImageElement(
    id = id,
    bounds = bounds,
    zOrder = zOrder,
    body = media.key,
    mimeType = mimeType,
    lod = lod,
    transform = transform,
    style = style,
)

/** [StrokeElement.create] 로 새 획을 만들고 원본을 [TestBodies.store] 에 고정한 element. */
fun testCreateStroke(points: List<StrokePoint>, penType: PenType, color: Int, baseWidth: Float): StrokeElement {
    val created = StrokeElement.create(points, penType, color, baseWidth)
    TestBodies.store.pin(created.element.body, created.body)
    return created.element
}

/** 획의 절대 EMU 점 — [TestBodies.store] 의 원본(원점 기준 상대 점)에 원점을 더한 값. */
val StrokeElement.absolutePoints: List<StrokePoint>
    get() {
        val body = TestBodies.store.peek(this.body) ?: throw BodyUnavailableException(this.body.raw)
        val source = StrokePoints.of(body, origin)
        return body.points.mapIndexed { i, p -> p.copy(x = source.xEmu(i), y = source.yEmu(i)) }
    }

/** 이미지의 원본 바이트 — [TestBodies.store] 에서 찾는다. */
val ImageElement.mediaBytes: MediaBytes
    get() = (TestBodies.store.peek(body) ?: throw BodyUnavailableException(body.raw)).bytes

/** 테스트용 이미지 LOD 인코더 — 언제나 [ImageLod.Undecodable](JVM 테스트에는 비트맵 코덱이 없다). */
object TestImageLodEncoder : com.starpiece.typen.domain.document.body.ImageLodEncoder {
    override fun encode(body: MediaBody): ImageLod = ImageLod.Undecodable
}

/**
 * 테스트용 이미지 LOD 인코더 — 언제나 1 × 1 [ImageLod.Encoded](바이트는 의미 없는 1 바이트). 이미지 배치 준비는 고른 순간 LOD 를
 * 만들 수 없으면([ImageLod.Undecodable]) 받아들이지 않으므로, 준비가 성공해야 하는 테스트는 이 인코더를 쓴다.
 */
object TestEncodedImageLodEncoder : com.starpiece.typen.domain.document.body.ImageLodEncoder {
    override fun encode(body: MediaBody): ImageLod = ImageLod.Encoded(MediaBytes(byteArrayOf(0)), 1, 1)
}

/**
 * 테스트용 이미지 수용 포트 — 코덱 없이 고른 바이트를 그대로 [format] · [pixelSize] 로 받아들인다. [reject] 면 받아들이지
 * 않는다(null). 값은 테스트 안에서 바꿀 수 있다.
 */
class FakeImageIntake(
    var format: MediaFormat = MediaFormat.PNG,
    var pixelSize: PixelSize = PixelSize(2048, 1536),
    var reject: Boolean = false
) : ImageIntake {
    override fun accept(bytes: MediaBytes): AcceptedImage? = if (reject) null else AcceptedImage(bytes, format, pixelSize)
}
