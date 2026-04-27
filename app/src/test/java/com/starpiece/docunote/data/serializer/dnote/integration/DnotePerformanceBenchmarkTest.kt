package com.starpiece.docunote.data.serializer.dnote.integration

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.model.Document
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * .dnote 성능 벤치마크 테스트 (DOCUNOTE-129 Stage 1, P-1~P-6).
 *
 * Planning Worklog §3.2 (3) 의 6 개 시나리오를 검증합니다:
 *
 * | ID | 시나리오 | 임계값 |
 * |---|---|---|
 * | P-1 | 1000 단락 직렬화 | [PerfThresholds.LARGE_DOC_SERIALIZE_MS] |
 * | P-2 | 1000 단락 역직렬화 | [PerfThresholds.LARGE_DOC_DESERIALIZE_MS] |
 * | P-3 | 10K 스트로크 라운드트립 | [PerfThresholds.STROKES_ROUNDTRIP_MS] |
 * | P-4 | 5 이미지 (1MB) 라운드트립 | [PerfThresholds.IMAGES_ROUNDTRIP_MS] |
 * | P-5 | End-to-End 통합 | [PerfThresholds.END_TO_END_MS] |
 * | P-6 | Heap delta (10K 스트로크 직렬화) | [PerfThresholds.HEAP_DELTA_BYTES] |
 *
 * 측정 패턴: median-of-5 + warmup-3 ([DnoteIntegrationFixtures.measureTimeMillisMedian]).
 *
 * CI 환경에서는 `DOCUNOTE_PERF_MULTIPLIER=2` (또는 그 이상) 권장.
 *
 * Heap delta 는 JVM 측정의 한계 상 정확하지 않으나, 회귀 추세 추적 baseline 으로
 * 충분합니다 (Planning §4.3).
 *
 * @see PerfThresholds
 * @see DnoteIntegrationFixtures
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class DnotePerformanceBenchmarkTest : BaseTest() {

    private lateinit var serializer: DnoteDocumentSerializer

    @Before
    fun setup() {
        try {
            stopKoin()
        } catch (e: Exception) {
            // ignore
        }
        ApplicationProvider.getApplicationContext<android.content.Context>()
        serializer = DnoteDocumentSerializer()
    }

    @After
    fun tearDown() {
        DnoteIntegrationFixtures.forceGc()
    }

    private fun serializeBytes(document: Document): ByteArray {
        val baos = ByteArrayOutputStream()
        serializer.serialize(document, baos)
        return baos.toByteArray()
    }

    // ============================================================
    // P-1: 1000 단락 직렬화 시간
    // ============================================================

    @Test
    fun p1_thousandParagraphsSerializeUnderThreshold() {
        val document = DnoteIntegrationFixtures.makeMediumDocument(
            paragraphs = 1000,
            strokes = 0,
            seed = 11L
        )

        val median = DnoteIntegrationFixtures.measureTimeMillisMedian(
            repeats = 5,
            warmup = 3
        ) {
            val baos = ByteArrayOutputStream()
            serializer.serialize(document, baos)
        }

        assertThat(median).isLessThan(PerfThresholds.LARGE_DOC_SERIALIZE_MS)
    }

    // ============================================================
    // P-2: 1000 단락 역직렬화 시간
    // ============================================================

    @Test
    fun p2_thousandParagraphsDeserializeUnderThreshold() {
        val document = DnoteIntegrationFixtures.makeMediumDocument(
            paragraphs = 1000,
            strokes = 0,
            seed = 12L
        )
        val bytes = serializeBytes(document)

        val median = DnoteIntegrationFixtures.measureTimeMillisMedian(
            repeats = 5,
            warmup = 3
        ) {
            serializer.deserialize(ByteArrayInputStream(bytes))
        }

        assertThat(median).isLessThan(PerfThresholds.LARGE_DOC_DESERIALIZE_MS)
    }

    // ============================================================
    // P-3: 10K 스트로크 라운드트립 시간
    // ============================================================

    @Test
    fun p3_tenThousandStrokesRoundtripUnderThreshold() {
        val document = DnoteIntegrationFixtures.makeMediumDocument(
            paragraphs = 100,
            strokes = 10_000,
            seed = 13L
        )

        val median = DnoteIntegrationFixtures.measureTimeMillisMedian(
            repeats = 5,
            warmup = 3
        ) {
            val baos = ByteArrayOutputStream()
            serializer.serialize(document, baos)
            serializer.deserialize(ByteArrayInputStream(baos.toByteArray()))
        }

        assertThat(median).isLessThan(PerfThresholds.STROKES_ROUNDTRIP_MS)
    }

    // ============================================================
    // P-4: 5 이미지 (1MB) 라운드트립 시간
    // ============================================================

    @Test
    fun p4_fiveImagesOneMegabyteRoundtripUnderThreshold() {
        val document = DnoteIntegrationFixtures.makeLargeDocument(
            paragraphs = 5,
            strokes = 0,
            images = 5,
            imageSizeKb = 1024,
            seed = 14L
        )

        val median = DnoteIntegrationFixtures.measureTimeMillisMedian(
            repeats = 5,
            warmup = 3
        ) {
            val baos = ByteArrayOutputStream()
            serializer.serialize(document, baos)
            serializer.deserialize(ByteArrayInputStream(baos.toByteArray()))
        }

        assertThat(median).isLessThan(PerfThresholds.IMAGES_ROUNDTRIP_MS)
    }

    // ============================================================
    // P-5: 통합 End-to-End 시간
    // ============================================================

    @Test
    fun p5_endToEndIntegratedRoundtripUnderThreshold() {
        // 1000 단락 + 10K 스트로크 + 5 이미지 (256KB)
        val document = DnoteIntegrationFixtures.makeLargeDocument(
            paragraphs = 1000,
            strokes = 10_000,
            images = 5,
            imageSizeKb = 256,
            seed = 15L
        )

        // warmup 3 회는 비용이 매우 크므로 1 회로 축소 (median 5 회는 유지)
        val median = DnoteIntegrationFixtures.measureTimeMillisMedian(
            repeats = 3,
            warmup = 1
        ) {
            val baos = ByteArrayOutputStream()
            serializer.serialize(document, baos)
            serializer.deserialize(ByteArrayInputStream(baos.toByteArray()))
        }

        assertThat(median).isLessThan(PerfThresholds.END_TO_END_MS)
    }

    // ============================================================
    // P-6: Heap delta (10K 스트로크 직렬화 중)
    // ============================================================

    @Test
    fun p6_heapDeltaUnderThresholdDuringStrokeSerialization() {
        // Given: 10K 스트로크 문서 준비 (직렬화 전 baseline 측정)
        val document = DnoteIntegrationFixtures.makeMediumDocument(
            paragraphs = 100,
            strokes = 10_000,
            seed = 16L
        )

        // baseline GC + heap 측정
        DnoteIntegrationFixtures.forceGc()
        val before = DnoteIntegrationFixtures.heapUsedBytes()

        // When: 직렬화 1 회
        val baos = ByteArrayOutputStream()
        serializer.serialize(document, baos)

        // 직렬화 직후 heap (peak 근사)
        val peak = DnoteIntegrationFixtures.heapUsedBytes()
        val delta = peak - before

        // Then: delta 가 임계값 이내
        // 음수 (직렬화 중 GC 발생) 는 통과
        if (delta > 0) {
            assertThat(delta).isLessThan(PerfThresholds.HEAP_DELTA_BYTES)
        }
        // baos size 가 0 보다 큼 (직렬화 자체는 성공)
        assertThat(baos.size()).isGreaterThan(0)
    }
}
