package com.starpiece.docunote.domain.handwriting.brush

import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.layout.CoordinateSystem

/**
 * 손글씨 획의 잉크 반폭(EMU) — 중심선에서 보이는 잉크 가장자리까지의 거리.
 *
 * 굵기 산식은 [DeterministicBrush] 하나다. 렌더(외곽선 반폭 = 점마다 `calculateWidth(profile, baseWidth, pressure) / 2`)와
 * 같은 함수를 같은 인자로 불러 단위만 EMU 로 바꾼다 — 지우개 히트가 "원이 보이는 잉크에 닿으면 지운다" 를 판정할 때
 * 그 잉크가 화면에 그려진 굵기와 같다.
 *
 * 필압은 0..1 로 잘라 쓴다 — 저장된 획의 필압이 범위 밖이어도(외부에서 만든 파일 등) 굵기 산식이 예외를 던지지 않는다.
 */
object StrokeInkExtent {

    /**
     * 점 하나의 잉크 반폭.
     *
     * @param penType 획의 펜 종류.
     * @param baseWidth 획의 기본 굵기 (pt, 0 이상).
     * @param pressure 그 점의 필압. 0..1 밖이면 잘라 쓴다.
     * @return 잉크 반폭 (EMU).
     */
    fun halfWidthEmu(penType: PenType, baseWidth: Float, pressure: Float): Long {
        val profile = DeterministicBrush.getProfile(penType)
        val width = DeterministicBrush.calculateWidth(profile, baseWidth, pressure.coerceIn(0f, 1f))
        return CoordinateSystem.pointToEMU(width / 2f)
    }

    /**
     * 획 전체의 잉크 반폭 상한 — 필압 1.0 기준 굵기의 절반. 점마다의 반폭은 이 값을 넘지 않는다.
     *
     * @param penType 획의 펜 종류.
     * @param baseWidth 획의 기본 굵기 (pt, 0 이상).
     * @return 잉크 반폭 상한 (EMU).
     */
    fun maxHalfWidthEmu(penType: PenType, baseWidth: Float): Long {
        val profile = DeterministicBrush.getProfile(penType)
        return CoordinateSystem.pointToEMU(DeterministicBrush.calculateMaxWidth(profile, baseWidth) / 2f)
    }
}
