package com.starpiece.docunote.presentation.compose.screens.model

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.presentation.layout.screenLengthToContentPx
import com.starpiece.docunote.presentation.layout.screenLengthToPageLocalEmu
import com.starpiece.docunote.presentation.rendering.ResolvedCropChrome
import com.starpiece.docunote.presentation.rendering.ResolvedHandleChrome

/**
 * element(도형·이미지) 선택 핸들·테두리·crop 마크·context menu gap 의 화면 dp 규격 — 단일
 * 진실 공급원(SSoT). 화면 배율(zoom)과 무관하게 화면상 항상 같은 크기로 보이고 잡힌다.
 *
 * pixel 환산은 소비자가 각자의 [Density] 로 직접 수행하지 않고 이 파일의 [elementHandleChrome] ·
 * [elementCropChrome] 를 거친다 — 환산식(dp → content px, dp → EMU)이 한 곳에서만 바뀌게 한다.
 */
internal object ElementHandleMetrics {

    /**
     * 핸들 원의 path 반지름(dp) — 원 중심에서 테두리 **중심선**까지의 거리다.
     *
     * 눈에 보이는 바깥 반지름은 이 값이 아니다 — 테두리는 path 를 가운데 두고 안팎으로 반씩
     * 얹히므로 [HANDLE_STROKE_WIDTH_DP] 의 절반만큼 더 바깥까지 칠해진다. 원 **바깥**을 비워야
     * 하는 산식은 이 값이 아니라 [HANDLE_VISIBLE_OUTER_RADIUS_DP] 를 쓴다.
     */
    const val HANDLE_RADIUS_DP: Float = 8f

    /** 핸들 원 테두리 두께(dp) — path 를 가운데 두고 안팎으로 절반씩 얹힌다. */
    const val HANDLE_STROKE_WIDTH_DP: Float = 2f

    /** 선택 bounding box 테두리 두께(dp). */
    const val BOUNDS_BORDER_STROKE_WIDTH_DP: Float = 1.5f

    /** crop 미리보기 외곽선 두께(dp). */
    const val CROP_OUTLINE_STROKE_WIDTH_DP: Float = 1.5f

    /** crop 꼭짓점 L 자 마크의 팔 길이(dp). 변 중점 막대 길이는 [CROP_EDGE_MARK_LENGTH_DP]. */
    const val CROP_MARK_LENGTH_DP: Float = 16f

    /** crop 모서리 L자 마크 두께(dp). */
    const val CROP_MARK_THICKNESS_DP: Float = 3f

    /**
     * crop 마크 뒤 흰 반투명 원의 반지름(dp) — 꼭짓점 L 자(팔 길이 [CROP_MARK_LENGTH_DP])를 덮는 크기.
     */
    const val CROP_MARK_BACKDROP_RADIUS_DP: Float = 14f

    /**
     * crop 변 중점 막대 길이(dp) — 마크 뒤 원의 지름([CROP_MARK_BACKDROP_RADIUS_DP] 의 두 배). 막대가 원을 가로질러 변 방향이
     * 원 밖까지 읽힌다. 원 반지름에서 파생하므로 원 크기를 바꾸면 함께 움직인다.
     */
    const val CROP_EDGE_MARK_LENGTH_DP: Float = 2f * CROP_MARK_BACKDROP_RADIUS_DP

    /**
     * 핸들 hit 판정 반경(dp) — 시각 크기와 별개로 넉넉한 터치 타깃을 보장한다.
     *
     * [SelectionHandleMetrics.HIT_RADIUS_DP] 도 같은 근거(Material 최소 터치 타깃 48 dp, 반경 =
     * 지름의 절반)에서 같은 24 dp 지만 별개 상수다 — 텍스트 선택 핸들(선택 rect 하단에 드리우는
     * 지름 25 dp 물방울 1쌍)과 element 핸들(bounding box 위의 반지름 8 dp 원 최대 9개, 한
     * element 에 훨씬 밀집한다)은 서로 다른 UI 객체의 서로 다른 계약이며, 값이 같다는 사실이
     * 코드가 소유한 지식은 아니다(외부 가이드라인이 근거다). 하나를 조정해도(예: element 핸들만
     * 28 dp 로) 다른 하나가 조용히 함께 움직이지 않도록 두 상수를 독립적으로 둔다.
     */
    const val HIT_RADIUS_DP: Float = 24f

