package com.starpiece.typen.di

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.koin.core.logger.Level

/** Koin 컨테이너 로거 수준이 앱 로그의 빌드별 출력 하한을 따르는가. */
class ContainerLogLevelTest {

    @Test
    fun `컨테이너 로거 수준은 디버그 빌드 DEBUG · 그 밖의 빌드 INFO 다`() {
        assertThat(containerLogLevel(debugBuild = true)).isEqualTo(Level.DEBUG)
        assertThat(containerLogLevel(debugBuild = false)).isEqualTo(Level.INFO)
    }
}
