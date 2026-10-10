package com.starpiece.docunote.presentation.view

import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.starpiece.docunote.data.serializer.dnote.DnoteFormat
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import java.io.File

/**
 * ACTION_VIEW + importFromStream + navigate 통합 검증 (E2E).
 *
 * AppNavHost LaunchedEffect 가 MainActivity 의 `pendingViewIntent` 를 collect 하여
 * `LibraryRepository.importFromStream` 를 호출하고, 성공 시 editor 로 navigate 하는 흐름을
 * end-to-end 로 검증한다. ActivityScenario.launch(MainActivity::class.java, intent) 로
 * cold start 시뮬레이션.
 *
 * # 케이스 매핑 (Planning §7.1.2)
 *
 * - AV-4: 정상 .dnote ACTION_VIEW → MainActivity 진입 + importFromStream 성공 → Library 항목 +1
 * - AV-5: 손상 .dnote ACTION_VIEW → Toast 표시 + Library 잔존 (count 변화 0)
 * - AV-6: AV-4 후 뒤로가기 → Activity 가 즉시 finish 되지 않음 (D8 백스택 — library 잔존)
 *
 * # 테스트 전략 (Planning §7.1.2)
 *
 * 본 테스트는 실제 Koin DI 의 [LibraryRepository] 인스턴스를 사용한다 (mock/spy 없음 — 인프라
 * 단순화). `Repository.importFromStream` 호출 여부는 Library item count 의 변화로 SSoT 검증한다.
 * NavController.currentDestination 은 ActivityScenario 외부에서 직접 접근이 어려우므로,
 * "import 가 실제로 발생했는가?" 를 SSoT 로 채택. D2/D8 백스택 정책의 정밀 인스펙션은
 * [ActionViewLifecycleTest] 에서 `onActivity { ... }` 로 보강.
 *
 * # URI 전략
 *
 * 외부 .dnote URI 를 흉내내기 위해 instrumentation cache 의 임시 파일을 `file://` scheme 으로
 * 전달한다. AndroidManifest 의 두 번째 ACTION_VIEW intent-filter 가 `android:scheme="file"` 을
 * 지원하므로 (D7 — line 39, 49), 시스템 매칭 + AppNavHost LaunchedEffect 분기 모두 동일하게 작동한다.
 *
 * 실제 OEM 환경에서는 대부분 `content://` 가 전달되지만, 자동화 테스트에서는 FileProvider 추가
 * 의존성을 회피하고 `file://` 으로 검증한다 (인스트루멘테이션 프로세스 내부 호출이므로
 * StrictMode 의 FileUriExposed 검사는 적용되지 않는다).
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class ActionViewE2ETest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)

    private lateinit var repository: LibraryRepository
    private val tempFiles = mutableListOf<File>()

    @Before
    fun setup() {
        repository = GlobalContext.get().get()
        // ACTION_VIEW 흐름은 cold start 가 핵심 — 테스트 간 Activity stack 정리.
        device.pressHome()
    }

    @After
    fun tearDown() {
        tempFiles.forEach { runCatching { it.delete() } }
        tempFiles.clear()
    }

    // ─────────────────────────────────────────────────────────────
    // AV-4: 정상 .dnote → importFromStream 성공 → Library count +1 (import 결과)
    // ─────────────────────────────────────────────────────────────

    /**
     * AV-4: 정상 .dnote ACTION_VIEW intent → AppNavHost LaunchedEffect → importFromStream 성공.
     *
     * 검증 방식: Library item count delta. fixture 생성 시점부터 count 를 측정하고, ACTION_VIEW
     * 처리가 완료된 후 count 가 +1 (import 결과) 증가했는지 확인.
     */
    @Test
    fun av4_validDnoteActionView_triggersImportAndIncreasesLibraryCount() = runBlocking {
        // 1. 정상 .dnote fixture 생성
        val sourceItem = repository.createDocument(displayName = "AV-4 Source")
        val sourceFile = File(sourceItem.sourceUri)
        assertTrue(
            "AV-4 fixture: createDocument 결과 .dnote 파일이 존재해야 함 (${sourceFile.absolutePath})",
            sourceFile.exists() && sourceFile.length() > 0,
        )

        // 2. baseDir 의 .dnote 를 외부 임시 파일로 복사 (file:// URI 로 외부 진입 흉내)
        val externalCopy = createTempFixture("av4-import.dnote").also {
            sourceFile.copyTo(it, overwrite = true)
        }

        // baseline = fixture 생성 직후 (createDocument 가 1개 추가한 시점)
        val baselineCount = currentItemCount()
        val expectedAfterImport = baselineCount + 1

        // 3. ACTION_VIEW intent 발사
        val viewIntent = createActionViewIntent(externalCopy, DnoteFormat.MIME_TYPE)

        // 4. cold start: ActivityScenario.launch(MainActivity, intent)
        ActivityScenario.launch<MainActivity>(viewIntent).use {
            val achieved = waitForItemCount(expectedAfterImport, timeoutMs = 5_000L)
            assertTrue(
                "AV-4: importFromStream 호출 후 Library count 가 $expectedAfterImport 가 되어야 함 " +
                    "(현재 ${currentItemCount()}, baseline=$baselineCount)",
                achieved,
            )
        }
    }

    // ─────────────────────────────────────────────────────────────
    // AV-5: 손상 .dnote → Library 잔존 (count 변화 없음)
    // ─────────────────────────────────────────────────────────────

    /**
     * AV-5: 손상된 .dnote (random bytes — ZIP 헤더 없음) ACTION_VIEW → importFromStream 이
     * [com.starpiece.docunote.domain.exception.InvalidDnoteFormatException] 을 throw →
     * AppNavHost catch 블록에서 Toast 표시 + Library 잔존.
     *
     * 검증 방식: 실패 시 LibraryItem 추가되지 않으므로 Library count 변화 0.
     */
    @Test
    fun av5_corruptDnoteActionView_doesNotIncreaseLibraryCount() = runBlocking {
        // 1. 손상된 .dnote fixture (ZIP 헤더 없음 → 스테이징 복사의 앞부분 판정에서 NOT_A_ZIP 거부)
        val corruptFile = createTempFixture("av5-corrupt.dnote").also {
            it.writeBytes(byteArrayOf(0x00, 0x01, 0x02, 0x03, 0x99.toByte(), 0xFF.toByte()))
        }

        val baselineCount = currentItemCount()

        // 2. ACTION_VIEW intent 발사
        val viewIntent = createActionViewIntent(corruptFile, DnoteFormat.MIME_TYPE)

        // 3. cold start
        ActivityScenario.launch<MainActivity>(viewIntent).use {
            // 처리 완료 대기 — 실패 흐름은 catch + Toast + onViewIntentConsumed → ~100~500ms.
            // 충분한 timeout 부여 후 count 가 baseline 그대로 유지되는지 검증.
            Thread.sleep(2_000L)
            val finalCount = currentItemCount()
            assertTrue(
                "AV-5: 손상 .dnote 는 Library count 를 변경하지 않아야 함 " +
                    "(baseline=$baselineCount, final=$finalCount)",
                finalCount == baselineCount,
            )
        }
    }

    // ─────────────────────────────────────────────────────────────
    // AV-6: AV-4 후 뒤로가기 → Activity 즉시 finish 되지 않음 (D8)
    // ─────────────────────────────────────────────────────────────

    /**
     * AV-6: 정상 ACTION_VIEW 진입 후 사용자 "뒤로" 키 → Library 화면 표시 (D8).
     *
     * AppNavHost.LaunchedEffect 가 `navController.navigate(editor/{itemId})` 를 호출한 결과,
     * 백스택 = [library, editor] 가 된다. 뒤로가기 → popBackStack → library 표시.
     *
     * 검증 방식: cold start 후 importFromStream 완료를 대기 → device.pressBack 후 ActivityScenario
     * state 가 즉시 DESTROYED 로 가지 않는지 확인. Library 가 root 잔존 → Activity 는 RESUMED 유지.
     *
     * 주의: 본 테스트는 D8 의 "library 표시" 자체를 시각적으로 검증하지 않는다. NavController state
     * 인스펙션은 [ActionViewLifecycleTest] 에서 `onActivity` 패턴으로 보강. 본 케이스는 백스택이
     * 단일 entry 가 아닌 [library, editor] 임을 간접 검증 (Activity 잔존 = popBackStack 가능).
     */
    @Test
    fun av6_backPressAfterActionView_doesNotImmediatelyFinishActivity() = runBlocking {
        // 1. AV-4 fixture 와 동일
        val sourceItem = repository.createDocument(displayName = "AV-6 Source")
        val externalCopy = createTempFixture("av6-import.dnote").also {
            File(sourceItem.sourceUri).copyTo(it, overwrite = true)
        }
        val baselineAfterFixture = currentItemCount()
        val expectedAfterImport = baselineAfterFixture + 1

        val viewIntent = createActionViewIntent(externalCopy, DnoteFormat.MIME_TYPE)
        ActivityScenario.launch<MainActivity>(viewIntent).use { scenario ->
            // 2. import 완료 대기
            val achieved = waitForItemCount(expectedAfterImport, timeoutMs = 5_000L)
            assertTrue(
                "AV-6 setup: import 완료 (current=${currentItemCount()}, " +
                    "expected=$expectedAfterImport)",
                achieved,
            )

            // 3. RESUMED 진입 직전 state 확인
            val preBackState = scenario.state.name

            // 4. 뒤로가기 — 첫 backPress: editor → library (popBackStack), Activity 잔존 기대
            device.pressBack()
            Thread.sleep(750L)

            // 5. 검증: Activity 즉시 DESTROYED 로 가지 않아야 함 (D8 — library 잔존).
            //    백스택이 [library, editor] 였다면 1차 back 후 [library] 잔존 → Activity 는 RESUMED.
            //    백스택이 [library] 단일이었다면 1차 back 후 finish → DESTROYED.
            val postBackState = runCatching { scenario.state.name }.getOrNull()
            assertNotEquals(
                "AV-6: ACTION_VIEW 진입 후 1차 뒤로가기 시 Activity 가 즉시 DESTROYED 면 안 됨 " +
                    "(D8 — library 잔존). 백스택이 [library, editor] 가 아니라 [library] 단일로 " +
                    "구성된 회귀 가능성. preBack=$preBackState, postBack=$postBackState",
                "DESTROYED",
                postBackState,
            )
        }
    }

    // ─────────────────────────────────────────────────────────────
    // 헬퍼
    // ─────────────────────────────────────────────────────────────

    private suspend fun currentItemCount(): Int = repository.observeAll().first().size

    private suspend fun waitForItemCount(expected: Int, timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (currentItemCount() >= expected) return true
            kotlinx.coroutines.delay(100L)
        }
        return false
    }

    private fun createTempFixture(name: String): File {
        val cacheDir = File(context.cacheDir, "av-test-fixtures").apply { mkdirs() }
        val f = File(cacheDir, name)
        if (f.exists()) f.delete()
        tempFiles.add(f)
        return f
    }

    /**
     * file:// URI 기반 ACTION_VIEW intent 생성. AndroidManifest 가 file scheme 을 지원하므로 (D7)
     * content:// 와 동등하게 매칭되며, 인스트루멘테이션 프로세스 내부 호출이라 StrictMode 도 미적용.
     */
    private fun createActionViewIntent(file: File, mimeType: String): Intent {
        val uri: Uri = Uri.fromFile(file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
