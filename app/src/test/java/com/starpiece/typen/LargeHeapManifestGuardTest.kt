package com.starpiece.typen

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * 앱 매니페스트 `<application>` 의 `largeHeap` 선언이 시스템에 파싱된 결과를 검증한다(ADR-0253).
 *
 * 선언이 있으면 `Runtime.maxMemory()` 가 기기의 큰 힙 상한(`dalvik.vm.heapsize`)이 되고, 원본 상주 예산
 * ([com.starpiece.typen.application.residency.ResidencyBudget])이 그 값에 비례한다.
 *
 * 관측 대상은 `PackageManager.getApplicationInfo(...).flags` — 병합 매니페스트를 실 프레임워크 파서로 읽어낸 값이며,
 * 매니페스트 소스 문자열을 재유도하지 않는다. `LH-2` 는 같은 관측 경로가 기본값이 거짓인 다른 `<application>` 속성
 * (`supportsRtl`)을 읽고 있음을 보여, `largeHeap` 선언이 없는 매니페스트에서 `LH-1` 이 실패하는 것이 늘 0 을 돌려주는
 * 관측 때문이 아님을 받친다.
 */
@RunWith(RobolectricTestRunner::class)
class LargeHeapManifestGuardTest : BaseTest() {

    private companion object {
        // 독립 리터럴 — android.jar(compileSdk 36) 값의 사본. 전사 오타 방어는 LH-0 이 담당한다.
        const val FLAG_LARGE_HEAP_BIT = 0x00100000
        const val FLAG_SUPPORTS_RTL_BIT = 0x00400000
    }

    private fun applicationFlags(): Int {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return context.packageManager.getApplicationInfo(context.packageName, 0).flags
    }

    @Test
    fun `LH-0 리터럴이 프레임워크 상수와 일치한다`() {
        assertWithMessage("FLAG_LARGE_HEAP_BIT").that(FLAG_LARGE_HEAP_BIT).isEqualTo(ApplicationInfo.FLAG_LARGE_HEAP)
        assertWithMessage("FLAG_SUPPORTS_RTL_BIT").that(FLAG_SUPPORTS_RTL_BIT).isEqualTo(ApplicationInfo.FLAG_SUPPORTS_RTL)
    }

    @Test
    fun `LH-1 application 이 largeHeap 을 선언한다`() {
        val flags = applicationFlags()
        assertWithMessage("largeHeap 비트, 관측 flags=0x%08X".format(flags))
            .that(flags and FLAG_LARGE_HEAP_BIT != 0).isTrue()
    }

    @Test
    fun `LH-2 같은 관측 경로가 supportsRtl 선언을 읽는다`() {
        val flags = applicationFlags()
        assertWithMessage("supportsRtl 비트, 관측 flags=0x%08X".format(flags))
            .that(flags and FLAG_SUPPORTS_RTL_BIT != 0).isTrue()
    }
}
