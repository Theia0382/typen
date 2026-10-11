package com.starpiece.docunote.presentation.view

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.Lifecycle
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import java.io.File

/**
 * Cold start / warm start / recreate 라이프사이클 검증.
 *
 * MainActivity 의 외부 열기 제출(캡처한 intent 를 앱 수명 가져오기로 넘김)이 다음 라이프사이클 시점에서 올바르게
 * 동작하는지 행동 결과 — Library count 또는 Activity state — 로 검증한다.
 *
 * # 케이스 매핑 (Planning §7.1.3)
 *
 * - AV-7: warm start (singleTask) — onNewIntent 처리 → 새 import 가 추가로 발생
 * - AV-8: cold start (savedInstanceState=null) — onCreate 의 ACTION_VIEW 분기로 처리
 * - AV-9: configuration change recreate — savedInstanceState != null → 동일 intent 재처리 안 함
 *
 * # 검증 전략
 *
 * - AV-7: cold start → 1차 import 완료 대기 → 2차 ACTION_VIEW intent 를 onNewIntent 로 전달
 *   (`activity.startActivity(intent)`) → 2차 import 도 발생하여 count +1 추가, 원래 인스턴스는 RESUMED 그대로.
 * - AV-8: cold start ACTION_VIEW → import 완료 → count +1 (AV-4 와 동일 흐름이지만 onCreate 진입을
 *   강조하기 위한 별도 케이스).
 * - AV-9: cold start 후 import 완료 → `scenario.recreate()` → savedInstanceState != null →
 *   cold start 캡처 분기를 건너뛴다 → import 재발생 안 함 (count 변화 0).
 *
 * 이 3 케이스는 R6 (recreate 재처리) 완화 정책의 검증 핵심이다.
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class ActionViewLifecycleTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)

    private lateinit var repository: LibraryRepository
    private val tempFiles = mutableListOf<File>()

    @Before
    fun setup() {
        repository = GlobalContext.get().get()
        device.pressHome()
    }

    @After
    fun tearDown() {
        tempFiles.forEach { runCatching { it.delete() } }
        tempFiles.clear()
    }

    // ─────────────────────────────────────────────────────────────
    // AV-7: warm start (singleTask) — onNewIntent 처리
    // ─────────────────────────────────────────────────────────────

    /**
     * AV-7: launchMode=singleTask(ADR-0245) 환경에서 Activity 가 활성화된 상태에서 새 ACTION_VIEW 가
     * 들어오면 onNewIntent 가 호출되고 두 번째 import 가 추가로 처리되어야 한다.
     *
     * 흐름:
     * 1. cold start: ACTION_VIEW (intent A) → onCreate → import A 처리 (count +1)
     * 2. warm start: 같은 Activity 인스턴스에 ACTION_VIEW (intent B) → onNewIntent → import B 처리 (count +1)
     *
     * 검증: 최종 count = baseline + 2 (= import A + import B), 그리고 2차 import 뒤에도 시나리오의 원래 인스턴스가
     * RESUMED — 새 인스턴스가 위에 떠서 가져왔다면 원래 인스턴스는 멈춰 RESUMED 가 아니다.
     */
    @Test
    fun av7_warmStart_singleTask_handlesSecondActionView() = runBlocking {
        // 1. fixture A
        val sourceA = repository.createDocument(displayName = "AV-7 Source A")
        val fileA = createTempFixture("av7-a.dnote").also {
            File(sourceA.sourceUri).copyTo(it, overwrite = true)
        }

        // 2. fixture B
        val sourceB = repository.createDocument(displayName = "AV-7 Source B")
        val fileB = createTempFixture("av7-b.dnote").also {
            File(sourceB.sourceUri).copyTo(it, overwrite = true)
        }

        val baselineCount = currentItemCount()
        val expectedAfterFirst = baselineCount + 1
        val expectedAfterSecond = baselineCount + 2

        // 3. cold start with intent A
        val intentA = createActionViewIntent(fileA, DnoteFormat.MIME_TYPE)
        ActivityScenario.launch<MainActivity>(intentA).use { scenario ->
            // 4. 1차 import 완료 대기
            val achievedFirst = waitForItemCount(expectedAfterFirst, timeoutMs = 5_000L)
            assertTrue(
                "AV-7: 1차 cold start import 완료 대기 (current=${currentItemCount()}, " +
                    "expected=$expectedAfterFirst)",
                achievedFirst,
            )

            // 5. warm start: Activity 가 RESUMED 상태에서 두 번째 ACTION_VIEW 발사
            //    `Activity.startActivity(intent)` + singleTask → onNewIntent 호출
            //    대상 패키지를 앱으로 한정한다 — 대상 패키지 · component 가 없는 file:// 인텐트를 Activity 에서 보내면
            //    패키지를 떠나는 인텐트로 판정돼 file Uri 노출 검사가 막는다. component 는 두지 않아 매니페스트 필터로
            //    대상을 찾는다 — 확인하려는 것은 기존 인스턴스의 새 intent 처리다
            val intentB = createActionViewIntent(fileB, DnoteFormat.MIME_TYPE).setPackage(context.packageName)
            scenario.onActivity { activity ->
                // launchMode=singleTask: 앱 task 의 기존 인스턴스가 onNewIntent 로 받는다.
                activity.startActivity(intentB)
            }

            // 6. 2차 import 완료 대기
            val achievedSecond = waitForItemCount(expectedAfterSecond, timeoutMs = 5_000L)
            assertTrue(
                "AV-7: warm start onNewIntent 후 2차 import 완료 대기 " +
                    "(current=${currentItemCount()}, expected=$expectedAfterSecond)",
                achievedSecond,
            )

            // 7. 2차 intent 를 받은 것이 시나리오의 원래 인스턴스인지 — 새 인스턴스가 위에 떠서 가져왔다면
            //    원래 인스턴스는 멈춰 RESUMED 가 아니다(항목 수만으로는 두 경로를 가르지 못한다)
            assertEquals(
                "AV-7: 2차 ACTION_VIEW 뒤에도 원래 인스턴스가 RESUMED (singleTask — onNewIntent 로 받음)",
                Lifecycle.State.RESUMED,
                scenario.state,
            )
        }
    }

    // ─────────────────────────────────────────────────────────────
    // AV-8: cold start (savedInstanceState=null)
    // ─────────────────────────────────────────────────────────────

    /**
     * AV-8: 앱 미실행 상태에서 ACTION_VIEW 진입 → onCreate(savedInstanceState=null) 가드 통과 →
     * `extractViewIntent` → 외부 열기 제출 → 앱 수명 가져오기(importFromStream).
     *
     * 검증: count + 1 (import 결과). cold start 자체는 ActivityScenario.launch(intent) 패턴으로 흉내.
     *
     * 본 케이스는 AV-4 의 cold start 핵심 가정을 재확인하는 회귀 가드 — "savedInstanceState
     * == null 가드" 가 정상적으로 ACTION_VIEW 를 통과시키는지를 명시.
     */
    @Test
    fun av8_coldStart_processesActionView() = runBlocking {
        val source = repository.createDocument(displayName = "AV-8 Source")
        val file = createTempFixture("av8-cold.dnote").also {
            File(source.sourceUri).copyTo(it, overwrite = true)
        }

        val baselineCount = currentItemCount()
        val expectedAfterImport = baselineCount + 1

        val viewIntent = createActionViewIntent(file, DnoteFormat.MIME_TYPE)
        ActivityScenario.launch<MainActivity>(viewIntent).use { scenario ->
            // RESUMED 진입 확인 (cold start 정상)
            val state = scenario.state
            assertEquals(
                "AV-8: cold start 후 Activity 는 RESUMED 상태여야 함",
                Lifecycle.State.RESUMED,
                state,
            )

            // import 완료 대기
            val achieved = waitForItemCount(expectedAfterImport, timeoutMs = 5_000L)
            assertTrue(
                "AV-8: cold start ACTION_VIEW 처리 후 Library count 가 $expectedAfterImport " +
                    "(현재 ${currentItemCount()}, baseline=$baselineCount)",
                achieved,
            )
        }
    }

    // ─────────────────────────────────────────────────────────────
    // AV-9: recreate (configuration change) — 동일 intent 재처리 안 함
    // ─────────────────────────────────────────────────────────────

    /**
     * AV-9: cold start → import 완료 → ActivityScenario.recreate() (configuration change 흉내) →
     * onCreate(savedInstanceState != null) → `if (savedInstanceState == null)` 가드에서 false →
     * 외부 열기를 다시 제출하지 않음 → 중복 import 안 함.
     *
     * 검증: recreate 전후 Library count 동일 (delta 0).
     *
     * 이 케이스는 Planning §6.6 R6 (recreate 재처리) 완화 정책의 핵심 회귀 가드.
     */
    @Test
    fun av9_recreate_doesNotReprocessConsumedIntent() = runBlocking {
        val source = repository.createDocument(displayName = "AV-9 Source")
        val file = createTempFixture("av9-recreate.dnote").also {
            File(source.sourceUri).copyTo(it, overwrite = true)
        }

        val baselineCount = currentItemCount()
        val expectedAfterImport = baselineCount + 1

        val viewIntent = createActionViewIntent(file, DnoteFormat.MIME_TYPE)
        ActivityScenario.launch<MainActivity>(viewIntent).use { scenario ->
            // 1. cold start import 완료 대기
            val achievedFirst = waitForItemCount(expectedAfterImport, timeoutMs = 5_000L)
            assertTrue(
                "AV-9 setup: 1차 import 완료 대기 (current=${currentItemCount()}, " +
                    "expected=$expectedAfterImport)",
                achievedFirst,
            )

            val countBeforeRecreate = currentItemCount()

            // 2. recreate (configuration change 흉내 — Activity 재생성, savedInstanceState != null)
            scenario.recreate()
            // recreate 후 Activity 가 RESUMED 로 돌아올 때까지 약간 대기
            Thread.sleep(2_000L)

            // 3. 검증: count 가 변화하지 않아야 함 (R6 — 가드 작동)
            val countAfterRecreate = currentItemCount()
            assertEquals(
                "AV-9: recreate 후 동일 ACTION_VIEW intent 가 재처리되지 않아야 함 " +
                    "(R6 — savedInstanceState != null 가드). " +
                    "before=$countBeforeRecreate, after=$countAfterRecreate",
                countBeforeRecreate,
                countAfterRecreate,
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

    private fun createActionViewIntent(file: File, mimeType: String): Intent {
        val uri: Uri = Uri.fromFile(file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
