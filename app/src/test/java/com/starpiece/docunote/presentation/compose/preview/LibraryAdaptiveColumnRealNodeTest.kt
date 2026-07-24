package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DS4 — Library Adaptive 열 수 산식(D62, §4)의 독립 실노드 대조.
 *
 * [DesignPreviewDensitySetGateTest] 의 DS3 는 [DesignPreviewChromeMockupGenerator.libraryScreen]
 * 이 §4 표(cols/cardWidthDp)를 손 재유도(replica)한 산식을 그대로 다시 계산해 pin 하므로, 그
 * 자체로는 "실제로 `LazyVerticalGrid` 가 이 폭에서 이만큼 열을 만드는가" 라는 주장의 독립
 * 검증이 아니다(forward-replica 등급, §6.2). 본 파일은 실 `LazyVerticalGrid`
 * (`GridCells.Adaptive(minSize = 160.dp)` + `contentPadding(12.dp)` + 가로·세로
 * `spacedBy(12.dp)` — `LibraryScreen.kt:430-436` 동일 파라미터)를 밀도 5단계의 논리 폭
 * qualifier 로 직접 조성해 1행에 배치되는 아이템 개수를 [androidx.compose.ui.test.getBoundsInRoot]
 * 로 실측하고, §4 표의 `cols` 리터럴과 대조한다 — 열 수는 dp 공간 결정(정수 나눗셈)이라 밀도
 * qualifier(px 배율)와 무관하게 논리 폭 하나로 충분하다(§4 "열 수는 dp 공간 결정이라 폭
 * qualifier 로 충분").
 *
 * # 1행 판별
 *
 * `LazyVerticalGrid` 는 아이템을 row-major 순서로 배치하므로 인덱스 0 은 항상 1행 좌측 첫
 * 칸이다 — 그 top 과 동일한 top 을 가진 아이템 전부가 1행이다(같은 행의 셀은 `spacedBy`
 * 균등 분배로 폭이 전부 같아 top 이 정확히 일치한다, 근사 오차 없음). 아이템 수(20)는 최대
 * `cols`(240dpi 11열) 의 약 2배로 잡아 1행과 2행이 모두 채워지도록 한다(§4 "≥12 아이템").
 *
 * # 창 크기 qualifier
 *
 * Robolectric 기본 창 폭은 가장 넓은 논리 폭(240dpi, 1973dp)보다 좁아 `Modifier.width` 가
 * 창 경계로 코어스되고 그리드가 실제보다 적은 열로 측정된다(`LibraryScreenTestSetup` 의
 * "기본 화면 사이즈가 0×0" 선례와 동형 — 여기서는 폭 축 버전). `w2000dp-h1000dp-land` 로
 * 전 밀도의 논리 폭(최대 1973dp)과 2행 세로 여유(최대 카드 높이 243dp × 2 + 여백, 420dpi
 * 기준)를 모두 수용한다.
 *
 * # oracle 등급
 *
 * `cols` 기대값은 [DesignPreviewProfile] 이나 생성기 코드를 참조하지 않고 이 파일에 손전사한
 * 독립 리터럴이다 — DS3 와 같은 §4 표 손계산 원천을 공유하지만, 검증 자체는 실 Compose 노드
 * 측정이라 산식 코드의 재유도가 아니다(CD/CM 실노드 오라클 규율 정합).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w2000dp-h1000dp-land")
class LibraryAdaptiveColumnRealNodeTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    companion object {
        private const val ITEM_COUNT = 20
    }

    /** 실 `LazyVerticalGrid` 를 [logicalWidthDp] 폭 fixture 로 호스팅하고 1행 아이템 수를 반환한다. */
    private fun measureFirstRowCount(logicalWidthDp: Double): Int {
        composeTestRule.setContent {
            DocunoteTheme {
                Box(modifier = Modifier.width(logicalWidthDp.dp).height(900.dp)) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 160.dp),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(ITEM_COUNT) { index ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(5f / 7f)
                                    .testTag("cell-$index"),
                            )
                        }
                    }
                }
            }
        }

        val tops = (0 until ITEM_COUNT).map { index ->
            composeTestRule.onNodeWithTag("cell-$index").getBoundsInRoot().top
        }
        val firstRowTop = tops[0]
        return tops.count { it == firstRowTop }
    }

    /** 240dpi 논리 폭(1973dp) — §4 표 cols=11(가장 좁은 최소 셀 대비 가장 많은 열). */
    @Test
    fun `DS4 240dpi 논리 폭 1973dp 에서 실 LazyVerticalGrid 1행 아이템 수가 11 이다`() {
        assertWithMessage("DS4 — 240dpi(1973dp) 1행 아이템 수가 §4 표 cols=11 과 다르다")
            .that(measureFirstRowCount(1973.0))
            .isEqualTo(11)
    }

    /** 280dpi(기본점) 논리 폭(1691dp) — §4 표 cols=9(UDQ-7=A, 기본점도 산식의 한 점). */
    @Test
    fun `DS4 280dpi 논리 폭 1691dp 에서 실 LazyVerticalGrid 1행 아이템 수가 9 이다`() {
        assertWithMessage("DS4 — 280dpi(1691dp) 1행 아이템 수가 §4 표 cols=9 와 다르다")
            .that(measureFirstRowCount(1691.0))
            .isEqualTo(9)
    }

    /** 320dpi 논리 폭(1480dp) — §4 표 cols=8. */
    @Test
    fun `DS4 320dpi 논리 폭 1480dp 에서 실 LazyVerticalGrid 1행 아이템 수가 8 이다`() {
        assertWithMessage("DS4 — 320dpi(1480dp) 1행 아이템 수가 §4 표 cols=8 과 다르다")
            .that(measureFirstRowCount(1480.0))
            .isEqualTo(8)
    }

    /** 360dpi 논리 폭(1315dp) — §4 표 cols=7. */
    @Test
    fun `DS4 360dpi 논리 폭 1315dp 에서 실 LazyVerticalGrid 1행 아이템 수가 7 이다`() {
        assertWithMessage("DS4 — 360dpi(1315dp) 1행 아이템 수가 §4 표 cols=7 과 다르다")
            .that(measureFirstRowCount(1315.0))
            .isEqualTo(7)
    }

    /** 420dpi 논리 폭(1127dp) — §4 표 cols=6(가장 넓은 최소 셀 대비 가장 적은 열). */
    @Test
    fun `DS4 420dpi 논리 폭 1127dp 에서 실 LazyVerticalGrid 1행 아이템 수가 6 이다`() {
        assertWithMessage("DS4 — 420dpi(1127dp) 1행 아이템 수가 §4 표 cols=6 과 다르다")
            .that(measureFirstRowCount(1127.0))
            .isEqualTo(6)
    }
}
