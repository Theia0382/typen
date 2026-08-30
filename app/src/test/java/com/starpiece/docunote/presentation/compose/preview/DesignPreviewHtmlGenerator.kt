package com.starpiece.docunote.presentation.compose.preview

/**
 * [ColorRoleToken]/[TypeStyleToken]/[CornerToken] 스냅샷과 임베드 폰트로부터 고정 스테이지
 * 토큰 갤러리 HTML 문서 하나를 조립합니다.
 *
 * 출력은 Preview 규약(`docs/design-preview/preview-contract.md`)을 따른다 —
 * 고정 px 프레임(C1) · 단일 배율 dp/sp→px 사상(C2) · 반사 파생 CSS 변수 명명(C3) ·
 * 절대/grid 배치만 허용하는 유동 레이아웃 금지(C4) · GENERATED 배너(C5) · 판정 경계 배너(C6) ·
 * 콘텐츠/뷰어 레이어 분리(C7). [DesignPreviewGeometryEngineGenerator] 가 담당하는 콘텐츠 레이어
 * 소속 기하 엔진·데이터 스크립트와 [DesignPreviewViewerGenerator] 가 담당하는 뷰어 레이어(툴바·
 * 뷰어 CSS·뷰어 스크립트)를 이 조립 지점에서 문서 말미에 순서대로(엔진 먼저) 결선한다.
 */
object DesignPreviewHtmlGenerator {

    /**
     * chrome SANS 브리지([com.starpiece.docunote.presentation.compose.theme.buildDocunoteSansFontFamily])가
     * 주입될 때 CSS `font-family` 값으로 노출할 표시 이름.
     */
    const val SANS_DISPLAY_NAME = "Noto Sans KR"

    private const val GENERATOR_ENTRY_POINT =
        "app/src/test/java/com/starpiece/docunote/presentation/compose/preview/DesignPreviewGeneratorTest.kt"

    /**
     * 타이포그래피 표의 라이브 샘플 문자열.
     *
     * 한글 전용·개행 없음이 전제다 — 세로 봉쇄(글리프 span ≤ 최소 line-height)와 가로 적합
     * (어드밴스 ≤ 표 너비) 산술 보증이 이 전제 위에서만 성립한다. 값을 바꾸면
     * [DesignPreviewGeneratorTest] 의 SAMPLE_TEXT 리터럴 pin 이 즉시 RED 로 재검을 강제한다.
     */
    private const val SAMPLE_TEXT = "다람쥐 헌 쳇바퀴에 타고파"

    private const val COLOR_GRID_COLUMNS = 7
    private const val COLOR_CELL_WIDTH = 400.0
    private const val COLOR_CELL_HEIGHT = 80.0
    private const val COLOR_GRID_GAP = 6.0

    private const val TYPE_ROW_HEIGHT = 52.0
    private const val TYPE_GRID_COLUMNS = "260px 1fr 160px 160px 130px 100px"
    private const val TYPE_GRID_WIDTH = 2900.0

    private const val SHAPE_CELL_WIDTH = 560.0
    private const val SHAPE_CELL_HEIGHT = 150.0

    private const val SECTION_LEFT = 24.0
    private const val HEADER_HEIGHT = 80.0
    private const val SECTION_GAP = 34.0
    private const val SECTION_LABEL_HEIGHT = 22.0

    /**
     * 토큰 갤러리 프레임 하단 여백(px) — 도형 섹션 아래 잔여 슬랙. 물리 고정 프레임(C1) 채택
     * 시점의 여백(1848.00 − (1687.00 shape-row top + 150.00 shape-row 높이) = 11.00px)을 콘텐츠
     * 유래 프레임으로 전환한 뒤에도 그대로 보존한 손계산 상수다 — 갤러리는 실기기 대응물이 없는
     * 토큰 카탈로그라 물리 프레임 예산에 구속되지 않는다(chrome 스테이지는 물리 고정 프레임을
     * 유지한다, C1 채택 사유와 별개).
     */
    private const val GALLERY_BOTTOM_PAD = 11.0

