package com.starpiece.docunote.testing

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.koin.core.context.GlobalContext
import java.io.File

/**
 * Tier 3 (Instrumented) 진입점 helper — Koin GlobalContext 통합 +
 * Library 디렉터리 cleanup + fixture 설치 (DOCUNOTE-141 Stage 2, Planning §3.3.2 / §3.3.3).
 *
 * # 책임
 *
 * - Koin `GlobalContext.get()` 를 통해 실제 등록된 [LibraryRepository] / [DocumentRepository]
 *   인스턴스를 노출한다 (D5 — Tier 3 통합 패턴, mock/spy 금지).
 * - 테스트 메서드 단위로 `filesDir/library` 정리 (D7 — 테스트 메서드 단위 cleanup).
 * - .dnote fixture byte 배열을 SAF transient URI 가 아닌 파일 경로 기반으로 라이브러리에 설치한다.
 *
 * # 기존 패턴 인용
 *
 * 본 helper 는 [com.starpiece.docunote.presentation.view.ActionViewE2ETest] (Lines 59~78,
 * 219~238 인용) 의 `setup() / tearDown() / createTempFixture()` 패턴을 단일 helper 로 추출한다.
 * Stage 7~9 (LIB-INT-LIFECYCLE-1, LIB-E2E-NEWDOC-1, AV-EDITOR-1) 에서 재사용한다.
 *
 * # 사용 패턴 (Stage 7 LIB-INT-LIFECYCLE-1)
 *
 * ```kotlin
 * @RunWith(AndroidJUnit4::class)
 * @LargeTest
 * class LibraryLifecycleE2ETest {
 *     private val helper = MainActivityTestHelper()
 *
 *     @Before
 *     fun setup() {
 *         helper.clearLibraryDir()
 *     }
 *
 *     @Test
 *     fun lifecycle_test() = runBlocking {
 *         val itemId = helper.installFixtureToLibrary(
 *             fixture = DnoteFixtureFactory.createMinimalDnote(),
 *             displayName = "Test Doc",
 *         )
 *         // ActivityScenario.launch ... assertEquals helper.getLibraryRepository().observeAll()...
 *     }
 *
 *     @After
 *     fun tearDown() {
 *         helper.cleanupTempFiles()
 *     }
 * }
 * ```
 *
 * # Tier 3 빌드 차단 사항
 *
 * 본 파일은 androidTest source set 에 위치하므로 `assembleDebugAndroidTest` 컴파일 대상이다.
 * 현재 (Stage 1 baseline 측정 시점) 8 개 사전 무관 파일의 컴파일 에러로 androidTest 가 빌드되지
 * 않으므로 (DOCUNOTE-141 Stage 1 §4.3 명단), 본 helper 의 컴파일 검증은 Stage 7 진입 직전에 수행
 * (사전 무관 파일 `.disabled` 격리 — 사용자 결정 옵션 A 적용 후).
 *
 * Stage 2 자체는 Tier 1/2 범위만 컴파일 검증하며, 본 androidTest helper 는 시그니처/내용만 작성하여
 * Stage 7 의 직접적 재사용을 가능하게 한다.
 */
