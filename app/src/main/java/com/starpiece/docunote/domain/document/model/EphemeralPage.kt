package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import kotlinx.serialization.Contextual
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 일시 페이지 (EphemeralPage) — Page-First Domain Model.
 *
 * LayoutEngine 이 boundary 초과 흐름을 표현하기 위해 *자동 생성* 하는 viewport 페이지
 * 입니다. 다음의 두 핵심 특성을 갖습니다:
 *
 * - **자기 흐름 미보유**: EphemeralPage 는 [TextFlow] 인스턴스를 보유하지 않습니다. 부모
 *   [PermanentPage] 의 [PermanentPage.flow] 를 share 하고, 본 클래스의 [flowRange] 가
 *   가리키는 paragraph 슬라이스 (`flow.paragraphs[startParaIndex until endParaIndex]`)
 *   만 viewport 처럼 노출합니다.
 * - **overlay 0 강제**: EphemeralPage 는 자유 배치 element 를 보유할 수 없습니다 (I-EP1).
 *   사용자가 EphemeralPage 위에 손글씨 / 도형 / 이미지를 추가하면 *격상* (Ephemeral →
 *   Permanent) 이 발생하여, 그 시점에 새 [PermanentPage] 인스턴스가 본 [id] 를 승계받아
 *   교체됩니다 (I-FP3, 격상 알고리즘은 144-D 책임).
 *
 * # 부모 PermanentPage 와의 관계 ([com.starpiece.docunote.domain.document.validation.DocumentValidator] 영역)
 *
 * - **I-D3** (단일 부모): 본 [id] 는 **정확히 한** [PermanentPage.ephemeralPageIds] 안에
 *   등록되어야 합니다.
 * - **I-EP2** (pageSettings 부모 사본): 본 [pageSettings] 는 부모 PermanentPage 의
 *   pageSettings 와 동일해야 합니다 (값 사본).
 * - **I-EP4** (char-level 상한): `flowRange.endParaIndex <= 부모 paragraphs.size` 이며,
 *   `endParaIndex < paragraphs.size` 인 경우 `endCharInPara <= paragraphs[endParaIndex].textLength`,
 *   `endParaIndex == paragraphs.size` 인 경우 `endCharInPara == 0`. 동일 패턴이 start
 *   에도 적용됩니다 (spec §5.4). 본 클래스 단독으로 상한 검증 불가 ([flowRange] 자체는
 *   사전적 비교 I-EP3 만 검증). 부모 reference 가 있어야 가능 →
 *   [com.starpiece.docunote.domain.document.validation.DocumentValidator] 책임.
 *
 * # 설계
 *
 * - 본 클래스는 [Page] 의 자식 중 하나입니다.
 * - invariant 가 강한 entity 로 `class` 정의.
 * - 단일 인스턴스 invariant (I-EP1 / I-P3) 는 본
 *   `init` 블록에서, 관계 invariant (I-D3 / I-EP2 / I-EP4) 는
 *   [com.starpiece.docunote.domain.document.validation.DocumentValidator] 책임.
 *
 * # invariant (단일 인스턴스 — init 블록 검증)
 *
 * - **I-EP1** (`overlays.isEmpty()`): primary constructor `init` 검증, 위반 시
 *   [DomainInvariantViolation] (`invariantId = "I-EP1"`) throw. EphemeralPage 위에
 *   element 추가는 격상 (Ephemeral → Permanent) 으로만 가능.
 * - **I-P3** (`overlays` 의 [ElementId] 유일): I-EP1 만족 시 자명 만족이지만, 일관성을
 *   위해 명시적으로 검증합니다 (다중 위반 시 first-fail 정책 — I-EP1 이 먼저 throw 됨).
 * - **I-EP3** ([flowRange] 의 char-level 사전적 비교 — `(startParaIndex, startCharInPara) <=
 *   (endParaIndex, endCharInPara)` + 4 필드 non-negative): [FlowRange.init] 에서 자체 검증.
 * - **I-P6** (도형·이미지의 잉크 경계가 페이지 사각형 안): I-EP1 만족 시 자명 만족 (overlays 가
 *   비어있으므로). 별도 검증 0.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. 직렬화는 [kotlinx.serialization] sealed class
 * polymorphism (`@SerialName("ephemeral")` discriminator) 으로 수행됩니다.
 *
 * @property id 페이지 식별자 ([PageId], Document 안 유일 — I-D6). [Page.id] override.
 * @property pageSettings 페이지 레이아웃 설정 (부모 PermanentPage 의 사본 — I-EP2).
 *                        [Page.pageSettings] override.
 * @property overlays 자유 배치 element 리스트. **항상 빈 리스트** (I-EP1). [Page.overlays] override.
 * @property flowRange 부모 [PermanentPage.flow] 의 [TextFlow.paragraphs] 안에서 viewport
 *                     로 가리키는 char-level 범위. `(startParaIndex, startCharInPara)`
 *                     inclusive, `(endParaIndex, endCharInPara)` exclusive (사전적 비교 기준).
 *                     paragraph 한 페이지 초과 시 paragraph 안 char range 단위 viewport 표시.
 *
 *                     **지위**: 이 값은 이 인스턴스를 만든 엔진의 line 격자를 기준으로 절단된
 *                     측정 산출물이며, 표시 경계의 정본이 아니다. PDF·썸네일 export 와 화면
 *                     로드 진입점은 소비 시점에 자기 엔진으로 재-layout 한 산출을 렌더·install
 *                     대상으로 채택하므로 그 경로에서 이 필드는 대체되는 파생 힌트로만 쓰인다.
 *                     이 값을 만든 fit 생산측(`computeFitRangeForViewport`)과 이를 읽는 표시
 *                     슬라이스 소비측은 같은 함수
 *                     [com.starpiece.docunote.domain.layout.model.ParagraphLineLayout.findLineBoundaryIndex]
 *                     로 char 경계를 line 경계에 스냅한다 — 다른 격자로 이 값을 그대로 해석해야
 *                     하는 경로(예: 오래된 자식 chain 을 그대로 들고 있는 상태)에서도 소비측은
 *                     이 함수로 소비 격자의 line 경계에 스냅한다. wire 직렬화·`DnoteFormatVersion`
 *                     은 이 지위 변경과 무관하게 그대로다.
 *
 *                     **정준 DPI 도입 이후 격자 구분**: 정준 앱(측정 정준 DPI 상수로 layout 을
 *                     산출하는 앱 버전)이 만든 문서는 화면·PDF·썸네일 세 엔진이 같은 측정 격자를
 *                     쓰므로 이 값이 가리키는 line 경계가 전 엔진 공통이다. 반면 그 이전 앱
 *                     버전(엔진마다 다른 density 기반 DPI 로 측정)이 만든 문서는 이 값이 그
 *                     구 엔진 고유의 외래 격자일 수 있어, 위에서 말한 재-layout·스냅 경로가
 *                     여전히 필요하다.
 *
 * @see Page
 * @see PermanentPage
 * @see TextFlow
 * @see FlowRange
 * @see PageSettings
 * @see <a href="/Specs/domain-model/docunote-domain-model-spec">Domain Model Spec §3.4 / §5.4</a>
 */
