package com.starpiece.docunote.data.serializer.dnote.integration

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.RectEMU
import java.util.Base64
import kotlin.random.Random
import kotlin.system.measureTimeMillis

/**
 * .dnote 통합/성능 테스트 공통 헬퍼 (object, DOCUNOTE-129 Stage 1).
 *
 * # 책임
 *
 * - 결정성 (seeded [Random]) 보장 — 동일 입력 → 동일 [Document] 그래프
 * - 큰 문서 / 손글씨 / 이미지 데이터 생성 단일화 (DRY/SSoT)
 * - 시간/메모리 측정 유틸 제공 (성능 테스트가 직접 사용)
 *
 * # 결정성 규칙
 *
 * - 모든 랜덤 데이터는 [Random] 인스턴스 사용 (seed 기본값 42)
 * - ID 는 deterministic 하게 생성 (`section-{i}`, `para-{i}-{j}`, `run-{i}-{j}-{k}` 등)
 *   — UUID 사용 금지 (라운드트립 결정성을 위해)
 * - 이미지 바이트는 PNG 매직 헤더 + seeded 랜덤 페이로드 (실제 디코딩 불필요, ZIP 처리만 검증)
 *
 * # 메모리 효율 주의
 *
 * 큰 문서 헬퍼는 단락별로 점진 추가하여 한 번에 모든 데이터를 메모리에 적재하지 않도록
 * 하지만, 테스트 자체에서 OOM 회피를 위해 호출자는 직렬화 후 즉시 해당 [Document]
 * 참조를 해제하는 것을 권장합니다.
 *
 * @see PerfThresholds
 */
internal object DnoteIntegrationFixtures {

    // ============================================================
    // Document 생성
    // ============================================================

    /**
     * 작은 [Document] 생성 (텍스트 1 단락).
     *
     * - 1 Section / 1 Paragraph / 1 Run
     * - 텍스트 길이 ~50 자
     * - 결정성 (deterministic IDs + seed 기반 텍스트)
     *
     * @param seed 텍스트 생성용 seed (기본값 42)
     * @return small [Document]
     */
    fun makeSmallDocument(seed: Long = 42L): Document {
        val random = Random(seed)
        val document = Document(id = "doc-small-$seed")
        val section = Section(id = "section-0")
        val paragraph = Paragraph(id = "para-0-0")
        paragraph.addElement(
            Run(
                id = "run-0-0-0",
                text = randomText(random, 50),
                format = TextFormat(
                    fontFamily = FontFamily.SANS_SERIF,
                    fontSize = 24,
                    bold = false
                )
            )
        )
        section.addParagraph(paragraph)
        document.addSection(section)
        return document
    }

    /**
     * 중간 크기 [Document] 생성.
     *
     * - 1 Section / [paragraphs] Paragraph
     * - 일부 Paragraph 에 [Stroke] (DrawingElement) 포함 (총 [strokes] 개)
     * - 결정성 (deterministic IDs + seed 기반 텍스트/포인트)
     *
     * 분배:
     * - 텍스트 단락: 모든 paragraph 에 1 Run 추가
     * - 스트로크: paragraphs 에 균등 분배 (DrawingElement 1 개에 strokes/paragraphs 개씩)
     *
     * @param paragraphs 단락 수
     * @param strokes 총 스트로크 수
     * @param seed seed
     * @return medium [Document]
     */
    fun makeMediumDocument(
        paragraphs: Int = 100,
        strokes: Int = 1000,
        seed: Long = 42L
    ): Document {
        val random = Random(seed)
        val document = Document(id = "doc-medium-$seed")
        val section = Section(id = "section-0")

        // 스트로크는 paragraphs 단락에 균등 분배 (마지막 단락은 잔여분)
        val strokesPerPara = if (paragraphs == 0) 0 else strokes / paragraphs
        val remainder = if (paragraphs == 0) 0 else strokes % paragraphs

        for (p in 0 until paragraphs) {
            val paragraph = Paragraph(
                id = "para-0-$p",
                format = ParagraphFormat(
                    alignment = TextAlignment.entries[p % TextAlignment.entries.size]
                )
            )
            paragraph.addElement(
                Run(
                    id = "run-0-$p-0",
                    text = randomText(random, 30),
                    format = TextFormat(bold = (p % 3 == 0))
                )
            )

            val strokesThisPara = strokesPerPara + (if (p < remainder) 1 else 0)
            if (strokesThisPara > 0) {
                val drawing = com.starpiece.docunote.domain.document.model.DrawingElement(
                    id = "drawing-0-$p"
                )
                for (s in 0 until strokesThisPara) {
                    drawing.addStroke(
                        makeStrokeWithPoints(
                            pointCount = 5,
                            seed = seed + p * 1000L + s,
                            id = "stroke-0-$p-$s"
                        )
                    )
                }
                paragraph.addElement(drawing)
            }

            section.addParagraph(paragraph)
        }

        document.addSection(section)
        return document
    }

