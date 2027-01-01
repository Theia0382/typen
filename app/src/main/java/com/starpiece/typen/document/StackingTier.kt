package com.starpiece.typen.document

import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.StrokeElement

/**
 * [PageElement] 종류가 속하는 겹침 층 — 화면·PDF·hit-test 가 공유하는 합성 1차 키.
 *
 * 겹침 층은 두 층으로 나뉜다: 도형·이미지 층([GRAPHICS])이 아래, 손글씨 층([HANDWRITING])
 * 이 위 — 손글씨는 항상 도형·이미지 위에 그려진다. 합성 순서(`inCompositionOrder`)는 이 층
 * 값을 1차 키로 쓴다. 첫 선택 hit 에서 어떤 element 가 후보인지는 층이 아니라 hit 소비자의
 * 후보 술어(`ElementControllerSet`)가 정한다 — 손글씨는 후보가 아니어서, 위에 있어도 그 아래
 * 도형·이미지의 첫 선택을 가리지 않는다.
 *
 * [zOrder] 는 [PageElement.zOrder] 필드에 그대로 실리는 값이다 — 같은 층 안 순서는
 * [PageElement] 를 보유하는 리스트(`PermanentPage.overlays`)의 배열 순서가 정한다.
 * 숫자 값의 권위는 이 enum 항목들 하나뿐이고, type → 층 분류의 권위는 [of] 하나뿐이다.
 *
 * @property zOrder 이 층에 속하는 모든 [PageElement] 가 공유하는 [PageElement.zOrder] 값.
 */
enum class StackingTier(val zOrder: Int) {
    /** 도형·이미지 층 — 겹침 순서상 아래. */
    GRAPHICS(0),

    /** 손글씨 층 — 겹침 순서상 위. */
    HANDWRITING(1);

    companion object {
        /**
         * [element] 의 런타임 타입으로부터 그 겹침 층을 판정한다.
         *
         * `when` 은 [PageElement] sealed 자식 전체를 다루며 `else` 가 없다 — 새 자식 타입이
         * 추가되면 이 함수가 그 타입의 층을 정하지 않는 한 컴파일이 실패한다.
         *
         * @return [element] 가 속하는 겹침 층.
         * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
         */
        fun of(element: PageElement): StackingTier = when (element) {
            is StrokeElement -> HANDWRITING
            is ShapeElement, is ImageElement -> GRAPHICS
        }
    }
}
