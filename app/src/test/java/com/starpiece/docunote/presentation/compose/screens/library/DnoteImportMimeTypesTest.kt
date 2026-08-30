package com.starpiece.docunote.presentation.compose.screens.library

import androidx.activity.result.contract.ActivityResultContracts
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [DNOTE_IMPORT_MIME_TYPES] allowlist 심볼 가드.
 *
 * 1차(판별력 축)는 심볼 내용을 독립 리터럴과 직접 비교해, "vendor MIME 단독" 상태가
 * 이 가드에 의해 실제로 잡히는지를 실측 증거로 남긴다 (guard-first RED). 2차(보조 축)는
 * `ActivityResultContracts.OpenDocument` contract 로의 배선이 라이브러리 계약대로
 * round-trip 되는지만 고정한다 — 이 축의 통과는 우리 production 판별력의 증거가 아니다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class DnoteImportMimeTypesTest : BaseTest() {

    @Before
    fun setup() {
        // DocunoteApplication.onCreate 가 자동 startKoin 호출 → 본 테스트는 DI 미사용이므로 즉시 정리
        try {
            stopKoin()
        } catch (e: Exception) {
            // Koin 미시작 케이스 무시
        }
    }

    @Test
    fun `allowlist는 vendor octet-stream zip 3종을 정확히 포함한다`() {
        assertThat(DNOTE_IMPORT_MIME_TYPES).containsExactly(
            "application/vnd.docunote.document+zip",
            "application/octet-stream",
            "application/zip",
        )
    }

    @Test
    fun `allowlist는 무단 확대(모든 형식 허용)를 포함하지 않는다`() {
        assertThat(DNOTE_IMPORT_MIME_TYPES).doesNotContain("*/*")
    }

    @Test
    fun `OpenDocument contract 는 allowlist 를 EXTRA_MIME_TYPES 로 그대로 왕복한다`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val contract = ActivityResultContracts.OpenDocument()

        val intent = contract.createIntent(context, DNOTE_IMPORT_MIME_TYPES.toTypedArray())

        assertThat(intent.action).isEqualTo(android.content.Intent.ACTION_OPEN_DOCUMENT)
        assertThat(intent.type).isEqualTo("*/*")
        assertThat(
            intent.getStringArrayExtra(android.content.Intent.EXTRA_MIME_TYPES)?.toList(),
        ).containsExactlyElementsIn(DNOTE_IMPORT_MIME_TYPES)
    }
}
