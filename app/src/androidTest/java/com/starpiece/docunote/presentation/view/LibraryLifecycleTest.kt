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
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.testing.MainActivityTestHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import java.io.File

/**
 * LIB-INT-LIFECYCLE-1 — 다중 문서 라이프사이클 + ActivityScenario.recreate.
 *
 * # 책임 (Planning §3.2.4)
 *
 * D2 (다중 문서 라이프사이클 자동화 = Robolectric + Instrumented + Manual) 의 Instrumented
 * 분담 영역. Robolectric (Tier 2) 가 검증할 수 없는 다음 항목을 자동화한다:
 *
 * - **L1**: ActivityScenario.recreate() 후 Library 카드/항목 일관성
 * - **L2**: AutoSaveEffect(AutoSaveController.flushNow 위임) onDispose runBlocking flush 의 modifiedAt 갱신 (OQ-1)
 * - **L3**: 다중 문서 alternating 진입/이탈 시 Repository state 일관성
 * - **L4**: ACTION_VIEW import + recreate 후 카드 잔존 검증
 *
 * # 사용자 결정 적용
 *
 * | ID | 결정 | 본 테스트 적용 |
 * |---|---|---|
 * | D1 | Tier 3 = Instrumented (ADB) | `@LargeTest` + `ActivityScenario.launch<MainActivity>` |
 * | D2 | Robolectric + Instrumented + Manual | 본 클래스 = Instrumented 분담 |
 * | D5 | Tier 3 = `GlobalContext.get<LibraryRepository>()` (실 Koin 통합) | mock/spy 금지, [helper.getLibraryRepository] 사용 |
 * | D7 | 메서드 단위 cleanup | `@Before clearLibraryDir + cleanup` + `@After helper.cleanupAll` |
 * | D8 | `@LargeTest` 분리 | 클래스 레벨 어노테이션 |
 * | OQ-1 | AutoSaveEffect(AutoSaveController.flushNow 위임) onDispose runBlocking 적극 자동화 | LIFECYCLE-1-B (rename 기반 mutation 우회) |
 * | OQ-4 | ActionViewLifecycleTest 패턴 | `ActivityScenario.launch<MainActivity>` + `onActivity { activity.recreate() }` |
 * | R7 | createAndroidComposeRule + Koin 충돌 | **회피** — `ActivityScenario` 단독 사용 (createAndroidComposeRule 미도입) |
 *
 * # R7 위험 회피 (Planning §3.7 R7)
 *
 * `createAndroidComposeRule<MainActivity>` 는 `DocunoteApplication.onCreate` 의 startKoin
 * 과 충돌 가능성이 있다 (OQ-7). 본 클래스는 [ActionViewE2ETest] 의 검증된 패턴을 채택하여
 * `ActivityScenario.launch<MainActivity>` + `GlobalContext.get()` 만 사용한다 — Compose
 * semantics 검증은 본 Stage 비범위 (Tier 2 가 담당).
 *
 * # AutoSaveEffect(AutoSaveController 위임) 자동화 한계 (OQ-1, R3 — Planning §3.7)
 *
 * 텍스트 mutation 자동화는 production 의 `findEditorDocumentManager` / `findNavController`
 * helper 부재로 본 Stage 에서 직접 수행하기 어렵다 (Planning §3.2.4 위험). 대신 본 클래스는
 * `LibraryRepository.rename()` 로 modifiedAt mutation 을 흉내내고, recreate 전후 Repository
 * 상태가 일관된지 검증한다 (정량적 onDispose flush 검증은 Manual S-LIB-AUTOSAVE-2 로 분담).
 *
 * # 빌드 차단 사항
 *
 * 8 개 사전 무관 androidTest 파일 (`*.kt.disabled` 확장자) 격리 완료 후
 * `assembleDebugAndroidTest` 빌드 가능. 본 파일은 사전 격리 완료 후 추가됨.
 *
 * @see com.starpiece.docunote.testing.MainActivityTestHelper
 * @see ActionViewLifecycleTest
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class LibraryLifecycleTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)

    private val helper = MainActivityTestHelper(context)
    private lateinit var repository: LibraryRepository

    @Before
    fun setup() {
        // D5 — 실 Koin 등록 인스턴스 (mock/spy 금지)
        repository = GlobalContext.get().get()
        // D7 — 메서드 단위 cleanup (테스트 간 격리)
        device.pressHome()
        helper.clearLibraryDir()
    }

    @After
    fun tearDown() {
        // D7 — 메서드 단위 cleanup. helper 가 추적한 항목/임시 파일만 정리.
        helper.cleanupAll()
    }

    // ─────────────────────────────────────────────────────────────
    // LIB-INT-LIFECYCLE-1-A: 단일 문서 import → recreate → 카드 유지
    // ─────────────────────────────────────────────────────────────

    /**
     * LIB-INT-LIFECYCLE-1-A: createDocument 로 문서 1개 라이브러리에 추가 → MainActivity launch →
     * `scenario.recreate()` → Library 카드/항목이 유지되는지 검증.
     *
     * 검증 포인트:
     * - (a) 문서 A 가 라이브러리에 등록되어 있다
     * - (b) MainActivity launch 후 RESUMED 상태
     * - (c) recreate 후 Activity 가 다시 RESUMED 로 복귀
     * - (d) recreate 후 Repository state (count / itemId) 가 보존됨
     *
     * 이 케이스는 Planning §3.2.4 시나리오 #5 의 "라이브러리 항목 영속성" 회귀 가드.
     */
    @Test
    fun lifecycle1A_singleDocument_recreate_preservesLibraryCard() = runBlocking {
        // (a) 문서 A 생성
        val itemA = repository.createDocument(displayName = "Lifecycle-A Doc")
        helper.trackInstalledItemId(itemA.id)
        val baselineCount = currentItemCount()
        assertTrue(
            "LIFECYCLE-1-A setup: createDocument 후 라이브러리 항목 >= 1 (count=$baselineCount)",
            baselineCount >= 1,
        )

        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            // (b) RESUMED 진입
            assertEquals(
                "LIFECYCLE-1-A: launch 후 Activity 는 RESUMED 상태여야 함",
                Lifecycle.State.RESUMED,
                scenario.state,
            )

            val countBeforeRecreate = currentItemCount()

            // (c) recreate (configuration change 흉내)
            scenario.recreate()
            // recreate 후 RESUMED 복귀 확인
            assertEquals(
                "LIFECYCLE-1-A: recreate 후 Activity 는 RESUMED 상태로 복귀해야 함",
                Lifecycle.State.RESUMED,
                scenario.state,
            )

            // (d) Repository state 보존 검증
            val countAfterRecreate = currentItemCount()
            assertEquals(
                "LIFECYCLE-1-A: recreate 후 Library count 보존 " +
                    "(before=$countBeforeRecreate, after=$countAfterRecreate)",
                countBeforeRecreate,
                countAfterRecreate,
            )

            val reloadedA = repository.get(itemA.id)
            assertNotNull(
                "LIFECYCLE-1-A: recreate 후 itemId=${itemA.id} 가 Repository 에 존재해야 함",
                reloadedA,
            )
            assertEquals(
                "LIFECYCLE-1-A: recreate 전후 displayName 일치",
                itemA.displayName,
                reloadedA!!.displayName,
            )
        }
    }

    // ─────────────────────────────────────────────────────────────
    // LIB-INT-LIFECYCLE-1-B: rename mutation → recreate → modifiedAt 갱신 보존 (OQ-1 우회)
    // ─────────────────────────────────────────────────────────────

    /**
     * LIB-INT-LIFECYCLE-1-B: createDocument → MainActivity launch → `repository.rename()` 로
     * mutation 발생 (LibraryRepository 의 자체 atomic write + modifiedAt 갱신) → recreate →
     * 변경 사항이 보존되는지 검증.
     *
     * # OQ-1 자동화 한계 우회 근거
     *
     * Planning §3.2.4 는 EditorScreenHost 텍스트 mutation 후 popBackStack →
     * AutoSaveEffect(AutoSaveController.flushNow 위임) onDispose runBlocking flush 검증을
     * 권고하지만, production 의 NavController/DocumentManager 접근 helper 가 부재. 따라서
     * 본 케이스는 LibraryRepository 자체의 상태 영속성 (rename → 인덱스 atomic write) 을
     * 통한 동등 회귀 가드로 대체한다.
     *
     * 정량적 AutoSaveEffect(AutoSaveController) onDispose 검증은 Manual S-LIB-AUTOSAVE-2 (실 디바이스 + Editor 입력) 로 분담.
     *
     * 검증 포인트:
     * - (a) 초기 modifiedAt 캡처
     * - (b) MainActivity launch 후 rename 호출 (mutation)
     * - (c) recreate 직전 modifiedAt 가 갱신되었는지 확인
     * - (d) recreate 후 갱신된 modifiedAt 가 보존되는지 확인 (영속성 검증)
     */
    @Test
    fun lifecycle1B_renameThenRecreate_preservesUpdatedModifiedAt() = runBlocking {
        // (a) 문서 A 생성 + 초기 modifiedAt 캡처
        val itemA = repository.createDocument(displayName = "Lifecycle-B Initial")
        helper.trackInstalledItemId(itemA.id)
        val initialModifiedAt = itemA.modifiedAt

        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            assertEquals(
                "LIFECYCLE-1-B: launch 후 RESUMED",
                Lifecycle.State.RESUMED,
                scenario.state,
            )

            // System time 진행 보장 (rename 의 modifiedAt 이 initialModifiedAt 와 다르도록)
            // — System.currentTimeMillis() 단조 증가 보장은 ms 해상도이므로 수 ms delay.
            delay(50L)

            // (b) mutation: rename 호출 → modifiedAt 갱신
            val renamed = repository.rename(itemA.id, "Lifecycle-B Renamed")
            assertTrue(
                "LIFECYCLE-1-B: rename 호출 성공해야 함",
                renamed,
            )

            // (c) recreate 직전 modifiedAt 확인
            val beforeRecreate = repository.get(itemA.id)!!
            assertEquals(
                "LIFECYCLE-1-B: rename 후 displayName 갱신 확인",
                "Lifecycle-B Renamed",
                beforeRecreate.displayName,
            )
            assertTrue(
                "LIFECYCLE-1-B: rename 후 modifiedAt 갱신 확인 " +
                    "(initial=$initialModifiedAt, current=${beforeRecreate.modifiedAt})",
                beforeRecreate.modifiedAt > initialModifiedAt,
            )

            // (d) recreate (configuration change)
            scenario.recreate()
            assertEquals(
                "LIFECYCLE-1-B: recreate 후 RESUMED 복귀",
                Lifecycle.State.RESUMED,
                scenario.state,
            )

            // recreate 후 영속성 검증: 갱신된 displayName + modifiedAt 보존
            val afterRecreate = repository.get(itemA.id)!!
            assertEquals(
                "LIFECYCLE-1-B: recreate 후 갱신된 displayName 보존",
                "Lifecycle-B Renamed",
                afterRecreate.displayName,
            )
            assertEquals(
                "LIFECYCLE-1-B: recreate 후 modifiedAt 정확 보존 " +
                    "(before=${beforeRecreate.modifiedAt}, after=${afterRecreate.modifiedAt})",
                beforeRecreate.modifiedAt,
                afterRecreate.modifiedAt,
            )
        }
    }

    // ─────────────────────────────────────────────────────────────
    // LIB-INT-LIFECYCLE-1-C: 다중 문서 alternating mutation → 둘 다 보존
    // ─────────────────────────────────────────────────────────────

    /**
     * LIB-INT-LIFECYCLE-1-C: 문서 A/B 생성 → A rename → B rename → A 재 rename →
     * recreate → 모두 최종 상태 보존.
     *
     * Repository Mutex 직렬화 (Library Module HLD §10.2) 와 recreate 후 영속성 둘 다 검증.
     *
     * 검증 포인트:
     * - (a) 문서 A, B 둘 다 생성 + 초기 displayName 확인
     * - (b) Mutation 시퀀스 (A → B → A) 처리 시 각 displayName 정확 갱신
     * - (c) recreate 후 두 문서 모두 최종 mutation 상태 보존
     * - (d) 두 문서의 itemId 보존 (인덱스 무결성)
     */
    @Test
    fun lifecycle1C_alternatingMutationOnTwoDocuments_persistsBothFinalStates() = runBlocking {
        // (a) 문서 A, B 생성
        val itemA = repository.createDocument(displayName = "Doc A v1")
        val itemB = repository.createDocument(displayName = "Doc B v1")
        helper.trackInstalledItemId(itemA.id)
        helper.trackInstalledItemId(itemB.id)

        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            assertEquals(Lifecycle.State.RESUMED, scenario.state)

            // (b) Alternating mutation
            delay(20L)
            assertTrue(repository.rename(itemA.id, "Doc A v2"))
            delay(20L)
            assertTrue(repository.rename(itemB.id, "Doc B v2"))
            delay(20L)
            assertTrue(repository.rename(itemA.id, "Doc A v3 final"))

            // recreate 직전 검증
            val aBefore = repository.get(itemA.id)!!
            val bBefore = repository.get(itemB.id)!!
            assertEquals("Doc A v3 final", aBefore.displayName)
            assertEquals("Doc B v2", bBefore.displayName)

            // (c) recreate
            scenario.recreate()
            assertEquals(
                "LIFECYCLE-1-C: recreate 후 RESUMED",
                Lifecycle.State.RESUMED,
                scenario.state,
            )

            val aAfter = repository.get(itemA.id)!!
            val bAfter = repository.get(itemB.id)!!

            // (d) 두 문서 모두 최종 상태 보존
            assertEquals(
                "LIFECYCLE-1-C: recreate 후 itemA 최종 displayName 보존",
                "Doc A v3 final",
                aAfter.displayName,
            )
            assertEquals(
                "LIFECYCLE-1-C: recreate 후 itemB 최종 displayName 보존",
                "Doc B v2",
                bAfter.displayName,
            )

            // itemId 무결성
            assertEquals(itemA.id, aAfter.id)
            assertEquals(itemB.id, bAfter.id)

            // modifiedAt 단조 증가 (Repository.rename 의 atomic write 일관성)
            assertTrue(
                "LIFECYCLE-1-C: itemA modifiedAt 단조 증가 " +
                    "(initial=${itemA.modifiedAt}, after=${aAfter.modifiedAt})",
                aAfter.modifiedAt > itemA.modifiedAt,
            )
            assertTrue(
                "LIFECYCLE-1-C: itemB modifiedAt 단조 증가 " +
                    "(initial=${itemB.modifiedAt}, after=${bAfter.modifiedAt})",
                bAfter.modifiedAt > itemB.modifiedAt,
            )
        }
    }

    // ─────────────────────────────────────────────────────────────
    // LIB-INT-LIFECYCLE-1-D: 다중 문서 import → recreate → 카드 순서 유지
    // ─────────────────────────────────────────────────────────────

    /**
     * LIB-INT-LIFECYCLE-1-D: 문서 3개 (A, B, C) 생성 → MainActivity launch → recreate →
     * 모든 itemId 보존 + 정렬 순서 일관성 검증.
     *
     * Library 의 정렬 정책 (modifiedAt DESC, Library Module HLD §6.4) 가 recreate 후에도
     * 일관되게 유지되는지 검증.
     */
    @Test
    fun lifecycle1D_multipleDocuments_recreate_preservesAllItemsAndOrder() = runBlocking {
        // 3개 문서 생성 (순차 — modifiedAt 단조 증가)
        val itemA = repository.createDocument(displayName = "Doc A")
        delay(10L)
        val itemB = repository.createDocument(displayName = "Doc B")
        delay(10L)
        val itemC = repository.createDocument(displayName = "Doc C")
        helper.trackInstalledItemId(itemA.id)
        helper.trackInstalledItemId(itemB.id)
        helper.trackInstalledItemId(itemC.id)

        val expectedIds = setOf(itemA.id, itemB.id, itemC.id)

        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            assertEquals(Lifecycle.State.RESUMED, scenario.state)

            // recreate 전 정렬 순서 캡처
            val orderBefore = currentItemIds()
            val expectedSubsetBefore = orderBefore.filter { it in expectedIds }
            assertEquals(
                "LIFECYCLE-1-D setup: 3개 문서 모두 라이브러리에 존재해야 함 (orderBefore=$orderBefore)",
                3,
                expectedSubsetBefore.size,
            )

            // recreate
            scenario.recreate()
            assertEquals(Lifecycle.State.RESUMED, scenario.state)

            // 모든 itemId 보존
            val orderAfter = currentItemIds()
            val expectedSubsetAfter = orderAfter.filter { it in expectedIds }
            assertEquals(
                "LIFECYCLE-1-D: recreate 후 3개 문서 모두 보존 (orderAfter=$orderAfter)",
                3,
                expectedSubsetAfter.size,
            )

            // 정렬 순서 일관성 (subset 비교 — 다른 무관 항목이 끼어 있어도 본 3개의 상대 순서는 동일해야 함)
            assertEquals(
                "LIFECYCLE-1-D: recreate 전후 본 테스트 3개 문서의 상대 정렬 순서 일관 " +
                    "(before=$expectedSubsetBefore, after=$expectedSubsetAfter)",
                expectedSubsetBefore,
                expectedSubsetAfter,
            )
        }
    }

    // ─────────────────────────────────────────────────────────────
    // LIB-INT-LIFECYCLE-1-E: ACTION_VIEW import + recreate → 동일 intent 재처리 안 함 + 항목 보존
    // ─────────────────────────────────────────────────────────────

    /**
     * LIB-INT-LIFECYCLE-1-E: ACTION_VIEW 로 외부 .dnote 진입 → import 완료 → recreate →
     * (i) 동일 intent 가 재처리되지 않음 (ActionViewLifecycleTest
     * AV-9 와 직교 검증) + (ii) Library 항목 보존.
     *
     * 본 케이스는 LIB-INT-LIFECYCLE-1 와 ACTION_VIEW 흐름의 교차 영역 — Library 라이프사이클의
     * 핵심 ingestion path 에서도 recreate 가드가 작동하는지 별도로 검증한다.
     *
     * 검증 포인트:
     * - (a) ACTION_VIEW intent 로 cold start
     * - (b) Library count +1 (import 결과)
     * - (c) recreate
     * - (d) recreate 후 Library count 변화 0 (R6 — savedInstanceState != null 가드)
     * - (e) Library 항목은 그대로 보존
     */
    @Test
    fun lifecycle1E_actionViewImport_recreate_noDuplicateImportAndItemPersists() = runBlocking {
        // (a) source fixture 준비 — repository.createDocument 의 internal .dnote 를 외부 임시 파일로 복사
        val source = repository.createDocument(displayName = "Lifecycle-E Source")
        helper.trackInstalledItemId(source.id)
        val externalCopy = helper.createTempFixture("lifecycle-e-import.dnote").also {
            File(source.sourceUri).copyTo(it, overwrite = true)
        }

        val baselineCount = currentItemCount()
        val expectedAfterImport = baselineCount + 1

        // (b) ACTION_VIEW cold start
        val viewIntent = createActionViewIntent(externalCopy, DnoteFormat.MIME_TYPE)
        ActivityScenario.launch<MainActivity>(viewIntent).use { scenario ->
            assertEquals(Lifecycle.State.RESUMED, scenario.state)

            // import 완료 대기
            val achieved = helper.waitForItemCount(expectedAfterImport, timeoutMs = 5_000L)
            assertTrue(
                "LIFECYCLE-1-E setup: ACTION_VIEW import 완료 " +
                    "(current=${currentItemCount()}, expected=$expectedAfterImport)",
                achieved,
            )
            val countBeforeRecreate = currentItemCount()

            // (c) recreate (configuration change)
            scenario.recreate()
            assertEquals(
                "LIFECYCLE-1-E: recreate 후 RESUMED 복귀",
                Lifecycle.State.RESUMED,
                scenario.state,
            )
            // recreate 처리 안정화를 위해 짧은 대기 (AppNavHost LaunchedEffect 의 collectAsStateWithLifecycle
            // 가 onResume 후 emit 처리 — pendingViewIntent 는 MainActivity 의 onCreate 에서
            // savedInstanceState != null 가드로 set 되지 않음)
            delay(1_000L)

            // (d) 동일 intent 재처리 안 함 — count 변화 0
            val countAfterRecreate = currentItemCount()
            assertEquals(
                "LIFECYCLE-1-E: recreate 후 동일 ACTION_VIEW intent 가 재처리되지 않아야 함 " +
                    "(R6 — savedInstanceState != null 가드). " +
                    "before=$countBeforeRecreate, after=$countAfterRecreate",
                countBeforeRecreate,
                countAfterRecreate,
            )

            // (e) 정확히 import 된 항목이 잔존하는지 — count 가 expectedAfterImport 와 일치
            assertEquals(
                "LIFECYCLE-1-E: recreate 후 Library count 가 import 직후 값 ($expectedAfterImport) 그대로 유지",
                expectedAfterImport,
                countAfterRecreate,
            )
        }
    }

    // ─────────────────────────────────────────────────────────────
    // 헬퍼
    // ─────────────────────────────────────────────────────────────

    private suspend fun currentItemCount(): Int = repository.observeAll().first().size

    private suspend fun currentItemIds(): List<String> =
        repository.observeAll().first().map(LibraryItem::id)

    /**
     * file:// URI 기반 ACTION_VIEW intent 생성 ([ActionViewE2ETest.createActionViewIntent] 패턴).
     *
     * AndroidManifest 가 file scheme 을 지원하므로 content:// 와 동등 매칭.
     * 인스트루멘테이션 프로세스 내부 호출이라 StrictMode 미적용.
     */
    private fun createActionViewIntent(file: File, mimeType: String): Intent {
        val uri: Uri = Uri.fromFile(file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
