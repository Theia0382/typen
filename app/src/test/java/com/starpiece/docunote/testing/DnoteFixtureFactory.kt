package com.starpiece.docunote.testing

import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.DocumentMetadata
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * .dnote ZIP 컨테이너 fixture 생성 헬퍼 (DOCUNOTE-141 Stage 2 / DOCUNOTE-150 Stage 9 v2 갱신).
 *
 * # 책임
 *
 * - 테스트 케이스가 필요로 하는 valid / corrupt .dnote 파일(또는 byte 배열)을 단일 호출로 생성한다.
 * - DnoteFormatVersion 1.1 스펙(`manifest.json` + `document.json` + `mimetype` + 선택적 `media/`)을
 *   준수하기 위해, 실제 production [DnoteDocumentSerializer] 를 재사용한다 (DRY/SSoT — Stage 2 자체에서
 *   ZIP 직렬화 경로를 새로 만들지 않는다).
 * - 직렬화 결과의 바이트는 호출자가 자유롭게 (a) tempDir 의 파일에 쓰거나, (b) [java.net.URI] 로 노출하거나,
 *   (c) `Uri.fromFile()` 로 ACTION_VIEW intent 에 첨부하는 등 사용처에 맞춰 재사용한다.
 *
 * # DOCUNOTE-150 Stage 9 v2 갱신
 *
 * 본 helper 의 모델 구성 DSL 은 v2 [Document] / [PermanentPage] / [TextFlow] / [Paragraph] /
 * [Run] 시그니처에 맞게 재작성되었습니다:
 *
 * | DSL | v1 구조 | v2 구조 |
 * |-----|---------|---------|
 * | DocumentBuilder | `Document().addSection(*)` | `Document(id, pages, metadata)` immutable |
 * | SectionBuilder | (있음) — Section 자체 폐기 | **폐기** — PermanentPageBuilder + TextFlowBuilder |
 * | PermanentPageBuilder | (없음) | v2 신설 — flow / overlays / ephemeralPageIds |
 * | TextFlowBuilder | (없음) | v2 신설 — paragraphs immutable list |
 * | ParagraphBuilder | `Paragraph().addElement(Run)` | `Paragraph(id, format, runs)` immutable |
 *
 * `createMinimalDnote` / `createDnoteWithText` / `createDnoteWithMultipleParagraphs` 의 외부
 * 시그니처는 변경되지 않으며, helper 호출처는 자동 흡수 영역에 속합니다 (R7).
 *
 * # DnoteDocumentSerializer 호출 정책 (D1)
 *
 * `DnoteDocumentSerializer.serialize(document, out, displayName)` 호출 자체는 v1 시그니처를
 * 그대로 유지합니다. 본 production serializer 의 v2 모델 호환은 자식 이슈 (144-B) 책임 영역
 * 으로, 본 Stage 종료 시점 production serializer 가 v1 model 의 부재로 break 되는 것은
 * **허용**됩니다 (이후 144-B 가 흡수). 본 fixture factory 는 시그니처 layer 만 v2 로 갱신.
 *
 * # 재사용 정책 (Planning §3.3.3, YAGNI)
 *
 * - Stage 3~6 (Tier 1 / Tier 2) 에서 in-memory ByteArray 또는 tempDir File 두 형태 모두 사용한다.
 * - Stage 7~9 (Tier 3 instrumented) 에서 동일 helper 를 `app/src/androidTest/` 에서도 사용해야 하므로,
 *   본 클래스는 의도적으로 `androidx.*` Android-only 의존성을 사용하지 않는다 (`File` / `ByteArrayOutputStream`
 *   만 사용). androidTest 에서는 동일 패키지 + 동일 시그니처로 호출 가능 (단, source set 은 분리됨 —
 *   현재 Stage 2 산출물은 Tier 1/2 영역만 src/test 에 작성하고, Tier 3 진입 시 동일 코드를 androidTest 에
 *   필요한 경우 별도 제공).
 *
 * # 주의 — Tier 3 한정 사용 시
 *
 * Robolectric 환경 외에서 [createMinimalDnote] 등을 호출하려면 Document 의 [Document.createEmpty]
 * 가 Android API (e.g., 폰트 로딩) 에 직접 의존하지 않는지 확인이 필요하다. 현재 [Document.createEmpty]
 * 는 [SimpleTextFormat] 만 사용하여 순수 도메인 모델만 생성하므로 JVM-only 환경에서도 안전하다.
 *
 * # 손상 fixture 정책 (Planning §3.2.x — 손상 케이스)
 *
 * 손상 fixture 는 [createCorruptDnote] 가 직접 ZIP 헤더 없는 byte 시퀀스 (예: random / truncated)를
 * 반환한다. ActionViewE2ETest 의 `av5_corruptDnoteActionView_*` 케이스와 동일한 패턴.
 *
 * @see DnoteDocumentSerializer
 * @see com.starpiece.docunote.data.serializer.dnote.DnoteFormat
 */
