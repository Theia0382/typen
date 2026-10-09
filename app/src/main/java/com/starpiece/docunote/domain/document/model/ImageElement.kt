package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.image.model.ImageMedia
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.LineInkExtent
import kotlinx.serialization.Contextual
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.abs

/**
 * 이미지 element ([PageElement] 의 sealed 자식 3/3).
 *
 * Page-First Domain Model 의 `ImageElement: PageElement` sealed 자식입니다.
 *
 * **구조**:
 * - 부모 sealed: [PageElement]
 * - 단방향 트리 (양방향 부모 참조 없음)
 * - `bounds` 는 `val` (immutable, [PageElement] 공통)
 * - `id` 타입: [ElementId]
 * - 선택/핸들 책임은 Application/Presentation 으로 분리 (모델은 데이터만 보유)
 * - 이미지 원본 바이트는 [media] 가 가진다 — 이 element 를 쥔 문서 값(현재 문서 · Undo/redo
 *   스냅샷 · 진행 중인 저장 · 렌더)이 살아 있는 동안 바이트도 살아 있다. wire 에는 참조 키
 *   문자열만 실리고 바이트는 같은 컨테이너의 media 파트로 분리된다(.dnote 형식 Spec §6.6.4)
 * - 실 이미지 크기는 [media] 의 바이트를 디코딩하는 단계에 결정한다.
 *   모델은 [bounds] 만 보유 — Page 좌표계의 시각 크기.
 *
 * **inline 필드**: [mimeType] / [transform] / [style] 필드를 보유한다.
 * crop 은 [ImageStyle.crop] 으로 소스 이미지 crop 영역(정규화 분율)을 표현한다
 * (렌더 clip 과 crop 편집에 반영, null = crop 없음).
 *
 * 직렬화: `@SerialName("image")` 으로 [PageElement] sealed polymorphism discriminator 부여.
 * [media] 는 직렬 이름 `referenceKey` 의 contextual 값이다 — 직렬화기가 결선한 serializer 가 참조 키
 * 문자열로 쓰고, 읽을 때 같은 컨테이너의 media 항목에서 바이트를 붙인다. 그 serializer 를 결선하지 않은
 * Json 으로는 이 element 를 encode · decode 할 수 없다.
 *
 * **invariant**:
 * - **I-PE1** ([PageElement] 공통): `bounds.width > 0 && bounds.height > 0` —
 *   init 블록에서 검증, 위반 시 [DomainInvariantViolation] throw.
 *
 * **referenceKey 형식**: `.dnote` 형식 Spec §6.6.4 명명 규칙 (예: `media/img-{uuid}.png`).
 * 형식 검증은 본 element 책임이 아니며, [com.starpiece.docunote.domain.document.validation.DocumentValidator]
 * 또는 .dnote reader 가 별도로 수행합니다.
 *
 * @property id element 식별자 ([ElementId], Document 안 유일)
 * @property bounds Page-local EMU 바운딩 박스 (이미지 시각 크기)
 * @property zOrder 겹침 층 값(합성 1차 키, [StackingTier] 배정 — 작을수록 아래)
 * @property media 이미지 미디어 — 참조 키(`.dnote` 안 media/ 파트 entry key, 예: `media/img-{uuid}.png`)와
 *                 원본 바이트. 기본값이 없다 — 생성 지점이 바이트 운반을 빠뜨리면 컴파일되지 않는다.
 * @property mimeType MIME 타입 (`"image/png"`, `"image/jpeg"`, `"image/webp"`)
 * @property transform 변환 정보 (이동, 회전, 스케일)
 * @property style 이미지 시각 스타일 (테두리 + crop 영역). 기본값: [ImageStyle.DEFAULT]
 *                 (테두리 없음, crop 없음) — style 키가 없는 구버전 .dnote 디코드 시에도 적용.
 *
 * @see PageElement
 * @see ElementTransform
 * @see ImageStyle
 * @see <a href="/Specs/domain-model/docunote-domain-model-spec">Domain Model spec §3.9.3 / §5.8</a>
 * @see <a href="/Specs/dnote/dnote-format-spec">.dnote format spec §6.6.4</a>
 */
