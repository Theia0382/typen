package com.starpiece.typen.document.model

import kotlinx.serialization.Serializable
import com.starpiece.typen.document.OverlayReorder
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.DocumentMetadata
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.TextFormat

/**
 * 문서 (Document) — Page-First Domain Model 의 최상위 entity.
 *
 * [Page] (PermanentPage / EphemeralPage) 가 평탄 (flat) sequence 로 나열된 [pages] 와
 * 선택적 [metadata] 를 보유합니다. Permanent-scoped TextFlow 모델 — 본 클래스의
 * [pages] 는 PermanentPage 1..n 과 각 PermanentPage 의 자식 EphemeralPage 0..n 으로 구성되며,
 * 각 PermanentPage 가 자기 텍스트 흐름의 owner 입니다.
 *
 * # 구조
 *
 * - 자식 컬렉션: `pages: List<Page>` immutable, sealed class 분기.
 * - id 타입: [DocumentId] (typed value class).
 * - 메타데이터: `metadata: DocumentMetadata?`.
 * - 부모 참조: 단방향 트리 (양방향 참조 없음).
 * - mutator API: immutable 패턴 (copy-on-write).
 * - helper / 검증 API: [com.starpiece.typen.document.model.DocumentValidator] 가 담당.
 *
 * # invariant
 *
 * - 본 클래스의 init 검증은 0 (단일 인스턴스 invariant 부재). [pages] 의 다음 관계 invariant 는
 *   [com.starpiece.typen.document.model.DocumentValidator] 가 검증:
 *   - I-D2 (`pages.first()` 는 항상 PermanentPage)
 *   - I-D3 (PermanentPage 가 owner 인 EphemeralPage 만 [pages] 에 등장)
 *   - I-D4 ([pages] 안 EphemeralPage 등장 순서 = 부모 PermanentPage 의 [PermanentPage.ephemeralPageIds] 순서)
 *   - I-D6 ([pages] 안 [PageId] 유일)
 *   - I-PP2 (PermanentPage 의 [PermanentPage.flow] 가 다른 PermanentPage 와 instance identity 충돌 없음)
 *   - I-PP3 / I-PP4 / I-EP2 / I-EP4 / I-TF1 등
 * - Document 는 invariant 가 강한 entity 로 `class`
 *   정의 (Domain Model Spec §3.1 일치). `data class` 의 `copy()` 가 향후 init 검증 추가 시 우회
 *   위험을 만들지 않도록 회피.
 * - Document 는 sealed 분기를 사용하지 않습니다. [pages] 의
 *   sealed 분기는 [Page] 의 `permanent` / `ephemeral` 자식이며, 본 클래스는 평탄 List 로 보유.
 *
 * # createEmpty() 정책
 *
 * [Document.Companion.createEmpty] 는 Document → PermanentPage
 * → TextFlow → Paragraph → Run 의 5 단 (PermanentPage 는 자기 흐름 owner) 을 생성합니다:
 *
 * ```kotlin
 * Document(
 *   id = DocumentId.generate(),
 *   pages = listOf(
 *     PermanentPage(
 *       id = PageId.generate(),
 *       pageSettings = PageSettings.DEFAULT,    // A4 + 40mm + Portrait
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
 *                 format = TextFormat.DOCUMENT_DEFAULT       // 12pt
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
 * # 기본 문자 서식 SSoT
 *
 * `Run` 의 [TextFormat] 기본 생성자 ([TextFormat.fontSize] = 22 = 11pt) 는
 * kotlinx.serialization 의 생략 필드 복원 의미론 전용 값이며, 문서 기본 서식과는
 * 별개입니다. [Document.Companion.createEmpty] 는 [TextFormat.DOCUMENT_DEFAULT]
 * (`TextFormat.DEFAULT_FONT_SIZE = Pt(12f)` 원천)를 사용하여 새 문서 생성 시 폰트 크기 12pt
 * (UI / Editor SSoT) 가 자연 적용되도록 합니다.
 *
 * # 향후 createEmpty 호출처 (참고)
 *
 * - `LibraryRepository.createDocument`
 * - `EditorScreen` (새 문서 생성 시)
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. 직렬화는 [kotlinx.serialization] 으로 수행되며,
 * `pages` 가 sealed [Page] 의 polymorphic 직렬화 (`@SerialName("permanent" / "ephemeral")`)
 * 로 자연 처리됩니다. 단방향 트리 구조이므로 양방향 참조 reflection 복원기가 필요하지 않습니다.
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
 * @see <a href="docs/Specs/domain-model/domain-model-spec.md">Domain Model Spec §3.1 / §5.1</a>
 */
