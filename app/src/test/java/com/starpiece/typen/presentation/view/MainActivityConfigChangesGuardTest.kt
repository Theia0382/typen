package com.starpiece.typen.presentation.view

import android.content.ComponentName
import android.content.Context
import android.content.pm.ActivityInfo
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * [MainActivity] 의 매니페스트 `configChanges` · `launchMode` 선언이 시스템에 파싱된 결과를 검증한다.
 *
 * `launchMode` 는 단일 task(`singleTask`)여야 한다 — 외부 열기를 보내는 앱이 새 task 플래그 없이 보내도 앱의 기존
 * task 의 인스턴스가 받아, 같은 문서의 편집 세션이 두 Activity 에 두 벌 생기지 않는다(ADR-0245, LM-0 · LM-1).
 *
 * 관측 대상은 `PackageManager.getActivityInfo(...).configChanges` — 병합 매니페스트를
 * 실 프레임워크 파서로 읽어낸 값이며, 매니페스트 소스 문자열을 재유도하지 않는다.
 *
 * AOSP `ParsedActivityUtils.getActivityConfigChanges` 는 `recreateOnConfigChanges` 미선언 시
 * `CONFIG_MCC|CONFIG_MNC` 를 항상 OR 하므로, 축별 단언은 전값 동등이 아니라 bit AND 로 하고
 * 여집합 pin(CC-7)은 그 두 비트를 허용 마스크에 넣는다.
 */
@RunWith(RobolectricTestRunner::class)
// 매니페스트 targetSdk 는 26 이상이라 MCC|MNC OR 규칙(targetSdk >= 26)이 성립한다.
class MainActivityConfigChangesGuardTest : BaseTest() {

    private companion object {
        // 독립 리터럴 — android.jar(compileSdk 36) 실측값.
        // 기대치를 매니페스트 소스 문자열에서 재유도하지 않고, 시스템이 파싱한
        // ActivityInfo.configChanges 와 대조한다. 전사 오타 방어는 CC-0 sanity 가 담당한다.
        const val BIT_MCC = 0x0001
        const val BIT_MNC = 0x0002
        const val BIT_KEYBOARD = 0x0010
        const val BIT_KEYBOARD_HIDDEN = 0x0020
        const val BIT_NAVIGATION = 0x0040
        const val BIT_ORIENTATION = 0x0080
        const val BIT_SCREEN_SIZE = 0x0400

        // 커버 축 — Activity 가 자체 처리하는 구성 변경 전부. 관측된 축만 선언한다는 경계(ADR-0055 · ADR-0104)
        // 아래 이 마스크가 선언 집합의 단일 정의다. CC-1~CC-3·CC-6 은 축별 set 을, CC-7 은 이 마스크 밖이
        // 비었음을 본다. touchscreen·screenLayout·smallestScreenSize(관측 0건)·fontScale 은 물론 이름 붙이지
        // 않은 축까지, 어느 비트가 매니페스트에 얹혀도 회귀 없이 통과하는 사각을 CC-7 이 막는다.
        const val COVERED_MASK =
            BIT_ORIENTATION or BIT_SCREEN_SIZE or BIT_KEYBOARD or BIT_KEYBOARD_HIDDEN or BIT_NAVIGATION

        // 시스템이 선언과 무관하게 OR 하는 비트 — 여집합 pin 의 허용 마스크에만 들어간다.
        const val AUTO_OR_MASK = BIT_MCC or BIT_MNC

        // 독립 리터럴 — android.jar(compileSdk 36) 실측값. 전사 오타 방어는 LM-0 sanity 가 담당한다.
        const val LAUNCH_SINGLE_TOP = 1
        const val LAUNCH_SINGLE_TASK = 2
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
        assertWithMessage("BIT_MCC").that(BIT_MCC).isEqualTo(ActivityInfo.CONFIG_MCC)
        assertWithMessage("BIT_MNC").that(BIT_MNC).isEqualTo(ActivityInfo.CONFIG_MNC)
        assertWithMessage("BIT_KEYBOARD").that(BIT_KEYBOARD).isEqualTo(ActivityInfo.CONFIG_KEYBOARD)
        assertWithMessage("BIT_KEYBOARD_HIDDEN").that(BIT_KEYBOARD_HIDDEN).isEqualTo(ActivityInfo.CONFIG_KEYBOARD_HIDDEN)
        assertWithMessage("BIT_NAVIGATION").that(BIT_NAVIGATION).isEqualTo(ActivityInfo.CONFIG_NAVIGATION)
        assertWithMessage("BIT_ORIENTATION").that(BIT_ORIENTATION).isEqualTo(ActivityInfo.CONFIG_ORIENTATION)
        assertWithMessage("BIT_SCREEN_SIZE").that(BIT_SCREEN_SIZE).isEqualTo(ActivityInfo.CONFIG_SCREEN_SIZE)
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
    fun `CC-6 CONFIG_NAVIGATION 은 Activity 가 자체 처리한다`() =
        assertBit(BIT_NAVIGATION, true, "navigation")

    /**
     * 커버 축 밖의 비트는 어느 것도 선언되지 않는다 — 관측된 축만 선언한다는 경계의 여집합 pin.
     * 한 단언으로 미커버 축 전부를 고정한다. 실패 시 `unexpected` 의 비트는 `ActivityInfo.CONFIG_*` 로 해독한다.
     */
    @Test
    fun `CC-7 커버 축 밖의 비트는 선언되지 않는다 — 여집합 pin`() {
        val raw = declaredConfigChanges()
        val unexpected = raw and (COVERED_MASK or AUTO_OR_MASK).inv()
        assertWithMessage(
            "커버 축(orientation·screenSize·keyboard·keyboardHidden·navigation)·자동 OR(mcc·mnc) 밖 비트 관측: " +
                "unexpected=0x%08X, 관측 configChanges=0x%08X".format(unexpected, raw)
        ).that(unexpected).isEqualTo(0)
    }

    private fun declaredLaunchMode(): Int {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return context.packageManager
            .getActivityInfo(ComponentName(context, MainActivity::class.java), 0)
            .launchMode
    }

    @Test
    fun `LM-0 리터럴이 프레임워크 상수와 일치한다`() {
        assertWithMessage("LAUNCH_SINGLE_TOP").that(LAUNCH_SINGLE_TOP).isEqualTo(ActivityInfo.LAUNCH_SINGLE_TOP)
        assertWithMessage("LAUNCH_SINGLE_TASK").that(LAUNCH_SINGLE_TASK).isEqualTo(ActivityInfo.LAUNCH_SINGLE_TASK)
    }

    @Test
    fun `LM-1 MainActivity 는 앱의 단일 task 에 둔다`() {
        assertWithMessage("관측 launchMode (1 = singleTop, 2 = singleTask)")
            .that(declaredLaunchMode()).isEqualTo(LAUNCH_SINGLE_TASK)
    }
}
