package com.starpiece.docunote.presentation.compose.screens.library

import android.content.Intent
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
 * [OpenableOpenDocument] 가 SAF picker intent 에 [Intent.CATEGORY_OPENABLE] 을 실제로
 * 부여하는지 검증한다.
 *
 * 이 클래스는 우리 production 서브클래스이므로 참 단정이 성립한다 — 반대로
 * [ActivityResultContracts.OpenDocument]/`CreateDocument` 같은 AndroidX 기본 contract 가
 * category 를 부여하지 않는다는 단정(`DnoteVendorMimeIntegrationTest`)과는 방향이 다르다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class OpenableOpenDocumentTest : BaseTest() {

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
    fun `createIntent 는 CATEGORY_OPENABLE 을 부여한다`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val contract = OpenableOpenDocument()

        val intent = contract.createIntent(context, DNOTE_IMPORT_MIME_TYPES.toTypedArray())

        assertThat(intent.categories).contains(Intent.CATEGORY_OPENABLE)
    }

    @Test
    fun `createIntent 는 action 과 MIME allowlist 를 원본 OpenDocument 계약대로 유지한다`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val contract = OpenableOpenDocument()

        val intent = contract.createIntent(context, DNOTE_IMPORT_MIME_TYPES.toTypedArray())

        assertThat(intent.action).isEqualTo(Intent.ACTION_OPEN_DOCUMENT)
        assertThat(
            intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)?.toList(),
        ).containsExactlyElementsIn(DNOTE_IMPORT_MIME_TYPES)
    }
}
