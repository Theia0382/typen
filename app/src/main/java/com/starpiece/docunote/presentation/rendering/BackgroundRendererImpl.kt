package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.layout.CoordinateSystem

/**
 * [BackgroundRenderer] 의 표준 구현.
 *
 * # 책임 (Renderer spec §5.5 / §11.3)
 *
 * 본 클래스는 page-local 단일 페이지 진입점의 표준 구현이다. multi-page 격자 / 페이지 간
 * vertical advance / 페이지 번호 합성은 본 클래스의 책임 영역이 아니며, 호출자
 * ([DefaultPageRenderer]) 가 page-local 좌표계로 정렬한 [Canvas] 위에서 단일 페이지의
 * 흰 용지(문서 바탕)만 그린다.
 *
 * 페이지를 캔버스 배경과 구분하는 그림자 · 테두리는 문서가 아니라 화면 표시 효과라 그리지 않는다 —
 * 편집 화면의 페이지 chrome 레이어(`compose/screens/layers/PageChromeLayer.kt`)가 렌더 파이프라인 밖에서
 * 그리므로 PDF · 썸네일 · 스포이드 그림에는 나타나지 않는다(Renderer spec §27).
 *
 * # Plain background fallback
 *
 * 현행 [PageSettings] (Page-First Domain Model) 는 background 필드를 보유하지 않으므로
 * Grid / Lined / Dotted 분기는 현재 미지원이다. 현재는 **Plain (단색 흰색 용지)** 만
 * 결정론적으로 그린다.
 *
 * # 알고리즘 (Spec §5.5)
 *
 * 1. **page-local origin** — 호출자 ([DefaultPageRenderer]) 는 본 메서드 호출 전 [Canvas]
 *    좌표계를 page-local origin (페이지 좌상단 = (0, 0)) 으로 정렬해 둔다.
 * 2. **dimension 산출** — [PageSettings.pageSize] 실효 치수를 그대로 width / height 로 쓴다.
 *    방향 개념이 없다 — 가로 페이지는 이미 `widthEmu > heightEmu` 로 저장돼 있다.
 * 3. **EMU → pixel 변환** — [CoordinateSystem.emuToPixel] 사용. mediaContext.dpi 가 좌표
 *    변환의 단일 스칼라 (Renderer spec §3.2 / §11.4).
 * 4. **흰색 용지** — `(0, 0) ~ (pageWidth, pageHeight)` 영역에 흰색 채우기 (안티에일리어싱 없음 —
 *    화소 중심이 용지 안인 화소만 칠해진다).
 *
 * # 매체 시각 동등성
 *
 * Editor / Thumbnail / PDF 매체 모두 동일 [PageSettings] 입력에 대해 같은 용지를 그린다.
 * [RenderMediaContext.dpi] 차이는 EMU → pixel 변환에 흡수된다.
 *
 * # 도메인 명명 — `BackgroundRendererImpl`
 *
 * 약식 식별자 (`BR`, `Renderer`) 사용 금지. Renderer spec §11.3 의 도메인 명명 강제.
 *
 * @see BackgroundRenderer
 * @see DefaultPageRenderer
 */
class BackgroundRendererImpl : BackgroundRenderer {

    /**
     * 흰색 용지 [Paint] 캐싱.
     */
    private val pagePaint: Paint = Paint().apply {
        color = Color.WHITE
        style = Paint.Style.FILL
        isAntiAlias = false
    }

    override fun render(
        canvas: Canvas,
        pageSettings: PageSettings,
        mediaContext: RenderMediaContext
    ) {
        val dpi = mediaContext.dpi

        // pageSize 실효 치수를 그대로 extent 로 쓴다 — 방향 개념 없음.
        // EMU → pixel 변환 — emuToPixel(Long) 시그니처와 PageSize.widthEmu/heightEmu(Long) 동형 호출.
        val pageWidthPx = CoordinateSystem.emuToPixel(pageSettings.pageSize.widthEmu, dpi)
        val pageHeightPx = CoordinateSystem.emuToPixel(pageSettings.pageSize.heightEmu, dpi)

        // 흰색 용지 — page-local origin (0, 0) 부터 페이지 영역 채우기.
        canvas.drawRect(
            0f,
            0f,
            pageWidthPx,
            pageHeightPx,
            pagePaint
        )
    }
}
