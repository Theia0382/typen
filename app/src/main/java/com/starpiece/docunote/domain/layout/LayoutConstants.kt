package com.starpiece.docunote.domain.layout

/**
 * 레이아웃 모듈 공통 상수 정의
 *
 * LayoutEngineImpl과 PositionCalculator에서 사용하는
 * 하드코딩된 값들을 상수화하여 중복을 제거하고 유지보수성을 향상시킵니다.
 *
 * @see com.starpiece.docunote.domain.layout.LayoutEngineImpl
 * @see com.starpiece.docunote.domain.layout.PositionCalculator
 */
object LayoutConstants {

    /**
     * 첫 Paragraph 추가 오프셋 (포인트 단위)
     *
     * 헤더 영역(EditorToolbar) 아래 충분한 공간을 확보하기 위한 값입니다.
     * 이 오프셋은 문서의 첫 번째 Paragraph가 헤더에 가려지지 않도록 합니다.
     *
     * **사용 위치**:
     * - LayoutEngineImpl.kt line 117
     * - PositionCalculator.kt line 275, 523, 532
     *
     * **연관 값**:
     * - MainEditorView.HEADER_HEIGHT_PX (96px @ 1.0 density)
     * - dimens.xml: header_height (96dp)
     *
     * **단위**: Points (pt)
     */
    const val FIRST_PARAGRAPH_OFFSET_PT = 30f

    /**
     * 빈 Paragraph의 기본 줄 높이 (포인트 단위)
     *
     * 텍스트가 없는 빈 Paragraph의 높이를 계산할 때 사용합니다.
     * 기본 폰트 크기와 동일한 값으로 설정되어 자연스러운 줄 간격을 제공합니다.
     *
     * **사용 위치**:
     * - LayoutEngineImpl.kt line 214
     * - PositionCalculator.kt line 339
     *
     * **단위**: Points (pt)
     */
    const val DEFAULT_LINE_HEIGHT_PT = 14.0f

    /**
     * 기본 폰트 크기 (포인트 단위)
     *
     * 사용자가 폰트 크기를 지정하지 않았을 때 사용하는 기본값입니다.
     * MS Word의 기본 폰트 크기(11pt)보다 약간 크게 설정하여 태블릿에서의 가독성을 향상시킵니다.
     *
     * **사용 위치**:
     * - LayoutEngineImpl.kt line 224
     * - PositionCalculator.kt line 349
     *
     * **관련 리소스**:
     * - arrays.xml: font_sizes 배열의 "Normal" 크기
     *
     * **단위**: Points (pt)
     */
    const val DEFAULT_FONT_SIZE_PT = 14.0f
}
