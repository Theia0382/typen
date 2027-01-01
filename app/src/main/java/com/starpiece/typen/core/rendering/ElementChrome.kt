package com.starpiece.typen.core.rendering

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Px

/**
 * element(도형·이미지) 선택 핸들·bounding box 테두리의, 표시 시점 배율 역보정이 끝난 규격.
 *
 * 값 전부가 content px([rotationHandleOffsetEmu] 만 예외로 page-local EMU)이며, renderer 가 그대로
 * 그리면 화면에서 항상 같은 dp 크기로 보인다 — viewport 배율이 몇이든 호출부가 배율을 미리 나눠
 * 넣은 결과다. [rotationHandleOffsetEmu] 는 px 가 아니라 EMU 인 이유 — 회전 핸들 위치는 다른 핸들
 * 좌표와 같은 좌표 공간(page-local EMU)에서 다뤄져야 렌더 축과 hit 판정 축이 같은 값을 공유할 수
 * 있다.
 *
 * @property handleRadiusPx 핸들 원의 시각 반지름.
 * @property handleStrokeWidthPx 핸들 원 테두리 두께.
 * @property boundsBorderStrokeWidthPx 선택 bounding box 테두리 두께.
 * @property rotationHandleOffsetEmu 회전 핸들이 bounding box 상단 중앙에서 떨어지는 거리(page-local EMU).
 */
data class ResolvedHandleChrome(
    val handleRadiusPx: Px,
    val handleStrokeWidthPx: Px,
    val boundsBorderStrokeWidthPx: Px,
    val rotationHandleOffsetEmu: Emu
)

/**
 * crop 미리보기 외곽선·crop 마크의, 표시 시점 배율 역보정이 끝난 규격 — 전부 content px.
 *
 * @property outlineStrokeWidthPx crop rect 외곽선 두께.
 * @property markLengthPx crop 꼭짓점 L 자 마크의 팔 길이.
 * @property edgeMarkLengthPx crop 변 중점 막대 길이.
 * @property markThicknessPx crop 마크 두께.
 * @property markBackdropRadiusPx crop 마크 뒤에 까는 흰 반투명 원의 반지름 — 어두운 이미지 · dim 위에서도 마크가 보이게.
 */
data class ResolvedCropChrome(
    val outlineStrokeWidthPx: Px,
    val markLengthPx: Px,
    val edgeMarkLengthPx: Px,
    val markThicknessPx: Px,
    val markBackdropRadiusPx: Px
)
