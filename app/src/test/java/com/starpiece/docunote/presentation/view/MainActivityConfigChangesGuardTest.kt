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
}
