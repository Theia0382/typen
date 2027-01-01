package com.starpiece.typen.domain.image

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ElementPagePlacement

/**
 * 이미지 삽입 배치 산식 — 원본 크기 환산과 "누른 점 + 대상 페이지 → 삽입 사각형" 산출의 단일 권위.
 *
 * 이미지를 삽입할 때 화면에 보이는 미리보기(고스트)와 실제로 문서에 들어가는 사각형은 둘 다 이 object 의
 * [place] 한 함수로 만들어야 한다 — 같은 함수, 같은 입력이어야 미리보기와 삽입 결과가 어긋나지 않는다.
 *
 * # 원본 크기 ([naturalSize])
 *
 * 이미지 픽셀 크기를 고정 DPI [NATURAL_SIZE_DPI] 로 EMU 환산한 원점 사각형이다 — 기기 화면 밀도 · 표시 크기 설정과
 * 무관하므로 같은 이미지는 어느 기기에서 넣어도 같은 크기다. 환산은 [Px.toEmu](Float 곱 뒤 버림)
 * 하나로만 한다 — 호출자는 이 값을 한 번 구해 보관하고 [place] 에 넘긴다.
 *
 * # 삽입 사각형 ([place])
 *
 * 1. **본문 맞춤** — 원본 크기가 대상 페이지 본문 영역(contentArea)보다 크면 비율을 유지해 본문 영역
 *    안으로 줄인다. 작으면 그대로 둔다(확대하지 않는다) — ADR-0166. 맞춤 기준은 본문 영역 중 페이지 안에
 *    있는 부분이다 — 여백은 합만 페이지보다 작으면 되고 한 변이 음수일 수 있어(그런 여백을 담은 파일)
 *    본문 영역이 페이지 밖으로 나갈 수 있기 때문이다. 페이지 안에 본문 영역이 조금도 없으면 페이지
 *    전체를 기준으로 삼는다.
 * 2. **중심 배치** — 사각형의 중심을 [place] 의 `center` 에 둔다(정수 나눗셈).
 * 3. **페이지 안으로** — 사각형이 페이지 사각형을 벗어나면 [ElementPagePlacement.translationInto] 만큼
 *    평행 이동한다. 벗어난 축만 움직이고 다른 축은 `center` 를 따른다. 맞춤 뒤 사각형은 맞춤 기준(페이지
 *    안)보다 크지 않으므로 항상 페이지 안에 온전히 들어간다.
 *
 * [ElementPagePlacement] 는 도형·이미지의 잉크 경계(선 두께·테두리까지 넓힌 경계)를 받는 산식이다. 새로
 * 삽입하는 이미지는 테두리가 없고(기본 스타일의 테두리는 null) 회전·crop 도 없으므로 삽입 사각형이 곧
 * 표시 경계이자 잉크 경계다 — 그래서 사각형을 그대로 넘긴다.
 *
 * # 좌표
 *
 * 모든 사각형과 점은 대상 페이지 기준 page-local EMU 다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. 맞춤은 정수 교차곱으로 판정해 부동소수 비교가 없다.
 */
object ImagePlacement {

    /**
     * 원본 크기 환산 DPI — 기기 · 표시 크기 설정과 무관한 고정값 96(CSS px 관례, ADR-0269). 화면 · PDF · 썸네일
     * 래스터 DPI 나 텍스트 측정 정준 DPI 와 값이 같거나 비슷해도 역할이 다른 별개 권위다 — 서로 참조하지 않는다.
     *
     * 914,400 ÷ 96 = 9,525 EMU/px 로 정수다. 긴 변 상한(2,048 px) 안에서는 곱이 2²⁴ 이하인 픽셀 수(1,761 이하)와 짝수
     * 픽셀 수의 Float 곱이 정확하고, 그보다 큰 홀수 픽셀 수는 Float 반올림으로 정확한 곱과 1 EMU 다르다(예: 2,047 px →
     * 19,497,676 EMU). Float 연산이 IEEE 754 단정도라 같은 픽셀 수는 어느 기기에서도 같은 값이다.
     */
    const val NATURAL_SIZE_DPI: Float = 96f

    /**
     * 이미지의 원본 크기 — 픽셀 크기를 [NATURAL_SIZE_DPI] 로 EMU 환산한 원점 사각형 `(0, 0, 폭, 높이)`.
     *
     * 각 축은 [Px.toEmu] 결과다 — 픽셀 1 당 9,525 EMU 라 1 px 이상이면 축마다 9,525 EMU 이상이다.
     *
     * @param widthPixels 이미지 픽셀 너비 (1 이상).
     * @param heightPixels 이미지 픽셀 높이 (1 이상).
     * @return 원점 사각형 (page-local EMU).
     * @throws IllegalArgumentException 픽셀 크기가 1 미만인 경우.
     */
    fun naturalSize(widthPixels: Int, heightPixels: Int): RectEMU {
        require(widthPixels >= 1) { "widthPixels must be >= 1 (got $widthPixels)" }
        require(heightPixels >= 1) { "heightPixels must be >= 1 (got $heightPixels)" }

        val widthEmu = Px(widthPixels.toFloat()).toEmu(NATURAL_SIZE_DPI)
        val heightEmu = Px(heightPixels.toFloat()).toEmu(NATURAL_SIZE_DPI)
        return RectEMU(left = Emu.ZERO, top = Emu.ZERO, right = widthEmu, bottom = heightEmu)
    }

