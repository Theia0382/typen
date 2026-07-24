package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 게이트 PX1 — [DesignPreviewProfile.spToPx] 가 앱이 실제로 의존하는 compose-ui 아티팩트의
 * 공개 API(`Density(Context)` 의 `toPx(TextUnit)`) 실행값과 일치하는지 표본 격자로 교차
 * 검증한다(`with(density) { sp.toPx() }` 멤버 확장 함수 호출 — `Density` 는 `TextUnit`
 * 수신자에 대한 멤버 확장으로 `toPx` 를 선언한다). fontScale 축 anti-false-green 의
 * load-bearing oracle 이다 — 값 산식 자체의 정당성을 여기서 실 런타임 노드값으로 봉인하고,
 * emit 배선 회귀 감지는 별도 pin 이 맡는다.
 *
 * # P0 전파 선행 단언
 *
 * 표본 대조에 앞서 [RuntimeEnvironment.setFontScale] 이 실제로 `Density(context).fontScale`
 * 에 반영되는지, 그리고 비선형 활성 지점(fontScale=2.0)에서 결과가 선형(`sp×fontScale×s`)과
 * 다른지를 먼저 단언한다. 이 두 단언은 Configuration 레벨 대조라 Compose 컴포저블 텍스트
 * 측정으로의 fontScale 전파 여부와 무관하게 성립한다 — 이 게이트의 유효성은 그 전파 실증에
 * 종속되지 않는다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "280dpi")
class DesignPreviewProfileFontScaleCrossCheckTest : BaseTest() {

    private val context: android.content.Context
        get() = ApplicationProvider.getApplicationContext()

    /** PX1 표본 sp 격자 — chrome typescale 실사용 범위(labelSmall 11 ~ headlineSmall 24) 대표. */
    private val sampleSp = listOf(11.0, 14.0, 16.0, 22.0, 24.0)

    /** PX1 표본 fontScale 격자 — 비선형 전 단계(조회 테이블 키 1.5·보간점 1.7 포함). */
    private val sampleFontScales = listOf(0.8, 1.0, 1.08, 1.15, 1.3, 1.5, 1.7, 2.0)

    @Test
    fun `P0 setFontScale 이 공개 API Density 에 반영되고 비선형 지점에서 선형값과 상이하다`() {
        RuntimeEnvironment.setFontScale(2.0f)
        val density = Density(context)

        assertWithMessage(
            "Density(context).fontScale 이 RuntimeEnvironment.setFontScale 을 반영하지 않았다 " +
                "— Robolectric Configuration 전파 가정이 무너졌다"
        ).that(density.fontScale.toDouble()).isWithin(0.001).of(2.0)

        val nonLinearPx = with(density) { 24.0.sp.toPx() }.toDouble()
        val linearPx = 24.0 * 2.0 * density.density

        assertWithMessage(
            "fontScale=2.0 에서 실 Density 변환이 선형값과 동일하다 — FontScaleConverter 가 " +
                "개입하지 않았다(비선형 활성 판정 회귀 의심)"
        ).that(nonLinearPx).isNotWithin(0.5).of(linearPx)
    }

    @Test
    fun `PX1 spToPx 표본 격자가 Density 공개 API 실행값과 일치한다`() {
        for (fontScale in sampleFontScales) {
            RuntimeEnvironment.setFontScale(fontScale.toFloat())
            val density = Density(context)

            for (sp in sampleSp) {
                val expectedPx = with(density) { sp.sp.toPx() }.toDouble()
                val actualPx = DesignPreviewProfile.spToPx(sp, fontScale, DesignPreviewProfile.BASE)

                assertWithMessage("sp=$sp fontScale=$fontScale 표본에서 spToPx 가 실 Density 와 불일치한다")
                    .that(actualPx).isWithin(0.01).of(expectedPx)
            }
        }
    }

    @Test
    fun `PX1 밀도 배율도 실 Density 물리값과 일치한다`() {
        // 280dpi qualifiers 가 실제로 BASE 프로파일의 배율 1.75 를 만들어내는지 확인 —
        // 표본 격자 대조가 검증하는 profile 파라미터 자체가 유효함을 보장한다.
        val density = Density(context)

        assertThat(density.density.toDouble()).isWithin(0.001).of(DesignPreviewProfile.BASE.scalePxPerDp)
    }
}
