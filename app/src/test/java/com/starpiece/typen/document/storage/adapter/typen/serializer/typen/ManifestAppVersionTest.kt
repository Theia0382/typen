package com.starpiece.typen.document.storage.adapter.typen.serializer.typen

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.domain.testing.createSimpleDocument
import com.starpiece.typen.document.storage.adapter.typen.testing.serialize
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

/** 저장한 `.typen` 의 manifest 에 직렬화기가 받은 앱 판이 적히는가. */
class ManifestAppVersionTest {

    @Test
    fun `manifest 의 appVersion 은 직렬화기에 넘긴 판이다`() {
        val manifest = manifestOf(testTypenSerializer(appVersion = "9.8.7-test"))

        assertThat(manifest.getValue("appVersion").jsonPrimitive.content).isEqualTo("9.8.7-test")
        // 대조 — 앱 판은 형식 판과 다른 칸이다
        assertThat(manifest.getValue("formatVersion").jsonPrimitive.content).isEqualTo("4.1")
    }

    private fun manifestOf(serializer: TypenDocumentSerializer): JsonObject {
        val bytes = ByteArrayOutputStream().also { serializer.serialize(createSimpleDocument("a"), it) }.toByteArray()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = checkNotNull(zip.nextEntry) { "manifest.json 항목이 없다" }
                if (entry.name == "manifest.json") return Json.parseToJsonElement(zip.readBytes().decodeToString()).jsonObject
            }
        }
    }
}
