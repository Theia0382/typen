package com.starpiece.docunote.presentation.compose.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * 화면 강조용 dim 의 단계 — 색은 테마 `scrim`, 농도만 여기서 정한다(정의 하나 — ADR-0278).
 *
 * dim 은 화면에서만 그리는 표시 효과다 — 문서 렌더(PDF · 썸네일)에는 들지 않는다. 소비자는 [dimColor] 로 색을 얻고, 구멍을
 * 뚫는 그리기는 [com.starpiece.docunote.presentation.rendering.util.DimOverlay] 하나를 쓴다.
 *
 * @property alpha 테마 scrim 에 씌우는 농도(0..1).
 */
enum class DimLevel(val alpha: Float) {
    /** 1단계 — 색상 팔레트 모달 · 스포이드 · 이미지 배치 모드 · 자르기 모드의 source rect 안 crop rect 밖. */
    LIGHT(0.2f),

    /** 2단계 — 자르기 모드의 source rect 밖. 1단계보다 짙어 crop 할 수 있는 범위(source rect)가 드러난다. */
    STRONG(0.5f)
}

/** [level] 의 dim 색 — 테마 `scrim` 에 단계 농도를 씌운다. */
@Composable
fun dimColor(level: DimLevel): Color = MaterialTheme.colorScheme.scrim.copy(alpha = level.alpha)
