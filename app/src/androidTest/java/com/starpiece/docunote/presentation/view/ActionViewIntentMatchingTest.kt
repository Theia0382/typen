package com.starpiece.docunote.presentation.view

import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.starpiece.docunote.data.serializer.dnote.DnoteFormat
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * AndroidManifest intent-filter 매칭 검증 (DOCUNOTE-139 Stage 3, V-3 흡수).
 *
 * `PackageManager.queryIntentActivities` 로 "이 intent 가 MainActivity 로 라우팅되는가?" 를
 * 시스템 자체 매칭 로직을 통해 검증한다. AppNavHost / LibraryRepository 등 다른 컴포넌트 동작은
 * 본 클래스 범위 외 — 본 클래스는 manifest 설정 자체를 검증하는 단위이다.
 *
 * # 케이스 매핑 (Planning §7.1.1)
 *
 * - AV-1: vendor MIME 정확 매칭 → MainActivity 매칭 (DOCUNOTE-127 vendor MIME intent-filter)
 * - AV-2: vendor MIME 미지정 + .dnote 확장자 → MainActivity 매칭 (pathPattern 폴백)
 * - AV-3: 무관 MIME + 무관 URI → MainActivity 미매칭 (회귀 가드)
 * - AV-10: file:// scheme + .dnote → MainActivity 매칭 (D7, file scheme 폴백)
 *
 * # DOCUNOTE-129 V-3 흡수
 *
 * DOCUNOTE-129 의 V-3 deferred 항목 (vendor MIME manifest 매칭 자동화 검증) 을 본 테스트가
 * 흡수한다. AV-1 (vendor MIME 매칭) + AV-10 (file scheme) 이 핵심 검증 케이스.
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class ActionViewIntentMatchingTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val packageManager = context.packageManager
    private val expectedActivityName = "com.starpiece.docunote.presentation.view.MainActivity"

    /**
     * AV-1: vendor MIME 정확 매칭 (`application/vnd.docunote.document+zip`).
     *
     * Files by Google 등 정상 OEM 환경에서 .dnote 파일 더블탭 시 vendor MIME 으로 라우팅되는
     * 케이스. AndroidManifest line 33~40 의 첫 번째 ACTION_VIEW intent-filter 가 매칭해야 한다.
     */
    @Test
    fun av1_vendorMime_resolvesToMainActivity() {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(
                Uri.parse("content://com.example.test/sample.dnote"),
                DnoteFormat.MIME_TYPE,
            )
            addCategory(Intent.CATEGORY_DEFAULT)
        }

        val resolved = packageManager.queryIntentActivities(intent, 0)

        assertTrue(
            "AV-1: vendor MIME (${DnoteFormat.MIME_TYPE}) intent should resolve to MainActivity. " +
                "Resolved: ${resolved.map { it.activityInfo.name }}",
            resolved.any { it.activityInfo.name == expectedActivityName },
        )
    }

    /**
     * AV-2: pathPattern 폴백 (vendor MIME 미인식 OEM 환경).
     *
     * Solid Explorer / MIXplorer 등 일부 OEM 에서 vendor MIME 미등록 → MIME 이 wildcard 또는
     * `application/zip` 으로 들어오는 경우, AndroidManifest line 43~54 의 두 번째
     * intent-filter (pathPattern .dnote 확장자) 가 매칭해야 한다.
     */
    @Test
    fun av2_pathPatternFallback_resolvesToMainActivity() {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(
                Uri.parse("content://com.example.test/document/sample.dnote"),
                "application/zip",
            )
            addCategory(Intent.CATEGORY_DEFAULT)
        }

        val resolved = packageManager.queryIntentActivities(intent, 0)

        assertTrue(
            "AV-2: pathPattern fallback (.dnote extension with non-vendor MIME) should resolve " +
                "to MainActivity. Resolved: ${resolved.map { it.activityInfo.name }}",
            resolved.any { it.activityInfo.name == expectedActivityName },
        )
    }

    /**
     * AV-3: 무관 MIME / URI 는 MainActivity 미매칭 (회귀 가드).
     *
     * .png 이미지 등 .dnote 와 무관한 파일은 우리 intent-filter 가 매칭하면 안 된다.
     * AndroidManifest 의 두 번째 ACTION_VIEW intent-filter (wildcard MIME) 가 너무 광범위하게
     * 매칭하지 않도록 pathPattern 으로 제한하는지 검증.
     */
    @Test
    fun av3_unrelatedMimeAndUri_doesNotMatchMainActivity() {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(
                Uri.parse("content://com.example.test/photos/image.png"),
                "image/png",
            )
            addCategory(Intent.CATEGORY_DEFAULT)
        }

        val resolved = packageManager.queryIntentActivities(intent, 0)

        assertFalse(
            "AV-3: image/png intent must NOT resolve to MainActivity (regression guard for " +
                "pathPattern over-match). Resolved: ${resolved.map { it.activityInfo.name }}",
            resolved.any { it.activityInfo.name == expectedActivityName },
        )
    }

    /**
     * AV-10: file:// scheme + .dnote 확장자 → MainActivity 매칭 (D7 — file scheme 폴백).
     *
     * 일부 구형 파일 매니저 (Solid Explorer 4.x 이전, ES File Explorer 등) 가 content:// 대신
     * file:// 로 .dnote 를 전달하는 경우 폴백 매칭. AndroidManifest 의 `<data android:scheme="file"/>`
     * 정의 (line 39, 49) 가 양 intent-filter 에 모두 포함되어 있어야 한다.
     */
    @Test
    fun av10_fileScheme_resolvesToMainActivity() {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(
                Uri.parse("file:///sdcard/Download/sample.dnote"),
                DnoteFormat.MIME_TYPE,
            )
            addCategory(Intent.CATEGORY_DEFAULT)
        }

        val resolved = packageManager.queryIntentActivities(intent, 0)

        assertTrue(
            "AV-10: file:// scheme + vendor MIME should resolve to MainActivity (D7 — " +
                "file scheme fallback for legacy file managers). Resolved: " +
                "${resolved.map { it.activityInfo.name }}",
            resolved.any { it.activityInfo.name == expectedActivityName },
        )
    }
}
