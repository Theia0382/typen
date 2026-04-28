package com.starpiece.docunote.data.serializer.dnote.integration

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.data.serializer.dnote.DnoteFormat
import org.junit.Test
import org.junit.runner.RunWith

/**
 * .dnote vendor MIME 통합 테스트 — 실기 검증 (DOCUNOTE-129 Stage 2, V-1/V-2/V-4/V-5).
 *
 * Planning Worklog §3.2 (7) 의 4 개 시나리오를 검증합니다 (V-3 은 본 이슈 외 deferred):
 *
 * | ID | 시나리오 |
 * |---|---|
 * | V-1 | SAF [ActivityResultContracts.CreateDocument] 가 vendor MIME 을 Intent 에 적용함 |
 * | V-2 | SAF [ActivityResultContracts.OpenDocument] 가 vendor MIME 을 Intent 에 적용함 |
 * | V-4 | AndroidManifest 의 `intent-filter` (vendor MIME) 가 등록되어 PackageManager 로 query 가능 |
 * | V-5 | AndroidManifest 의 `intent-filter` (pathPattern `*.dnote`) 폴백이 등록됨 |
 *
 * # 환경
 * - **Instrumented test** ([AndroidJUnit4]) — 실제 [PackageManager] 와 SAF Contract 동작 검증
 * - emulator/실기 디바이스에서 실행
 * - V-3 (실기 vendor MIME 호환성) 은 본 이슈 범위 외 (DOCUNOTE-127 후속 deferred)
 *
 * @see DnoteFormat
 * @see ActivityResultContracts.CreateDocument
 * @see ActivityResultContracts.OpenDocument
 */