@Serializable
@SerialName("ephemeral")
class EphemeralPage(
    override val id: PageId,
    override val pageSettings: PageSettings,
    override val overlays: List<@Contextual PageElement>,
    val flowRange: FlowRange
) : Page() {

    init {
        // I-EP1: overlays 는 항상 빈 리스트 (사용자 element 추가는 격상으로만 가능)
        if (overlays.isNotEmpty()) {
            throw DomainInvariantViolation(
                message = "EphemeralPage.overlays must be empty " +
                        "(page=${id.raw}, overlays.size=${overlays.size}). " +
                        "Adding element promotes Ephemeral → Permanent (I-FP3).",
                invariantId = "I-EP1"
            )
        }

        // I-P3: overlays 의 ElementId 유일 — I-EP1 만족 시 자명 만족이지만,
        // 일관성을 위해 검증 (first-fail 정책에 따라 I-EP1 위반 시 본 검증은 도달 안 함).
        val overlayDuplicates = overlays
            .map { it.id }
            .groupingBy { it }
            .eachCount()
            .filterValues { it > 1 }
            .keys
        if (overlayDuplicates.isNotEmpty()) {
            throw DomainInvariantViolation(
                message = "EphemeralPage.overlays must have unique ElementIds " +
                        "(page=${id.raw}, duplicates: ${overlayDuplicates.map { it.raw }})",
                invariantId = "I-P3"
            )
        }
    }
}
