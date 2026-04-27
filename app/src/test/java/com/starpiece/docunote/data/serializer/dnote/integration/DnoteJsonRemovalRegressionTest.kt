package com.starpiece.docunote.data.serializer.dnote.integration

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.repository.LocalDocumentRepository
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.di.dataModule
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.android.ext.koin.androidContext
import org.koin.test.KoinTest
import org.koin.test.inject
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * .dnote 회귀 테스트 — JsonDocumentSerializer 삭제 검증 (DOCUNOTE-129 Stage 2, J-1~J-3).
 *
 * Planning Worklog §3.2 (6) 의 3 개 시나리오를 검증합니다:
 *
 * | ID | 시나리오 |
 * |---|---|
 * | J-1 | DI 부팅 시 [DocumentSerializer] 가 [DnoteDocumentSerializer] 인스턴스로 주입됨 |
 * | J-2 | Cold Start 시뮬레이션 — 신규 [DocumentRepository] 로 .dnote 저장/로드 라운드트립 |
 * | J-3 | `JsonDocumentSerializer` 클래스 부재 검증 (Reflection — 회귀 가드) |
 *
 * # 배경 (DOCUNOTE-126)
 *
 * `JsonDocumentSerializer` (legacy JSON-only) 는 DOCUNOTE-126 에서 삭제되어
 * `DnoteDocumentSerializer` (ZIP 컨테이너) 로 완전 교체되었습니다.
 * 본 테스트는 다음 회귀를 차단합니다:
 *
 * - DI 가 잘못 설정되어 다시 JSON-only serializer 가 주입되는 경우
 * - 코드베이스 어딘가에 `JsonDocumentSerializer` 가 부활하는 경우
 * - 첫 실행 (Cold Start) 시 default 직렬화기가 .dnote 가 아닌 경우
 *
 * @see DnoteDocumentSerializer
 * @see com.starpiece.docunote.di.dataModule
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class DnoteJsonRemovalRegressionTest : BaseTest(), KoinTest {

    private lateinit var realContext: Context

    @Before
    fun setup() {
        // DocunoteApplication.onCreate 가 startKoin 호출 → 본 테스트는 명시적 startKoin
        try {
            stopKoin()
        } catch (e: Exception) {
            // ignore
        }

        realContext = ApplicationProvider.getApplicationContext()

        // Production dataModule 만 startKoin (DocumentSerializer 바인딩 검증이 책임)
        startKoin {
            androidContext(realContext)
            modules(dataModule)
        }
    }

    @After
    fun teardown() {
        try {
            stopKoin()
        } catch (e: Exception) {
            // ignore
        }
    }

    // ============================================================
    // J-1: DI 부팅 검증
    // ============================================================

    /**
     * J-1: `dataModule` 부팅 후 `DocumentSerializer` 타입으로 inject 했을 때
     * 구체 타입이 [DnoteDocumentSerializer] 임을 검증합니다.
     */
    @Test
    fun j1_diBootInjectsDnoteDocumentSerializer() {
        val serializer: DocumentSerializer by inject()

        // Then
        assertThat(serializer).isInstanceOf(DnoteDocumentSerializer::class.java)
    }

    /**
     * J-1 보강: `DocumentRepository` 로 inject 했을 때 [LocalDocumentRepository] 가
     * [DnoteDocumentSerializer] 를 주입받아 구성되었음을 라운드트립으로 검증합니다.
     */
    @Test
    fun j1b_repositoryUsesDnoteSerializer() = runTest {
        val repository: DocumentRepository by inject()
        val fileManager: FileManager by inject()
        // 서식 검증을 위해 .dnote 확장자 path 사용
        val workDir = File(realContext.cacheDir, "j1b-${System.nanoTime()}").apply { mkdirs() }
        try {
            val path = File(workDir, "j1b.dnote").absolutePath
            val original = DnoteIntegrationFixtures.makeSmallDocument(seed = 9001L)

            repository.saveDocument(original, path)

            // .dnote (ZIP) 매직 바이트 검증 (PK\x03\x04)
            val savedBytes = File(path).readBytes()
            assertThat(savedBytes).isNotEmpty()
            assertThat(savedBytes[0]).isEqualTo(0x50.toByte())
            assertThat(savedBytes[1]).isEqualTo(0x4B.toByte())

            // 로드 시도 (라운드트립)
            val loaded = repository.loadDocument(path)
            assertThat(loaded.id).isEqualTo(original.id)

            // FileManager 도 실제 LocalFileManager 인스턴스인지 확인
            assertThat(fileManager).isInstanceOf(LocalFileManager::class.java)
        } finally {
            workDir.deleteRecursively()
        }
    }

    // ============================================================
    // J-2: Cold Start 시뮬레이션
    // ============================================================

    /**
     * J-2: 앱 첫 실행 (Cold Start) 시뮬레이션.
     *
     * - `stopKoin()` → 새 process 진입 효과
     * - `startKoin{ dataModule }` 재실행
     * - `DocumentSerializer` inject 후 즉시 .dnote 파일 저장/로드 라운드트립
     */
    @Test
    fun j2_coldStartFirstSaveAndLoadFlow() = runTest {
        // Given: stopKoin 후 재시작 (Cold Start 효과)
        stopKoin()
        startKoin {
            androidContext(realContext)
            modules(dataModule)
        }

        val koin = GlobalContext.get()
        val serializer = koin.get<DocumentSerializer>()
        val repository = koin.get<DocumentRepository>()

        // 첫 직렬화기 인스턴스 = DnoteDocumentSerializer
        assertThat(serializer).isInstanceOf(DnoteDocumentSerializer::class.java)

        // 라운드트립
        val workDir = File(realContext.cacheDir, "j2-${System.nanoTime()}").apply { mkdirs() }
        try {
            val path = File(workDir, "j2-cold.dnote").absolutePath
            val original = DnoteIntegrationFixtures.makeSmallDocument(seed = 9002L)

            repository.saveDocument(original, path)
            val loaded = repository.loadDocument(path)

            assertThat(loaded.id).isEqualTo(original.id)
            assertThat(loaded.sections).hasSize(original.sections.size)
        } finally {
            workDir.deleteRecursively()
        }
    }

    // ============================================================
    // J-3: JsonDocumentSerializer 클래스 부재 검증
    // ============================================================

    /**
     * J-3: 코드베이스에 `JsonDocumentSerializer` 클래스가 존재하지 않음을 Reflection 으로 검증.
     *
     * DOCUNOTE-126 에서 삭제된 클래스입니다. 회귀로 부활할 경우 본 테스트가 실패합니다.
     *
     * 검증 대상 후보 패키지:
     * - `com.starpiece.docunote.data.serializer.JsonDocumentSerializer`
     * - `com.starpiece.docunote.data.serializer.json.JsonDocumentSerializer`
     */
    @Test
    fun j3_jsonDocumentSerializerClassDoesNotExist() {
        val candidates = listOf(
            "com.starpiece.docunote.data.serializer.JsonDocumentSerializer",
            "com.starpiece.docunote.data.serializer.json.JsonDocumentSerializer"
        )

        for (fqcn in candidates) {
            val classFound = try {
                Class.forName(fqcn)
                true
            } catch (e: ClassNotFoundException) {
                false
            }
            assertThat(classFound).isFalse()
            // 실패 시 메시지 가시성 보강 (Truth 1.1.x 에서 named() 제거됨 → 별도 assertion 으로 명시)
            check(!classFound) {
                "Legacy class $fqcn must NOT exist (DOCUNOTE-126 회귀 가드)"
            }
        }
    }
}