    /**
     * 토큰 갤러리 HTML 문서를 생성합니다.
     *
     * @param lightColors [androidx.compose.material3.ColorScheme] 반사 결과 (Light)
     * @param darkColors [androidx.compose.material3.ColorScheme] 반사 결과 (Dark)
     * @param typeStyles [androidx.compose.material3.Typography] 반사 결과 (테마 모드 무관, 공용)
     * @param corners [androidx.compose.material3.Shapes] 반사 결과 (테마 모드 무관, 공용)
     * @param fontAssets 인라인 임베드할 서브셋 폰트 자산 (Regular/Bold)
     */
    fun generate(
        lightColors: List<ColorRoleToken>,
        darkColors: List<ColorRoleToken>,
        typeStyles: List<TypeStyleToken>,
        corners: List<CornerToken>,
        fontAssets: List<DesignPreviewFontEmbed.FontAsset>
    ): String {
        val colorRows = kotlin.math.ceil(lightColors.size / COLOR_GRID_COLUMNS.toDouble()).toInt()
        val colorsHeight = colorRows * (COLOR_CELL_HEIGHT + COLOR_GRID_GAP)
        val colorsTop = HEADER_HEIGHT + SECTION_GAP
        val typographyTop = colorsTop + colorsHeight + SECTION_GAP
        // 헤더 행(TYPE_ROW_HEIGHT) + 스타일별 행(스타일 자연 라인박스를 수용하는 max(52, naturalLineBoxPx)).
        // 어느 행도 해당 스타일의 자연 라인박스(line-height 변수가 이제 담는 값 그 자체)보다
        // 낮지 않아 트랙 내 텍스트 겹침이 발생하지 않는다.
        // 토큰 갤러리는 기본점(280dpi)+기본 폰트 스케일(1.0)로만 파생한다(Preview 규약 C7 — 스케일
        // 축은 chrome 스테이지 한정).
        val typeRowHeights: List<Double> =
            listOf(TYPE_ROW_HEIGHT) + typeStyles.map { maxOf(TYPE_ROW_HEIGHT, it.naturalLineBoxPxAtBase()) }
        val typographyHeight = typeRowHeights.sum()
        val shapesTop = typographyTop + typographyHeight + SECTION_GAP
        // 갤러리 프레임 높이는 콘텐츠 유래다(chrome 스테이지의 물리 고정 프레임과 분리) — 도형
        // 섹션(단일 행, SHAPE_CELL_HEIGHT)까지의 실제 콘텐츠 종단에 여백만 더한다. 자연 라인박스
        // 전환으로 typographyHeight 가 성장해도 이 값이 함께 자라 갤러리 콘텐츠가 결코 프레임
        // 아래로 클립되지 않는다.
        val galleryFrameHeightPx = shapesTop + SHAPE_CELL_HEIGHT + GALLERY_BOTTOM_PAD

        return buildString {
            appendLine("<!-- GENERATED — do not edit by hand -->")
            appendLine("<!-- generator: $GENERATOR_ENTRY_POINT -->")
            appendLine("<!doctype html>")
            appendLine("<html lang=\"ko\">")
            appendLine("<head>")
            appendLine("<meta charset=\"utf-8\">")
            appendLine("<title>Docunote 디자인 토큰 프리뷰</title>")
            appendLine("<style>")
            append(buildCss(fontAssets, typeStyles, typeRowHeights, corners, lightColors, darkColors))
            appendLine("</style>")
            appendLine("</head>")
            appendLine("<body>")
            append(DesignPreviewViewerGenerator.toolbarHtml())
            appendLine("<div class=\"preview-banner\">")
            appendLine("<p>자동 생성됨 — 직접 편집하지 마세요 (theme/*.kt 로부터 생성기가 자동 emit)</p>")
            appendLine("<p>프리뷰 — 최종 판정은 실기기 (최종 시각 판정 오라클은 실기기 스크린샷입니다)</p>")
            appendLine("</div>")
            appendLine("<div class=\"viewer-outer\" id=\"viewer-outer\">")
            appendLine("<div class=\"viewer-scale\" id=\"viewer-scale\">")
            append(
                buildStage(
                    stageClass = "stage--light",
                    heading = "색상 토큰 — Light",
                    colors = lightColors,
                    typeStyles = typeStyles,
                    corners = corners,
                    colorsTop = colorsTop,
                    typographyTop = typographyTop,
                    shapesTop = shapesTop,
                    frameHeightPx = galleryFrameHeightPx
                )
            )
            append(
                buildStage(
                    stageClass = "stage--dark",
                    heading = "색상 토큰 — Dark",
                    colors = darkColors,
                    typeStyles = typeStyles,
                    corners = corners,
                    colorsTop = colorsTop,
                    typographyTop = typographyTop,
                    shapesTop = shapesTop,
                    frameHeightPx = galleryFrameHeightPx
                )
            )
            appendLine("<div class=\"viewer-chrome\">")
            for (profile in DesignPreviewProfile.DISPLAY_PROFILES) {
                append(DesignPreviewChromeMockupGenerator(profile).generate())
            }
            appendLine("</div>")
            appendLine("</div>")
            appendLine("</div>")
            append(DesignPreviewGeometryEngineGenerator.scriptHtml())
            append(DesignPreviewViewerGenerator.scriptHtml())
            appendLine("</body>")
            appendLine("</html>")
        }
    }

