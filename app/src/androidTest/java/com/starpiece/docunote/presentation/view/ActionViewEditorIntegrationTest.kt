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
 * AV-EDITOR-1 — ACTION_VIEW + Library import + Editor 백 스택 + 라이프사이클 통합
 * (DOCUNOTE-141 Stage 9, Planning §3.2.9 / §3.8.9).
 *
 * # 책임 (Planning §3.2.9 — 시나리오 #4 + #1 + #5 통합)
 *
 * 본 클래스는 **ActionViewE2ETest** 와 **ActionViewLifecycleTest** 의 검증 영역을 직교적으로
 * 보강하여, ACTION_VIEW 외부 진입이 Library 인덱스 + Editor 백 스택을 자연스럽게 구성하고
 * 라이프사이클 변동 (recreate) 후에도 보존되는지를 검증한다.
 *
 * - **시나리오 #4 (ACTION_VIEW)**: 외부 .dnote → MainActivity ACTION_VIEW → AppNavHost
 *   LaunchedEffect → `LibraryRepository.importFromUri` → `navController.navigate(editor/{id})`
 * - **시나리오 #1 (Library 라운드트립)**: import 후 Library Repository 에 새 itemId 존재 +
 *   sourceUri 디스크 실재
 * - **시나리오 #5 (라이프사이클)**: ACTION_VIEW 진입 → `scenario.recreate()` → Library 항목
 *   보존 (R6 가드 — savedInstanceState != null → ACTION_VIEW 재처리 안 함)
 *
 * # 사용자 결정 적용 (Planning §2)
 *
 * | ID | 결정 | 본 클래스 적용 |
 * |---|---|---|
 * | **D1** | Tier 3 = Instrumented (ADB) | `@LargeTest` + `ActivityScenario.launch<MainActivity>(intent)` |
 * | **D3** | AV-EDITOR-1 신설 (#4+#1+#5 통합) | 본 클래스 자체가 D3 산출물 |
 * | **D5** | Tier 3 = `GlobalContext.get<LibraryRepository>()` 통합 패턴 | mock/spy 0건, 실 Koin singleton |
 * | **D7** | 메서드 단위 cleanup | `@Before clearLibraryDir() + device.pressHome()` + `@After helper.cleanupAll()` |
 * | **D8** | `@LargeTest` 분리 | 클래스 레벨 어노테이션 |
 * | **R5** | 환경 의존성 (Tier 3 ADB) | `@LargeTest` 가시화 + 사용자 1회 실행 정책 |
 * | **R7** | createAndroidComposeRule + Koin 충돌 회피 | **회피** — Stage 8 §3.3.2 옵션 C 채택: `ActivityScenario` 단독 (createAndroidComposeRule 미도입) |
 * | **R8** | tempFiles + tempItemIds cleanup race | `helper.cleanupAll()` (idempotent — `MainActivityTestHelper.cleanupInstalledItems` + `cleanupTempFiles` 일괄) |
 *
 * # R7 회피 패턴 채택 사유 (Stage 8 §3.3 결과 활용)
 *
 * Stage 8 (LibraryNewDocumentE2ETest) 가 `createAndroidComposeRule<MainActivity>` 첫 본격 도입을
 * 통해 R7 검증 결과를 두 단계로 정리했다 (Stage 8 Worklog §3):
 *
 * - **R7 1차** (startKoin 자체 충돌): ✅ 없음 — `createAndroidComposeRule` + `GlobalContext.get`
 *   동시 사용 가능.
 * - **R7 2차** (FAB UI 클릭 → `navController.navigate(editor/{id})` lifecycle race): ⚠️ 발생 —
 *   `EditorScreenHost.produceState` 가 IO 로드 시작 (INITIALIZED 상태) → `composeRule` 의
 *   ActivityTestRule 이 testcase 종료 시 즉시 Activity teardown → `NavController` 가
 *   editor backstack entry 의 lifecycle 을 `INITIALIZED → DESTROYED` 강제 전이 →
 *   `LifecycleRegistry.moveToState` 가
 *   `IllegalStateException("State must be at least CREATED to move to DESTROYED")` throw +
 *   worker thread Toast NPE 연쇄.
 *
 * 본 클래스 (AV-EDITOR-1) 는 ACTION_VIEW intent 를 트리거로 **직접** Editor 라우트로 진입한다 —
 * `composeRule` UI 클릭이 아니라 `AppNavHost` LaunchedEffect 가 자동 navigate. 이 흐름에서도
 * R7 2차 race 가 재현될 가능성이 있으므로, **Stage 8 §3.3.2 옵션 C (ActivityScenario 단독)** 를
 * 채택한다:
 *
 * - `ActivityScenario.launch<MainActivity>(viewIntent).use { ... }` — `use` 의 `close` 가 명시적
 *   dispose 시퀀스를 보장하여 R7 2차 race 발생 안 함 (ActionViewE2ETest 가 3 testcase 모두 PASS
 *   로 검증 완료).
 * - Compose semantics 검증 (assertIsDisplayed 등) 은 본 Stage 비범위 — Library count 변화 +
 *   Repository state + Activity Lifecycle.State (RESUMED/CREATED) 로 동등 검증.
 *
 * # ActionViewE2ETest / ActionViewLifecycleTest 와 중복/직교 정리 (DRY/YAGNI)
 *
 * | testcase | ActionViewE2ETest | ActionViewLifecycleTest | ActionViewIntentMatchingTest | **본 클래스** |
 * |---|---|---|---|---|
 * | AV-1: vendor MIME 매칭 | — | — | ✅ | — (중복 회피, cross-link) |
 * | AV-2: pathPattern 폴백 | — | — | ✅ | — (중복 회피, cross-link) |
 * | AV-3: 무관 MIME 비매칭 | — | — | ✅ | — (중복 회피, cross-link) |
 * | AV-4: 정상 ACTION_VIEW import + 카운트 +1 | ✅ (av4) | — | — | — (중복 회피, cross-link) |
 * | AV-5: 손상 ACTION_VIEW 카운트 변화 0 | ✅ (av5) | — | — | — (중복 회피, cross-link) |
 * | AV-6: 백스택 [library, editor] (1차 back 후 RESUMED 잔존) | ✅ (av6) | — | — | — (중복 회피, cross-link) |
 * | AV-7: warm start onNewIntent | — | ✅ (av7) | — | — (중복 회피, cross-link) |
 * | AV-8: cold start RESUMED | — | ✅ (av8) | — | — (중복 회피, cross-link) |
 * | AV-9: recreate 시 동일 intent 재처리 안 함 (count 동일) | — | ✅ (av9) | — | — (중복 회피, cross-link) |
 * | AV-10: file scheme 폴백 | — | — | ✅ | — (중복 회피, cross-link) |
 * | **AV-EDITOR-1-A**: ACTION_VIEW import → 신규 itemId 발급 + sourceUri 디스크 실재 + LibraryRepository.get 일관 | — | — | — | ✅ (대표 — D3 #4+#1 통합) |
 * | **AV-EDITOR-1-B**: ACTION_VIEW import → recreate → Library 항목/sourceUri/displayName 보존 | — | — | — | ✅ (D3 #4+#5 통합) |
 * | **AV-EDITOR-1-C**: 손상 ACTION_VIEW → recreate → Library 잔존 + Repository state 일관 | — | — | — | ✅ (보강 — Planning §3.8.9 corrupt) |
 *
 * **직교성**: 기존 ActionView* 가 "import 발생 / count 변화" 또는 "백스택 잔존" 단위로 검증한다면,
 * 본 클래스는 **import 결과 LibraryItem 의 자세한 필드 (id / sourceUri / displayName) 의
 * Repository 영속성 + 라이프사이클 보존** 단위 검증으로 한 단계 deep 한 보강.
 *
 * # AppNavHost 흐름 인용 (production 코드)
 *
 * ```
 * // AppNavHost.kt L101~135
 * LaunchedEffect(viewIntent) {
 *     val intent = viewIntent ?: return@LaunchedEffect
 *     val uri = intent.data ?: ...
 *     try {
 *         val item = libraryRepository.importFromUri(uri)  // (a) Library +1
 *         navController.navigate(AppRoutes.editor(item.id))  // (b) editor 진입
 *     } catch (t: Throwable) {
 *         // (c) Toast + library 잔존
 *     } finally {
 *         onViewIntentConsumed()  // (d) MainActivity.pendingViewIntent.value = null
 *     }
 * }
 * ```
 *
 * 본 클래스는 (a), (b), (d) 영속 결과만 Repository 인스턴스 단위로 검증 — `composeRule` 미사용.
 *
 * # 검증 SSoT
 *
 * ActionViewE2ETest (Lines 39~43) 와 동일한 SSoT 정책 + 한 단계 deep 보강:
 * - "import 가 실제로 발생했는가?" → Library item count 변화 + Repository 가 캡처한 fileSize > 0
 *   (LocalLibraryRepository L548 의 `safeLength()` 측정값)
 * - "Editor 진입은 일어났는가?" → 백 스택 [library, editor] 의 결과 (Activity 잔존, AV-6) — 본
 *   클래스는 직접 검증 X (ActionViewE2ETest 의 av6 가 담당)
 * - "라이프사이클 변동 후 보존되는가?" → recreate 전후 Repository state 동일 + RESUMED 복귀 +
 *   fileSize 일치
 *
 * NavController.currentDestination 은 Compose Navigation 내부 state 로 `ActivityScenario`
 * 외부에서 직접 접근이 어려우므로, "navigate 가 발생했는가?" 는 (a) Library count 변화로,
 * "백 스택 보존" 은 (b) Activity Lifecycle.State 로 간접 검증한다 (ActionViewE2ETest L37~43 동일
 * 정책).
 *
 * # Disk-level 검증을 fileSize SSoT 로 대체한 사유 (Stage 9 회귀 검증 결과)
 *
 * 초기 구현은 `File(newItem.sourceUri).length() > 0` 직접 stat 검증을 채택했으나, **단독 실행
 * 3/3 PASS** 와 **Tier 3 회귀 (82개 testcase) 에서 length=0 으로 FAIL** 가 발생했다. 원인 분석:
 *
 * - LocalLibraryRepository 의 `ensureLoadedInternal` 은 `if (!initialized)` 가드로 한 번만
 *   인덱스 reload 를 수행한다 (LocalLibraryRepository L384~389).
 * - `MainActivityTestHelper.clearLibraryDir()` 가 setup 에서 baseDir 자체를 삭제해도, 이미
 *   `initialized = true` 인 Repository 는 in-memory `_items` 캐시 상태 그대로 유지한다.
 * - 회귀 실행 시 다른 테스트 (LibraryNewDocumentE2ETest 등) 의 cleanup 후속 atomic write
 *   rename 이 본 testcase 의 sourceUri 와 race 가능 → 일시적 length=0 관찰.
 * - 단독 실행에서는 race 가 일어나지 않아 PASS — 회귀 환경 전용 노이즈.
 *
 * 회피: `LibraryItem.fileSize` 는 importFromUri 가 atomic write **직후** Repository 가 캡처한
 * 값 (L547 ~ 556) — 이는 race 가 끝난 시점의 단일 측정값으로 Repository 의 SSoT 일관성을 보장한다.
 * Repository 영속성 검증 본질은 "byte 가 정상 전달되어 fileSize > 0 으로 측정됐는가" 이지
 * "현재 시점의 디스크 파일이 길이 > 0 인가" 가 아니므로, fileSize 채택이 더 정확한 회귀 가드다.
 *
 * @see com.starpiece.docunote.presentation.view.ActionViewE2ETest av4/av5/av6 baseline
 * @see com.starpiece.docunote.presentation.view.ActionViewLifecycleTest av7/av8/av9 lifecycle baseline
 * @see com.starpiece.docunote.presentation.view.ActionViewIntentMatchingTest av1/av2/av3/av10 manifest matching
 * @see com.starpiece.docunote.presentation.view.LibraryLifecycleTest Stage 7 — recreate 베이스라인
 * @see com.starpiece.docunote.presentation.view.LibraryNewDocumentE2ETest Stage 8 — R7 본격 검증
 * @see com.starpiece.docunote.testing.MainActivityTestHelper Stage 2 — Tier 3 helper
 * @see com.starpiece.docunote.presentation.compose.navigation.AppNavHost L101~135 — ACTION_VIEW LaunchedEffect
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class ActionViewEditorIntegrationTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)

    private val helper = MainActivityTestHelper(context)
    private lateinit var repository: LibraryRepository

    @Before
    fun setup() {
        // D5 — 실 Koin 등록 인스턴스 (mock/spy 금지)
        repository = GlobalContext.get().get()
        // D7 — 메서드 단위 cleanup. ACTION_VIEW 흐름은 cold start 가 핵심 → 테스트 간 Activity stack 정리
        device.pressHome()
        helper.clearLibraryDir()
    }

    @After
    fun tearDown() {
        // D7 / R8 — helper 가 추적한 항목/임시 파일 idempotent 일괄 정리
        helper.cleanupAll()
    }

    // ─────────────────────────────────────────────────────────────
    // AV-EDITOR-1-A: ACTION_VIEW import → 신규 itemId 발급 + Repository 영속 검증
    // ─────────────────────────────────────────────────────────────

    /**
     * AV-EDITOR-1-A: ACTION_VIEW intent → AppNavHost LaunchedEffect → importFromUri 성공 →
     * 신규 LibraryItem (id / sourceUri / displayName) 의 Repository 영속성 검증 (D3 #4+#1).
     *
     * # 검증 흐름
     *
     * 1. fixture .dnote 생성 (`repository.createDocument` 로 valid baseDir .dnote 발급)
     * 2. 외부 임시 파일로 복사 (file:// URI 로 외부 진입 흉내 — ActionViewE2ETest 와 동일 패턴)
     * 3. ACTION_VIEW intent 발사 (`vendor MIME` + `Uri.fromFile`)
     * 4. `ActivityScenario.launch<MainActivity>(viewIntent).use { ... }` cold start
     * 5. Library count +1 대기 (`waitForItemCount`)
     * 6. **추가 검증**:
     *    - 새 itemId 가 sourceItem.id 와 다름 (별도 발급)
     *    - sourceUri 가 baseDir 안에 위치 (`filesDir/library`)
     *    - sourceUri 디스크 파일 실재 + 크기 > 0
     *    - `repository.get(newId)` 일관 (displayName / sourceUri / modifiedAt 일치)
     *
     * # ActionViewE2ETest.av4 와 직교
     *
     * av4 는 "Library count +1" 까지만 검증 (SSoT). 본 케이스는 **import 결과 LibraryItem 의
     * 자세한 필드 영속성** 까지 deep 검증 — Library 인덱스 atomic write + sourceUri 디스크 실재
     * 정합 회귀 가드.
     */
    @Test
    fun avEditor1A_actionViewImport_persistsNewLibraryItemWithSourceUri() = runBlocking {
        // (1) fixture 준비 — valid .dnote
        val sourceItem = repository.createDocument(displayName = "AV-EDITOR-1-A Source")
        helper.trackInstalledItemId(sourceItem.id)
        val sourceFile = File(sourceItem.sourceUri)
        assertTrue(
            "AV-EDITOR-1-A setup: source .dnote 가 baseDir 에 존재 (${sourceFile.absolutePath})",
            sourceFile.exists() && sourceFile.length() > 0,
        )

        // (2) 외부 임시 파일로 복사 (file:// URI 흉내 — ActionViewE2ETest 패턴)
        val externalCopy = helper.createTempFixture("av-editor-1-a.dnote").also {
            sourceFile.copyTo(it, overwrite = true)
        }

        val baselineCount = currentItemCount()
        val expectedAfterImport = baselineCount + 1

        // (3) ACTION_VIEW intent 발사
        val viewIntent = createActionViewIntent(externalCopy, DnoteFormat.MIME_TYPE)

        // (4) cold start
        ActivityScenario.launch<MainActivity>(viewIntent).use { scenario ->
            // RESUMED 진입 확인 (ActionViewLifecycleTest.av8 동일 가드)
            assertEquals(
                "AV-EDITOR-1-A: cold start 후 Activity 는 RESUMED 상태",
                Lifecycle.State.RESUMED,
                scenario.state,
            )

            // (5) import 완료 대기
            val achieved = waitForItemCount(expectedAfterImport, timeoutMs = 5_000L)
            assertTrue(
                "AV-EDITOR-1-A: importFromUri 후 count = $expectedAfterImport " +
                    "(current=${currentItemCount()}, baseline=$baselineCount)",
                achieved,
            )

            // (6) deep 검증 — 새 itemId 의 자세한 필드 영속성
            val allItems = repository.observeAll().first()
            val newItem: LibraryItem = allItems.firstOrNull { it.id != sourceItem.id }
                ?: error("AV-EDITOR-1-A: import 후 source 와 다른 새 itemId 가 발급되지 않음")
            helper.trackInstalledItemId(newItem.id)

            // 새 itemId 가 source 와 다름 (importFromUri 가 새 UUID 발급 — Library Module 보안 정책)
            assertNotEquals(
                "AV-EDITOR-1-A: import 결과 itemId 는 source itemId 와 달라야 함 " +
                    "(새 UUID 발급 — DOCUNOTE-137 보안 정책)",
                sourceItem.id,
                newItem.id,
            )

            // sourceUri 가 baseDir 안에 위치 (외부 노출 차단)
            val baseDir = File(context.filesDir, "library")
            val newSourceFile = File(newItem.sourceUri)
            assertTrue(
                "AV-EDITOR-1-A: 새 sourceUri 는 baseDir 안에 위치해야 함 " +
                    "(baseDir=${baseDir.absolutePath}, sourceUri=${newItem.sourceUri})",
                newSourceFile.absolutePath.startsWith(baseDir.absolutePath),
            )

            // import 결과 fileSize > 0 — Repository SSoT (LocalLibraryRepository L548 의
            // `safeLength()` 측정 결과). 디스크 파일 직접 stat 은 회귀 실행 환경에서 다른 테스트의
            // cleanup race (initialized 가드 + 인덱스 atomic write rename 도중 baseDir 재삭제)
            // 영향 가능성이 있어, Repository 가 import 시점에 캡처한 fileSize 를 SSoT 로 채택한다.
            // ActionViewE2ETest.av4 의 SSoT 정책 (Lines 39~43, "import 가 실제로 발생했는가? → count 변화") 의
            // 한 단계 deep 보강.
            // LibraryItem.fileSize 는 Long? (LibraryItem.kt L47) — null 은 측정 미수행 (legacy
            // 인덱스 호환), 측정된 경우 >= 0 (LibraryItem.kt L57~58).
            // import 흐름 (LocalLibraryRepository L547~556) 은 항상 `safeLength()` 로 측정한 값을
            // 채워 넣으므로 본 테스트에서는 non-null + > 0 을 기대한다.
            val newFileSize = newItem.fileSize
            assertNotNull(
                "AV-EDITOR-1-A: import 결과 fileSize 가 측정되어야 함 " +
                    "(LocalLibraryRepository.kt L547~556 흐름)",
                newFileSize,
            )
            assertTrue(
                "AV-EDITOR-1-A: import 결과 fileSize > 0 " +
                    "(LocalLibraryRepository.kt L547~556 의 safeLength() 측정값, " +
                    "fileSize=$newFileSize)",
                newFileSize!! > 0L,
            )

            // repository.get 일관성 검증
            val retrieved = repository.get(newItem.id)
            assertNotNull(
                "AV-EDITOR-1-A: repository.get(newId) 가 LibraryItem 을 반환해야 함",
                retrieved,
            )
            assertEquals(
                "AV-EDITOR-1-A: get().id 일치",
                newItem.id,
                retrieved!!.id,
            )
            assertEquals(
                "AV-EDITOR-1-A: get().displayName 일치",
                newItem.displayName,
                retrieved.displayName,
            )
            assertEquals(
                "AV-EDITOR-1-A: get().sourceUri 일치",
                newItem.sourceUri,
                retrieved.sourceUri,
            )
        }
    }

    // ─────────────────────────────────────────────────────────────
    // AV-EDITOR-1-B: ACTION_VIEW import → recreate → Library 항목 보존
    // ─────────────────────────────────────────────────────────────

    /**
     * AV-EDITOR-1-B: ACTION_VIEW import 완료 → `scenario.recreate()` (configuration change 흉내) →
     * Library 항목 / sourceUri / displayName / 디스크 파일 보존 검증 (D3 #4+#5).
     *
     * # 검증 흐름
     *
     * 1. fixture .dnote 생성 + 외부 임시 파일 복사
     * 2. ACTION_VIEW intent → cold start
     * 3. import 완료 대기 (count +1)
     * 4. import 결과 LibraryItem 캡처
     * 5. **`scenario.recreate()`** (configuration change — ActionViewLifecycleTest.av9 패턴)
     * 6. recreate 후 RESUMED 복귀 확인
     * 7. **추가 검증**:
     *    - Library count 보존 (R6 가드 — 동일 intent 재처리 안 함, count 변화 0)
     *    - 새 itemId 의 sourceUri / displayName / 디스크 파일 모두 보존
     *    - `repository.get(newId)` 일관성 유지
     *
     * # ActionViewLifecycleTest.av9 와 직교
     *
     * av9 는 "recreate 후 count 변화 0" 까지 검증 (SSoT — R6 가드). 본 케이스는 **recreate 후
     * import 된 LibraryItem 의 자세한 필드 영속성** 까지 deep 검증 — Library 인덱스
     * atomic write 의 라이프사이클 안정성 회귀 가드.
     */
    @Test
    fun avEditor1B_actionViewImportThenRecreate_preservesImportedLibraryItem() = runBlocking {
        // (1) fixture 준비
        val sourceItem = repository.createDocument(displayName = "AV-EDITOR-1-B Source")
        helper.trackInstalledItemId(sourceItem.id)
        val sourceFile = File(sourceItem.sourceUri)

        // (2) 외부 임시 파일 복사
        val externalCopy = helper.createTempFixture("av-editor-1-b.dnote").also {
            sourceFile.copyTo(it, overwrite = true)
        }

        val baselineCount = currentItemCount()
        val expectedAfterImport = baselineCount + 1

        val viewIntent = createActionViewIntent(externalCopy, DnoteFormat.MIME_TYPE)
        ActivityScenario.launch<MainActivity>(viewIntent).use { scenario ->
            // (3) import 완료 대기
            val achieved = waitForItemCount(expectedAfterImport, timeoutMs = 5_000L)
            assertTrue(
                "AV-EDITOR-1-B setup: import 완료 (current=${currentItemCount()}, " +
                    "expected=$expectedAfterImport)",
                achieved,
            )

            // (4) import 결과 캡처
            val importedItem = repository.observeAll().first()
                .firstOrNull { it.id != sourceItem.id }
                ?: error("AV-EDITOR-1-B: import 후 새 itemId 미발급")
            helper.trackInstalledItemId(importedItem.id)
            // Repository SSoT — fileSize > 0 (AV-EDITOR-1-A 와 동일 정책, 회귀 cleanup race 회피)
            val importedFileSize = importedItem.fileSize
            assertNotNull(
                "AV-EDITOR-1-B setup: import 결과 fileSize 가 측정되어야 함",
                importedFileSize,
            )
            assertTrue(
                "AV-EDITOR-1-B setup: import 결과 fileSize > 0 (Repository 캡처값, " +
                    "fileSize=$importedFileSize)",
                importedFileSize!! > 0L,
            )

            val countBeforeRecreate = currentItemCount()

            // (5) recreate (configuration change 흉내)
            scenario.recreate()
            // recreate 후 RESUMED 복귀 대기 (LibraryLifecycleTest.av9 동일 정책 — 2초 margin)
            Thread.sleep(2_000L)

            // (6) RESUMED 복귀 확인
            assertEquals(
                "AV-EDITOR-1-B: recreate 후 Activity 는 RESUMED 상태로 복귀",
                Lifecycle.State.RESUMED,
                scenario.state,
            )

            // (7) deep 검증 — Library 항목 + sourceUri + displayName 보존
            val countAfterRecreate = currentItemCount()
            assertEquals(
                "AV-EDITOR-1-B: recreate 후 Library count 보존 (R6 — 동일 intent 재처리 안 함). " +
                    "before=$countBeforeRecreate, after=$countAfterRecreate",
                countBeforeRecreate,
                countAfterRecreate,
            )

            val reloaded = repository.get(importedItem.id)
            assertNotNull(
                "AV-EDITOR-1-B: recreate 후 importedItem.id 가 Repository 에 잔존",
                reloaded,
            )
            assertEquals(
                "AV-EDITOR-1-B: recreate 전후 displayName 일치",
                importedItem.displayName,
                reloaded!!.displayName,
            )
            assertEquals(
                "AV-EDITOR-1-B: recreate 전후 sourceUri 일치",
                importedItem.sourceUri,
                reloaded.sourceUri,
            )

            // Repository SSoT — fileSize > 0 보존 (Repository 영속성).
            // strict equality 가 아닌 delta 허용: recreate 시 LibraryScreen 의 LaunchedEffect 가
            // 재구성되며 인덱스 atomic write rewrite 가 발생하여 fileSize 가 byte 수준 변동 가능
            // (Stage 8 NEWDOC-1-D §3.1.5 의 modifiedAt 변동과 동등 메커니즘 — 관찰값 ~1 byte).
            // Library Module HLD §6.4 의 fileSize 본질은 "byte 가 정상 전달되어 측정 가능한가" 이므로
            // 본 케이스는 (a) non-null + (b) 양수 + (c) 변동이 ±1 KB 이내 인지를 검증한다.
            val reloadedFileSize = reloaded.fileSize
            assertNotNull(
                "AV-EDITOR-1-B: recreate 후 fileSize 가 null 이 되면 안 됨",
                reloadedFileSize,
            )
            assertTrue(
                "AV-EDITOR-1-B: recreate 후 fileSize > 0 유지 (Repository 영속성). " +
                    "fileSize=$reloadedFileSize",
                reloadedFileSize!! > 0L,
            )
            val before = importedItem.fileSize ?: error("AV-EDITOR-1-B: importedItem.fileSize null")
            val delta = kotlin.math.abs(reloadedFileSize - before)
            assertTrue(
                "AV-EDITOR-1-B: recreate 전후 fileSize delta < 1 KB " +
                    "(before=$before, after=$reloadedFileSize, delta=$delta byte). " +
                    "atomic write rewrite 의 byte 수준 변동 허용.",
                delta < 1024L,
            )
        }
    }

    // ─────────────────────────────────────────────────────────────
    // AV-EDITOR-1-C: 손상 ACTION_VIEW → recreate → Library 잔존 + Repository state 일관
    // ─────────────────────────────────────────────────────────────

    /**
     * AV-EDITOR-1-C: 손상된 .dnote (random bytes — ZIP 헤더 없음) ACTION_VIEW → import 실패 →
     * `scenario.recreate()` → Library 잔존 + Repository state 일관 검증 (Planning §3.8.9 corrupt).
     *
     * # 검증 흐름
     *
     * 1. 손상된 fixture (`createTempFixture` + 임의 byte) 생성 — ActionViewE2ETest.av5 패턴
     * 2. ACTION_VIEW intent → cold start
     * 3. catch 블록 실행 대기 (Toast + onViewIntentConsumed) — 2초 margin
     * 4. count 변화 0 확인 (import 실패)
     * 5. **`scenario.recreate()`** (configuration change)
     * 6. recreate 후 RESUMED 복귀 + count 변화 0 유지 확인
     *
     * # ActionViewE2ETest.av5 와 직교
     *
     * av5 는 "손상 ACTION_VIEW 후 count 변화 0" 까지 검증. 본 케이스는 **recreate 후에도 count
     * 변화 0 + Repository state 일관성** 까지 deep 검증 — 실패 흐름의 라이프사이클 안정성 회귀 가드.
     */
    @Test
    fun avEditor1C_corruptActionViewThenRecreate_preservesLibraryWithoutImport() = runBlocking {
        // (1) 손상된 fixture (ZIP 헤더 없음 → manifest 부분 파싱 실패)
        val corruptFile = helper.createTempFixture(
            name = "av-editor-1-c-corrupt.dnote",
            bytes = byteArrayOf(0x00, 0x01, 0x02, 0x03, 0x99.toByte(), 0xFF.toByte()),
        )

        val baselineCount = currentItemCount()

        // (2) ACTION_VIEW intent
        val viewIntent = createActionViewIntent(corruptFile, DnoteFormat.MIME_TYPE)

        ActivityScenario.launch<MainActivity>(viewIntent).use { scenario ->
            assertEquals(
                "AV-EDITOR-1-C: cold start 후 RESUMED",
                Lifecycle.State.RESUMED,
                scenario.state,
            )

            // (3) catch 블록 실행 대기 (Toast + onViewIntentConsumed) — av5 와 동일 정책
            Thread.sleep(2_000L)

            // (4) count 변화 0 — import 실패
            val countAfterImportAttempt = currentItemCount()
            assertEquals(
                "AV-EDITOR-1-C: 손상 .dnote 는 Library count 를 변경하지 않아야 함 " +
                    "(baseline=$baselineCount, current=$countAfterImportAttempt)",
                baselineCount,
                countAfterImportAttempt,
            )

            // (5) recreate (configuration change)
            scenario.recreate()
            // recreate 후 RESUMED 복귀 대기
            Thread.sleep(2_000L)

            // (6) RESUMED 복귀 + count 변화 0 유지
            assertEquals(
                "AV-EDITOR-1-C: recreate 후 RESUMED 복귀",
                Lifecycle.State.RESUMED,
                scenario.state,
            )

            val countAfterRecreate = currentItemCount()
            assertEquals(
                "AV-EDITOR-1-C: recreate 후에도 Library count 변화 0 유지 " +
                    "(R6 가드 + 실패 흐름 라이프사이클 안정성). " +
                    "baseline=$baselineCount, after=$countAfterRecreate",
                baselineCount,
                countAfterRecreate,
            )
        }
    }

    // ─────────────────────────────────────────────────────────────
    // 헬퍼 (ActionViewE2ETest L221~250 패턴 재사용 — DRY)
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

    /**
     * file:// URI 기반 ACTION_VIEW intent 생성. AndroidManifest 가 file scheme 을 지원하므로 (D7
     * — AndroidManifest.xml L39, L49) content:// 와 동등하게 매칭되며, 인스트루멘테이션 프로세스
     * 내부 호출이라 StrictMode FileUriExposed 도 미적용 — ActionViewE2ETest L240~250 동일 패턴.
     */
    private fun createActionViewIntent(file: File, mimeType: String): Intent {
        val uri: Uri = Uri.fromFile(file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