object DnoteFixtureFactory {

    private val serializer: DnoteDocumentSerializer by lazy { DnoteDocumentSerializer() }

    /**
     * 최소 유효 .dnote 파일을 byte 배열로 생성한다.
     *
     * 구조: `Document.createEmpty()` 결과(PermanentPage 1 → TextFlow → Paragraph 1 → Run("")) 를
     * ZIP 으로 직렬화. v2 [Document.createEmpty] 시그니처 (Stage 6) 사용.
     *
     * @param displayName manifest.displayName 값 (DOCUNOTE-134, 자가 복구 시 사용). 빈 문자열 허용.
     * @return DnoteFormatVersion 1.1 ZIP 바이트 (mimetype + manifest.json + document.json)
     */
    fun createMinimalDnote(displayName: String = "Test Document"): ByteArray {
        val document = Document.createEmpty()
        return serialize(document, displayName)
    }

    /**
     * 단일 Run 텍스트를 가진 valid .dnote 파일을 byte 배열로 생성한다.
     *
     * v2 구조: PermanentPage 1 → TextFlow → Paragraph 1 → Run([text])
     *
     * @param displayName manifest.displayName 값
     * @param text Run 에 채울 본문 텍스트 (빈 문자열 허용)
     */
    fun createDnoteWithText(
        displayName: String = "Test Document",
        text: String = "Hello, Docunote",
    ): ByteArray {
        val document = buildDocument {
            permanentPage {
                flow {
                    paragraph {
                        run(text)
                    }
                }
            }
        }
        return serialize(document, displayName)
    }

    /**
     * 다수의 Paragraph 를 가진 valid .dnote 파일을 byte 배열로 생성한다.
     *
     * Stage 5/6 의 EmptyState/Scroll-Perf 시나리오 fixture 다양화에 사용한다.
     *
     * v2 구조: PermanentPage 1 → TextFlow → Paragraph N → Run("Paragraph #...")
     *
     * @param displayName manifest.displayName 값
     * @param paragraphCount 생성할 Paragraph 개수 (>= 1)
     * @param textProvider 각 Paragraph 의 Run 텍스트 생성 람다 (기본: "Paragraph #${index + 1}")
     */
    fun createDnoteWithMultipleParagraphs(
        displayName: String = "Test Document",
        paragraphCount: Int,
        textProvider: (Int) -> String = { index -> "Paragraph #${index + 1}" },
    ): ByteArray {
        require(paragraphCount >= 1) { "paragraphCount must be >= 1: $paragraphCount" }
        val document = buildDocument {
            permanentPage {
                flow {
                    repeat(paragraphCount) { index ->
                        paragraph {
                            run(textProvider(index))
                        }
                    }
                }
            }
        }
        return serialize(document, displayName)
    }

    /**
     * 손상된 .dnote byte 배열을 생성한다.
     *
     * 본 byte 시퀀스는 ZIP 헤더가 없으므로 [DnoteDocumentSerializer.deserialize] 호출 시
     * `InvalidDnoteFormatException` 또는 `CorruptedContainerException` 이 발생해야 한다.
     *
     * ActionViewE2ETest 의 `av5_corruptDnoteActionView_doesNotIncreaseLibraryCount`
     * 패턴과 동일.
     */
    fun createCorruptDnote(): ByteArray =
        byteArrayOf(0x00, 0x01, 0x02, 0x03, 0x99.toByte(), 0xFF.toByte())

    /**
     * byte 배열을 [file] 경로에 그대로 기록한다.
     *
     * - 부모 디렉터리는 자동 생성한다.
     * - 기존 파일이 있으면 덮어쓴다.
     */
    fun writeToFile(file: File, bytes: ByteArray) {
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
    }

    /**
     * [createMinimalDnote] 결과를 [file] 에 즉시 기록한다 (편의 오버로드).
     */
    fun writeMinimalDnote(file: File, displayName: String = "Test Document") {
        writeToFile(file, createMinimalDnote(displayName))
    }

    /**
     * [createCorruptDnote] 결과를 [file] 에 즉시 기록한다 (편의 오버로드).
     */
    fun writeCorruptDnote(file: File) {
        writeToFile(file, createCorruptDnote())
    }

    // ─────────── 내부 헬퍼 (v2 immutable DSL) ───────────

    /**
     * [Document] 를 직렬화하여 byte 배열로 반환합니다.
     *
     * # DOCUNOTE-151 Stage 4 (D7 — displayName SSoT 동기화)
     *
     * 2-arg `serialize(doc, out, displayName)` 오버로드가 폐기되어 (Stage 4) ,
     * displayName 은 [Document.metadata]?.[DocumentMetadata.displayName] 에 사전 반영한 뒤
     * 1-arg `serialize(doc, out)` 을 호출합니다. manifest.displayName 은 serializer 가
     * 자동으로 metadata 에서 추출하여 영속화합니다 (직렬화 사본).
     */
    private fun serialize(document: Document, displayName: String): ByteArray {
        // displayName SSoT — Document.metadata.displayName 에 반영한 뒤 1-arg serialize 호출.
        val previousMetadata = document.metadata
        val withDisplayName = if (previousMetadata?.displayName == displayName) {
            document
        } else {
            val updatedMetadata = previousMetadata?.copy(displayName = displayName)
                ?: DocumentMetadata(displayName = displayName)
            Document(
                id = document.id,
                pages = document.pages,
                metadata = updatedMetadata
            )
        }
        val out = ByteArrayOutputStream()
        serializer.serialize(withDisplayName, out)
        return out.toByteArray()
    }

