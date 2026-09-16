package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.ui.unit.Constraints
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [ContentCanvasNodeExtentBudget.MAX_NODE_EXTENT_PX] 이 Compose `Constraints` 비트 패킹
 * 프레임워크의 실측값과 여전히 일치하는지를 확인하는 프레임워크 오라클(순수 JVM — Robolectric
 * 불필요, `androidx.compose.ui.unit.Constraints` 는 Android 플랫폼 API 를 호출하지 않는 순수
 * Kotlin 비트 연산이다).
 *
 * Compose `Constraints` 는 두 축 값을 단일 `Long` 에 비트 패킹하며, 값 범위별 필요 비트 수는
 * `< 8,191 → 13`, `< 32,767 → 15`, `< 65,535 → 16`, `< 262,143 → 18`, 그 외 → 255 다. 두 축의
 * 비트 합이 31 을 넘으면 `IllegalArgumentException` 을 던진다. 이 클래스는 그 절벽을 **한 번에
 * 한 축만 움직여** 실측하고, 결과가 [ContentCanvasNodeExtentBudget] 의 유도(양축 15 bit 상한
 * 32,766)와 일치하는지를 매 Compose BOM 상향마다 재확인하는 방아쇠다 — 이 클래스가 RED 가 되면
 * 비트 배분이 바뀐 것이므로 [ContentCanvasNodeExtentBudget] 의 유도 전체를 재확인해야 한다.
 */
class ContentCanvasNodeExtentBudgetFrameworkOracleTest {

    @Test
    fun `MAX_NODE_EXTENT_PX 는 15 bit 최댓값 32,766 이다`() {
        // 리터럴 pin — 프레임워크 실측값이 상수 문서와 어긋나지 않았는지 직접 봉인.
        assertTrue(
            "MAX_NODE_EXTENT_PX == 32_766f",
            ContentCanvasNodeExtentBudget.MAX_NODE_EXTENT_PX == 32_766f
        )
        // 하한 sanity — 실기기 viewport(최대 관측 2330 x 1683) 보다 항상 크다.
        assertTrue(
            "MAX_NODE_EXTENT_PX >= 8_192f (실기기 viewport 한 변보다 커야 하는 하한 sanity)",
            ContentCanvasNodeExtentBudget.MAX_NODE_EXTENT_PX >= 8_192f
        )
    }

    @Test
    fun `양축 모두 예산에서 성립하고 예산+1 에서 던진다`() {
        val b = ContentCanvasNodeExtentBudget.MAX_NODE_EXTENT_PX.toInt()

        // 성립 — 양축 15 bit 최댓값(15 + 15 = 30 <= 31).
        Constraints(minWidth = 0, maxWidth = b, minHeight = 0, maxHeight = b)

        // 던짐 — 양축 (b+1) 은 16 bit 로 승격되어 16 + 16 = 32 > 31.
        assertThrows(IllegalArgumentException::class.java) {
            Constraints(minWidth = 0, maxWidth = b + 1, minHeight = 0, maxHeight = b + 1)
        }
    }

    @Test
    fun `절벽 1 — 폭 8,191 고정, 높이 65,534 성립 65,535 던짐 (15+16=31 대 15+18=33)`() {
        Constraints(minWidth = 0, maxWidth = 8_191, minHeight = 0, maxHeight = 65_534)

        assertThrows(IllegalArgumentException::class.java) {
            Constraints(minWidth = 0, maxWidth = 8_191, minHeight = 0, maxHeight = 65_535)
        }
    }

    @Test
    fun `절벽 2 — 폭 8,190 고정, 높이 262,142 성립 262,143 던짐 (13+18=31 대 13+255)`() {
        Constraints(minWidth = 0, maxWidth = 8_190, minHeight = 0, maxHeight = 262_142)

        assertThrows(IllegalArgumentException::class.java) {
            Constraints(minWidth = 0, maxWidth = 8_190, minHeight = 0, maxHeight = 262_143)
        }
    }

    @Test
    fun `절벽 3(상대축 별도 쌍) — 높이 262,142 고정, 폭 8,190 성립 8,191 던짐 (13+18=31 대 15+18=33)`() {
        Constraints(minWidth = 0, maxWidth = 8_190, minHeight = 0, maxHeight = 262_142)

        assertThrows(IllegalArgumentException::class.java) {
            Constraints(minWidth = 0, maxWidth = 8_191, minHeight = 0, maxHeight = 262_142)
        }
    }
}