class MainActivityTestHelper(
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext,
) {

    /**
     * 본 helper 가 임시 파일로 발급한 [File] 추적 — [cleanupTempFiles] 가 일괄 삭제.
     */
    private val tempFiles: MutableList<File> = mutableListOf()

    /**
     * 본 helper 가 라이브러리에 설치한 itemId 추적 — [cleanupInstalledItems] 가 일괄 삭제.
     */
    private val installedItemIds: MutableList<String> = mutableListOf()

    // ─────────── Koin 통합 ───────────

    /**
     * 실제 Koin 등록된 [LibraryRepository] 인스턴스를 반환한다.
     *
     * Tier 3 Test Double 정책 (D5 — B GlobalContext 패턴): mock/spy 금지, 실 인스턴스 사용.
     *
     * @throws IllegalStateException Koin context 미시작 시
     */
    fun getLibraryRepository(): LibraryRepository = GlobalContext.get().get()

    /**
     * 실제 Koin 등록된 [DocumentRepository] 인스턴스를 반환한다.
     */
    fun getDocumentRepository(): DocumentRepository = GlobalContext.get().get()

    // ─────────── Library 디렉터리 cleanup ───────────

    /**
     * 앱의 Library baseDir (`filesDir/library`) 와 인덱스 파일을 모두 삭제하여 빈 상태로 만든다.
     *
     * 호출 후 다음 [LibraryRepository] 접근 시 자가 복구 (.dnote scan-based) 가 빈 결과를 emit 한다.
     *
     * # 주의
     *
     * 본 메서드는 production 의 baseDir 자체를 삭제하므로 테스트 종료 후 후속 테스트가 영향 받지
     * 않도록 호출자가 적절히 재초기화 (createDocument 등) 해야 한다.
     */
    fun clearLibraryDir() {
        val libraryDir = File(context.filesDir, "library")
        if (libraryDir.exists()) {
            libraryDir.deleteRecursively()
        }
        // 인덱스 파일도 함께 정리 (LibraryIndexStore 정책 — index 자체는 baseDir 외부에 위치할 수도)
        val indexFile = File(context.filesDir, "library_index.json")
        if (indexFile.exists()) {
            indexFile.delete()
        }
    }

    // ─────────── Fixture 설치 ───────────

    /**
     * .dnote byte 배열을 SAF transient URI 흐름을 거치지 않고 [LibraryRepository] 에 직접 설치한다.
     *
     * 알고리즘:
     * 1. cacheDir 의 임시 파일에 [fixture] 기록
     * 2. tempFile.inputStream() → [LibraryRepository.importFromStream] 호출
     *    (DOCUNOTE-149 Stage 5 D1 stream 화 — DOCUNOTE-137 D6 흐름과 동등)
     * 3. 발급된 itemId 추적 + 반환
     *
     * # 사용 시점
     *
     * Stage 7 (LIB-INT-LIFECYCLE-1) — recreate 라이프사이클 검증을 위한 다중 fixture 사전 설치.
     * Stage 9 (AV-EDITOR-1) — ACTION_VIEW intent 의 fixture 출처 통일.
     *
     * @param fixture .dnote ZIP byte 배열 (예: [DnoteFixtureFactory.createMinimalDnote] 결과)
     * @param displayName Library 표시 이름
     * @return 발급된 [LibraryItem.id]
     */
    fun installFixtureToLibrary(
        fixture: ByteArray,
        displayName: String = "Test Document",
    ): String = runBlocking {
        val cacheRoot = File(context.cacheDir, "test-fixtures").apply { mkdirs() }
        val tempFile = File(cacheRoot, "fixture-${System.nanoTime()}.dnote")
        tempFile.writeBytes(fixture)
        tempFiles.add(tempFile)

        // DOCUNOTE-149 Stage 5 (D1): importFromStream 으로 stream 화 — Domain Layer 순수성 회복.
        // displayName = null → manifest.displayName 폴백 → 아래에서 명시적 rename 으로 동기화.
        val item = tempFile.inputStream().use { stream ->
            getLibraryRepository().importFromStream(stream, displayName = null)
        }
        installedItemIds.add(item.id)
        // displayName 동기화 — importFromStream 은 manifest.displayName 을 사용하지만,
        // fixture 의 displayName 과 호출자 의도가 다를 수 있어 명시적 rename 보강.
        if (item.displayName != displayName) {
            getLibraryRepository().rename(item.id, displayName)
        }
        item.id
    }

    /**
     * 외부에서 발급된 [LibraryItem.id] 를 본 helper 의 cleanup 추적 대상에 등록한다.
     *
     * 본 helper 의 [installFixtureToLibrary] 가 아닌 다른 경로 (예:
     * [LibraryRepository.createDocument] 직접 호출, [LibraryRepository.importFromStream] 직접 호출)
     * 로 라이브러리에 항목을 추가한 테스트가 [cleanupAll] / [cleanupInstalledItems] 의 일괄 cleanup
     * 혜택을 받기 위한 진입점이다.
     *
     * # 사용 패턴 (Stage 7 LIB-INT-LIFECYCLE-1)
     *
     * ```kotlin
     * val itemA = repository.createDocument(displayName = "Doc A")
     * helper.trackInstalledItemId(itemA.id)   // tearDown 의 cleanupAll 가 itemA 도 정리
     * ```
     *
     * idempotent — 이미 추적 중인 id 를 다시 등록해도 무시된다.
     *
     * @param itemId 추적할 [LibraryItem.id]
     */
    fun trackInstalledItemId(itemId: String) {
        if (itemId !in installedItemIds) {
            installedItemIds.add(itemId)
        }
    }

    /**
     * cacheDir 에 임시 파일을 발급하고 추적한다 (ACTION_VIEW intent 첨부용 등).
     *
     * @param name 파일명 (cacheDir 의 `test-fixtures/` 하위)
     * @param bytes 파일 내용 (선택)
     * @return 생성된 임시 파일
     */
    fun createTempFixture(name: String, bytes: ByteArray? = null): File {
        val cacheRoot = File(context.cacheDir, "test-fixtures").apply { mkdirs() }
        val file = File(cacheRoot, name)
        if (file.exists()) file.delete()
        if (bytes != null) {
            file.writeBytes(bytes)
        }
        tempFiles.add(file)
        return file
    }

    // ─────────── 상태 조회 ───────────

    /**
     * 현재 라이브러리 항목 개수를 반환한다 (suspend bridge — runBlocking).
     *
     * ActionViewE2ETest.currentItemCount() (Line 221) 와 동일.
     */
    fun currentItemCount(): Int = runBlocking {
        getLibraryRepository().observeAll().first().size
    }

    /**
     * 라이브러리에 [expected] 개의 항목이 모일 때까지 폴링한다 (timeoutMs 까지).
     *
     * ActionViewE2ETest.waitForItemCount() (Lines 223~230) 와 동일.
     *
     * @return [expected] 도달 시 true, 시간 초과 시 false
     */
    fun waitForItemCount(expected: Int, timeoutMs: Long): Boolean = runBlocking {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (currentItemCount() >= expected) return@runBlocking true
            kotlinx.coroutines.delay(100L)
        }
        false
    }

    // ─────────── tearDown ───────────

    /**
     * 본 helper 가 발급한 임시 파일을 모두 삭제한다.
     *
     * 호출 후 [tempFiles] 는 비워진다 (idempotent).
     */
    fun cleanupTempFiles() {
        tempFiles.forEach { runCatching { it.delete() } }
        tempFiles.clear()
    }

    /**
     * 본 helper 가 라이브러리에 설치한 모든 항목을 삭제한다 (suspend bridge — runBlocking).
     *
     * 호출 후 [installedItemIds] 는 비워진다 (idempotent).
     */
    fun cleanupInstalledItems() = runBlocking {
        val repo = getLibraryRepository()
        installedItemIds.forEach { runCatching { repo.delete(it) } }
        installedItemIds.clear()
    }

    /**
     * 모든 임시 파일 + 설치된 항목을 일괄 정리한다.
     *
     * `@After` 블록에서 단일 호출 권장.
     */
    fun cleanupAll() {
        cleanupInstalledItems()
        cleanupTempFiles()
    }
}
