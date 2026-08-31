package com.starpiece.docunote.presentation.view

import android.content.ComponentName
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [MainActivity] 의 매니페스트 `configChanges` 선언이 시스템에 파싱된 결과를 검증한다.
 *
 * 관측 대상은 `PackageManager.getActivityInfo(...).configChanges` — 병합 매니페스트를
 * 실 프레임워크 파서로 읽어낸 값이며, 매니페스트 소스 문자열을 재유도하지 않는다.
 *
 * AOSP `ParsedActivityUtils.getActivityConfigChanges` 는 `recreateOnConfigChanges` 미선언 시
 * `CONFIG_MCC|CONFIG_MNC` 를 항상 OR 하므로, 단언은 전값 동등이 아니라 축(bit)별 AND 로 한다.
 */
@RunWith(RobolectricTestRunner::class)
// sdk pin 33: Robolectric 4.11.1 지원 상한 아래 관행 pin(전역 기본 34 를 의도적으로 덮는다).
// 매니페스트 targetSdk 는 무변경이라 MCC|MNC OR 규칙(targetSdk >= 26)에 영향 없음 — Planning R6.
@Config(sdk = [33])
class MainActivityConfigChangesGuardTest : BaseTest() {

    private companion object {
        // 독립 리터럴 — android.jar(compileSdk 36) 실측값.
        // 기대치를 매니페스트 소스 문자열에서 재유도하지 않고, 시스템이 파싱한
        // ActivityInfo.configChanges 와 대조한다. 전사 오타 방어는 CC-0 sanity 가 담당한다.
        const val BIT_KEYBOARD = 0x0010
        const val BIT_KEYBOARD_HIDDEN = 0x0020
        const val BIT_ORIENTATION = 0x0080
        const val BIT_SCREEN_SIZE = 0x0400
        const val BIT_FONT_SCALE = 0x40000000

        // 금지선(Investigation §4.5) 축 — 이 4축은 configChanges 에 추가하지 않는다.
        // CC-5 가 미선언 상태를 고정해, 향후 이 중 한 비트가 매니페스트에 얹혀도
        // 회귀 없이 통과하는 사각을 막는다.
        const val BIT_TOUCHSCREEN = 0x0008
        const val BIT_NAVIGATION = 0x0040
        const val BIT_SCREEN_LAYOUT = 0x0100
        const val BIT_SMALLEST_SCREEN_SIZE = 0x0800
    }

    private fun declaredConfigChanges(): Int {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return context.packageManager
            .getActivityInfo(ComponentName(context, MainActivity::class.java), 0)
            .configChanges
    }

    private fun assertBit(mask: Int, set: Boolean, axis: String) {
        val raw = declaredConfigChanges()
        assertWithMessage("$axis 비트 기대=${if (set) "set" else "unset"}, 관측 configChanges=0x%08X".format(raw))
            .that(raw and mask != 0).isEqualTo(set)
    }

    @Test
    fun `CC-0 리터럴이 프레임워크 상수와 일치한다`() {
        assertWithMessage("BIT_KEYBOARD").that(BIT_KEYBOARD).isEqualTo(android.content.pm.ActivityInfo.CONFIG_KEYBOARD)
        assertWithMessage("BIT_KEYBOARD_HIDDEN").that(BIT_KEYBOARD_HIDDEN).isEqualTo(android.content.pm.ActivityInfo.CONFIG_KEYBOARD_HIDDEN)
        assertWithMessage("BIT_ORIENTATION").that(BIT_ORIENTATION).isEqualTo(android.content.pm.ActivityInfo.CONFIG_ORIENTATION)
        assertWithMessage("BIT_SCREEN_SIZE").that(BIT_SCREEN_SIZE).isEqualTo(android.content.pm.ActivityInfo.CONFIG_SCREEN_SIZE)
        assertWithMessage("BIT_FONT_SCALE").that(BIT_FONT_SCALE).isEqualTo(android.content.pm.ActivityInfo.CONFIG_FONT_SCALE)
        assertWithMessage("BIT_TOUCHSCREEN").that(BIT_TOUCHSCREEN).isEqualTo(android.content.pm.ActivityInfo.CONFIG_TOUCHSCREEN)
        assertWithMessage("BIT_NAVIGATION").that(BIT_NAVIGATION).isEqualTo(android.content.pm.ActivityInfo.CONFIG_NAVIGATION)
        assertWithMessage("BIT_SCREEN_LAYOUT").that(BIT_SCREEN_LAYOUT).isEqualTo(android.content.pm.ActivityInfo.CONFIG_SCREEN_LAYOUT)
        assertWithMessage("BIT_SMALLEST_SCREEN_SIZE").that(BIT_SMALLEST_SCREEN_SIZE).isEqualTo(android.content.pm.ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE)
    }

    @Test
    fun `CC-1 CONFIG_KEYBOARD 는 Activity 가 자체 처리한다`() =
        assertBit(BIT_KEYBOARD, true, "keyboard")

    @Test
    fun `CC-2 CONFIG_KEYBOARD_HIDDEN 은 Activity 가 자체 처리한다`() =
        assertBit(BIT_KEYBOARD_HIDDEN, true, "keyboardHidden")

    @Test
    fun `CC-3 orientation 과 screenSize 는 계속 자체 처리한다`() {
        assertBit(BIT_ORIENTATION, true, "orientation")
        assertBit(BIT_SCREEN_SIZE, true, "screenSize")
    }

    @Test
    fun `CC-4 fontScale 은 선언되지 않은 채 유지된다 — 범위 밖 축 무변경 pin`() =
        assertBit(BIT_FONT_SCALE, false, "fontScale")

    /** Investigation §4.5 금지선 — 이 4축은 configChanges 에 추가하지 않는다. */
    @Test
    fun `CC-5 금지선 축들은 선언되지 않은 채 유지된다`() {
        assertBit(BIT_TOUCHSCREEN, false, "touchscreen")
        assertBit(BIT_NAVIGATION, false, "navigation")
        assertBit(BIT_SCREEN_LAYOUT, false, "screenLayout")
        assertBit(BIT_SMALLEST_SCREEN_SIZE, false, "smallestScreenSize")
    }
}
