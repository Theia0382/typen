package com.starpiece.docunote.domain.layout.engine

import com.starpiece.docunote.domain.document.inCompositionOrder
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * overlay hit test — 합성 순서의 역순으로 후보 술어를 만족하는 최상위 element 를 찾는다 (LayoutEngine
 * Spec §11.2 — 책임 H, ADR-0133). 레이아웃 상태를 쓰지 않는 순수 함수다.
 */
internal object OverlayHitTest {

    /**
     * LayoutEngine Spec §11.2 — overlay (PageElement) hit test
     * (Page-local PointEMU → 합성 순서 최상위 후보).
     *
     * # 책임 (합성 역순 + 후보 한정 + 첫 hit)
     *
     * 사용자 좌표 [pointPageLocal] 이 자유 배치 element ([PageElement]) 에 hit 했는지 검사.
     * [inCompositionOrder] 결과를 뒤집어(합성 순서 최상위부터) [isCandidate] 를 만족하는
     * element 중 첫 hit element 를 반환한다 — 후보가 아닌 element 는 그 자체가 위에 있어도
     * 그 아래 후보의 hit 를 막지 않는다.
     *
     * # EphemeralPage 처리 (I-EP1)
     *
     * EphemeralPage 의 overlays 는 항상 빈 list (I-EP1) 이므로 EphemeralPage 의 hit test 는
     * 항상 null 반환 (spec §11.2 정합).
     *
     * # 정밀 hit test 위임 (spec §11.2)
     *
     * 본 메서드는 element 의 단순 [PageElement.bounds] 검사만 수행. element 자체의 정밀 hit
     * test (예: Stroke 의 path 안 hit / Image 의 alpha 채널 검사) 는 호출자 (Editor) 영역.
     *
     * @param document hit test 대상 Document
     * @param pageId hit test 대상 Page 의 PageId
     * @param pointPageLocal Page-local EMU 좌표
     * @param isCandidate 선택 가능 여부 판정 — 참인 element 만 hit 후보로 삼는다.
     * @return hit 한 [PageElement] (합성 순서 최상위 후보) 또는 null (Page 미발견 / EphemeralPage /
     *         어떤 후보의 bounds 에도 hit 안 함)
     */
    fun hitTestOverlay(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU,
        isCandidate: (PageElement) -> Boolean
    ): PageElement? {
        // 1. Page 식별
        val page = document.pages.firstOrNull { it.id == pageId } ?: return null

        // 2. EphemeralPage 분기 — overlays 항상 빈 list (I-EP1) → null
        if (page is EphemeralPage) return null

        // 3. PermanentPage 분기 — overlays 의 합성 순서 역순에서 후보 중 첫 hit 반환
        val permanentPage = page as? PermanentPage ?: return null
        return permanentPage.overlays
            .inCompositionOrder()
            .asReversed()
            .firstOrNull { element ->
                if (!isCandidate(element)) return@firstOrNull false
                // transform 보유 type (Shape/Image) 은 탭점을 element 의 변환으로 역변환한 뒤
                // raw bounds.contains 로 검사한다. 회전·이동·스케일된 element 의 화면상 가시
                // 위치를 정확히 hit 하기 위함 (회전 사각형 → 역회전 환원).
                // PageElement sealed interface 는 transform 을 노출하지 않으므로 구체 type 으로
                // narrowing 한다. 역변환 산식 (inverseApplyWithBounds) 의 pivot 은 element.bounds
                // 중심이다. ShapeElement 는 bounds ≈ geometry.calculateBounds() (RectEMU.EPSILON 이내)
                // 이고 handle 경로도 bounds 중심이라 ≤1 EMU 동치. crop 이 적용된 ImageElement 도
                // handle·committed 렌더·first-select 판정이 모두 가시 crop-window 중심(bounds 중심)
                // pivot 으로 통일되어 있어, off-center crop 이미지의 body 재선택이 렌더와 정합한다.
                // isIdentity() 변환은 point 를 그대로 반환하므로 미변환 element 는 raw contains 와 동치.
                // 종류별 갈래는 포괄 갈래 없이 쓴다 — 새 PageElement 종류는 여기서 변환 보유
                // 여부를 정해야 컴파일된다(element 종류 추가 가이드: Wiki /Guidelines/element종류추가가이드).
                val testPoint = when (element) {
                    is ShapeElement ->
                        element.transform.inverseApplyWithBounds(pointPageLocal, element.bounds)
                    is ImageElement ->
                        element.transform.inverseApplyWithBounds(pointPageLocal, element.bounds)
                    is StrokeElement -> pointPageLocal   // transform 미보유 → raw
                }
                element.bounds.contains(testPoint.x, testPoint.y)
            }
    }
}
