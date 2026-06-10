package com.starpiece.docunote.data.repository

import androidx.test.core.app.ApplicationProvider
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 자동 저장 본문 영속화 경로의 직렬화/flush 시간 측정 벤치.
 *
 * 1000 단락 합성 Document 의 [LocalDocumentRepository.saveDocument] (실 [DnoteDocumentSerializer]
 * + 실 [LocalFileManager] atomic write) 직렬화 시간과, `onDispose` flush 가 사용하는
 * `runBlocking(NonCancellable)` 호출 스레드 점유 시간을 측정한다.
 *
 * - 직렬화 예산: <1.5초 (1000 단락 저장 시간 요구).
 * - flush 점유 예산: ANR 임계(메인 스레드 5초) 대비 여유.
 *
 * 측정 산출물은 stdout 으로 출력하며, 예산 위반 시 어서션으로 fail-loud 하여
 * 측정값이 의도 예산을 벗어났음을 즉시 드러낸다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class SaveDocumentSerializationBenchmark {

    private val serializationBudgetMs = 1_500L
    private val flushBudgetMs = 5_000L

    @Before
    fun setUp() {
        // 실 Application onCreate 가 startKoin 을 호출하므로, 동일 JVM fork 안
        // 선행 테스트가 남긴 Koin 상태와 충돌(KoinAppAlreadyStarted)을 방어한다.
        stopKoin()
    }

    /**
     * 1000 단락 합성 Document — 단일 PermanentPage + ephemeral 부재(최소 valid 구조).
     * 각 단락은 RunId 1 + 비자명 텍스트(실제 편집분 근사)로 구성한다.
     */
    private fun build1000ParagraphDocument(): Document {
        val sampleText =
            "The quick brown fox jumps over the lazy dog. 다람쥐 헌 쳇바퀴에 타고파. 0123456789"
        val paragraphs = (0 until 1000).map { i ->
            Paragraph(
                id = ParagraphId("para-$i"),
                format = ParagraphFormat(),
                runs = listOf(
                    Run(
                        id = RunId("run-$i"),
                        text = "$i: $sampleText",
                        format = TextFormat()
                    )
                )
            )
        }
        val page = PermanentPage(
            id = PageId("perm-bench-1"),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = paragraphs),
            ephemeralPageIds = emptyList()
        )
        return Document(
            id = DocumentId("doc-bench"),
            pages = listOf(page),
            metadata = null
        )
    }

    private fun newRepository(): Pair<LocalDocumentRepository, File> {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val fileManager = LocalFileManager(context)
        val repo = LocalDocumentRepository(fileManager, DnoteDocumentSerializer())
        val target = File(context.filesDir, "library/bench-${System.nanoTime()}.dnote")
        target.parentFile?.mkdirs()
        return repo to target
    }

    /**
     * Step 4-1 — 1000 단락 직렬화(+atomic write) 시간 측정.
     */
    @Test
    fun `Step 4-1 - 1000 단락 saveDocument 직렬화 시간 측정`() {
        val (repo, target) = newRepository()
        val document = build1000ParagraphDocument()

        // 워밍업 1회 (JIT / 클래스 로딩 / 폰트 초기화 제외)
        runBlocking { repo.saveDocument(document, target.absolutePath) }

        val runs = 5
        val durationsMs = (0 until runs).map {
            val start = System.nanoTime()
            runBlocking { repo.saveDocument(document, target.absolutePath) }
            (System.nanoTime() - start) / 1_000_000.0
        }
        val median = durationsMs.sorted()[runs / 2]
        val max = durationsMs.max()

        println("[BENCH][Step4-1] saveDocument 1000 paragraphs: median=${"%.1f".format(median)}ms max=${"%.1f".format(max)}ms budget=${serializationBudgetMs}ms samples=$durationsMs")

        assert(median < serializationBudgetMs) {
            "직렬화 median ${median}ms 가 예산 ${serializationBudgetMs}ms 초과"
        }
    }

    /**
     * Step 4-2 — onDispose flush 형태(`runBlocking(NonCancellable) { saveDocument }`)의
     * 호출 스레드 점유 시간 측정. saveDocument 내부는 Dispatchers.IO 로 직렬화하나,
     * runBlocking 은 호출 스레드를 블로킹하므로 그 점유 시간이 ANR 임계 대비 여유인지 확인한다.
     */
    @Test
    fun `Step 4-2 - onDispose runBlocking NonCancellable 점유 시간 측정`() {
        val (repo, target) = newRepository()
        val document = build1000ParagraphDocument()

        // 워밍업
        runBlocking(NonCancellable) { repo.saveDocument(document, target.absolutePath) }

        val runs = 5
        val occupancyMs = (0 until runs).map {
            val start = System.nanoTime()
            // AutoSaveEffect.onDispose 의 flush 형태와 동일한 호출 패턴
            runBlocking(NonCancellable) { repo.saveDocument(document, target.absolutePath) }
            (System.nanoTime() - start) / 1_000_000.0
        }
        val median = occupancyMs.sorted()[runs / 2]
        val max = occupancyMs.max()

        println("[BENCH][Step4-2] onDispose runBlocking(NonCancellable) main-thread occupancy: median=${"%.1f".format(median)}ms max=${"%.1f".format(max)}ms ANR-threshold=${flushBudgetMs}ms samples=$occupancyMs")

        assert(max < flushBudgetMs) {
            "flush 점유 max ${max}ms 가 ANR 임계 ${flushBudgetMs}ms 초과"
        }
    }
}