@Serializable
@SerialName("image")
class ImageElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    @SerialName("referenceKey") @Contextual val media: ImageMedia,
    val mimeType: String,
    val transform: ElementTransform = ElementTransform.IDENTITY,
    val style: ImageStyle = ImageStyle.DEFAULT
) : PageElement {

    /** 참조 키 — [media] 의 `.dnote` media 항목 이름. */
    val referenceKey: String get() = media.referenceKey

    init {
        // I-PE1: bounds.width > 0 && bounds.height > 0
        if (bounds.width <= 0 || bounds.height <= 0) {
            throw DomainInvariantViolation(
                message = "ImageElement.bounds must have positive width and height " +
                        "(got width=${bounds.width}, height=${bounds.height})",
                invariantId = "I-PE1"
            )
        }
    }

    /**
     * Y 축 평행 이동된 새 [ImageElement] 반환 ([PageElement.translatedY] override).
     *
     * **평행 이동 대상 좌표**:
     * - [bounds] 의 `top` / `bottom` 만 [deltaY] 만큼 이동.
     *
     * **media / mimeType / transform / style 보존 근거**:
     * - [media] / [mimeType] 은 좌표 무관 (원본 미디어 + MIME).
     * - [transform] ([com.starpiece.docunote.domain.layout.model.ElementTransform]) 은 base
     *   bounds 위에 적용되는 보조 affine 변환 (Scale → Rotate → Translate). offsetX /
     *   offsetY 는 base 좌표 위 추가 이동량이므로 bounds 가 Y 평행 이동된 상태에서도 그
     *   대로 적용 가능 (transform 자체는 평행 이동 보조량을 변경하지 않음).
     * - [style] ([ImageStyle]) 은 좌표 무관 시각 속성 (테두리 + crop 영역).
     *
     * **inline 필드 보존**: [id] / [zOrder] / [media] / [mimeType] / [transform] /
     * [style] 모두 보존.
     *
     * [bounds] (RectEMU, Long) 산술은 Long 자연 처리.
     *
     * @param deltaY Y 방향 평행 이동량 (EMU). 양수 = 아래로, 음수 = 위로.
     * @return 좌표가 평행 이동된 새 [ImageElement] (id / zOrder / media / mimeType /
     *         transform / style 보존).
     */
    override fun translatedY(deltaY: Long): ImageElement {
        // bounds 산술 Long 자연 처리.
        val translatedBounds = bounds.copy(
            top = bounds.top + deltaY,
            bottom = bounds.bottom + deltaY
        )
        return ImageElement(
            id = id,
            bounds = translatedBounds,
            zOrder = zOrder,
            media = media,
            mimeType = mimeType,
            transform = transform,
            style = style
        )
    }

    /**
     * 겹침 층 값만 바꾼 [ImageElement] 반환 ([PageElement.withZOrder] override).
     *
     * [zOrder] 가 현재 값과 같으면 this 를 반환한다. 아니면 [id] / [bounds] / [media] /
     * [mimeType] / [transform] / [style] 을 모두 보존한다.
     *
     * @param zOrder 새로 배정할 겹침 층 값.
     * @return [zOrder] 를 가진 [ImageElement] (값이 같으면 this).
     */
    override fun withZOrder(zOrder: Int): ImageElement {
        if (zOrder == this.zOrder) return this
        return ImageElement(
            id = id,
            bounds = bounds,
            zOrder = zOrder,
            media = media,
            mimeType = mimeType,
            transform = transform,
            style = style
        )
    }

    /**
     * 이동량 ([deltaX], [deltaY]) 을 [transform] 의 offset 에 더한 [ImageElement] 반환 — 이동의 표현.
     *
     * [bounds] 는 그대로 두고 [transform] offset 에만 누적한다. offset 은 스케일·회전 뒤에 더해지므로
     * 표시 rect([displayBoundsEmu])가 정확히 ([deltaX], [deltaY]) 만큼 옮겨진다. 나머지 필드는 모두
     * 보존한다. [bounds] 자체를 옮기는 [translatedY](페이지 분할·결합의 좌표계 변환)와 달리 이동의
     * 표현이며, 조작 중 이동(application rebuilder)과 용지 변경의 페이지 안 밀어 넣기
     * ([translatedIntoPage])가 함께 쓰는 단일 산출점이다.
     *
     * @param deltaX offset X 에 더할 이동량 (EMU).
     * @param deltaY offset Y 에 더할 이동량 (EMU).
     * @return offset 이 이동된 새 [ImageElement].
     */
    fun translated(deltaX: Long, deltaY: Long): ImageElement = ImageElement(
        id = id,
        bounds = bounds,
        zOrder = zOrder,
        media = media,
        mimeType = mimeType,
        transform = transform.combine(ElementTransform(offsetX = deltaX, offsetY = deltaY)),
        style = style
    )

    /**
     * 테두리 잉크가 표시 rect([displayBoundsEmu]) 밖으로 나가는 축 방향 최대 돌출량 (EMU) — 잉크 경계
     * ([inkBoundsEmu])의 확장 폭. 테두리가 없으면 0 이다.
     *
     * 테두리는 창 사각형에 그려지므로 직각 모서리([LineInkExtent.RIGHT_ANGLE_MITER_RATIO])의 닫힌 경로로
     * [LineInkExtent.outsetEmu] 에 넘긴다(레거시 배율 `max(|scaleX|, |scaleY|)` 포함).
     */
    fun inkOutsetEmu(): Long = style.border?.let { border ->
        LineInkExtent.outsetEmu(
            line = border,
            cornerMiterRatio = LineInkExtent.RIGHT_ANGLE_MITER_RATIO,
            open = false,
            scale = maxOf(abs(transform.scaleX), abs(transform.scaleY))
        )
    } ?: 0L
}