    private fun buildCss(
        fontAssets: List<DesignPreviewFontEmbed.FontAsset>,
        typeStyles: List<TypeStyleToken>,
        typeRowHeights: List<Double>,
        corners: List<CornerToken>,
        lightColors: List<ColorRoleToken>,
        darkColors: List<ColorRoleToken>
    ): String = buildString {
        appendLine("* { box-sizing: border-box; }")
        appendLine("html, body { margin: 0; padding: 0; background: #444444; }")
        for (asset in fontAssets) {
            appendLine("@font-face {")
            appendLine("  font-family: '$SANS_DISPLAY_NAME';")
            appendLine("  font-weight: ${asset.weight};")
            appendLine("  src: url(${asset.dataUri}) format('woff2');")
            appendLine("}")
        }
        appendLine(":root {")
        for (style in typeStyles) {
            val p = style.cssVarSuffix
            appendLine("  --md-sys-typescale-$p-font: '${style.fontFamilyName}';")
            appendLine("  --md-sys-typescale-$p-weight: ${style.weight};")
            appendLine("  --md-sys-typescale-$p-size: ${style.sizePxAtBase().px()};")
            appendLine("  --md-sys-typescale-$p-line-height: ${style.naturalLineBoxPxAtBase().px()};")
            appendLine("  --md-sys-typescale-$p-tracking: ${style.trackingEm.em()};")
        }
        for (corner in corners) {
            appendLine("  --md-sys-shape-corner-${corner.cssVarSuffix}: ${corner.pxAtBase().px()};")
        }
        appendLine("}")
        appendLine(".stage--light {")
        for (color in lightColors) {
            appendLine("  --md-sys-color-${color.cssVarSuffix}: ${color.cssHex};")
        }
        appendLine("}")
        appendLine(".stage--dark {")
        for (color in darkColors) {
            appendLine("  --md-sys-color-${color.cssVarSuffix}: ${color.cssHex};")
        }
        appendLine("}")
        // 공용 프레임 높이는 chrome 스테이지(물리 고정 프레임)의 기본값이다 — 갤러리 섹션
        // (`stage--light`/`stage--dark`)은 buildStage 가 이 값을 콘텐츠 유래 인라인 height 로
        // 오버라이드해 도형 섹션까지의 실제 콘텐츠가 결코 클립되지 않는다.
        appendLine(".stage {")
        appendLine("  position: relative;")
        appendLine("  width: ${DesignPreviewProfile.BASE.frameWidthPx.px()};")
        appendLine("  height: ${DesignPreviewProfile.BASE.frameHeightPx.px()};")
        appendLine("  overflow: hidden;")
        appendLine("  margin: 0 0 40px 0;")
        appendLine("  font-family: '$SANS_DISPLAY_NAME', sans-serif;")
        appendLine("}")
        appendLine(".stage-heading {")
        appendLine("  position: absolute; top: 0px; left: ${SECTION_LEFT.px()}; height: ${HEADER_HEIGHT.px()};")
        appendLine("}")
        appendLine(".section-label {")
        appendLine("  position: absolute; left: ${SECTION_LEFT.px()}; height: ${SECTION_LABEL_HEIGHT.px()};")
        appendLine("  margin: 0; font-size: 15px; font-weight: 700;")
        appendLine("}")
        appendLine(".color-grid {")
        appendLine("  position: absolute; left: ${SECTION_LEFT.px()};")
        appendLine("  display: grid;")
        appendLine("  grid-template-columns: repeat($COLOR_GRID_COLUMNS, ${COLOR_CELL_WIDTH.px()});")
        appendLine("  grid-auto-rows: ${COLOR_CELL_HEIGHT.px()};")
        appendLine("  gap: ${COLOR_GRID_GAP.px()};")
        appendLine("}")
        appendLine(".color-swatch { border: 1px solid rgba(0,0,0,0.15); font-size: 13px; padding: 4px; overflow: hidden; }")
        appendLine(".type-table {")
        appendLine("  position: absolute; left: ${SECTION_LEFT.px()}; width: ${TYPE_GRID_WIDTH.px()};")
        appendLine("  display: grid;")
        appendLine("  grid-template-columns: $TYPE_GRID_COLUMNS;")
        appendLine("  grid-template-rows: ${typeRowHeights.joinToString(" ") { it.px() }};")
        appendLine("  align-items: center;")
        appendLine("}")
        appendLine(".type-cell { overflow: hidden; font-size: 13px; padding: 0 8px; }")
        appendLine(".type-cell--label { font-weight: 700; }")
        appendLine(".shape-row {")
        appendLine("  position: absolute; left: ${SECTION_LEFT.px()};")
        appendLine("  display: grid;")
        appendLine("  grid-template-columns: repeat(${corners.size}, ${SHAPE_CELL_WIDTH.px()});")
        appendLine("  grid-auto-rows: ${SHAPE_CELL_HEIGHT.px()};")
        appendLine("  gap: ${COLOR_GRID_GAP.px()};")
        appendLine("}")
        appendLine(".shape-swatch { display: flex; align-items: center; justify-content: center; font-size: 13px; }")
        // 밀도 5세트 ds 스코프 블록 — 프레임/corner 오버라이드 + chrome 콘텐츠 CSS.
        // 각 chrome `<section>` 은 정확히 하나의 `stage--ds-{D}` 마커만 갖기 때문에(상호
        // 배타적 셀렉터) 이 5벌은 서로 충돌하지 않는다 — cascade 순서는 무관하다.
        for (profile in DesignPreviewProfile.DISPLAY_PROFILES) {
            val scopeSelector = ".viewer-chrome .stage--ds-${profile.densityDpi}"
            appendLine("$scopeSelector {")
            appendLine("  width: ${profile.frameWidthPx.px()};")
            appendLine("  height: ${profile.frameHeightPx.px()};")
            for (corner in corners) {
                appendLine("  --md-sys-shape-corner-${corner.cssVarSuffix}: ${profile.dpToPx(corner.dp).px()};")
            }
            appendLine("}")
            append(
                DesignPreviewChromeMockupGenerator.scopeCss(
                    DesignPreviewChromeMockupGenerator(profile).css(),
                    scopeSelector
                )
            )
        }
        append(buildFontScaleBlocks(typeStyles))
        append(buildBadgeFsDisplayRules())
        // 뷰어 CSS 는 변수/콘텐츠 블록 훨씬 뒤에 emit — 표시 규칙 선택자(`body.viewer-theme-*`)가
        // G-emit 헬퍼의 행-앵커 정규식과 비매치이도록 이중 방어한다(V-5·게이트-G).
        append(DesignPreviewViewerGenerator.css())
    }