    /**
     * 삽입 사각형 — [natural] 을 [contentArea] 에 맞춰 줄이고(확대 없음), 중심을 [center] 에 둔 뒤
     * [page] 안으로 평행 이동한다(클래스 KDoc).
     *
     * [center] 는 페이지 밖(음수 포함)이어도 그대로 받는다 — 포인터가 페이지 옆(교차축 회색)이나 문서 주축 범위 밖에
     * 있을 때의 중심이 그렇게 온다. 그 경우 벗어난 축만 페이지 변에 붙고 다른 축은 [center] 를 따른다.
     *
     * @param natural [naturalSize] 가 낸 원점 사각형 (`left == top == 0`, 폭·높이 1 이상).
     * @param center 삽입 사각형의 중심 (page-local EMU).
     * @param page 대상 페이지 사각형 (page-local EMU).
     * @param contentArea 대상 페이지 본문 영역 (page-local EMU, 폭·높이 1 이상). [page] 밖으로 나간
     *   부분은 맞춤 기준에서 뺀다(클래스 KDoc 1단계).
     * @param placement 페이지 안으로 옮기는 이동량 산식 (3단계).
     * @return 페이지 안에 온전히 들어간 삽입 사각형 (page-local EMU).
     * @throws IllegalArgumentException 입력이 위 계약을 어긴 경우.
     */
    fun place(
        natural: RectEMU,
        center: PointEMU,
        page: RectEMU,
        contentArea: RectEMU,
        placement: ElementPagePlacement,
    ): RectEMU {
        require(natural.left == Emu.ZERO && natural.top == Emu.ZERO) { "natural must be an origin rect (got $natural)" }
        require(natural.width.value >= 1L && natural.height.value >= 1L) { "natural must be at least 1 EMU per axis (got $natural)" }
        require(contentArea.width.value >= 1L && contentArea.height.value >= 1L) {
            "contentArea must be at least 1 EMU per axis (got $contentArea)"
        }

        val fitBox = contentAreaWithinPage(contentArea, page)
        val (width, height) = fittedSize(natural.width, natural.height, fitBox.width, fitBox.height)

        val left = center.x - width / 2
        val top = center.y - height / 2
        val centered = RectEMU(left = left, top = top, right = left + width, bottom = top + height)

        val shift = placement.translationInto(centered, page)
        return centered.offset(shift.x, shift.y)
    }

    /**
     * 맞춤 기준 — [contentArea] 와 [page] 의 교집합([RectEMU.intersect]). 교집합이 한 축이라도 1 EMU
     * 미만이면([RectEMU.isEmpty] — 본문 영역이 페이지 밖에만 있음) [page] 전체다.
     */
    private fun contentAreaWithinPage(contentArea: RectEMU, page: RectEMU): RectEMU =
        contentArea.intersect(page).takeUnless { it.isEmpty() } ?: page

    /**
     * 본문 맞춤 크기 — 두 축 모두 본문 이하면 그대로, 아니면 더 좁은 쪽 비율의 축을 본문 경계에 정확히
     * 맞추고 다른 축은 같은 비율로 버림(최소 1)한다. 비율 비교는 교차곱(`cw × h` 대 `ch × w`)이다.
     * 곱의 한 인자는 본문 치수(용지 상한 1,500 mm = 54,000,000 EMU 이하), 다른 인자는 원본 크기다 — 원본
     * 크기가 약 1.7 × 10¹¹ EMU(약 4.7 km) 미만이면 곱이 Long 범위 안이다.
     */
    private fun fittedSize(w: Emu, h: Emu, cw: Emu, ch: Emu): FittedSize {
        if (w <= cw && h <= ch) return FittedSize(w, h)
        return if (cw.value * h.value <= ch.value * w.value) {
            // 폭이 제한 축 — 폭을 본문 폭에 맞춘다.
            FittedSize(cw, Emu((h.value * cw.value / w.value).coerceAtLeast(1L)))
        } else {
            // 높이가 제한 축 — 높이를 본문 높이에 맞춘다.
            FittedSize(Emu((w.value * ch.value / h.value).coerceAtLeast(1L)), ch)
        }
    }

    /** [fittedSize] 의 결과 — 맞춘 폭 · 높이 (EMU). */
    private data class FittedSize(val width: Emu, val height: Emu)
}
