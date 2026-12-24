package com.starpiece.typen.presentation.layout

import com.starpiece.typen.core.document.geometry.CoordinateSystem

/**
 * 화면에서 [screenLength] px 로 보이는 길이의 content px 길이 — 표시 시점 배율 [scale] 을 벗겨 낸다(배율 역보정).
 *
 * 점 좌표의 역변환이 아니라 **길이**의 환산이므로 viewport offset · transformOrigin 항은 개입하지 않는다. 결과를
 * content 좌표에 그리면 같은 배율의 화면에서 정확히 [screenLength] px 로 보이므로, 이 길이는 배율과 무관하게
 * 화면에서 일정하다.
 *
 * 화면 상수 크기로 그려지는 chrome 을 content 좌표계에 그리는 소비자(텍스트 선택 핸들 · element 선택 핸들과
 * 테두리 · crop chrome · 페이지 chrome 테두리)와 그 길이를 EMU 로 놓는 [screenLengthToPageLocalEmu] 가 전부 이 함수를 거친다 — 화면 길이
 * → content px 환산의 단일 권위다.
 *
 * @param screenLength 화면 px 길이(호출부가 자신의 `Density` 로 dp 를 px 화한 값).
 * @param scale 표시 시점 viewport 배율(> 0).
 * @return content px 길이.
 * @throws IllegalArgumentException [scale] 이 0 이하일 때(표시 배율은 `TransformState` 가 `MIN_SCALE` 이상으로
 *   묶으므로 화면 경로에서는 발화하지 않는다).
 */
internal fun screenLengthToContentPx(screenLength: Float, scale: Float): Float {
    require(scale > 0f) { "scale must be positive: $scale" }
    return screenLength / scale
}

/**
 * 화면 px 로 주어진 길이를 표시 시점 배율의 page-local EMU 길이로 환산한다.
 *
 * [screenLengthToContentPx] 로 content px 길이(zoom 을 벗겨낸 길이)를 얻고, 그 값을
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
 * @param dpi 화면 DPI([com.starpiece.typen.domain.layout.DpiConstants.densityToDpi]).
 * @return page-local EMU 길이(버림).
 * @throws IllegalArgumentException [scale] 이 0 이하이거나([screenLengthToContentPx]), 위임 대상
 *   [CoordinateSystem.pixelToEMU] 가 거부하는 입력일 때 — [screenPx] 가 NaN·Infinite 이거나
 *   [dpi] 가 유효 범위 밖이면 그 안의 검증이 던진다(호출부가 화면 Density·표시 배율에서
 *   유도한 유한값·양의 DPI 를 넘기면 발화하지 않는다).
 */
internal fun screenLengthToPageLocalEmu(screenPx: Float, scale: Float, dpi: Float): Long =
    CoordinateSystem.pixelToEMU(screenLengthToContentPx(screenPx, scale), dpi)