    /**
     * (fs,ds) typescale 오버라이드 블록 45개를 emit 한다 — 밀도 5 × 폰트 스케일 9 조합마다
     * 정확히 하나씩, `size` 변수는 [DesignPreviewProfile.spToPx] 로(Preview 규약 C2 — sp 사상은
     * Compose Density 사상과 동일), `line-height` 변수는 [DesignPreviewGeometryReference.naturalLineBoxDp]
     * (폰트 자연 라인박스 — fontSize sp 입력, line-height sp 아님)로 다시 산출해 오버라이드한다.
     *
     * 선택자 `body.viewer-fs-{F} .viewer-chrome .stage--ds-{D}` 는 뷰어가 body 에 부여하는
     * 표시 상태 클래스(fs)와 각 chrome 스테이지가 이미 지닌 밀도 마커(ds)의 곱집합이라, 어느
     * 스테이지든 현재 표시 상태에 정확히 하나의 블록만 매치한다 — cascade 충돌이 구조적으로
     * 없다. `:root` 블록(기본점 값)은 이 함수보다 emit 순서가 먼저이므로 무JS 폴백에서는
     * `:root` 값이, 표시 상태 선택 시에는 이 오버라이드가 유효하다(O-1).
     *
     * corner 토큰은 fs 축과 무관(ds 축 오버라이드 블록이 전담)이라 이 함수의 대상이
     * 아니다. color 는 양축 불변이라 역시 대상이 아니다.
     */
    private fun buildFontScaleBlocks(typeStyles: List<TypeStyleToken>): String = buildString {
        for (fontScale in DesignPreviewProfile.FONT_SCALES) {
            val fsToken = fontScale.toFontScaleToken()
            for (profile in DesignPreviewProfile.DISPLAY_PROFILES) {
                appendLine("body.viewer-fs-$fsToken .viewer-chrome .stage--ds-${profile.densityDpi} {")
                for (style in typeStyles) {
                    val p = style.cssVarSuffix
                    val sizePx = DesignPreviewProfile.spToPx(style.sizeSp, fontScale, profile)
                    val lineHeightPx = profile.dpToPx(DesignPreviewGeometryReference.naturalLineBoxDp(style.sizeSp, fontScale))
                    appendLine("  --md-sys-typescale-$p-size: ${sizePx.px()};")
                    appendLine("  --md-sys-typescale-$p-line-height: ${lineHeightPx.px()};")
                }
                appendLine("}")
            }
        }
    }

