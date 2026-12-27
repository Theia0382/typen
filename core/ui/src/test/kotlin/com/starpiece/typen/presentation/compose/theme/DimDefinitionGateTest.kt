package com.starpiece.typen.presentation.compose.theme

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * 화면 dim 의 단계별 농도 — 1단계 0.2(팔레트 · 스포이드 · 이미지 배치의 dim 과 같은 값), 2단계 0.5.
 *
 * 농도는 [DimLevel] 에만 있고 소비자는 `dimColor(DimLevel.…)` 로 색을 얻는다. 소비자가 기대한 단계를 고르는지와 테마 scrim 에
 * 농도를 직접 씌우는 곳이 하나뿐인지는 모든 모듈을 훑는 `DimScrimOwnerSourceGateTest`(source-gate 모듈)가 본다.
 */
class DimDefinitionGateTest {

    @Test
    fun `단계 농도는 1단계 0_2 · 2단계 0_5`() {
        assertThat(DimLevel.LIGHT.alpha).isEqualTo(0.2f)
        assertThat(DimLevel.STRONG.alpha).isEqualTo(0.5f)
    }
}