@Serializable
class Document(
    val id: DocumentId,
    val pages: List<Page>,
    val metadata: DocumentMetadata? = null
) {

    companion object {
        /**
         * 빈 문서 factory.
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
            // TextFormat.DOCUMENT_DEFAULT — fontSize = 12pt (24 half-points)
            val initialTextFormat = TextFormat.DOCUMENT_DEFAULT

            val initialRun = Run(
                id = RunId.generate(),
                text = "",
                format = initialTextFormat,
                formula = null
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

    /**
     * Document 안 [pageId] 에 해당하는 [Page] 인스턴스를 조회한다.
     *
     * 외부 컴포넌트는 Page 인스턴스를 직접 보유하지 않고 [PageId] 만 보유한 후 매번 본 함수로
     * lookup 한다. 격상 / 페이지 삭제 시 인스턴스 교체에도 외부 [PageId] 보유는
     * 무영향.
     *
     * @param pageId 검색 대상 [PageId]
     * @return 매칭 [Page] 또는 `null` (Document 안에 없음)
     */
    fun findPage(pageId: PageId): Page? =
        pages.firstOrNull { it.id == pageId }

    /**
     * [pageId] 의 1-based 평탄 페이지 번호 — [Document.pages] 순서(EphemeralPage 포함)에서의
     * 위치 + 1. Document 에 없으면 `null`(엄격 — clamp·직전값 대체 없음). 페이지 삭제 확인
     * 문면과 페이지 패널 번호가 같은 순번을 쓴다(참고: editor Spec §8.7.7).
     */
    fun pageNumberOf(pageId: PageId): Int? = Page.pageNumberOf(pages, pageId)

    /**
     * Document 안 [pageId] 의 부모 [PermanentPage] 를 조회한다.
     *
     * # 동작
     *
     * - [pageId] 가 [PermanentPage] 자신을 가리키면 → 그 [PermanentPage] 자신을 반환
     *   (PermanentPage 자체는 자기 자신이 부모 책임 boundary).
     * - [pageId] 가 [EphemeralPage] 를 가리키면 → 그 [EphemeralPage] 가 등록된 부모
     *   [PermanentPage] (`ephemeralPageIds` 안 매칭) 를 반환. I-D3 (단일 부모) 정합으로 매칭은
     *   유일.
     * - [pageId] 가 Document 안에 없거나 EphemeralPage 가 어떤 PermanentPage 에서도 참조되지 않은
     *   orphan 케이스 → `null` 반환.
     *
     * # spec 정합
     *
     * spec §7.2 Step 1 (격상 사전 검증) — orphan EphemeralPage 식별 시
     * 격상 시퀀스가 `PromotionFailureException`
     * 으로 변환하기 위한 단일 검색 진입점.
     *
     * @param pageId 검색 대상 [PageId]
     * @return 부모 [PermanentPage] 또는 `null` (Document 안에 없거나 orphan EphemeralPage)
     */
    fun findParentPermanentPage(pageId: PageId): PermanentPage? {
        val page = findPage(pageId) ?: return null
        return when (page) {
            is PermanentPage -> page
            is EphemeralPage -> pages.asSequence()
                .filterIsInstance<PermanentPage>()
                .firstOrNull { permanent -> pageId in permanent.ephemeralPageIds }
        }
    }

    /**
     * Document 안 [paragraphId] 에 해당하는 [Paragraph] 인스턴스를 조회한다.
     *
     * # 알고리즘
     *
     * Document 의 모든 [PermanentPage] 의 `flow.paragraphs` 를 평탄화 (flatten) 후 첫 매칭 반환.
     * I-TF4 (Paragraph 단일 등장) 정합으로 첫 매칭이 유일 owner — DocumentValidator 가 사전
     * 검증.
     *
     * EphemeralPage 는 [PermanentPage] 의 paragraph subset 을 viewport 로 reference 만 하므로
     * Paragraph 인스턴스 자체는 보유하지 않는다 → EphemeralPage 는 본 검색에서 제외.
     *
     * @param paragraphId 검색 대상 [ParagraphId]
     * @return 매칭 [Paragraph] 또는 `null` (Document 안에 없음)
     */
    fun findParagraph(paragraphId: ParagraphId): Paragraph? =
        pages.asSequence()
            .filterIsInstance<PermanentPage>()
            .flatMap { it.flow.paragraphs.asSequence() }
            .firstOrNull { it.id == paragraphId }

    /**
     * Document 안 [paragraphId] 의 owner [PermanentPage] 와 그 안 paragraph index 를 조회한다.
     *
     * # 반환
     *
     * - First : owner [PermanentPage] (Paragraph 를 보유한 PermanentPage 인스턴스)
     * - Second : 그 [PermanentPage] 의 `flow.paragraphs` 안 0-based index
     *
     * I-TF4 (Paragraph 단일 등장) 정합으로 owner 는 정확히 1 개 — DocumentValidator 사전 검증.
     *
     * # 알고리즘
     *
     * Document 의 [PermanentPage] 들을 순회하며 각 page 의 `flow.paragraphs` 안에 [paragraphId] 가
     * 존재하는지 `indexOfFirst` 로 검사. 첫 매칭에서 즉시 반환 (early-exit) — 후속 page 검사
     * 불필요.
     *
     * @param paragraphId 검색 대상 [ParagraphId]
     * @return owner [PermanentPage] 와 paragraph index pair, 또는 `null` (Document 안에 없음)
     */
    fun findOwningPermanentPage(paragraphId: ParagraphId): Pair<PermanentPage, Int>? {
        for (page in pages) {
            if (page is PermanentPage) {
                val index = page.flow.paragraphs.indexOfFirst { it.id == paragraphId }
                if (index >= 0) return page to index
            }
        }
        return null
    }

    /**
     * Document 안 [elementId] 를 overlay 로 보유한 [Page] 의 [PageId] 를 조회한다.
     *
     * # 알고리즘
     *
     * Document 의 [Page] 들을 순회하며 각 page 의 `overlays` 안에 [elementId] 가 존재하는지 `any`
     * 로 검사. 첫 매칭에서 즉시 반환. EphemeralPage 는 I-EP1 (overlays 항상 empty) 로 매칭
     * 불가하므로 PermanentPage 만 자연 hit.
     *
     * overlay 조작 (RemoveOverlay / ReplaceOverlay) dispatch 의 owner pageId 인자 산출용 —
     * 외부 컴포넌트가 element 만 보유한 상태에서 그 element 가 속한 page 의 [PageId] 를 lookup
     * 한다.
     *
     * @param elementId 검색 대상 [ElementId]
     * @return overlay 를 보유한 [Page] 의 [PageId], 또는 `null` (overlay 가 Document 안에 없음)
     */
    fun findOwnerPageId(elementId: ElementId): PageId? =
        pages.firstOrNull { page -> page.overlays.any { it.id == elementId } }?.id

    /**
     * [pageId] 앞에 위치한 가장 가까운 [PermanentPage] 를 조회한다.
     *
     * # 용도
     *
     * Left 방향 커서 흐름 횡단(editor Spec §23.3)이 앞 흐름의 [PermanentPage] 를 찾는 데 쓴다 —
     * 빈 흐름을 건너뛰는 [findPreviousNonEmptyFlowPermanentPage] 가 이 함수를 반복 적용한다.
     *
     * # 알고리즘
     *
     * [Document.pages] 순서에서 [pageId] 의 index 를 찾고, 그 앞 구간([0, index)) 을
     * [PermanentPage] 로 필터링한 마지막 원소를 반환한다 — [Document.pages] 순서가 문서 안
     * 페이지의 논리적 앞뒤 순서 그 자체이므로(Page-First v2 모델), 별도 좌표 계산 없이 리스트
     * 순회만으로 조회된다. `Document.pages` 사이에 [EphemeralPage] 가 끼어 있어도(정상 상태)
     * 반환값은 항상 인접 PermanentPage 다 — 두 PermanentPage 사이에 다른 PermanentPage 가 있을 수
     * 없기 때문이다.
     *
     * @param pageId 기준 [PermanentPage] 의 [PageId].
     * @return [pageId] 바로 앞의 [PermanentPage], 없으면 `null` ([pageId] 가 Document 의 첫
     *   [PermanentPage] 이거나 Document 안에 없는 경우).
     */
    fun findPreviousPermanentPage(pageId: PageId): PermanentPage? {
        val index = pages.indexOfFirst { it.id == pageId }
        if (index <= 0) return null
        return pages.subList(0, index).filterIsInstance<PermanentPage>().lastOrNull()
    }

    /**
     * [pageId] 뒤에 위치한 가장 가까운 [PermanentPage] 를 조회한다 — [findPreviousPermanentPage] 의
     * 거울상.
     *
     * # 용도
     *
     * 커서 Right 방향 흐름 횡단(editor Spec §23.3)의 다음 문단 탐색 SSoT.
     *
     * # 알고리즘
     *
     * [Document.pages] 순서에서 [pageId] 의 index 를 찾고, 그 뒤 구간(`(index, size)`) 을
     * [PermanentPage] 로 필터링한 첫 원소를 반환한다. `Document.pages` 사이에 [EphemeralPage] 가
     * 끼어 있어도(정상 상태) 반환값은 항상 인접 PermanentPage 다.
     *
     * @param pageId 기준 [PermanentPage] 의 [PageId].
     * @return [pageId] 바로 뒤의 [PermanentPage], 없으면 `null` ([pageId] 가 Document 의 마지막
     *   [PermanentPage] 이거나 Document 안에 없는 경우).
     */
    fun findNextPermanentPage(pageId: PageId): PermanentPage? {
        val index = pages.indexOfFirst { it.id == pageId }
        if (index < 0) return null
        return pages.subList(index + 1, pages.size).filterIsInstance<PermanentPage>().firstOrNull()
    }

    /**
     * [pageId] 앞에서 `flow.paragraphs` 가 비어 있지 않은 첫 [PermanentPage] 를 찾는다 —
     * [findPreviousPermanentPage] 를 반복 적용해 빈 flow [PermanentPage] (`TextFlow` 는 빈 리스트를
     * 허용한다)를 건너뛴다. 커서 Left 방향 흐름 횡단(editor Spec §23.3) 의 전용 helper.
     *
     * @param pageId 탐색 기준 [PermanentPage] 의 [PageId].
     * @return 빈 flow 를 모두 건너뛴 뒤 만나는 첫 [PermanentPage], 없으면 `null`.
     */
    fun findPreviousNonEmptyFlowPermanentPage(pageId: PageId): PermanentPage? {
        var candidate = findPreviousPermanentPage(pageId)
        while (candidate != null && candidate.flow.paragraphs.isEmpty()) {
            candidate = findPreviousPermanentPage(candidate.id)
        }
        return candidate
    }

    /**
     * [pageId] 뒤에서 `flow.paragraphs` 가 비어 있지 않은 첫 [PermanentPage] 를 찾는다 —
     * [findPreviousNonEmptyFlowPermanentPage] 의 거울상. 커서 Right 방향 흐름 횡단(editor Spec
     * §23.3) 의 전용 helper.
     *
     * @param pageId 탐색 기준 [PermanentPage] 의 [PageId].
     * @return 빈 flow 를 모두 건너뛴 뒤 만나는 첫 [PermanentPage], 없으면 `null`.
     */
    fun findNextNonEmptyFlowPermanentPage(pageId: PageId): PermanentPage? {
        var candidate = findNextPermanentPage(pageId)
        while (candidate != null && candidate.flow.paragraphs.isEmpty()) {
            candidate = findNextPermanentPage(candidate.id)
        }
        return candidate
    }

    /**
     * `EditorCommand.DeletePage` 로 삭제 가능한 상태인지 검사한다.
     *
     * # 술어 정의의 소유자
     *
     * 삭제 시 Document 가 완전히 비게 되는 것(마지막 남은 page 삭제 차단)의 술어 정의는
     * 본 함수가 단일 소유한다. `PageStructureEditing.deletePage` 의 도메인 NoOp 가드와
     * `EditorViewModel` 의 버튼 enabled 파생 [kotlinx.coroutines.flow.StateFlow] 가 모두 본 함수를
     * 호출한다 — `pages.size > 1` 을 각 레이어에 리터럴로 복제하지 않는다 (이중 방어는 유지하되
     * 정의는 단일).
     *
     * # 등가성
     *
     * `pages.size > 1` 이 성립하지 않는(즉 `pages.size <= 1`) 경우는 정확히 "Document 가 정확히
     * 1 개의 [PermanentPage] 만 보유하고 자식 [EphemeralPage] 가 0 개"인 상태와 같다 — 자식이
     * 하나라도 있으면 그 자식도 [Document.pages] 의 원소이므로 `pages.size >= 2` 가 된다. 따라서
     * 삭제 가능 여부는 [PermanentPage] 개수가 아니라 `pages.size` 전체로 판정해야 한다 (자식 보유
     * 상태의 유일 PermanentPage 는 삭제 가능 — 첫 자식이 격상 승계하므로).
     *
     * @return `pages.size > 1` 이면 true (삭제 가능), 아니면 false (문서의 유일 남은 page — 삭제
     *         시 Document 가 완전히 비게 되어 차단, I-D1 이 빈 `pages` 자체는 허용하지만 사용자
     *         액션으로의 도달은 본 함수가 차단).
     */
    fun canDeletePage(): Boolean = pages.size > 1

    /**
     * [pageId] 페이지가 "삭제해도 파괴될 콘텐츠가 없는" 상태인지 검사한다.
     *
     * # 술어 정의의 소유자
     *
     * `EditorCommand.DeletePage` 의 확인 UX 게이팅(파괴될 콘텐츠가 있으면 확인 다이얼로그, 없으면
     * 즉시 삭제)이 소비하는 술어의 정의를 본 함수가 단일 소유한다 — [canDeletePage] 와 동형으로
     * **정의는 도메인 / 표시는 ViewModel 파생 상태** 배치다. 판정 규칙을 application 레이어에
     * 리터럴로 적으면 엔진이 실제로 파괴하는 범위와 어긋나도 컴파일러·테스트가 잡지 못한다.
     *
     * # 판정 규칙
     *
     * - [EphemeralPage] — 정의상 owner flow 의 비어있지 않은 표시 슬라이스이고, 그 삭제는 owner
     *   flow 의 해당 범위를 영구 파괴하므로 **항상 false**(파괴될 콘텐츠 있음).
     * - [PermanentPage] — `overlays` 가 비어있고 모든 paragraph 의 텍스트 길이 합이 0이면 true.
     *   자식 [EphemeralPage] 를 보유한 [PermanentPage] 는 통상 Auto-Creation 불변식(첫 자식
     *   `flowRange.start` 가 `(0,0)` 초과)상 자기 fit 구간이 비어있지 않으므로, 이 정의가
     *   "무자식 빈 페이지만 무마찰 즉시 삭제" 와 자연히 일치한다 — 자식 보유 여부를 별도 검사하지
     *   않는다. **퇴화 구성**(`contentArea.height` 가 첫 line 의 `lineHeight` 보다 작은 구성 —
     *   layout-engine Spec §3.4 "퇴화 구성 — 강제 1줄 배치") 에서도 이 전제는 유지된다: 강제
     *   1줄 배치로 부모가 최소 한 줄을 항상 표시하므로 fit 구간이 비지 않고, 첫 자식
     *   `flowRange.start` 는 `(0, 0)` 을 초과한다. 이 전제가 깨지려면 진행 없는 line(`endCharOffset`
     *   이 시작 char 와 같은 line)을 내는 결함 `ILineBreaker` 구현이 필요하고, 그 경우는 I-LE1 이
     *   차단한다. 본 함수의 판정 규칙 자체는 텍스트 길이만으로 그대로 적용된다.
     * - [pageId] 가 Document 에 없으면 **false** — 파괴 연산 UX 안전망의 보수적 기본값이다.
     *
     * @param pageId 판정 대상 페이지 — 페이지 삭제가 지울 페이지와 같은 값이다(편집 화면에서는
     *   사이드바 하이라이트 페이지, ADR-0233).
     * @return 파괴될 콘텐츠가 없으면 true.
     */
    fun isPageContentEmpty(pageId: PageId): Boolean =
        when (val page = findPage(pageId)) {
            is EphemeralPage -> false
            is PermanentPage -> page.overlays.isEmpty() &&
                page.flow.paragraphs.all { it.textLength() == 0 }
            null -> false
        }

    /**
     * [startParagraphId]/[startCharOffset] 부터 [endParagraphId]/[endCharOffset] 까지의 논리 범위를,
     * 그 범위가 걸치는 흐름(PermanentPage)마다 하나씩의 [FlowSegment] 로 분해한다.
     *
     * 선택 범위를 흐름별 구간으로 나누는 규칙의 유일한 정의다(ADR-0134 2항) — 선택 하이라이트
     * 산출(LayoutEngine)과 편집 소비자(추출·범위 삭제·서식 적용)가 모두 이 분해를 공유한다.
     * 정렬은 하지 않는다 — 호출자가 Document 순서로 정렬한 두 점을 넘긴다.
     *
     * # 반환이 `null` 인 경우
     *
     * - 두 문단 중 하나라도 어느 [PermanentPage] 에도 속하지 않으면(owner 미해상) `null`.
     * - 시작점의 owner 가 [Document.pages] 순서상 끝점의 owner 보다 뒤면(owner 역순) `null`.
     * - 같은 owner 안에서 `(startParaIndex, startCharOffset) > (endParaIndex, endCharOffset)` 이면
     *   (문단 index 역순, 또는 같은 문단 안 char offset 역순) `null`.
     *
     * 위 세 경우를 제외하면 항상 non-null List 를 돌려준다(원소가 없는 빈 List 는 없다 — 시작
     * owner 는 언제나 최소 1개 구간을 만든다).
     *
     * # 구간 분해 규칙
     *
     * 두 owner 가 같으면 구간 1개 — `(startParaIndex, startCharOffset)` ~ `(endParaIndex,
     * endCharOffset)` 그대로.
     *
     * 두 owner 가 다르면 [Document.pages] 순서로 시작 owner 부터 끝 owner 까지의 각 [PermanentPage]
     * 마다 구간을 만든다:
     * - 시작 owner: `(startParaIndex, startCharOffset)` 부터 그 owner 의 마지막 문단 끝까지.
     * - 사이 owner: 그 owner 의 첫 문단(index 0, offset 0) 부터 마지막 문단 끝까지 — 흐름 전체.
     * - 끝 owner: 그 owner 의 첫 문단(index 0, offset 0) 부터 `(endParaIndex, endCharOffset)` 까지.
     *
     * `flow.paragraphs` 가 빈(문단 0개) owner 는 이 순회에서 건너뛴다 — 그런 owner 는 시작/끝 문단
     * 자체가 없어 위 세 유형 어느 것도 정의할 수 없다.
     *
     * @return owner 별 [FlowSegment] 목록([Document.pages] 순서), 또는 위 조건에 해당하면 `null`.
     */
    fun flowSegmentsBetween(
        startParagraphId: ParagraphId,
        startCharOffset: Int,
        endParagraphId: ParagraphId,
        endCharOffset: Int
    ): List<FlowSegment>? {
        val (startOwner, startParaIndex) = findOwningPermanentPage(startParagraphId) ?: return null
        val (endOwner, endParaIndex) = findOwningPermanentPage(endParagraphId) ?: return null

        if (startOwner.id == endOwner.id) {
            val reversed = startParaIndex > endParaIndex ||
                (startParaIndex == endParaIndex && startCharOffset > endCharOffset)
            if (reversed) return null
            return listOf(
                FlowSegment(
                    owner = startOwner,
                    startParaIndex = startParaIndex,
                    startCharOffset = startCharOffset,
                    endParaIndex = endParaIndex,
                    endCharOffset = endCharOffset
                )
            )
        }

        val permanentPages = pages.filterIsInstance<PermanentPage>()
        val startOwnerIndex = permanentPages.indexOfFirst { it.id == startOwner.id }
        val endOwnerIndex = permanentPages.indexOfFirst { it.id == endOwner.id }
        if (startOwnerIndex < 0 || endOwnerIndex < 0 || startOwnerIndex > endOwnerIndex) return null

        val segments = mutableListOf<FlowSegment>()
        for (idx in startOwnerIndex..endOwnerIndex) {
            val owner = permanentPages[idx]
            val paragraphs = owner.flow.paragraphs
            if (paragraphs.isEmpty()) continue

            val segStartParaIndex = if (idx == startOwnerIndex) startParaIndex else 0
            val segStartCharOffset = if (idx == startOwnerIndex) startCharOffset else 0
            val segEndParaIndex = if (idx == endOwnerIndex) endParaIndex else paragraphs.lastIndex
            val segEndCharOffset =
                if (idx == endOwnerIndex) endCharOffset else paragraphs[paragraphs.lastIndex].textLength()

            segments += FlowSegment(
                owner = owner,
                startParaIndex = segStartParaIndex,
                startCharOffset = segStartCharOffset,
                endParaIndex = segEndParaIndex,
                endCharOffset = segEndCharOffset
            )
        }
        return segments
    }

    /**
     * 이 문서 값이 쥔 원본 키 전부 — 모든 페이지 overlay 의 획 · 이미지 원본 키.
     *
     * 키는 `equals` 를 재정의하지 않으므로 이 집합은 인스턴스 정체성 집합이다. 같은 이미지를 여러 번 배치한 element 들은
     * 키 하나를 공유해 한 번만 들어간다.
     */
    fun bodyKeys(): Set<BodyKey> {
        val keys = HashSet<BodyKey>()
        for (page in pages) keys += page.bodyKeys()
        return keys
    }

    /**
     * [elementId] 를 owner page 안에서 옮길 수 있는 [OverlayReorder] 전 종류를 반환한다.
     *
     * owner page 는 [findOwnerPageId] 로 해상한다 — [elementId]
     * 가 이 Document 안에 없으면(부재) 빈 집합. UI 의 순서 조정 버튼·메뉴 항목 활성 판정이
     * 이 함수를 직접 소비한다(순수 domain 질의 — `EditorEngine` 인터페이스에 별도 메서드를
     * 두지 않는다, [com.starpiece.typen.document.model.Document.canDeletePage] 선례).
     *
     * @param elementId 활성 판정 대상 element 의 식별자.
     * @return 지금 적용 가능한 [OverlayReorder] 의 집합. 대상이 없거나 단독 원소면 빈 집합.
     */
    fun enabledReorders(elementId: ElementId): Set<OverlayReorder> {
        val ownerPageId = findOwnerPageId(elementId) ?: return emptySet()
        val overlays = findPage(ownerPageId)?.overlays ?: return emptySet()
        return OverlayReorder.entries.filterTo(mutableSetOf()) { PageElement.canReorder(overlays, elementId, it) }
    }

    /**
     * 이 [Document] 의 모든 [PermanentPage] 를 정규화한 새 [Document] 를 반환한다.
     *
     * 바뀐 [PermanentPage] 가 하나도 없으면 [this] 를 그대로 반환한다.
     * [com.starpiece.typen.document.model.EphemeralPage] 는 건드리지 않는다 —
     * `overlays` 가 항상 빈 리스트(I-EP1)라 정규화 대상이 없다.
     */
    fun normalizedStacking(): Document {
        var changed = false
        val normalizedPages = pages.map { page ->
            if (page is PermanentPage) {
                val normalizedPage = page.normalizedStacking()
                if (normalizedPage !== page) changed = true
                normalizedPage
            } else {
                page
            }
        }
        return if (changed) Document(id = id, pages = normalizedPages, metadata = metadata) else this
    }

    /** 문서 안에 수식 Run 이 하나라도 있는가. */
    fun containsFormula(): Boolean = pages.any { page ->
        page is PermanentPage && page.flow.paragraphs.any { paragraph -> paragraph.runs.any { it.isFormula } }
    }
}