    /**
     * v2 immutable DSL 로 [Document] 를 조립한다.
     *
     * 실제 production 의 [Document.createEmpty] 가 보장하는 단일 PermanentPage 외에
     * 다중 Paragraph 가 필요할 때 사용한다.
     */
    private fun buildDocument(block: DocumentBuilder.() -> Unit): Document {
        val builder = DocumentBuilder()
        builder.block()
        return builder.build()
    }

    /**
     * Document 빌더 — v2 immutable list 기반.
     *
     * v1 의 mutable `Document().addSection(*)` 패턴을 대체하여, 빌더 자체가 누적한 page
     * 리스트를 [build] 시점에 한 번에 [Document] 생성자에 주입합니다.
     */
    private class DocumentBuilder {
        private val pages = mutableListOf<PermanentPage>()

        /**
         * v2 신설 DSL — 단일 PermanentPage 를 누적합니다.
         *
         * v1 의 `section { ... }` 를 대체합니다. v0.x 단일 permanent flow 모델에서는
         * 통상 1 개만 호출됩니다.
         */
        fun permanentPage(block: PermanentPageBuilder.() -> Unit) {
            val builder = PermanentPageBuilder()
            builder.block()
            pages.add(builder.build())
        }

        fun build(): Document {
            // 빈 PermanentPage 가 한 개도 추가되지 않은 경우 createEmpty 와 동일한 fallback 제공.
            if (pages.isEmpty()) {
                return Document.createEmpty()
            }
            return Document(
                id = DocumentId.generate(),
                pages = pages.toList(),
                metadata = null
            )
        }
    }

    /**
     * PermanentPage 빌더 — v2 신설.
     *
     * 단일 [TextFlow] 를 owned 로 보유하며, ephemeral 자식이 없는 단순 형태만 빌드합니다
     * (테스트 fixture 영역). [TextFlow] 가 명시되지 않은 경우 빈 [TextFlow] 로 fallback.
     */
    private class PermanentPageBuilder {
        private var flow: TextFlow? = null

        fun flow(block: TextFlowBuilder.() -> Unit) {
            val builder = TextFlowBuilder()
            builder.block()
            flow = builder.build()
        }

        fun build(): PermanentPage {
            val resolvedFlow = flow ?: TextFlow(paragraphs = emptyList())
            return PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings.DEFAULT,
                overlays = emptyList(),
                flow = resolvedFlow,
                ephemeralPageIds = emptyList()
            )
        }
    }

    /**
     * TextFlow 빌더 — v2 신설.
     *
     * 다중 Paragraph 를 누적하여 immutable [TextFlow] 로 조립합니다.
     */
    private class TextFlowBuilder {
        private val paragraphs = mutableListOf<Paragraph>()

        fun paragraph(block: ParagraphBuilder.() -> Unit) {
            val builder = ParagraphBuilder()
            builder.block()
            paragraphs.add(builder.build())
        }

        fun build(): TextFlow = TextFlow(paragraphs = paragraphs.toList())
    }

    /**
     * Paragraph 빌더 — v2 갱신 (immutable).
     *
     * v1 의 `Paragraph().addElement(Run)` mutable 패턴을 v2 의 `Paragraph(id, format, runs)`
     * immutable 패턴으로 갱신. 누적된 Run 리스트를 [build] 시점에 한 번에 [Paragraph]
     * 생성자에 주입합니다.
     */
    private class ParagraphBuilder {
        private val runs = mutableListOf<Run>()

        fun run(text: String) {
            val format = SimpleTextFormat().toTextFormat()
            runs.add(
                Run(
                    id = RunId.generate(),
                    text = text,
                    format = format
                )
            )
        }

        fun build(): Paragraph {
            // 비어 있는 Paragraph 는 빈 Run 을 자동 추가하여 도메인 invariant 를 만족시킨다.
            // (v1 동일 정책 — Document.createEmpty 의 빈 Run 1 패턴과 일치)
            val resolvedRuns = if (runs.isEmpty()) {
                val format = SimpleTextFormat().toTextFormat()
                listOf(
                    Run(
                        id = RunId.generate(),
                        text = "",
                        format = format
                    )
                )
            } else {
                runs.toList()
            }
            return Paragraph(
                id = ParagraphId.generate(),
                format = ParagraphFormat(),
                runs = resolvedRuns
            )
        }
    }
}
