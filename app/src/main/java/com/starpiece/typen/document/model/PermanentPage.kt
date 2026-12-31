package com.starpiece.typen.document.model

import com.starpiece.typen.document.DomainInvariantViolation
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.StackingTier
import kotlinx.serialization.Contextual
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 영구 페이지 (PermanentPage) — Page-First Domain Model.
 *
 * 사용자가 명시적으로 만든 페이지 또는 [EphemeralPage] 가 사용자 액션으로 격상된 페이지
 * 입니다. 다음의 두 핵심 특성을 갖습니다:
 *
 * - **자기 흐름 owner**: 본 페이지가 [flow] 를 instance identity 기준으로 단독 소유합니다
 *   (I-TF1). 같은 [TextFlow] 인스턴스가 두 개 이상의 PermanentPage 에 reference 될 수 없습니다 ([com.starpiece.typen.document.model.DocumentValidator] 검증).
 * - **자동 소멸 안 됨**: LayoutEngine 의 흐름 재계산 결과로 자동 폐기되지 않습니다.
 *   사용자가 명시적으로 삭제하기 전까지 잔존합니다.
 *
 * 본 PermanentPage 의 [flow] 는 0..n 개의 자식 [EphemeralPage] 들에 의해 share 되며,
 * 자식 EphemeralPage 들의 [PageId] 는 본 클래스의 [ephemeralPageIds] 에 정렬된 순서로
 * 등록됩니다 (I-D4 — Document.pages 안 자식 EphemeralPage 의 등장 순서와 일치,
 * [com.starpiece.typen.document.model.DocumentValidator] 검증).
 *
 * # 격상 시 PageId 승계
 *
 * EphemeralPage 가 사용자 액션으로 격상될 때 [id] 는 그대로 승계되어 외부 참조 안정성
 * 을 보장합니다 (I-FP3, [Page] KDoc 참조). 격상 알고리즘 본문은 144-D 책임.
 *
 * # 설계
 *
 * - 본 클래스는 [Page] 의 자식 중 하나입니다.
 * - invariant 가 강한 entity 로 `class` 정의.
 * - 단일 인스턴스 invariant (I-D5 / I-P3) 는 본
 *   `init` 블록에서 검증, 관계 invariant (I-D2 / I-D3 / I-D4 / I-D6 / I-PP2 / I-PP3 /
 *   I-PP4 / I-EP2 / I-EP4 / I-TF1 등) 는 [com.starpiece.typen.document.model.DocumentValidator] 책임.
 *
 * # invariant (단일 인스턴스 — init 블록 검증)
 *
 * - **I-D5** (`ephemeralPageIds` 중복 없음): primary constructor `init` 검증, 위반 시
 *   [DomainInvariantViolation] (`invariantId = "I-D5"`) throw.
 * - **I-P3** (`overlays` 의 [ElementId] 유일): primary constructor `init` 검증, 위반 시
 *   [DomainInvariantViolation] (`invariantId = "I-P3"`) throw.
 * - **I-PP1** (`flow` 항상 존재): nullable 아닌 [TextFlow] 타입으로 컴파일 시점 보장
 *   (별도 init 검증 0).
 * - **I-P6** (도형·이미지의 잉크 경계([PageElement.inkBoundsEmu] — 표시 rect 를 선 잉크 돌출만큼 넓힌 경계)는
 *   페이지 사각형 안 — 페이지보다 큰 축은 페이지를 덮음):
 *   모델 검증이 아니라 UI 발행 경계에서 집행한다 — 조작 커밋과 스타일 변경 커밋
 *   (`ElementTransformController`), 도형 그리기 확정(`ShapeViewModel`), 용지 변경 명령(`translatedIntoPage`),
 *   이미지 삽입 배치 확정(`ImageViewModel` — `ImagePlacement`)이 페이지 안으로 들인다. 생성자·로드는
 *   보정·검증하지 않는다.
 *   손글씨는 페이지와 부분 교차를 허용하며 용지 변경으로 완전히 밖에 놓일 수 있다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. 직렬화는 [kotlinx.serialization] sealed class
 * polymorphism (`@SerialName("permanent")` discriminator) 으로 수행됩니다.
 *
 * @property id 페이지 식별자 ([PageId], Document 안 유일 — I-D6). [Page.id] override.
 * @property pageSettings 페이지 레이아웃 설정 ([PageSettings]). [Page.pageSettings] override.
 * @property overlays Page-local 좌표계 자유 배치 element 리스트. [Page.overlays] override.
 * @property flow 본 페이지가 owner 인 텍스트 흐름 ([TextFlow]). 0..n 자식 EphemeralPage
 *                들이 share. nullable 아님 (I-PP1).
 * @property ephemeralPageIds 본 페이지의 자식 EphemeralPage 들의 [PageId] 리스트. 정렬된
 *                            순서 (Document.pages 안 등장 순서와 동일, I-D4). 기본값
 *                            `emptyList()` (자식 없음).
 *
 * @see Page
 * @see EphemeralPage
 * @see TextFlow
 * @see PageSettings
 * @see <a href="docs/Specs/domain-model/domain-model-spec.md">Domain Model spec §3.3 / §5.3</a>
 */
