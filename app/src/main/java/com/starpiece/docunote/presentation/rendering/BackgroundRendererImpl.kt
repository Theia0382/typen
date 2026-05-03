package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.starpiece.docunote.domain.document.model.Orientation
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.layout.CoordinateSystem

/**
 * [BackgroundRenderer] 의 표준 구현 (DOCUNOTE-157 Stage 5).
 *
 * # 책임 (Renderer spec v0.1 §5.5 / §11.3)
 *
 * 본 클래스는 [LegacyBackgroundRenderer] 의 알고리즘을 page-local 단일 페이지 진입점으로
 * 마이그레이션한 표준 구현이다. multi-page 격자 / 페이지 간 vertical advance / 페이지 번호
 * 합성은 본 클래스의 책임 영역이 아니며, 호출자 ([DefaultPageRenderer]) 가 page-local 좌표
 * 계로 정렬한 [Canvas] 위에서 단일 페이지 영역 (그림자 + 흰색 용지 + 테두리) 만 그린다.
 *
 * # Plain background fallback (UDQ-2 = A)
 *
 * 현행 [PageSettings] (Page-First Domain Model v2) 는 background 필드를 보유하지 않으므로
 * Grid / Lined / Dotted 분기는 도메인 모델 확장 후속 이슈 영역이다. 본 Stage 5 에서는
 * **Plain (단색 흰색 용지 + 회색 그림자 + 회색 테두리)** 만 결정론적으로 그린다 — UDQ-2 = A
 * 정책 정합.
 *
 * # 알고리즘 (Spec §5.5 + LegacyBackgroundRenderer 단일 페이지 동등)
 *
 * 1. **page-local origin** — 호출자 ([DefaultPageRenderer]) 는 본 메서드 호출 전 [Canvas]
 *    좌표계를 page-local origin (페이지 좌상단 = (0, 0)) 으로 정렬해 둔다. 본 메서드는
 *    `(0, 0)` ~ `(pageWidthPx, pageHeightPx)` 영역에 그린다.
 * 2. **dimension 산출** — [PageSettings.pageSize] 에서 [Orientation] 에 따라 width / height
 *    를 결정. `Portrait` 는 정의 그대로, `Landscape` 는 width ↔ height 교환.
 * 3. **EMU → pixel 변환** — [CoordinateSystem.emuToPixel] 사용. mediaContext.dpi 가 좌표
 *    변환의 단일 스칼라 (Renderer spec v0.1 §3.2 / §11.4).
 * 4. **그림자** — `(SHADOW_OFFSET_PX, SHADOW_OFFSET_PX) ~ (pageWidth + offset, pageHeight + offset)`
 *    영역에 [SHADOW_COLOR_HEX] 채우기.
 * 5. **흰색 용지** — `(0, 0) ~ (pageWidth, pageHeight)` 영역에 흰색 채우기.
 * 6. **테두리** — `(0, 0) ~ (pageWidth, pageHeight)` 영역에 [BORDER_COLOR_HEX] +
 *    [BORDER_STROKE_WIDTH_PX] 외곽선.
 *
 * # 매체 시각 동등성 (UDQ-6 정합)
 *
 * Editor / Thumbnail / PDF 매체 모두 동일 [PageSettings] 입력에 대해 시각 동등 결과를
 * 보장한다. [RenderMediaContext.dpi] 차이는 EMU → pixel 변환에 흡수된다.
 *
 * # SSoT 정합 — 시각 상수 (DOCUNOTE-146 Stage 6 패턴 계승)
 *
 * 그림자 / 테두리 색상 / 그림자 offset / 테두리 stroke 두께 등 시각 상수는 본 클래스의
 * `companion object` 에 응집한다. 외부 사용처 (RenderingPipeline fallback 등) 는 본 const
 * 를 참조하며, 직접 hex 리터럴 / magic number 사용 금지 — 변경 시 본 1 곳만 수정.
 *
 * 본 SSoT 는 [LegacyBackgroundRenderer] 의 동명 const 와 **수치 동등** 하나 **인스턴스
 * 분리** 되어 있다 (Stage 6 에서 LegacyBackgroundRenderer 폐기 시 본 SSoT 만 잔존).
 *
 * # 도메인 명명 — `BackgroundRendererImpl`
 *
 * 약식 식별자 (`BR`, `Renderer`) 사용 금지. Renderer spec v0.1 §11.3 의 도메인 명명 강제.
 *
 * @see BackgroundRenderer
 * @see LegacyBackgroundRenderer
 * @see DefaultPageRenderer
 */
