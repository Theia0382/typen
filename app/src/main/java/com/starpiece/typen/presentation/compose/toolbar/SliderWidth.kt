package com.starpiece.typen.presentation.compose.toolbar

import com.starpiece.typen.document.Pt
import kotlin.math.roundToInt

/**
 * 두께 Slider(선 두께 · 이미지 테두리 두께 · 펜 두께)가 커밋하는 두께 — 가장 가까운 정수 pt.
 *
 * 1pt 눈금 Slider 는 눈금 값을 float 보간으로 만들어 7 눈금이 7.0000005 처럼 정수에서 조금 벗어난다. 커밋 전에
 * 정수로 맞춰 저장값에 그 오차가 남지 않게 한다.
 *
 * @param raw Slider 가 넘긴 값 (pt).
 * @return 가장 가까운 정수 pt.
 */
fun snappedWidth(raw: Pt): Pt = Pt(raw.value.roundToInt().toFloat())

/**
 * 두께 라벨 문자열 — 가장 가까운 정수 pt (예: `"8pt"`).
 *
 * 저장값이 정수에 아주 가까운 float(7.9999995 등)이어도 절사하지 않고 반올림해 Slider 눈금과 같은 수를 보인다.
 *
 * @param width 두께 (pt).
 * @return `"{정수}pt"`.
 */
fun widthLabel(width: Pt): String = "${width.value.roundToInt()}pt"