@Serializable
@SerialName("permanent")
class PermanentPage(
    override val id: PageId,
    override val pageSettings: PageSettings,
    override val overlays: List<@Contextual PageElement>,
    val flow: TextFlow,
    val ephemeralPageIds: List<PageId> = emptyList()
) : Page() {

    init {
        // I-D5: ephemeralPageIds 중복 없음
        val ephemeralDuplicates = ephemeralPageIds
            .groupingBy { it }
            .eachCount()
            .filterValues { it > 1 }
            .keys
        if (ephemeralDuplicates.isNotEmpty()) {
            throw DomainInvariantViolation(
                message = "PermanentPage.ephemeralPageIds must have unique PageIds " +
                        "(page=${id.raw}, duplicates: ${ephemeralDuplicates.map { it.raw }})",
                invariantId = "I-D5"
            )
        }

        // I-P3: overlays 의 ElementId 유일
        val overlayDuplicates = overlays
            .map { it.id }
            .groupingBy { it }
            .eachCount()
            .filterValues { it > 1 }
            .keys
        if (overlayDuplicates.isNotEmpty()) {
            throw DomainInvariantViolation(
                message = "PermanentPage.overlays must have unique ElementIds " +
                        "(page=${id.raw}, duplicates: ${overlayDuplicates.map { it.raw }})",
                invariantId = "I-P3"
            )
        }
    }

    /**
     * 이 [PermanentPage] 의 `overlays` 를 정규화한 새 [PermanentPage] 를 반환한다.
     *
     * 모든 원소의 `zOrder` 가 이미 [StackingTier.of] 값과 같으면 [this] 를 그대로 반환한다.
     * 아니면 `overlays` 를 [PageElement.inCompositionOrder] (구 실효 순서, 옛 `zOrder` 오름차순 stable)로
     * 정렬한 뒤, 각 원소를 [com.starpiece.typen.document.model.PageElement.withZOrder]
     * 로 자기 겹침 층 값으로 재배정한다 — `zOrder` 가 이미 목표 값인 원소는 `withZOrder` 가
     * 그 인스턴스를 그대로 돌려준다.
     */
    fun normalizedStacking(): PermanentPage {
        val alreadyNormalized = overlays.all { it.zOrder == StackingTier.of(it).zOrder }
        if (alreadyNormalized) return this

        val normalizedOverlays = PageElement.inCompositionOrder(overlays)
            .map { it.withZOrder(StackingTier.of(it).zOrder) }

        return PermanentPage(
            id = id,
            pageSettings = pageSettings,
            overlays = normalizedOverlays,
            flow = flow,
            ephemeralPageIds = ephemeralPageIds
        )
    }
}