    /**
     * badge fs 부기 span 표시 규칙(D72=A 경로 (b)) — fs=100 을 제외한 8개 fs 토큰마다 정확히
     * 하나씩, `body.viewer-fs-{F}` 표시 시점에만 그 fs 의 부기 span 을 드러내는 positive 기전
     * 규칙이다. `.chrome-badge-fs` 기본 은닉 규칙([DesignPreviewChromeMockupGenerator.css])과
     * 짝을 이룬다. [buildFontScaleBlocks] 직후·뷰어 CSS 마커 이전에 emit 한다(콘텐츠 소속,
     * O-1 순서 조항) — 뷰어 마커 구간(`/* viewer-css:begin */`~`:end`) 밖이라 V-5/V-5b/V-9 는
     * 이 블록과 무접점이고, 셀렉터가 `.stage` 를 포함하지 않아 V-9 의 `.stage` family 40건
     * 폐쇄에도 편입되지 않는다.
     */
    private fun buildBadgeFsDisplayRules(): String = buildString {
        for (fontScale in DesignPreviewProfile.FONT_SCALES) {
            val fsToken = fontScale.toFontScaleToken()
            if (fsToken == DesignPreviewProfile.BASE_FONT_SCALE.toFontScaleToken()) continue
            appendLine(
                "body.viewer-fs-$fsToken .viewer-chrome .chrome-badge-fs--$fsToken { display: inline; }"
            )
        }
    }

    private fun buildStage(
        stageClass: String,
        heading: String,
        colors: List<ColorRoleToken>,
        typeStyles: List<TypeStyleToken>,
        corners: List<CornerToken>,
        colorsTop: Double,
        typographyTop: Double,
        shapesTop: Double,
        frameHeightPx: Double
    ): String = buildString {
        // 인라인 height 는 공용 `.stage` 클래스의 고정 프레임 높이(chrome 스테이지가 쓰는 물리
        // 치수)를 이 갤러리 섹션에 한정해 콘텐츠 유래 값으로 오버라이드한다(cascade 상 inline >
        // class). chrome 스테이지는 이 함수를 거치지 않으므로 물리 고정 프레임을 그대로 유지한다.
        appendLine(
            "<section class=\"stage $stageClass\" style=\"background: var(--md-sys-color-background); " +
                "color: var(--md-sys-color-on-background); height: ${frameHeightPx.px()};\">"
        )
        // 갤러리는 밀도·폰트 스케일 축 무관 상시 기준점 표시다(D59) — 혼동 차단을 위해 헤딩에
        // 기준점을 명시 병기한다.
        appendLine("<h2 class=\"stage-heading\">$heading (기준점 280dpi · 글꼴 100% 고정)</h2>")
        appendLine("<div class=\"color-grid\" style=\"top: ${colorsTop.px()};\">")
        for (color in colors) {
            appendLine(
                "<div class=\"color-swatch\" style=\"background: var(--md-sys-color-${color.cssVarSuffix}); " +
                    "color: var(--md-sys-color-on-background);\">${color.cssVarSuffix}<br>${color.cssHex}</div>"
            )
        }
        appendLine("</div>")
        appendLine(
            "<h3 class=\"section-label\" style=\"top: ${(typographyTop - SECTION_LABEL_HEIGHT).px()};\">" +
                "타이포그래피 스케일</h3>"
        )
        appendLine("<div class=\"type-table\" style=\"top: ${typographyTop.px()};\">")
        appendLine("<div class=\"type-cell type-cell--label\">스타일</div>")
        appendLine("<div class=\"type-cell type-cell--label\">$SAMPLE_TEXT</div>")
        appendLine("<div class=\"type-cell type-cell--label\">크기(px)</div>")
        appendLine("<div class=\"type-cell type-cell--label\">행간(px)</div>")
        appendLine("<div class=\"type-cell type-cell--label\">자간(em)</div>")
        appendLine("<div class=\"type-cell type-cell--label\">굵기</div>")
        for (style in typeStyles) {
            appendLine("<div class=\"type-cell\">${style.cssVarSuffix}</div>")
            appendLine(
                "<div class=\"type-cell\" style=\"font-size: var(--md-sys-typescale-${style.cssVarSuffix}-size); " +
                    "line-height: var(--md-sys-typescale-${style.cssVarSuffix}-line-height); " +
                    "letter-spacing: var(--md-sys-typescale-${style.cssVarSuffix}-tracking); " +
                    "font-weight: var(--md-sys-typescale-${style.cssVarSuffix}-weight); " +
                    "font-family: var(--md-sys-typescale-${style.cssVarSuffix}-font);\">$SAMPLE_TEXT</div>"
            )
            appendLine("<div class=\"type-cell\">${style.sizePxAtBase().px()}</div>")
            appendLine("<div class=\"type-cell\">${style.naturalLineBoxPxAtBase().px()}</div>")
            appendLine("<div class=\"type-cell\">${style.trackingEm.em()}</div>")
            appendLine("<div class=\"type-cell\">${style.weight}</div>")
        }
        appendLine("</div>")
        appendLine(
            "<h3 class=\"section-label\" style=\"top: ${(shapesTop - SECTION_LABEL_HEIGHT).px()};\">" +
                "모양 (Corner Radius)</h3>"
        )
        appendLine("<div class=\"shape-row\" style=\"top: ${shapesTop.px()};\">")
        for (corner in corners) {
            appendLine(
                "<div class=\"shape-swatch\" style=\"background: var(--md-sys-color-primary-container); " +
                    "color: var(--md-sys-color-on-primary-container); " +
                    "border-radius: var(--md-sys-shape-corner-${corner.cssVarSuffix});\">" +
                    "${corner.cssVarSuffix} (${corner.pxAtBase().px()})</div>"
            )
        }
        appendLine("</div>")
        appendLine("</section>")
    }

    private fun Double.px(): String = formatPx()
    private fun Double.em(): String = formatEm()

    /**
     * 토큰 갤러리는 지원 매트릭스의 기본점(280dpi, 폰트 스케일 1.0)으로만 파생한다(Preview 규약
     * C7 — 밀도·폰트 스케일 축은 chrome 스테이지 한정, 갤러리는 항상 기준점 표시).
     */
    private fun TypeStyleToken.sizePxAtBase(): Double =
        DesignPreviewProfile.spToPx(sizeSp, DesignPreviewProfile.BASE_FONT_SCALE, DesignPreviewProfile.BASE)

    /** 자연 라인박스(폰트 메트릭 파생, `line-height` 변수가 담는 값 그 자체) 의 기본점 px. */
    private fun TypeStyleToken.naturalLineBoxPxAtBase(): Double =
        DesignPreviewProfile.BASE.dpToPx(
            DesignPreviewGeometryReference.naturalLineBoxDp(sizeSp, DesignPreviewProfile.BASE_FONT_SCALE)
        )

    private fun CornerToken.pxAtBase(): Double = DesignPreviewProfile.BASE.dpToPx(dp)
}
