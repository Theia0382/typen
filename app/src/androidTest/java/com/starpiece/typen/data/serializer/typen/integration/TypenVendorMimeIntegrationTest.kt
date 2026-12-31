package com.starpiece.typen.data.serializer.typen.integration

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
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenFormat
import com.starpiece.typen.presentation.compose.screens.library.TYPEN_GENERIC_MIME_TYPE
import org.junit.Test
import org.junit.runner.RunWith

/**
 * .typen MIME 통합 테스트 — 실기 검증.
 *
 * | ID | 시나리오 |
 * |---|---|
 * | V-1 | `.typen` 내보내기 선택기 계약이 일반 바이너리 MIME(`application/octet-stream`)을 Intent 에 적용함 |
 * | V-4 | AndroidManifest 의 `intent-filter` (vendor MIME) 가 등록되어 PackageManager 로 query 가능 |
 * | V-5 | AndroidManifest 의 `intent-filter` (pathPattern `*.typen`) 폴백이 등록됨 — `.typen` 이 아닌 경로는 맞지 않음 |
 * | V-5b | 두 질의가 각각 형식 MIME filter · pathPattern 폴백 filter 로 해석됨 |
 *
 * 내보내기 선택기는 형식 MIME(vendor MIME)이 아니라 일반 바이너리 MIME 을 요청한다 — 형식 MIME 은 시스템에
 * 등록돼 있지 않아 문서 제공자가 이름 충돌 번호를 확장자 뒤에 붙인다(`새 문서.typen (1)`). 외부 열기의
 * `intent-filter` 는 형식 MIME 을 그대로 쓴다(V-4). 실기기 문서 제공자가 그 MIME 을 어떻게 기록 · 보고하는지는
 * 이 테스트의 범위 밖이다(실기기 검증 항목).
 *
 * # 환경
 * - **Instrumented test** ([AndroidJUnit4]) — 실제 [PackageManager] 와 SAF Contract 동작 검증
 * - emulator/실기 디바이스에서 실행
 *
 * @see TypenFormat
 * @see TYPEN_GENERIC_MIME_TYPE
 * @see ActivityResultContracts.CreateDocument
 */
