package com.starpiece.docunote.presentation.layout

import com.starpiece.docunote.domain.layout.CoordinateSystem

/**
 * 화면 px 로 주어진 길이를 표시 시점 배율의 page-local EMU 길이로 환산한다.
 *
 * 화면 px 길이 ÷ [scale] = content px 길이(zoom 을 벗겨낸 길이)이며, 그 값을
 * [CoordinateSystem.pixelToEMU] 로 EMU 화한다 — 점 좌표의 역변환이 아니라 **길이**의 환산이므로
 * viewport offset·transformOrigin 항은 개입하지 않는다. 결과 EMU 를 어떤 점에 더해 같은 배율로
 * 다시 화면에 정변환하면 정확히 [screenPx] 만큼 이동한 점이 되므로, 이 길이는 배율과 무관하게
 * 화면에서 일정하다.
 *
 * 텍스트 선택 핸들 여유와 element 선택 핸들 규격이 함께 쓰는 화면 dp → EMU 환산 권위다 — 화면
 * 상수 크기로 그려지는 chrome 을 문서 좌표계(EMU)에 놓아야 하는 소비자는 전부 이 함수를 거친다.
 *
 * @param screenPx 화면 px 길이(호출부가 자신의 `Density` 로 dp 를 px 화한 값).
 * @param scale 표시 시점 viewport 배율(> 0).
 * @param dpi 화면 DPI([com.starpiece.docunote.domain.layout.DpiConstants.densityToDpi]).
 * @return page-local EMU 길이(버림).
 * @throws IllegalArgumentException [scale] 이 0 이하이거나, 위임 대상
 *   [CoordinateSystem.pixelToEMU] 가 거부하는 입력일 때 — [screenPx] 가 NaN·Infinite 이거나
 *   [dpi] 가 유효 범위 밖이면 그 안의 검증이 던진다(호출부가 화면 Density·표시 배율에서
 *   유도한 유한값·양의 DPI 를 넘기면 발화하지 않는다).
 */
internal fun screenLengthToPageLocalEmu(screenPx: Float, scale: Float, dpi: Float): Long {
    require(scale > 0f) { "scale must be positive: $scale" }
    return CoordinateSystem.pixelToEMU(screenPx / scale, dpi)
}
