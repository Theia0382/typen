package com.starpiece.docunote.presentation.compose.toolbar

/**
 * 도형 선/채우기에 사용되는 색상 팔레트
 *
 * PenColors(5색)와 유사하게 문서 작성에 자주 사용되는 색상을 제공합니다.
 * ARGB Int 형식으로 ColorButton 컴포넌트와 호환됩니다.
 */
object ShapeColors {
    /** 검정 */
    val BLACK = 0xFF000000.toInt()
    /** 진한 파랑 */
    val BLUE = 0xFF1976D2.toInt()
    /** 진한 빨강 */
    val RED = 0xFFD32F2F.toInt()
    /** 진한 초록 */
    val GREEN = 0xFF388E3C.toInt()
    /** 주황 */
    val ORANGE = 0xFFF57C00.toInt()

    /**
     * 선 색상 팔레트
     *
     * 5개 색상: 검정, 파랑, 빨강, 초록, 주황
     */
    val LINE_PALETTE = listOf(BLACK, BLUE, RED, GREEN, ORANGE)

    /**
     * 채우기 색상 팔레트
     *
     * 선 색상과 동일한 색상에 밝은 계열 추가를 고려했으나,
     * 일관성을 위해 동일한 팔레트를 사용합니다.
     * 채우기 색상은 FillStyle.alpha로 투명도를 별도 조정할 수 있습니다.
     */
    val FILL_PALETTE = listOf(
        0xFFFFFFFF.toInt(),  // 흰색
        0xFFBBDEFB.toInt(),  // 연한 파랑
        0xFFFFCDD2.toInt(),  // 연한 빨강
        0xFFC8E6C9.toInt(),  // 연한 초록
        0xFFFFE0B2.toInt()   // 연한 주황
    )
}
