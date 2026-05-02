package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import kotlinx.serialization.Serializable

/**
 * 문서 (Document) — Page-First Domain Model v2 의 최상위 entity.
 *
 * [Page] (PermanentPage / EphemeralPage) 가 평탄 (flat) sequence 로 나열된 [pages] 와
 * 선택적 [metadata] 를 보유합니다. v0.x 에서는 *single permanent flow* 모델 — 본 클래스의
 * [pages] 는 보통 PermanentPage 1 개 + 그 자식 EphemeralPage 0..n 으로 구성되며,
 * PermanentPage 가 모든 텍스트 흐름의 owner 입니다.
 *
 * # v1 → v2 변경 요약
 *
 * | 항목 | v1 | v2 |
 * |------|----|----|
 * | 자식 컬렉션 | `_sections: MutableList<Section>` (Section 다형) | `pages: List<Page>` immutable, sealed class 분기 |
 * | id 타입 | `String` | [DocumentId] (typed value class) |
 * | 메타데이터 | (없음) | `metadata: DocumentMetadata?` |
 * | 양방향 참조 | Section → `parentDocument: Document?` | **폐기** (Stage 8 의 Section.kt 폐기) |
 * | mutator API | `addSection / removeSection / removeSectionAt / getSectionAt` | **폐기** (immutable 패턴, copy-on-write) |
 * | helper API | `validate / isEmpty / getTotalTextLength / getText / getSectionCount / getTotalParagraphCount / getAllParagraphs / toString` | **폐기** (호출처 자식 이슈 144-A~F 흡수, 검증은 Stage 7 [com.starpiece.docunote.domain.document.validation.DocumentValidator]) |
 * | createEmpty 시그니처 | Document → Section → Paragraph → Run | Document → PermanentPage(빈 TextFlow + 빈 Paragraph + 빈 Run) — Investigation §9.5 |
 *
 * # 결정 매트릭스 반영
 *
 * - **D2** (init + 외부 validator 분리): 본 클래스의 init 검증은 0 (단일 인스턴스 invariant
 *   부재). [pages] 의 다음 관계 invariant 는 [com.starpiece.docunote.domain.document.validation.DocumentValidator]
 *   (Stage 7) 가 검증:
 *   - I-D2 (`pages.first()` 는 항상 PermanentPage)
 *   - I-D3 (PermanentPage 가 owner 인 EphemeralPage 만 [pages] 에 등장)
 *   - I-D4 ([pages] 안 EphemeralPage 등장 순서 = 부모 PermanentPage 의 [PermanentPage.ephemeralPageIds] 순서)
 *   - I-D6 ([pages] 안 [PageId] 유일)
 *   - I-PP2 (PermanentPage 의 [PermanentPage.flow] 가 다른 PermanentPage 와 instance identity 충돌 없음)
 *   - I-PP3 / I-PP4 / I-EP2 / I-EP4 / I-TF1 등 — Stage 7
 * - **UDQ-5** (옵션 A — mixed): Document 는 invariant 가 강한 entity 영역으로 `class`
 *   정의 (spec v0.2 §3.1 일치). `data class` 의 `copy()` 가 향후 init 검증 추가 시 우회
 *   위험을 만들지 않도록 회피.
 * - **D5** (sealed 분기 없음): Document 는 sealed 분기를 사용하지 않습니다. [pages] 의
 *   sealed 분기는 [Page] 의 `permanent` / `ephemeral` 자식이며, 본 클래스는 평탄 List 로 보유.
 *
 * # createEmpty() 정책
 *
 * v1 의 [Document.Companion.createEmpty] 는 Document → Section → Paragraph → Run(빈 텍스트)
 * 4 단 trie 를 생성했습니다. v2 는 Section 이 폐기되었으므로 (Stage 8) Document → PermanentPage
 * → TextFlow → Paragraph → Run 의 5 단 (단 PermanentPage 는 자기 흐름 owner) 으로 재정의:
 *
 * ```kotlin
 * Document(
 *   id = DocumentId.generate(),
 *   pages = listOf(
 *     PermanentPage(
 *       id = PageId.generate(),
 *       pageSettings = PageSettings.DEFAULT,    // UDQ-1 — A4 + 40mm + Portrait
 *       overlays = emptyList(),
 *       flow = TextFlow(
 *         paragraphs = listOf(
 *           Paragraph(
 *             id = ParagraphId.generate(),
 *             format = ParagraphFormat(),       // 기본 정렬 / 들여쓰기 / 줄간격
 *             runs = listOf(
 *               Run(
 *                 id = RunId.generate(),
 *                 text = "",                    // 사용자 입력 전 초기 상태
 *                 format = SimpleTextFormat().toTextFormat()  // v1 패턴 보존 (12pt)
 *               )
 *             )
 *           )
 *         )
 *       ),
 *       ephemeralPageIds = emptyList()
 *     )
 *   ),
 *   metadata = null
 * )
 * ```
 *
 * # SimpleTextFormat 사용 근거 (TextFormat default 일관성)
 *
 * `Run` 의 [TextFormat] 기본 생성자 ([TextFormat.fontSize] = 22 = 11pt) 와
 * [SimpleTextFormat] (`fontSize = FontSizePresets.DEFAULT = 12f → toHalfPoints(12f) = 24 = 12pt`)
 * 는 *서로 다른 default* 를 갖습니다. v1 의 [Document.Companion.createEmpty] 가
 * `SimpleTextFormat().toTextFormat()` 을 사용했으므로 (line 248 v1 원본), v2 도 동일 패턴을
 * 보존하여 새 문서 생성 시 폰트 크기 12pt (UI / Editor SSoT) 가 자연 적용되도록 합니다.
 * `SimpleTextFormat` 은 동일 Domain Layer (`domain/editor/model/EditorState.kt`) 의 클래스
 * 이므로 Domain Layer 순수성 위반 없음.
 *
 * # 향후 createEmpty 호출처 (참고)
 *
 * - `presentation/compose/screens/library/LibraryRepository.createDocument`
 * - `presentation/...EditorScreen` (새 문서 생성 시)
 * - `app/src/test/.../TestUtils.kt` (Stage 9, v2 단위 테스트 인프라)
 *
 * 위 호출처들은 Stage 8 / 자식 이슈 (DOCUNOTE-151~158) 가 v1 break 를 누적 흡수합니다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. `SimpleTextFormat` 은 동일 Domain Layer
 * (`domain/editor/model`) 클래스. 직렬화는 [kotlinx.serialization] 으로 수행되며,
 * `pages` 가 sealed [Page] 의 polymorphic 직렬화 (`@SerialName("permanent" / "ephemeral")`)
 * 로 자연 처리됩니다. v1 의 `@Transient parentDocument` 양방향 참조 reflection 복원
 * (`data/serializer/dnote/internal/ParentReferenceRestorer.kt`) 이 더 이상 필요하지 않습니다
 * (Stage 8 영역).
 *
 * @property id 문서 식별자 ([DocumentId], 라이브러리 항목 단위 유일).
 * @property pages PermanentPage / EphemeralPage 평탄 sequence (자식 EphemeralPage 들이
 *                 부모 PermanentPage 다음에 [PermanentPage.ephemeralPageIds] 순서로 연속 배치).
 * @property metadata 선택적 메타데이터 ([DocumentMetadata]). 기본값 `null` — 미설정 시
 *                    별도 객체 미생성 (직렬화 시 필드 자체 생략).
 *
 * @see Page
 * @see PermanentPage
 * @see EphemeralPage
 * @see DocumentMetadata
 * @see DocumentId
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec-v0.2">Domain Model spec v0.2 §3.1 / §5.1</a>
 */
