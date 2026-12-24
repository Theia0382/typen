package com.starpiece.typen.sourcegate

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * 테마 scrim 에 농도를 직접 씌우는 구문(`scrim.copy(alpha`)은 `Dim.kt` 한 곳뿐이다 — 다른 곳은 `dimColor(DimLevel.…)` 로 색을
 * 얻는다. 단계별 농도와 소비자가 고르는 단계는 `app` 의 `DimDefinitionGateTest` 가 본다.
 */
class DimScrimOwnerSourceGateTest {

    @Test
    fun `scrim 에 농도를 씌우는 구문은 Dim_kt 한 곳뿐이다`() {
        val owners = RepositorySources.repository.mainKotlin()
            .filter { SCRIM_ALPHA_REGEX.containsMatchIn(it.readText()) }
            .map { it.name }

        assertThat(owners).containsExactly("Dim.kt")
    }

    private companion object {
        val SCRIM_ALPHA_REGEX = Regex("""scrim\s*\.\s*copy\s*\(\s*alpha""")
    }
}