    /**
     * 큰 [Document] 생성 (수용 기준 상한).
     *
     * - 1 Section / [paragraphs] Paragraph
     * - 일부 Paragraph 에 DrawingElement (총 [strokes] 스트로크)
     * - 일부 Paragraph 에 [ImageElement] ([images] 개, 각 [imageSizeKb] KB)
     *
     * 메모리 효율을 위해 점진 추가 방식 사용. 호출자는 직렬화 후 즉시 참조 해제 권장.
     *
     * @param paragraphs 단락 수 (수용 기준: 1000+)
     * @param strokes 스트로크 수 (수용 기준: 10,000+)
     * @param images 이미지 수 (수용 기준: 5+)
     * @param imageSizeKb 이미지 1 개당 크기 (KB)
     * @param seed seed
     * @return large [Document]
     */
    fun makeLargeDocument(
        paragraphs: Int = 1000,
        strokes: Int = 10_000,
        images: Int = 5,
        imageSizeKb: Int = 1024,
        seed: Long = 42L
    ): Document {
        val random = Random(seed)
        val document = Document(id = "doc-large-$seed")
        val section = Section(id = "section-0")

        val strokesPerPara = if (paragraphs == 0) 0 else strokes / paragraphs
        val strokeRemainder = if (paragraphs == 0) 0 else strokes % paragraphs

        // 이미지는 첫 [images] 단락 끝에 1 개씩 부착
        for (p in 0 until paragraphs) {
            val paragraph = Paragraph(
                id = "para-0-$p",
                format = ParagraphFormat(
                    alignment = TextAlignment.entries[p % TextAlignment.entries.size]
                )
            )

            // 텍스트 Run
            paragraph.addElement(
                Run(
                    id = "run-0-$p-0",
                    text = randomText(random, 50),
                    format = TextFormat(
                        fontFamily = FontFamily.entries[p % FontFamily.entries.size],
                        fontSize = 12 + (p % 20),
                        bold = (p % 3 == 0),
                        italic = (p % 5 == 0)
                    )
                )
            )

            // 스트로크 (DrawingElement)
            val strokesThisPara = strokesPerPara + (if (p < strokeRemainder) 1 else 0)
            if (strokesThisPara > 0) {
                val drawing = com.starpiece.docunote.domain.document.model.DrawingElement(
                    id = "drawing-0-$p"
                )
                for (s in 0 until strokesThisPara) {
                    drawing.addStroke(
                        makeStrokeWithPoints(
                            pointCount = 10,
                            seed = seed + p * 100_000L + s,
                            id = "stroke-0-$p-$s"
                        )
                    )
                }
                paragraph.addElement(drawing)
            }

            // 이미지 (첫 [images] 단락에만)
            if (p < images) {
                paragraph.addElement(
                    makeImageElement(
                        id = "image-0-$p",
                        sizeKb = imageSizeKb,
                        seed = seed + p
                    )
                )
            }

            section.addParagraph(paragraph)
        }

        document.addSection(section)
        return document
    }

    // ============================================================
    // 요소 생성
    // ============================================================

    /**
     * 결정적 [Stroke] 생성 ([pointCount] 개의 [StrokePoint]).
     *
     * - x/y: seed 기반 (0 ~ 1_000_000 EMU)
     * - pressure: 0.0 ~ 1.0 (seed 기반)
     * - timestamp: 결정적 (1000 + i * 10)
     *
     * @param pointCount 포인트 수
     * @param seed seed
     * @param id 결정적 ID (기본값: `stroke-{seed}`)
     * @return [Stroke]
     */
    fun makeStrokeWithPoints(
        pointCount: Int,
        seed: Long = 42L,
        id: String = "stroke-$seed"
    ): Stroke {
        val random = Random(seed)
        val points = mutableListOf<StrokePoint>()
        for (i in 0 until pointCount) {
            points.add(
                StrokePoint(
                    x = random.nextInt(0, 1_000_000),
                    y = random.nextInt(0, 1_000_000),
                    pressure = random.nextFloat(),
                    timestamp = 1000L + i * 10L
                )
            )
        }
        return Stroke(
            id = id,
            _points = points,
            penType = PenType.entries[(seed.toInt() and Int.MAX_VALUE) % PenType.entries.size],
            color = 0xFF000000.toInt() or (random.nextInt() and 0x00FFFFFF),
            baseWidth = 1.5f + random.nextFloat() * 2.0f,
            timestamp = 1000L + seed
        )
    }

