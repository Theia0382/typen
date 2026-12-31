package com.starpiece.typen.core.document.image

import com.starpiece.typen.core.document.shape.LineDash
import com.starpiece.typen.core.document.shape.LineStyle
import kotlinx.serialization.Serializable

/**
 * 이미지 시각 스타일 (테두리 + crop 영역).
 *
 * 불변 패턴 (Immutable) — with* 메서드로 복사본을 생성하여 스타일을 변경합니다.
 *
 * @property border 영구 테두리 선 스타일. null = 테두리 없음 (기본).
 *                  [LineStyle] 재사용 — color(ARGB Int) / width(Points) / dashPattern /
 *                  capStyle / joinStyle. 렌더링 시 width 는
 *                  CoordinateSystem.pointToPixel 로 매체 DPI 변환됩니다.
 * @property crop 소스 이미지 crop 영역 (source 분율 공간의 평행사변형 — [ImageCrop]). null = crop 없음 (기본).
 *               값의 clamp / 정규화 / fold 는 생산자(application) 책임이며, 모델은 값만
 *               보유한다 (도메인 순수성). 검증은 비-throw advisory
 *               ([com.starpiece.typen.core.document.validation.DocumentValidator.adviseImageCrop]).
 *
 * @see com.starpiece.typen.core.document.model.ImageElement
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
 * 소스 이미지 crop 영역 — crop rect 를 source 분율 공간(이미지 원본을 (0, 0) ~ (1, 1) 로 정규화한 공간, 소스
 * 비트맵 픽셀 해상도와 무관)으로 옮긴 평행사변형.
 *
 * crop rect 의 세 꼭짓점이 놓인 source 분율 좌표로 정한다:
 * - 왼쪽 위 TL = ([left], [top])
 * - 오른쪽 위 TR = ([right], [top] + [topRightDy])
 * - 왼쪽 아래 BL = ([left] + [bottomLeftDx], [bottom])
 * - 오른쪽 아래 BR = TR + BL − TL
 *
 * 두 오프셋이 0 이면 source 축에 나란한 사각형 (left, top) ~ (right, bottom) 이다(전체 이미지 = (0, 0, 1, 1)).
 * 0 이 아니면 crop rect 가 source 에 대해 돈 것이다(자르기 모드 회전 — 비균일 scale 로 저장된 구 문서의 이미지는 전단된 평행사변형) —
 * 평행사변형은 crop rect 에 대해 정의되므로 자르기 모드 밖의 이동 · 리사이즈 · element 회전은 이 값을 바꾸지 않는다
 * (자르기 모드의 조작은 이미지를 화면에 둔 채 crop rect 를 바꿔 — 회전이면 element 회전도 함께 — 이 값을 다시 구한다).
 *
 * 꼭짓점은 crop rect 의 TL · TR · BL 에 대응하므로 방향을 담는다 — source 가 180° 돌면 `left = 1 · right = 0` 이다.
 *
 * 의미 계약(덮임 — source rect 가 crop rect 를 다 덮는다): 네 꼭짓점이 모두 `[0, 1]²` 안이고(경계 밖으로
 * [contractTolerance] 이내는 안으로 본다 — 저장하지 않고 `TR + BL − TL` 로 셈하는 BR 에 남는 반올림 잡음), 두 변
 * 벡터(TR − TL · BL − TL)의 길이가 0 이 아니며 넓이(외적)가 0 이 아니고, 값이 모두 유한하다.
 *
 * **init 은 계약을 검증하지 않습니다 (non-throwing)**. 계약 범위 밖 malformed 값도 그대로
 * 흡수하여, 구버전/외부 `.typen` 역직렬화 시 로드 실패 없이 forward 호환(Loose)을 보존합니다.
 * 계약 clamp / 정규화 / fold 는 생산자(application, 편집 커밋)의 책임이며, 로드된 값의
 * 계약 위반 진단은 [com.starpiece.typen.core.document.validation.DocumentValidator.adviseImageCrop]
 * 이 비-throw advisory 로만 보고합니다 (throw 없음).
 *
 * @property left TL 꼭짓점 x (source 분율).
 * @property top TL 꼭짓점 y (source 분율).
 * @property right TR 꼭짓점 x (source 분율).
 * @property bottom BL 꼭짓점 y (source 분율).
 * @property topRightDy TR 꼭짓점 y − TL 꼭짓점 y (source 분율). 0 이면 crop rect 위 변이 source 가로축과 나란하다.
 * @property bottomLeftDx BL 꼭짓점 x − TL 꼭짓점 x (source 분율). 0 이면 crop rect 왼 변이 source 세로축과 나란하다.
 */
