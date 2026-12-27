package com.starpiece.typen.testing.compose

import android.os.Looper
import androidx.compose.ui.platform.AndroidUiDispatcher
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext
import org.robolectric.Shadows.shadowOf

/**
 * Compose UI 디스패처(`AndroidUiDispatcher.Main`)의 예약 플래그를 읽는다. 디스패처는 Robolectric 환경(클래스 로더)마다
 * 하나이고 테스트 사이에 초기화되지 않는다.
 *
 * 플래그는 Compose UI 런타임의 private 필드라 리플렉션으로 읽는다. 라이브러리 개정으로 이름이 바뀌면
 * `NoSuchFieldException` 으로 드러난다(조용히 통과하지 않는다).
 */
internal object ComposeDispatcherState {

    /** 트램펄린 예약 — main Looper 에 post 한 콜백이 돌아 큐를 비워야 내려간다. */
    var trampolineScheduled: Boolean
        get() = readFlag(TRAMPOLINE_FIELD)
        set(value) = field(TRAMPOLINE_FIELD).setBoolean(dispatcher(), value)

    /** 프레임 예약. */
    val frameScheduled: Boolean get() = readFlag("scheduledFrameDispatch")

    /**
     * 디스패처가 멈췄는가 — 예약 플래그는 섰는데 그 콜백이 main Looper 에 없다. 이 상태에서는 새 작업이 와도 다시
     * post 하지 않으므로 이 환경의 Compose 테스트가 idle 에 도달하지 못한다.
     *
     * 이 환경에서 Compose 를 아직 쓰지 않았으면 디스패처를 만들지 않고 false 다.
     */
    fun isStuck(): Boolean =
        mainDelegate().isInitialized() && trampolineScheduled && shadowOf(Looper.getMainLooper()).isIdle

    private fun readFlag(name: String): Boolean = field(name).getBoolean(dispatcher())

    private fun dispatcher(): Any = requireNotNull(AndroidUiDispatcher.Main[ContinuationInterceptor]) {
        "AndroidUiDispatcher.Main 컨텍스트에 ContinuationInterceptor 원소가 없다"
    }

    private fun field(name: String) =
        AndroidUiDispatcher::class.java.getDeclaredField(name).apply { isAccessible = true }

    @Suppress("UNCHECKED_CAST")
    private fun mainDelegate(): Lazy<CoroutineContext> =
        AndroidUiDispatcher::class.java.getDeclaredField("Main\$delegate").apply { isAccessible = true }
            .get(null) as Lazy<CoroutineContext>

    private const val TRAMPOLINE_FIELD = "scheduledTrampolineDispatch"
}