    /**
     * 결정적 이미지 byte 생성 ([sizeKb] KB).
     *
     * 형식: PNG 매직 헤더 (`89 50 4E 47 0D 0A 1A 0A`) + seed 기반 랜덤 페이로드.
     * 실제 PNG 디코딩은 불가하나, ZIP 컨테이너의 STORED entry 처리만 검증하므로 충분.
     *
     * @param sizeKb 크기 (KB)
     * @param seed seed
     * @return 이미지 byte
     */
    fun makeImageBytes(sizeKb: Int = 100, seed: Long = 42L): ByteArray {
        val totalSize = sizeKb * 1024
        val bytes = ByteArray(totalSize)

        // PNG 매직 헤더 (8 bytes)
        val pngHeader = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
        )
        System.arraycopy(pngHeader, 0, bytes, 0, minOf(pngHeader.size, totalSize))

        // 페이로드 (seed 기반)
        if (totalSize > pngHeader.size) {
            val random = Random(seed)
            for (i in pngHeader.size until totalSize) {
                bytes[i] = random.nextInt(256).toByte()
            }
        }
        return bytes
    }

    /**
     * 결정적 이미지 Base64 문자열 생성.
     *
     * [DnoteDocumentSerializer][com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer]
     * 의 [ImageElement.imageData] 입력 형식과 일치.
     */
    fun makeImageBase64(sizeKb: Int = 100, seed: Long = 42L): String =
        Base64.getEncoder().encodeToString(makeImageBytes(sizeKb, seed))

    /**
     * 결정적 [ImageElement] 생성.
     *
     * @param id 결정적 ID
     * @param sizeKb 이미지 크기 (KB)
     * @param mimeType MIME (기본 PNG)
     * @param seed seed
     */
    fun makeImageElement(
        id: String? = null,
        sizeKb: Int = 100,
        mimeType: String = "image/png",
        seed: Long = 42L
    ): ImageElement = ImageElement(
        id = id ?: "image-$seed",
        imageData = makeImageBase64(sizeKb, seed),
        mimeType = mimeType,
        originalWidth = 1024,
        originalHeight = 768,
        bounds = RectEMU(0, 0, 1_000_000, 750_000)
    )

    // ============================================================
    // 측정 유틸
    // ============================================================

    /**
     * Median-of-N + warmup 패턴으로 시간을 측정합니다 (Planning §4.3).
     *
     * - [warmup] 회 무측정 실행 (JIT 워밍, 캐시 워밍)
     * - [repeats] 회 측정 후 정렬, 중앙값 반환
     *
     * 결정성: [block] 자체의 결정성에 의존. 시간 측정은 환경 의존.
     *
     * @param repeats 측정 반복 (기본 5)
     * @param warmup 워밍 반복 (기본 3)
     * @param block 측정 대상
     * @return 중앙값 (ms)
     */
    inline fun measureTimeMillisMedian(
        repeats: Int = 5,
        warmup: Int = 3,
        block: () -> Unit
    ): Long {
        repeat(warmup) { block() }
        val durations = LongArray(repeats)
        for (i in 0 until repeats) {
            durations[i] = measureTimeMillis { block() }
        }
        durations.sort()
        return durations[durations.size / 2]
    }

    /**
     * 현재 JVM heap 사용량 (bytes).
     *
     * `Runtime.totalMemory() - Runtime.freeMemory()`. 정확한 측정은 아니나
     * 회귀 추세 추적 baseline 으로 사용 (Planning §4.3).
     */
    fun heapUsedBytes(): Long {
        val rt = Runtime.getRuntime()
        return rt.totalMemory() - rt.freeMemory()
    }

    /**
     * GC 강제 (best-effort).
     *
     * `System.gc()` + 짧은 sleep 후 재호출. JVM 이 무시할 수도 있음에 주의.
     * 메모리 측정 baseline 정렬 용도로만 사용.
     */
    fun forceGc() {
        System.gc()
        Thread.sleep(50)
        System.gc()
    }

    // ============================================================
    // Private 유틸
    // ============================================================

    /** 결정적 영문 텍스트 ([length] 자, 공백/문자/숫자 혼합). */
    private fun randomText(random: Random, length: Int): String {
        val charset = ('a'..'z').toList() + ('A'..'Z').toList() + ('0'..'9').toList() +
            listOf(' ', ' ', ' ') // 공백 가중치
        val sb = StringBuilder(length)
        for (i in 0 until length) {
            sb.append(charset[random.nextInt(charset.size)])
        }
        return sb.toString()
    }
}