@Serializable
data class ImageCrop(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
    val topRightDy: Float = 0f,
    val bottomLeftDx: Float = 0f
) {
    companion object {
        /** 꼭짓점 덮임 계약 허용 오차의 고정 몫(source 분율) — Float 반올림 잡음. */
        const val CONTRACT_TOLERANCE: Float = 1e-5f

        /**
         * 꼭짓점 덮임 계약 허용 오차의 EMU 몫 — crop rect 를 정수 EMU 로 반올림한 차(꼭짓점마다 1 EMU 미만, 대각 방향이면 √2
         * 미만)를 덮는 길이.
         */
        const val CONTRACT_TOLERANCE_EMU: Double = 2.0

        /**
         * crop rect 크기 [cropRectWidthEmu] × [cropRectHeightEmu] 인 crop 의 꼭짓점 덮임 허용 오차(source 분율).
         *
         * 기운 crop 의 꼭짓점 셋은 생산자가 경계로 붙여 저장하지만 BR 은 `TR + BL − TL` 로 셈하므로, crop rect 를 정수 EMU 로
         * 반올림한 차가 source 분율로 남는다 — 크기는 그 차를 source 변 길이로 나눈 값이다. source 는 crop rect 를 덮으므로
         * source 의 짧은 변은 crop rect 의 짧은 변보다 짧지 않다 — 그래서 `CONTRACT_TOLERANCE_EMU ÷ crop rect 짧은 변` 이 이미지
         * 크기와 무관하게 그 잡음을 덮는다(1 인치 crop rect 면 약 2.2e-6). 크기가 0 이하면(퇴화) 고정 몫만 쓴다.
         */
        fun contractTolerance(cropRectWidthEmu: Long, cropRectHeightEmu: Long): Float {
            val shortSide = minOf(cropRectWidthEmu, cropRectHeightEmu)
            if (shortSide <= 0L) return CONTRACT_TOLERANCE
            return (CONTRACT_TOLERANCE + CONTRACT_TOLERANCE_EMU / shortSide).toFloat()
        }

        /**
         * crop rect 가 이미지 축에 나란한가 — crop 평행사변형의 두 변(TR − TL · BL − TL)이 각각 source 축 하나의 방향이면(crop rect
         * 가 이미지에 대해 0 · 90 · 180 · 270°) 참. crop 없음(null)도 참.
         *
         * TR − TL = ([ImageCrop.right] − [ImageCrop.left], [ImageCrop.topRightDy]), BL − TL = ([ImageCrop.bottomLeftDx],
         * [ImageCrop.bottom] − [ImageCrop.top]) 이라 0 · 180° 는 두 오프셋이 0, 90 · 270° 는 `left == right` 이고 `top == bottom` 이다.
         * 정확 비교다 — 이미지 축 스냅으로 붙인 결과는 이 형태로 접혀 저장되고, 그 뒤 crop 마크 · crop rect 이동도 이 형태를 지킨다.
         * 구 문서 비균일 scale 로 생긴 전단 평행사변형은 어느 형태도 아니다(거짓).
         *
         * 나란하지 않은(기운) crop 이미지는 자르기 모드 밖에서 변 중점 리사이즈를 내지 않는다 — 한 축 리사이즈가 이미지를 전단하기
         * 때문이다. 꼭짓점 리사이즈는 종횡비를 지켜 전단이 없다. 핸들 판정과 그림이 이 술어 하나로 같은 핸들 집합을 고른다.
         */
        fun isAlignedToImageAxes(crop: ImageCrop?): Boolean =
            crop == null || (crop.topRightDy == 0f && crop.bottomLeftDx == 0f) || (crop.left == crop.right && crop.top == crop.bottom)
    }
}
