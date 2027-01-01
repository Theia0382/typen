package com.starpiece.typen.di

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.BuildConfig
import com.starpiece.typen.document.model.domain.testing.createSimpleDocument
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.document.storage.adapter.typen.testing.serialize
import com.starpiece.typen.core.testing.BaseTest
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner

/** 실제 DI 가 만든 직렬화기가 이 앱의 판을 파일에 적는가 — 결선이 빈 값이나 다른 값을 넘기면 여기서 드러난다. */
@RunWith(RobolectricTestRunner::class)
class AppVersionWiringTest : BaseTest() {

    @Test
    fun `DI 의 직렬화기가 쓴 파일의 appVersion 은 앱의 판이다`() {
        stopKoin()
        startKoin {
            androidContext(ApplicationProvider.getApplicationContext())
            modules(dataModule, domainModule, presentationModule)
        }
        val serializer = GlobalContext.get().get<TypenDocumentSerializer>()

        val bytes = ByteArrayOutputStream().also { serializer.serialize(createSimpleDocument("a"), it) }.toByteArray()
        val manifest = ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            generateSequence { zip.nextEntry }.first { it.name == "manifest.json" }
            Json.parseToJsonElement(zip.readBytes().decodeToString()).jsonObject
        }

        assertThat(BuildConfig.VERSION_NAME).isNotEmpty()
        assertThat(manifest.getValue("appVersion").jsonPrimitive.content).isEqualTo(BuildConfig.VERSION_NAME)
    }
}