    /** 회전 핸들이 bounding box 상단 중앙에서 떨어져 놓이는 화면 오프셋(dp). */
    const val ROTATION_HANDLE_OFFSET_DP: Float = 40f

    /**
     * 회전 핸들 원 바깥에 남기는 순수 여백(dp) — [MENU_TOP_GAP_DP] 산식의 구성 요소.
     *
     * [TEXT_CONTEXT_MENU_HANDLE_CLEARANCE_MARGIN_DP] 와 값이 같지만 별개 상수다 — 그 값은
     * 물방울 핸들 하단 곡선과 메뉴 카드 상단 모서리 사이 여백이고, 이 값은 회전 핸들 원 전체를
     * 비우는 여백이다. 소유 UI 객체가 다르므로 한쪽만 조정될 수 있다.
     */
    const val MENU_GAP_MARGIN_DP: Float = 4f

    /**
     * 핸들 원이 화면에서 실제로 차지하는 **시각 바깥 반지름**(dp) = path 반지름 + 테두리 바깥 절반.
     *
     * 테두리는 path 를 가운데 두고 안팎으로 반씩 얹히므로, 칠해지는 원의 바깥 끝은
     * [HANDLE_RADIUS_DP](8) 가 아니라 여기에 [HANDLE_STROKE_WIDTH_DP] 의 절반(1)을 더한 9 dp 다.
     * 핸들 원 바깥에 여백을 남기는 산식([MENU_TOP_GAP_DP] · [MENU_BOTTOM_GAP_DP])이 path 반지름만
     * 쓰면 그 절반만큼 여백이 잠식되어, 의도한 [MENU_GAP_MARGIN_DP] 중 1 dp 가 테두리에 먹힌다 —
     * 실제로 그 누락 때문에 메뉴 카드 하단과 회전 핸들 원의 보이는 끝 사이 여백이 4 dp 가 아니라
     * 3 dp 로 렌더됐다(실기기 세 배율 실측 2.83 / 3.06 / 3.58 dp).
     *
     * 렌더는 [HANDLE_RADIUS_DP] 를 그대로 쓴다 — Canvas 는 path 반지름을 받아 그리고 테두리를 스스로
     * 얹으므로, 이 값은 "비워야 하는 영역" 을 계산하는 쪽만 쓴다.
     */
    private const val HANDLE_VISIBLE_OUTER_RADIUS_DP: Float =
        HANDLE_RADIUS_DP + HANDLE_STROKE_WIDTH_DP / 2f

    /**
     * element context menu 상단 anchor 가 bounding box 상단에서 물러나는 화면 여백(dp).
     *
     * 회전 핸들 원이 보이는 범위 전체(오프셋 + 시각 바깥 반지름)에 순수 여백을 더한 합성값 —
     * 회전 핸들이 상단에만 존재하는 비대칭이 이 상수 하나로 표현된다. 이 산식(오프셋 + 시각 바깥
     * 반지름 + 여백)의 유일한 보유처이며, 소비자·테스트는 이 값을 리터럴로만 비교한다(산식을
     * 재구성하지 않는다).
     */
    const val MENU_TOP_GAP_DP: Float =
        ROTATION_HANDLE_OFFSET_DP + HANDLE_VISIBLE_OUTER_RADIUS_DP + MENU_GAP_MARGIN_DP