@Serializable
class Document(
    val id: DocumentId,
    val pages: List<Page>,
    val metadata: DocumentMetadata? = null
) {

    companion object {
        /**
         * 빈 문서 factory — Investigation §9.5 의 v2 잠정 시그니처 구현.
         *
         * [Document] → [PermanentPage] (자기 [TextFlow] owner) → [Paragraph] (1 개, 빈 [Run])
         * 의 최소 valid 구조를 생성합니다. 다음 invariant 가 자연 만족됩니다:
         *
         * - **I-D1** (`pages` non-null) — `pages` 는 Kotlin nullable 아님, 비어있을 수 있음 (본 factory 는 1 개)
         * - **I-D2** (`pages.first()` 는 PermanentPage) ✓ — 1 개의 [PermanentPage]
         * - **I-D6** (`pages` 안 [PageId] 유일) ✓ — 1 개
         * - **I-PP1** ([PermanentPage.flow] 항상 존재) ✓ — `TextFlow` 비어있지 않음
         * - **I-PP3** (자식 EphemeralPage 부재 일관) ✓ — `ephemeralPageIds` empty
         * - **I-EP1** (해당 없음 — EphemeralPage 0 개)
         * - **I-TF1** (TextFlow owner 단일) ✓ — 1 개의 [TextFlow] 인스턴스가 1 개의 [PermanentPage] 에 owned
         * - **I-TF3** (`paragraphs` 안 [ParagraphId] 유일) ✓ — 1 개
         * - **I-PA2** (`runs` 안 [RunId] 유일) ✓ — 1 개
         * - **I-P2** ([PageSettings] margins fit) ✓ — [PageSettings.DEFAULT] 가 valid
         * - **I-P3** (`overlays` ElementId 유일) ✓ — empty
         *
         * @return 비어있는 새 [Document] (PermanentPage 1 + 빈 paragraph 1 + 빈 run 1)
         */
        fun createEmpty(): Document {
            // v1 패턴 보존: SimpleTextFormat().toTextFormat() — fontSize = 12pt (24 half-points)
            val initialTextFormat = SimpleTextFormat().toTextFormat()

            val initialRun = Run(
                id = RunId.generate(),
                text = "",
                format = initialTextFormat
            )
            val initialParagraph = Paragraph(
                id = ParagraphId.generate(),
                format = ParagraphFormat(),
                runs = listOf(initialRun)
            )
            val initialFlow = TextFlow(
                paragraphs = listOf(initialParagraph)
            )
            val firstPage = PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings.DEFAULT,
                overlays = emptyList(),
                flow = initialFlow,
                ephemeralPageIds = emptyList()
            )
            return Document(
                id = DocumentId.generate(),
                pages = listOf(firstPage),
                metadata = null
            )
        }
    }
}
