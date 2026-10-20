package com.starpiece.docunote.presentation.compose.toolbar

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.components.LocalModalCardWindowOriginOnScreen
import com.starpiece.docunote.presentation.compose.components.ModeHintBannerTestTags
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import androidx.compose.ui.test.assertCountEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * [EyedropperCard] — 효과 없는 문서 그림 위에서 포인터 하나의 누르기 · 끌기 · 떼기 한 번으로 색을
 * 고르고, 고를 영역 밖 누르기는 무시하며, 누르는 도중 두 번째 포인터가 닿은 제스처는 고르지 않는다.
 *
 * # 호스팅
 *
 * 카드를 1000 × 600dp(`mdpi` — 1dp = 1px) Box 에 직접 호스팅하고, 팔레트 창 골격이 주는 창 원점을
 * [LocalModalCardWindowOriginOnScreen] 로 `(0, 0)` 으로 준다. 스냅샷 원점은 `(100, 50)` — 창 원점과의
 * 차가 `(100, 50)` 이라 카드 좌표 `(x, y)` 는 스냅샷 좌표 `(x − 100, y − 50)` 이다.
 *
 * 스냅샷 = 400 × 300 2색 Bitmap(x < 150 초록 `0xFF00FF00`, 그 밖 빨강 `0xFFFF0000`), 고를 영역
 * `IntRect(0, 0, 300, 200)` → 카드 좌표로는 `(100, 50)` ~ `(400, 250)`.
 * - 카드 `(150, 80)` → 스냅샷 `(50, 30)` — 영역 안 · 초록 `0x00FF00`
 * - 카드 `(350, 150)` → 스냅샷 `(250, 100)` — 영역 안 · 빨강 `0xFF0000`
 * - 카드 `(450, 100)` → 스냅샷 `(350, 50)` — 영역 밖
 *
 * # guard-first RED
 *
 * 스텁 카드는 모든 gesture 의 첫 down 에 `onPicked(0)` 을 내고 배너 · 돋보기가 없다 — rgb 리터럴 ·
 * 밖 누르기 무시 · 배너 취소 · 돋보기 leg 가 실패한다. "고를 영역 안 단일 포인터는 호출 1회" 의
 * 횟수 단언은 스텁에서도 통과하는 대조다(호출 경로 자체는 열려 있음을 보인다).
 *
 * 다중 포인터 legs 는 첫 포인터의 떼기를 다른 포인터 유무와 무관하게 고르는 루프에서 실패한다 — 두
 * 번째 포인터가 닿아도 첫 포인터를 떼는 순간 그 자리 색이 골라지고, 돋보기도 첫 포인터를 계속 따라간다.
 *
 * # 관측하지 못하는 것
 *
 * Robolectric 은 Compose `Canvas` draw 람다를 실행하지 않는다 — dim 구멍 · 그림 덮기 · 돋보기 그림은
 * 실기기 항목이다. 여기서는 노드 존재와 콜백만 잰다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EyedropperCardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val picked = mutableListOf<Int>()
    private var cancelCount = 0

    private fun hostCard(snapshot: DocumentColorSnapshot = twoColorSnapshot()) {
        composeTestRule.setContent {
            DocunoteTheme {
                CompositionLocalProvider(LocalModalCardWindowOriginOnScreen provides Offset(0f, 0f)) {
                    Box(Modifier.size(1000.dp, 600.dp)) {
                        EyedropperCard(
                            snapshot = snapshot,
                            onPicked = { picked += it },
                            onCancel = { cancelCount++ },
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
    }

    /** 대조(횟수) + rgb — 영역 안 단일 포인터 누르기 · 떼기는 그 화소 색 1회. */
    @Test
    fun `고를 영역 안 단일 포인터의 떼기는 원점 차를 반영한 화소 색을 한 번 고른다`() {
        hostCard()

        card().performTouchInput {
            down(Offset(150f, 80f))
            up()
        }
        composeTestRule.waitForIdle()

        assertWithMessage("고르기 호출 횟수").that(picked).hasSize(1)
        assertWithMessage("카드 (150,80) = 스냅샷 (50,30) 초록").that(picked.single()).isEqualTo(0x00FF00)
    }

    @Test
    fun `끌어서 다른 곳에서 떼면 뗀 곳의 색을 고른다`() {
        hostCard()

        card().performTouchInput {
            down(Offset(150f, 80f))
            moveTo(Offset(350f, 150f))
            up()
        }
        composeTestRule.waitForIdle()

        assertThat(picked).containsExactly(0xFF0000)
    }

    @Test
    fun `두 번째 포인터가 닿은 제스처는 두 번째 포인터가 먼저 떨어져도 고르지 않는다`() {
        hostCard()

        card().performTouchInput {
            down(0, Offset(150f, 80f))
            down(1, Offset(350f, 150f))
            up(1)
            up(0)
        }
        composeTestRule.waitForIdle()

        assertWithMessage("두 번째 포인터가 닿은 제스처가 고르기를 냈다").that(picked).isEmpty()
    }

    @Test
    fun `두 번째 포인터가 닿은 제스처는 첫 포인터가 먼저 떨어져도 고르지 않는다`() {
        hostCard()

        card().performTouchInput {
            down(0, Offset(150f, 80f))
            down(1, Offset(350f, 150f))
            up(0)
            up(1)
        }
        composeTestRule.waitForIdle()

        assertWithMessage("두 번째 포인터가 닿은 뒤 첫 포인터의 떼기가 고르기를 냈다").that(picked).isEmpty()
    }

    @Test
    fun `끌던 중 닿은 두 번째 포인터는 고를 영역 밖이어도 그 제스처의 고르기를 버린다`() {
        hostCard()

        card().performTouchInput {
            down(0, Offset(150f, 80f))
            moveTo(0, Offset(160f, 90f))
            down(1, Offset(450f, 100f))
            up(1)
            up(0)
        }
        composeTestRule.waitForIdle()

        assertWithMessage("영역 밖 두 번째 포인터가 닿은 제스처가 고르기를 냈다").that(picked).isEmpty()
    }

    @Test
    fun `두 번째 포인터가 닿으면 돋보기가 사라진다`() {
        hostCard()

        card().performTouchInput { down(0, Offset(150f, 80f)) }
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag(EyedropperCardTestTags.LOUPE).assertCountEquals(1)

        card().performTouchInput { down(1, Offset(350f, 150f)) }
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag(EyedropperCardTestTags.LOUPE).assertCountEquals(0)

        card().performTouchInput {
            up(1)
            up(0)
        }
        composeTestRule.waitForIdle()
    }

    /** 무효 제스처 뒤에도 카드에 남아, 다음 한 손가락 제스처가 정확히 한 번 고른다. */
    @Test
    fun `두 번째 포인터로 무효가 된 제스처 뒤 다음 한 손가락 제스처는 한 번 고른다`() {
        hostCard()

        card().performTouchInput {
            down(0, Offset(150f, 80f))
            down(1, Offset(350f, 150f))
            up(1)
            up(0)
        }
        composeTestRule.waitForIdle()

        card().performTouchInput {
            down(Offset(350f, 150f))
            up()
        }
        composeTestRule.waitForIdle()

        assertWithMessage("무효 제스처가 고르기를 냈거나 다음 제스처가 고르지 못했다")
            .that(picked).containsExactly(0xFF0000)
    }

    /**
     * 안내 배너(자식)를 누른 포인터도 두 번째 포인터로 센다 — 배너 버튼이 그 down 을 먼저 소비해도 카드는
     * 눌린 포인터 수로 판정한다. 취소 콜백 횟수는 이 leg 의 판정 대상이 아니다.
     */
    @Test
    fun `안내 배너를 누른 포인터도 두 번째 포인터로 세어 고르지 않는다`() {
        hostCard()
        val cancelCenter = composeTestRule.onNodeWithTag(ModeHintBannerTestTags.CANCEL)
            .fetchSemanticsNode().boundsInRoot.center
        val cardTopLeft = card().fetchSemanticsNode().boundsInRoot.topLeft

        card().performTouchInput {
            down(0, Offset(150f, 80f))
            down(1, cancelCenter - cardTopLeft)
            up(1)
            up(0)
        }
        composeTestRule.waitForIdle()

        assertWithMessage("배너를 누른 두 번째 포인터가 있는데 고르기를 냈다").that(picked).isEmpty()
    }

    @Test
    fun `고를 영역 밖에서 누른 gesture는 영역 안에서 떼도 고르지 않는다`() {
        hostCard()

        card().performTouchInput {
            down(Offset(450f, 100f))
            moveTo(Offset(150f, 80f))
            up()
        }
        composeTestRule.waitForIdle()

        assertThat(picked).isEmpty()
    }

    @Test
    fun `고를 영역 안에서 눌러 밖에서 떼면 고르지 않는다`() {
        hostCard()

        card().performTouchInput {
            down(Offset(150f, 80f))
            moveTo(Offset(450f, 100f))
            up()
        }
        composeTestRule.waitForIdle()

        assertThat(picked).isEmpty()
    }

    @Test
    fun `누르는 동안 돋보기가 뜨고 떼면 사라진다`() {
        hostCard()

        card().performTouchInput { down(Offset(150f, 80f)) }
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag(EyedropperCardTestTags.LOUPE).assertCountEquals(1)

        card().performTouchInput { up() }
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag(EyedropperCardTestTags.LOUPE).assertCountEquals(0)
    }

    @Test
    fun `안내 배너의 취소는 onCancel을 한 번 부르고 고르지 않는다`() {
        hostCard()

        composeTestRule.onNodeWithTag(ModeHintBannerTestTags.CANCEL).performClick()
        composeTestRule.waitForIdle()

        assertThat(cancelCount).isEqualTo(1)
        assertThat(picked).isEmpty()
    }

    /**
     * 배너가 고를 영역 위에 떠 있을 때 — 고를 영역이 카드 전체(원점 `(0,0)` · 1000 × 600)를 덮는 스냅샷.
     * 배너 취소 버튼이 소비한 누르기는 카드의 고르기로 새지 않아야 한다.
     */
    @Test
    fun `고를 영역 위에 뜬 배너의 취소는 고르기로 새지 않는다`() {
        val bitmap = Bitmap.createBitmap(1000, 600, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(0xFF00FF00.toInt())
        hostCard(DocumentColorSnapshot(bitmap, IntOffset(0, 0), listOf(IntRect(0, 0, 1000, 600))))

        composeTestRule.onNodeWithTag(ModeHintBannerTestTags.CANCEL).performClick()
        composeTestRule.waitForIdle()

        assertWithMessage("배너 취소 누르기가 고르기를 냈다").that(picked).isEmpty()
        assertThat(cancelCount).isEqualTo(1)
    }

    /**
     * 시스템 터치 취소(`ACTION_CANCEL` — 손바닥 거부 · 시스템 제스처 가로채기)는 떼기가 아니다. Compose 는
     * 취소를 "마지막 위치에서 미리 소비된 채 떨어진 변화" 로 합성해 보내므로, 그 위치가 고를 영역 안이어도
     * 고르지 않고 돋보기만 거둬야 한다(카드에 남는다 — 취소 콜백도 없다).
     */
    @Test
    fun `첫 포인터가 시스템 취소되면 고르지 않고 돋보기만 거둔다`() {
        hostCard()

        card().performTouchInput { down(Offset(150f, 80f)) }
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag(EyedropperCardTestTags.LOUPE).assertCountEquals(1)

        card().performTouchInput { cancel() }
        composeTestRule.waitForIdle()

        assertWithMessage("시스템 취소가 고르기를 냈다").that(picked).isEmpty()
        composeTestRule.onAllNodesWithTag(EyedropperCardTestTags.LOUPE).assertCountEquals(0)
        assertThat(cancelCount).isEqualTo(0)
    }

    private fun card() = composeTestRule.onNodeWithTag(EyedropperCardTestTags.CARD)

    private fun twoColorSnapshot(): DocumentColorSnapshot {
        val bitmap = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(0xFFFF0000.toInt())
        for (x in 0 until 150) for (y in 0 until 300) bitmap.setPixel(x, y, 0xFF00FF00.toInt())
        return DocumentColorSnapshot(bitmap, IntOffset(100, 50), listOf(IntRect(0, 0, 300, 200)))
    }
}