@RunWith(AndroidJUnit4::class)
class DnoteVendorMimeIntegrationTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val targetPackageName: String
        get() = context.packageName

    // ============================================================
    // V-1: SAF CreateDocument MIME 적용
    // ============================================================

    /**
     * V-1: [ActivityResultContracts.CreateDocument] 가
     * vendor MIME (`application/vnd.docunote.document+zip`) 을 Intent 에 설정함을 검증.
     *
     * Contract.createIntent() 는 SAF launcher 가 호출하는 것과 동일한 Intent 를 생성합니다.
     */
    @Test
    fun v1_createDocumentContractAppliesVendorMime() {
        // Given
        val contract = ActivityResultContracts.CreateDocument(DnoteFormat.MIME_TYPE)
        val suggestedFileName = "test.dnote"

        // When
        val intent: Intent = contract.createIntent(context, suggestedFileName)

        // Then
        assertThat(intent.action).isEqualTo(Intent.ACTION_CREATE_DOCUMENT)
        // SAF CREATE_DOCUMENT 는 Intent.type 에 vendor MIME 을 설정함
        assertThat(intent.type).isEqualTo(DnoteFormat.MIME_TYPE)
        assertThat(intent.getStringExtra(Intent.EXTRA_TITLE)).isEqualTo(suggestedFileName)
        // openable category 포함
        assertThat(intent.categories).contains(Intent.CATEGORY_OPENABLE)
    }

    // ============================================================
    // V-2: SAF OpenDocument MIME 필터
    // ============================================================

    /**
     * V-2: [ActivityResultContracts.OpenDocument] 가
     * 입력으로 받은 MIME array (vendor MIME) 를 Intent.EXTRA_MIME_TYPES 로 전파함을 검증.
     */
    @Test
    fun v2_openDocumentContractAppliesVendorMimeFilter() {
        // Given
        val contract = ActivityResultContracts.OpenDocument()
        val mimeTypes = arrayOf(DnoteFormat.MIME_TYPE)

        // When
        val intent: Intent = contract.createIntent(context, mimeTypes)

        // Then
        assertThat(intent.action).isEqualTo(Intent.ACTION_OPEN_DOCUMENT)
        // OPEN_DOCUMENT 는 type="*/*" + EXTRA_MIME_TYPES 패턴 사용
        assertThat(intent.type).isEqualTo("*/*")
        val extraMimeTypes = intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)
        assertThat(extraMimeTypes).isNotNull()
        assertThat(extraMimeTypes!!.toList()).contains(DnoteFormat.MIME_TYPE)
        // openable category 포함
        assertThat(intent.categories).contains(Intent.CATEGORY_OPENABLE)
    }

    // ============================================================
    // V-4: AndroidManifest vendor MIME intent-filter 등록 검증
    // ============================================================

    /**
     * V-4: AndroidManifest 의 vendor MIME intent-filter 가 등록되어
     * `Intent.ACTION_VIEW` + vendor MIME 으로 [PackageManager] 가 MainActivity 를 매칭함을 검증.
     * (DOCUNOTE-132: EditorActivity → MainActivity rename)
     */
    @Test
    fun v4_androidManifestVendorMimeIntentFilterRegistered() {
        // Given
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            type = DnoteFormat.MIME_TYPE
            addCategory(Intent.CATEGORY_DEFAULT)
            // content scheme 을 명시적으로 지정 (manifest 의 data scheme 매칭)
            data = Uri.parse("content://test/example.dnote")
        }

        // When: PackageManager 로 query
        val resolveInfos: List<ResolveInfo> =
            context.packageManager.queryIntentActivities(viewIntent, 0)

        // Then: 본 앱 패키지가 매칭에 포함됨
        val ourMatch = resolveInfos.firstOrNull {
            it.activityInfo?.packageName == targetPackageName
        }
        assertThat(ourMatch).isNotNull()
        // MainActivity 가 핸들러여야 함 (DOCUNOTE-132: EditorActivity → MainActivity rename)
        assertThat(ourMatch!!.activityInfo.name)
            .endsWith("MainActivity")
    }

    // ============================================================
    // V-5: AndroidManifest pathPattern 폴백 등록 검증
    // ============================================================

    /**
     * V-5: AndroidManifest 의 pathPattern (`*.dnote`) 폴백 intent-filter 가 등록되어
     * vendor MIME 을 인식 못하는 file manager 가 wildcard MIME (any-slash-any) 로 query 해도
     * 매칭됨을 검증합니다.
     *
     * 시나리오: 일부 파일 매니저는 .dnote 파일에 대해 generic MIME
     * (예: `application/octet-stream`) 만 부여하고 ACTION_VIEW 를 발사. manifest 의 pathPattern
     * 폴백 filter 가 이를 흡수해야 함.
     */
    @Test
    fun v5_androidManifestPathPatternFallbackRegistered() {
        // Given
        val pathPatternIntent = Intent(Intent.ACTION_VIEW).apply {
            // generic MIME (vendor MIME 미인식 시뮬레이션)
            type = "application/octet-stream"
            addCategory(Intent.CATEGORY_DEFAULT)
            data = Uri.parse("content://com.example.fileprovider/document/example.dnote")
        }

        // When
        val resolveInfos: List<ResolveInfo> =
            context.packageManager.queryIntentActivities(pathPatternIntent, 0)

        // Then: 본 앱 패키지가 매칭에 포함됨 (pathPattern `.*\.dnote` 매칭)
        val ourMatch = resolveInfos.firstOrNull {
            it.activityInfo?.packageName == targetPackageName
        }
        assertThat(ourMatch).isNotNull()
        assertThat(ourMatch!!.activityInfo.name).endsWith("MainActivity")
    }

    /**
     * V-5 보강: PackageManager 의 ResolveInfo.filter 메타데이터로
     * MainActivity 가 mimeType + pathPattern 양쪽 intent-filter 를 모두 보유함을 검증합니다.
     * (DOCUNOTE-132: EditorActivity → MainActivity rename)
     */
    @Test
    fun v5b_editorActivityHasBothMimeAndPathPatternFilters() {
        val viewIntentVendor = Intent(Intent.ACTION_VIEW).apply {
            type = DnoteFormat.MIME_TYPE
            addCategory(Intent.CATEGORY_DEFAULT)
            data = Uri.parse("content://test/example.dnote")
        }
        val viewIntentGeneric = Intent(Intent.ACTION_VIEW).apply {
            type = "*/*"
            addCategory(Intent.CATEGORY_DEFAULT)
            data = Uri.parse("content://test/folder/example.dnote")
        }

        // GET_RESOLVED_FILTER 를 사용하여 매칭된 filter 를 함께 가져옴
        @Suppress("DEPRECATION")
        val vendorMatches = context.packageManager.queryIntentActivities(
            viewIntentVendor,
            PackageManager.GET_RESOLVED_FILTER
        )
        @Suppress("DEPRECATION")
        val genericMatches = context.packageManager.queryIntentActivities(
            viewIntentGeneric,
            PackageManager.GET_RESOLVED_FILTER
        )

        val vendorMatch = vendorMatches.firstOrNull { it.activityInfo?.packageName == targetPackageName }
        val genericMatch = genericMatches.firstOrNull { it.activityInfo?.packageName == targetPackageName }

        assertThat(vendorMatch).isNotNull()
        assertThat(genericMatch).isNotNull()

        // vendor 매칭은 vendor MIME 을 보유한 filter 여야 함
        val vendorFilter: IntentFilter = vendorMatch!!.filter
            ?: error("vendor match must have IntentFilter")
        assertThat(vendorFilter.hasDataType(DnoteFormat.MIME_TYPE)).isTrue()

        // generic 매칭은 pathPattern (`.*\.dnote`) 폴백 filter 여야 함
        val genericFilter: IntentFilter = genericMatch!!.filter
            ?: error("generic match must have IntentFilter")
        // pathPattern 보유 여부: countDataPaths > 0 임을 검증
        assertThat(genericFilter.countDataPaths()).isGreaterThan(0)
    }
}