@RunWith(AndroidJUnit4::class)
class TypenVendorMimeIntegrationTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val targetPackageName: String
        get() = context.packageName

    // ============================================================
    // V-1: .typen 내보내기 선택기 MIME 적용
    // ============================================================

    /**
     * V-1: `.typen` 내보내기 선택기 계약([ActivityResultContracts.CreateDocument])이
     * 일반 바이너리 MIME (`application/octet-stream`) 을 Intent 에 설정함을 검증.
     *
     * Contract.createIntent() 는 SAF launcher 가 호출하는 것과 동일한 Intent 를 생성합니다.
     */
    @Test
    fun v1_typenExportContractAppliesGenericMime() {
        // Given
        val contract = ActivityResultContracts.CreateDocument(TYPEN_GENERIC_MIME_TYPE)
        val suggestedFileName = "test.typen"

        // When
        val intent: Intent = contract.createIntent(context, suggestedFileName)

        // Then
        assertThat(intent.action).isEqualTo(Intent.ACTION_CREATE_DOCUMENT)
        // SAF CREATE_DOCUMENT 는 Intent.type 에 요청 MIME 을 설정함 — 독립 리터럴로 단언
        assertThat(intent.type).isEqualTo("application/octet-stream")
        assertThat(intent.getStringExtra(Intent.EXTRA_TITLE)).isEqualTo(suggestedFileName)
        // CreateDocument contract 는 category 를 부여하지 않음 (OPENABLE 요구는 ACTION_OPEN_DOCUMENT 계열에만 적용)
        assertThat(intent.categories).isNull()
    }

    // ============================================================
    // V-4: AndroidManifest vendor MIME intent-filter 등록 검증
    // ============================================================

    /**
     * V-4: AndroidManifest 의 vendor MIME intent-filter 가 등록되어
     * `Intent.ACTION_VIEW` + vendor MIME 으로 [PackageManager] 가 MainActivity 를 매칭함을 검증.
     *
     * 경로는 `.typen` 으로 끝나지 않는 content URI 다 — `.typen` 경로면 pathPattern 폴백 filter(MIME any-slash-any)도
     * vendor MIME 을 받아 매칭하므로, vendor MIME filter 가 빠져도 통과해 버린다.
     */
    @Test
    fun v4_androidManifestVendorMimeIntentFilterRegistered() {
        // Given
        val vendorIntent = viewIntent("content://test/document/42", TypenFormat.MIME_TYPE)

        // When: PackageManager 로 query
        val resolveInfos: List<ResolveInfo> =
            context.packageManager.queryIntentActivities(vendorIntent, 0)

        // Then: 본 앱 패키지가 매칭에 포함됨
        val ourMatch = resolveInfos.firstOrNull {
            it.activityInfo?.packageName == targetPackageName
        }
        assertThat(ourMatch).isNotNull()
        // MainActivity 가 핸들러여야 함
        assertThat(ourMatch!!.activityInfo.name)
            .endsWith("MainActivity")
    }

    // ============================================================
    // V-5: AndroidManifest pathPattern 폴백 등록 검증
    // ============================================================

    /**
     * V-5: AndroidManifest 의 pathPattern (`*.typen`) 폴백 intent-filter 가 등록되어
     * vendor MIME 을 인식 못하는 file manager 가 일반 바이너리 MIME (`application/octet-stream`) 으로 query 해도
     * 매칭되고, 같은 MIME 의 `.typen` 이 아닌 경로는 매칭되지 않음을 검증합니다.
     *
     * 시나리오: 일부 파일 매니저는 .typen 파일에 대해 generic MIME
     * (예: `application/octet-stream`) 만 부여하고 ACTION_VIEW 를 발사. manifest 의 pathPattern
     * 폴백 filter 가 이를 흡수해야 함.
     */
    @Test
    fun v5_androidManifestPathPatternFallbackRegistered() {
        // Given: generic MIME (vendor MIME 미인식 시뮬레이션)
        val pathPatternIntent = viewIntent(
            "content://com.example.fileprovider/document/example.typen",
            "application/octet-stream",
        )
        // 대조: 같은 MIME · 같은 경로에 확장자만 `.typen` 이 아님
        val otherExtensionIntent = viewIntent(
            "content://com.example.fileprovider/document/example.txt",
            "application/octet-stream",
        )

        // When
        val resolveInfos: List<ResolveInfo> =
            context.packageManager.queryIntentActivities(pathPatternIntent, 0)
        val otherExtensionResolveInfos: List<ResolveInfo> =
            context.packageManager.queryIntentActivities(otherExtensionIntent, 0)

        // Then: 본 앱 패키지가 매칭에 포함됨 (pathPattern `.*\.typen` 매칭)
        val ourMatch = resolveInfos.firstOrNull {
            it.activityInfo?.packageName == targetPackageName
        }
        assertThat(ourMatch).isNotNull()
        assertThat(ourMatch!!.activityInfo.name).endsWith("MainActivity")
        // 대조: `.typen` 이 아닌 경로에는 본 앱이 매칭되지 않음 (폴백 filter 가 모든 파일을 받지 않음)
        assertThat(otherExtensionResolveInfos.map { it.activityInfo?.packageName })
            .doesNotContain(targetPackageName)
    }

    /**
     * V-5 보강: PackageManager 의 ResolveInfo.filter 메타데이터로
     * MainActivity 가 mimeType + pathPattern 양쪽 intent-filter 를 모두 보유함을 검증합니다.
     *
     * 두 질의는 각각 한 filter 만 맞도록 고른다 — vendor 질의는 `.typen` 이 아닌 경로(폴백 filter 불일치),
     * generic 질의는 일반 바이너리 MIME(vendor MIME filter 불일치). 두 filter 가 함께 맞는 질의면 매칭된 filter 가
     * 어느 쪽인지 [PackageManager] 의 선택에 달린다.
     */
    @Test
    fun v5b_mainActivityHasBothMimeAndPathPatternFilters() {
        val viewIntentVendor = viewIntent("content://test/document/42", TypenFormat.MIME_TYPE)
        val viewIntentGeneric = viewIntent("content://test/folder/example.typen", "application/octet-stream")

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

        // vendor 매칭은 vendor MIME 을 보유하고 경로 조건이 없는 filter 여야 함
        // (hasDataType 은 any-slash-any filter 에서도 참이라 경로 조건 부재를 함께 본다)
        val vendorFilter: IntentFilter = vendorMatch!!.filter
            ?: error("vendor match must have IntentFilter")
        assertThat(vendorFilter.hasDataType("application/vnd.typen.document+zip")).isTrue()
        assertThat(vendorFilter.countDataPaths()).isEqualTo(0)

        // generic 매칭은 pathPattern (`.*\.typen`) 폴백 filter 여야 함
        val genericFilter: IntentFilter = genericMatch!!.filter
            ?: error("generic match must have IntentFilter")
        // pathPattern 보유 여부: countDataPaths > 0 임을 검증
        assertThat(genericFilter.countDataPaths()).isGreaterThan(0)
    }

    /**
     * 외부 열기 질의 Intent — `ACTION_VIEW` + `CATEGORY_DEFAULT` 에 data 와 type 을 [Intent.setDataAndType] 으로
     * 함께 싣는다. `Intent.setData` 는 앞서 넣은 type 을 지우고 `Intent.setType` 은 data 를 지우므로
     * 둘을 따로 넣으면 한쪽이 빠진 Intent 로 질의하게 된다.
     */
    private fun viewIntent(uri: String, mimeType: String): Intent =
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(uri), mimeType)
            addCategory(Intent.CATEGORY_DEFAULT)
        }
}