    /**
     * element context menu 하단 anchor 가 bounding box 하단에서 물러나는 화면 여백(dp).
     *
     * 하단에는 회전 핸들이 없으므로 핸들 원의 시각 바깥 반지름과 순수 여백만 합한다 —
     * [MENU_TOP_GAP_DP] 보다 작은 비대칭이 회전 핸들의 존재 여부에서 직접 나온다. 시각 바깥
     * 반지름을 쓰는 근거는 상단과 같다([HANDLE_VISIBLE_OUTER_RADIUS_DP]) — 하단 모서리 핸들도
     * 테두리 바깥 절반만큼 bounding box 아래로 더 칠해지기 때문이다.
     */
    const val MENU_BOTTOM_GAP_DP: Float = HANDLE_VISIBLE_OUTER_RADIUS_DP + MENU_GAP_MARGIN_DP
}

/** [dp] 값을 이 [Density] 로 px 화한 뒤 표시 시점 [scale] 로 역보정해([screenLengthToContentPx]), 화면에서 dp 크기로 고정되는 content px 를 낸다. */
private fun Density.contentPx(dp: Float, scale: Float): Float = screenLengthToContentPx(dp.dp.toPx(), scale)

/**
 * element 선택 핸들·bounding box 테두리의 화면 dp 규격을 표시 시점 [scale] 로 역보정해
 * [ResolvedHandleChrome] 으로 해상한다.
 *
 * 반지름·테두리 두께는 `dp → content px`(÷ [scale])이고, 회전 핸들 오프셋은 좌표이므로
 * `dp → 화면 px → page-local EMU`([screenLengthToPageLocalEmu])로 해상해 px 가 아닌 EMU 를 낸다 —
 * 렌더가 그리는 회전 핸들 위치와 hit 판정이 읽는 회전 핸들 위치가 같은 좌표 공간·같은 값을
 * 공유하게 하는 지점이다.
 *
 * @param density 호출부(Composable draw scope)의 화면 밀도.
 * @param scale 표시 시점 viewport 배율(> 0).
 * @param dpi 화면 DPI(EMU 환산에 필요).
 * @return 화면에서 dp 크기로 고정되는 해상된 규격.
 */
internal fun elementHandleChrome(density: Density, scale: Float, dpi: Float): ResolvedHandleChrome =
    ResolvedHandleChrome(
        handleRadiusPx = density.contentPx(ElementHandleMetrics.HANDLE_RADIUS_DP, scale),
        handleStrokeWidthPx = density.contentPx(ElementHandleMetrics.HANDLE_STROKE_WIDTH_DP, scale),
        boundsBorderStrokeWidthPx = density.contentPx(ElementHandleMetrics.BOUNDS_BORDER_STROKE_WIDTH_DP, scale),
        rotationHandleOffsetEmu = screenLengthToPageLocalEmu(
            screenPx = with(density) { ElementHandleMetrics.ROTATION_HANDLE_OFFSET_DP.dp.toPx() },
            scale = scale,
            dpi = dpi
        )
    )

/**
 * crop 미리보기 외곽선·모서리 마크의 화면 dp 규격을 표시 시점 [scale] 로 역보정해
 * [ResolvedCropChrome] 으로 해상한다.
 *
 * crop chrome 값은 전부 그려지는 길이(px)이고 좌표가 아니므로 `dpi` 가 필요 없다.
 *
 * @param density 호출부(Composable draw scope)의 화면 밀도.
 * @param scale 표시 시점 viewport 배율(> 0).
 * @return 화면에서 dp 크기로 고정되는 해상된 규격.
 */
internal fun elementCropChrome(density: Density, scale: Float): ResolvedCropChrome =
    ResolvedCropChrome(
        outlineStrokeWidthPx = density.contentPx(ElementHandleMetrics.CROP_OUTLINE_STROKE_WIDTH_DP, scale),
        markLengthPx = density.contentPx(ElementHandleMetrics.CROP_MARK_LENGTH_DP, scale),
        edgeMarkLengthPx = density.contentPx(ElementHandleMetrics.CROP_EDGE_MARK_LENGTH_DP, scale),
        markThicknessPx = density.contentPx(ElementHandleMetrics.CROP_MARK_THICKNESS_DP, scale),
        markBackdropRadiusPx = density.contentPx(ElementHandleMetrics.CROP_MARK_BACKDROP_RADIUS_DP, scale)
    )