class BackgroundRendererImpl : BackgroundRenderer {

    companion object {
        /**
         * 페이지 그림자 오프셋 (px) — Material elevation 4dp 와 유사한 시각 거리.
         *
         * SSoT 미러: [LegacyBackgroundRenderer.SHADOW_OFFSET_PX] (Stage 6 폐기 예정).
         */
        const val SHADOW_OFFSET_PX: Float = 4f

        /**
         * 페이지 테두리 stroke 두께 (px).
         *
         * SSoT 미러: [LegacyBackgroundRenderer.BORDER_STROKE_WIDTH_PX] (Stage 6 폐기 예정).
         */
        const val BORDER_STROKE_WIDTH_PX: Float = 1f

        /**
         * 페이지 그림자 색상 (hex).
         *
         * SSoT 미러: [LegacyBackgroundRenderer.SHADOW_COLOR_HEX] (Stage 6 폐기 예정).
         */
        const val SHADOW_COLOR_HEX: String = "#CCCCCC"

        /**
         * 페이지 테두리 색상 (hex).
         *
         * SSoT 미러: [LegacyBackgroundRenderer.BORDER_COLOR_HEX] (Stage 6 폐기 예정).
         */
        const val BORDER_COLOR_HEX: String = "#DDDDDD"
    }

    /**
     * 그림자 [Paint] 캐싱 — Stage 5 SRP 정합 (생성자 외 1 회 초기화).
     */
    private val shadowPaint: Paint = Paint().apply {
        color = Color.parseColor(SHADOW_COLOR_HEX)
        style = Paint.Style.FILL
        isAntiAlias = false
    }

    /**
     * 흰색 용지 [Paint] 캐싱.
     */
    private val pagePaint: Paint = Paint().apply {
        color = Color.WHITE
        style = Paint.Style.FILL
        isAntiAlias = false
    }

    /**
     * 테두리 [Paint] 캐싱.
     */
    private val borderPaint: Paint = Paint().apply {
        color = Color.parseColor(BORDER_COLOR_HEX)
        style = Paint.Style.STROKE
        strokeWidth = BORDER_STROKE_WIDTH_PX
        isAntiAlias = false
    }

    override fun render(
        canvas: Canvas,
        pageSettings: PageSettings,
        mediaContext: RenderMediaContext
    ) {
        val dpi = mediaContext.dpi

        // [Orientation] 에 따라 width / height 결정 — Portrait 정의 그대로, Landscape 교환.
        val (widthEmu, heightEmu) = when (pageSettings.orientation) {
            Orientation.Portrait -> pageSettings.pageSize.widthEmu to pageSettings.pageSize.heightEmu
            Orientation.Landscape -> pageSettings.pageSize.heightEmu to pageSettings.pageSize.widthEmu
        }

        // EMU → pixel 변환 — Long → Int narrow conversion (페이지 size 는 Int 안전 영역).
        val pageWidthPx = CoordinateSystem.emuToPixel(widthEmu.toInt(), dpi)
        val pageHeightPx = CoordinateSystem.emuToPixel(heightEmu.toInt(), dpi)

        val shadowOffset = SHADOW_OFFSET_PX

        // 1. 그림자 — 우하단으로 SHADOW_OFFSET_PX 만큼 offset 된 영역에 채우기.
        canvas.drawRect(
            shadowOffset,
            shadowOffset,
            pageWidthPx + shadowOffset,
            pageHeightPx + shadowOffset,
            shadowPaint
        )

        // 2. 흰색 용지 — page-local origin (0, 0) 부터 페이지 영역 채우기.
        canvas.drawRect(
            0f,
            0f,
            pageWidthPx,
            pageHeightPx,
            pagePaint
        )

        // 3. 테두리 — 페이지 영역 외곽선.
        canvas.drawRect(
            0f,
            0f,
            pageWidthPx,
            pageHeightPx,
            borderPaint
        )
    }
}
