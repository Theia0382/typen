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
     * 채우기 색상 팔레트 — 선 색상과 **별도 집합**인 밝은 계열 5색
     * (흰색 / 연한 파랑 / 연한 빨강 / 연한 초록 / 연한 주황).
     *
     * 채우기는 선 위에 넓은 면으로 깔리므로 [LINE_PALETTE] 의 진한 색을 그대로 쓰면 도형 내부
     * 텍스트·아래 콘텐츠 가독성이 무너진다. 두 집합의 선두 3색이 서로소인 것은 우연이 아니라
     * 계약이다 — 선 색상·채우기 색상 팔레트는 INSERT 패널에 동시 표시되며, 인라인 프리셋이
     * 겹치면 색-파생 testTag 가 중복돼 노드 lookup 이 파손된다 (ColorPaletteSelector 계약).
     *
     * 채우기 투명도는 이 팔레트가 아니라 FillStyle.alpha 가 별도로 조정한다.
     */
    val FILL_PALETTE = listOf(
        0xFFFFFFFF.toInt(),  // 흰색
        0xFFBBDEFB.toInt(),  // 연한 파랑
        0xFFFFCDD2.toInt(),  // 연한 빨강
        0xFFC8E6C9.toInt(),  // 연한 초록
        0xFFFFE0B2.toInt()   // 연한 주황
    )
}
