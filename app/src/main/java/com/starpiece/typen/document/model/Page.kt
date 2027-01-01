package com.starpiece.typen.document.model

import kotlinx.serialization.Serializable
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings

/**
 * 페이지 (Page) — Page-First Domain Model 의 최상위 분류.
 *
 * [Document] 의 페이지 분류를 표현하는 sealed class 로, 두 자식만 갖습니다:
 * - [PermanentPage] — 사용자가 명시적으로 만든 페이지 또는 자동 생성 후 격상된 페이지.
 *   자기 [TextFlow] 흐름을 owner 로 가지며 자동 소멸되지 않습니다.
 * - [EphemeralPage] — LayoutEngine 이 boundary 초과 흐름을 표현하기 위해 자동 생성하는
 *   viewport 페이지. 자기 흐름이 없고 부모 [PermanentPage] 의 [TextFlow] 의 일부를
 *   [EphemeralPage.flowRange] 로 가리킵니다.
 *
 * # 격상 (Ephemeral → Permanent) 시 PageId 승계 정책
 *
 * 사용자 액션 (예: 페이지 손글씨 추가, 도형 삽입) 으로 EphemeralPage 가 PermanentPage 로
 * 격상될 때, **PageId 는 그대로 승계** 됩니다 (I-FP3, spec §5). 인스턴스 자체는 새 [PermanentPage] 로
 * 교체되지만 [id] 는 동일하므로, 외부 참조 (커서 / 선택 / Overlay 캐시 등) 의 PageId 기반
 * 안정성이 보장됩니다. 격상 알고리즘 자체의 본문 구현은 144-D (LayoutEngine) 책임.
 *
 * # 설계
 *
 * - Page 자식은 PermanentPage / EphemeralPage 2 종만 허용됩니다.
 * - Page 는 invariant 가 강한 entity sealed 로 `class` 계층을 사용합니다 (자식들도 `class`).
 * - 단일 인스턴스 invariant 는 자식의 `init` 블록에서, 관계 invariant (I-D / I-PP /
 *   I-EP2 / I-EP4 / I-TF1) 는 `DocumentValidator` 가 검증합니다.
 *
 * # invariant (자식 시점)
 *
 * - PermanentPage: I-D5 (`ephemeralPageIds` 중복 없음), I-P3 (`overlays` ElementId 유일)
 * - EphemeralPage: I-EP1 (`overlays.isEmpty`), I-P3 (자명 만족, 일관성 위해 검증)
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. 직렬화는 [kotlinx.serialization] 의 sealed class
 * polymorphism (`@SerialName` discriminator) 으로 수행됩니다. 자식 별 SerialName:
 * - PermanentPage → `"permanent"`
 * - EphemeralPage → `"ephemeral"`
 *
 * @property id 페이지 식별자 ([PageId], Document 안 유일 — I-D6).
 * @property pageSettings 페이지 레이아웃 설정 ([PageSettings]).
 * @property overlays Page-local 좌표계의 자유 배치 element 리스트 ([PageElement]).
 *
 * @see PermanentPage
 * @see EphemeralPage
 * @see PageElement
 * @see PageSettings
 * @see <a href="docs/Specs/domain-model/domain-model-spec.md">Domain Model spec §3.2 / §5.2</a>
 */
@Serializable
sealed class Page {
    abstract val id: PageId
    abstract val pageSettings: PageSettings
    abstract val overlays: List<PageElement>

    companion object {
        /**
         * [pageId] 의 1-based 평탄 페이지 번호 사상 산식 — 이 계산의 유일한 소유자다. `EphemeralPage` 포함 [pages] 순서상
         * 위치 + 1이며, 없으면 `null`(엄격 — clamp·직전값 대체 없음).
         *
         * 페이지 목록만 가진 쪽(현재 쪽 번호를 표시하는 화면)이 부른다. 문서를 가진 쪽은 [Document.pageNumberOf] 를 쓴다.
         * 산식을 다른 곳에서 다시 만들지 않는다.
         */
        fun pageNumberOf(pages: List<Page>, pageId: PageId): Int? =
            pages.indexOfFirst { it.id == pageId }.takeIf { it >= 0 }?.plus(1)
    }

    /** 이 페이지 overlay 의 획 · 이미지 원본 키 — [Document.bodyKeys] 와 같은 규칙의 페이지 하나 몫. */
    fun bodyKeys(): Set<BodyKey> {
        val keys = HashSet<BodyKey>()
        for (element in overlays) {
            when (element) {
                is StrokeElement -> keys += element.body
                is ImageElement -> keys += element.body
                // 원본을 문서 값 밖에 두지 않는 종류.
                is ShapeElement -> Unit
            }
        }
        return keys
    }
}
