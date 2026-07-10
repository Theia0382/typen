package com.starpiece.docunote.domain.image.model

import com.starpiece.docunote.domain.shape.model.LineDash
import com.starpiece.docunote.domain.shape.model.LineStyle
import kotlinx.serialization.Serializable

/**
 * 이미지 시각 스타일 (테두리 + crop 예약 자리).
 *
 * 불변 패턴 (Immutable) — with* 메서드로 복사본을 생성하여 스타일을 변경합니다.
 *
 * @property border 영구 테두리 선 스타일. null = 테두리 없음 (기본).
 *                  [LineStyle] 재사용 — color(ARGB Int) / width(Points) / dashPattern /
 *                  capStyle / joinStyle. 렌더링 시 width 는
 *                  CoordinateSystem.pointToPixel 로 매체 DPI 변환됩니다.
 * @property crop 소스 이미지 crop 영역 (정규화 분율 0.0~1.0). null = crop 없음 (기본).
 *               값의 clamp / 정규화 / fold 는 생산자(application) 책임이며, 모델은 값만
 *               보유한다 (도메인 순수성). 검증은 비-throw advisory
 *               ([com.starpiece.docunote.domain.document.validation.DocumentValidator.adviseImageCrop]).
 *
 * @see com.starpiece.docunote.domain.document.model.ImageElement
 * @see LineStyle
 */
@Serializable
data class ImageStyle(
    val border: LineStyle? = null,
    val crop: ImageCrop? = null
) {
    /** 테두리 설정/해제 — null 전달 시 테두리 없음. */
    fun withBorder(border: LineStyle?): ImageStyle = copy(border = border)

    /** 테두리 색 변경 — 테두리 없음 상태면 기본 LineStyle 로 활성 후 적용. */
    fun withBorderColor(color: Int): ImageStyle =
        copy(border = (border ?: LineStyle()).copy(color = color))

    /** 테두리 두께(Points) 변경 — 테두리 없음 상태면 기본 LineStyle 로 활성 후 적용. */
    fun withBorderWidth(width: Float): ImageStyle =
        copy(border = (border ?: LineStyle()).copy(width = width))

    /** 테두리 패턴 변경 — 테두리 없음 상태면 기본 LineStyle 로 활성 후 적용. */
    fun withBorderDash(pattern: LineDash): ImageStyle =
        copy(border = (border ?: LineStyle()).copy(dashPattern = pattern))

    /** crop 설정/해제 — null 전달 시 crop 없음. border 는 copy() 로 보존. */
    fun withCrop(crop: ImageCrop?): ImageStyle = copy(crop = crop)

    companion object {
        /** 기본 스타일: 테두리 없음, crop 없음. */
        val DEFAULT = ImageStyle()
    }
}

/**
 * 소스 이미지 crop 영역 — 정규화 분율 (0.0 ~ 1.0) 좌표.
 *
 * 소스 비트맵의 픽셀 해상도와 무관하게 (left, top, right, bottom) 분율로 crop 영역을
 * 표현합니다 (전체 이미지 = (0, 0, 1, 1)).
 *
 * 의미 계약: `0.0 <= left < right <= 1.0`, `0.0 <= top < bottom <= 1.0`.
 *
 * **init 은 계약을 검증하지 않습니다 (non-throwing)**. 계약 범위 밖 malformed 값도 그대로
 * 흡수하여, 구버전/외부 `.dnote` 역직렬화 시 로드 실패 없이 forward 호환(Loose)을 보존합니다.
 * 계약 clamp / 정규화 / fold 는 생산자(application, 편집 커밋)의 책임이며, 로드된 값의
 * 계약 위반 진단은 [com.starpiece.docunote.domain.document.validation.DocumentValidator.adviseImageCrop]
 * 이 비-throw advisory 로만 보고합니다 (throw 없음).
 */
@Serializable
data class ImageCrop(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f
)
