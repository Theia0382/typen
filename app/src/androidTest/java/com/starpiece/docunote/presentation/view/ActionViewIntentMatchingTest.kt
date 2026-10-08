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
 * AndroidManifest intent-filter 매칭 검증.
 *
 * `PackageManager.queryIntentActivities` 로 "이 intent 가 MainActivity 로 라우팅되는가?" 를
 * 시스템 자체 매칭 로직을 통해 검증한다. AppNavHost / LibraryRepository 등 다른 컴포넌트 동작은
 * 본 클래스 범위 외 — 본 클래스는 manifest 설정 자체를 검증하는 단위이다.
 *
 * MainActivity 의 외부 열기 ACTION_VIEW filter 는 둘이다 — 형식 MIME(vendor MIME) filter 와,
 * any-slash-any MIME + `.dnote` 경로 패턴 폴백 filter. 두 filter 모두 content · file scheme 을 받는다.
 * 한 filter 를 겨냥하는 질의는 다른 filter 가 대신 매칭할 수 없게 구성한다 — 형식 MIME 질의는 경로가
 * `.dnote` 로 끝나지 않게, 폴백 질의는 형식 MIME 이 아닌 MIME 으로 묻는다. 그래야 겨냥한 filter 가
 * 빠졌을 때 테스트가 실패한다. 질의 Intent 는 `setDataAndType` 으로 type 과 data 를 함께 넣는다
 * (`setData` 는 앞서 넣은 type 을 지운다).
 *
 * # 케이스
 *
 * - AV-1: 형식 MIME + `.dnote` 가 아닌 경로 → MainActivity 매칭 (형식 MIME filter)
 * - AV-2: 형식 MIME 이 아닌 MIME + `.dnote` 경로 → MainActivity 매칭 (경로 패턴 폴백 filter)
 * - AV-3: 무관 MIME + 무관 URI → MainActivity 미매칭 (회귀 가드)
 * - AV-10: file scheme — 형식 MIME filter 와 경로 패턴 폴백 filter 각각 매칭
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class ActionViewIntentMatchingTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val packageManager = context.packageManager
    private val expectedActivityName = "com.starpiece.docunote.presentation.view.MainActivity"

    /**
     * AV-1: 형식 MIME 정확 매칭 (`application/vnd.docunote.document+zip`).
     *
     * 문서 제공자가 형식 MIME 을 기록해 두었다가 그 MIME 으로 열기를 요청하는 경우(요청 MIME 을 그대로
     * 기록하는 제공자). 경로가 `.dnote` 로 끝나지 않으므로 경로 패턴 폴백 filter 는 매칭할 수 없고, 형식
     * MIME filter 만 매칭한다.
     */
    @Test
    fun av1_vendorMime_resolvesToMainActivity() {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(
                Uri.parse("content://com.example.test/document/42"),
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
     * AV-2: 경로 패턴 폴백 (형식 MIME 을 모르는 파일 관리자).
     *
     * 시스템 MIME 표에 `.dnote` 가 없어 파일 관리자가 형식 MIME 이 아닌 MIME(일반 바이너리 · zip 등)으로
     * 열기를 요청하는 경우, 경로가 `.dnote` 로 끝나면 경로 패턴 폴백 filter 가 매칭해야 한다. MIME 이
     * 형식 MIME 이 아니므로 형식 MIME filter 는 매칭할 수 없다.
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
     * any-slash-any MIME 을 받는 경로 패턴 폴백 filter 가 경로 패턴으로 제한되어 너무 광범위하게
     * 매칭하지 않는지 검증.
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
     * AV-10: file:// scheme → MainActivity 매칭 (두 filter 각각).
     *
     * 일부 구형 파일 매니저는 content:// 대신 file:// 로 .dnote 를 전달한다. 두 filter 모두
     * `<data android:scheme="file"/>` 를 가져야 하므로 filter 마다 따로 묻는다 — 형식 MIME 질의는
     * `.dnote` 가 아닌 경로로, 폴백 질의는 일반 바이너리 MIME 으로(한 filter 가 다른 filter 의 몫을
     * 대신 매칭하지 못하게).
     */
    @Test
    fun av10_fileScheme_resolvesToMainActivity() {
        val vendorIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse("file:///sdcard/Download/sample"), DnoteFormat.MIME_TYPE)
            addCategory(Intent.CATEGORY_DEFAULT)
        }
        val fallbackIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse("file:///sdcard/Download/sample.dnote"), "application/octet-stream")
            addCategory(Intent.CATEGORY_DEFAULT)
        }

        val vendorResolved = packageManager.queryIntentActivities(vendorIntent, 0)
        val fallbackResolved = packageManager.queryIntentActivities(fallbackIntent, 0)

        assertTrue(
            "AV-10: file:// scheme + vendor MIME should resolve to MainActivity through the " +
                "vendor MIME filter. Resolved: ${vendorResolved.map { it.activityInfo.name }}",
            vendorResolved.any { it.activityInfo.name == expectedActivityName },
        )
        assertTrue(
            "AV-10: file:// scheme + .dnote path should resolve to MainActivity through the " +
                "path pattern fallback filter. Resolved: ${fallbackResolved.map { it.activityInfo.name }}",
            fallbackResolved.any { it.activityInfo.name == expectedActivityName },
        )
    }
}
