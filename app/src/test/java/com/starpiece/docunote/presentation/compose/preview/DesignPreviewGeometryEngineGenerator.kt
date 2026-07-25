package com.starpiece.docunote.presentation.compose.preview

import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.shape.model.FillType
import com.starpiece.docunote.domain.shape.model.LineStyle
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.presentation.compose.preview.DesignPreviewChromeMockupGenerator.ChromeStageVariant

/**
 * `<script id="geometry-engine">` 블록 — `var GEO = {...};` 데이터 리터럴 + 결정론 JS 기하
 * 엔진(`DocunoteGeometryEngine`, `compute`/`apply` 분리)을 emit한다.
 *
 * 데이터 원천은 [DesignPreviewChromeMockupGenerator] 의 [RowRecorder] 부수 출력이다 — 각
 * (밀도, 변형) 조합마다 실 콘텐츠 함수를 호출해 얻은 행 레코드를 그대로 JS 객체로 직렬화할
 * 뿐, 별도 기하 산식을 다시 유도하지 않는다(emit 문자열 경로와 완전 독립). `compute(fsToken)`
 * 은 이 데이터만 입력으로 받는 순수 함수이고, `apply(fsToken)` 만 DOM 을 재기입한다.
 *
 * **주소화 모델 — positional order-manifest**: 각 [RowRecord] 가 emit 한 패널-직속 자식 div
 * 는 [RowRecorder] 가 emit 순서로 부여한 전역 서수([RowElement.ordinal])를 그대로 주소로
 * 싣는다(`addr`, switchRow 는 `titleAddr`/`subAddr` 2개) — `apply()` 는 그 서수를
 * `panelEl.children[ord]` 로 직접 해석한다. 탭 밴드([RowRecorder] 인스턴스 하나)와 콘텐츠
 * 영역(별도 인스턴스)은 서수 공간을 나눠 쓰므로, 콘텐츠 행의 서수에는 탭 밴드가 등록한 요소
 * 수만큼 오프셋을 더해 결합한다(centeredBlock 은 `libraryAppBar` 가 emit 하는 비-recorder
 * 래퍼 div 1개만큼 오프셋을 더한다).
 *
 * **주소화 범위(현 설계의 의도적 축소, 알려진 간극)**: `apply()` 는 텍스트가 폰트 스케일에
 * 따라 실제로 자라는 행(switchRow 제목/설명, outlinedButton, dropdown, segmented 컨테이너,
 * 탭 라벨, centeredBlock 3행)의 DOM 요소만 직접 재기입한다. 성장하지 않는 형제 행(구분선·
 * 스와치·아이콘 버튼 등, 계급 C/D)의 하류 y-전파(cursor 재배치)는 `apply()` DOM 재기입
 * 대상이 아니다 — 따라서 fs≠1.0 표시 상태에서 성장 행과 비성장 형제 행 사이의 상대 배치는
 * 기준점과 달라질 수 있고, `apply()` 자체가 자동 게이트 비대상(EN 스위트는 `compute()` 만
 * 호출)이라 이 간극은 자동 GREEN 으로 덮이지 않는다 — 그 시각 정합의 1차 게이트는 브라우저
 * 재열람(fs≠1.0 수동 확인)이다. `compute()` 는 이 축소와 무관하게 **전 행**(성장·고정 모두)의
 * 세로 누적을 정확히 산출한다 — switchRow 뒤 행의 y 는 앞선 성장분을 반영해 올바르게
 * 계산되고, 다만 그 값이 비성장 형제 행의 DOM top 재기입으로 이어지지 않을 뿐이다.
 */
internal object DesignPreviewGeometryEngineGenerator {

    /** `Column(verticalArrangement = spacedBy(16))` 탭 밴드-콘텐츠 사이 패딩 — 목업 생성기 상수 단일 정의를 직접 공유한다(SSoT). */
    private val PANEL_PADDING_DP = DesignPreviewChromeMockupGenerator.PANEL_PADDING_DP

    /**
     * `apply()` 가 실제로 재기입하는 행 종류 — toolbarPanel 컨텍스트의 성장 행 5종
     * (switchRow/outlinedButton/dropdown/segmented/tab) + centeredBlock 컨텍스트의 3행 전부
     * (libraryEmptyIcon 은 고정이지만 이 컨텍스트에서는 항상 주소를 싣는다). 이 집합 밖 행은
     * `addr:-1`(미주소)로 emit 된다 — [RowRecord.elements] 자체는 모든 패널-직속 div 를 이미
     * 서수로 등록하므로, 이 집합은 "등록"이 아니라 "GEO 에 주소를 노출할지"만 가른다.
     *
     * (가) 재분류(label/valueRow/textFieldGridRow/shapeGridRow)로 성장 행이 늘었지만 이 집합은
     * 그대로다 — 다중 요소 행(valueRow 2개·textFieldGridRow 필드×2·shapeGridRow 항목 수만큼)의
     * 주소 노출은 `addr` 단일 필드로 표현할 수 없어(현 GEO 스키마는 행당 최대 2주소 —
     * `titleAddr`/`subAddr`, switchRow 전용) 요소 전 재기입("(라) apply 전 요소 전파")과 같은
     * 작업 단위로 스키마를 확장해야 한다 — 이 집합 확대는 그 확장의 몫이다.
     * `DesignPreviewGeometryEngineManifestGateTest` 는 이 경계를 [RowRecord.elements] 총수
     * ([JsRow.n]) 기반 별도 불변식으로 검증한다(`apply()` DOM 재기입 미대상 성장 행 존재는
     * 알려진 간극).
     */
    internal val ADDRESSED_KINDS = setOf(
        "switchRow", "outlinedButton", "dropdown", "segmented", "tab",
        "libraryEmptyIcon", "libraryEmptyTitle", "libraryEmptySubtitle"
    )

    private fun jsStr(s: String): String = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    /** [values] 를 라운드트립 정확 표기(`Double.toString()`)로 JS 배열 리터럴 텍스트로 만든다. */
    private fun jsDoubleArray(values: List<Double>): String =
        values.joinToString(prefix = "[", postfix = "]") { it.toString() }

    private fun jsIntArray(values: List<Int>): String = values.joinToString(prefix = "[", postfix = "]")

    /**
     * [row] 하나의 GEO 리터럴 — [row.elements] 가 이미 보유한 전역 서수에 [elementOrdinalOffset]
     * 을 더해 `addr`(단일 요소 주소, switchRow 는 `titleAddr`+`subAddr`)로 emit 한다.
     * [ADDRESSED_KINDS] 밖 행은 요소를 이미 등록했더라도 `-1`(미주소)을 emit 한다 — `apply()`
     * 의 재기입 대상 집합은 이 함수가 아니라 그 집합 자체가 정의한다.
     */
    private fun rowLiteral(row: RowRecord, elementOrdinalOffset: Int): String {
        val texts = row.texts.joinToString(prefix = "[", postfix = "]") { t ->
            "{r:${jsStr(t.role)},l:${t.lcRef?.let { jsStr(it) } ?: "null"}}"
        }
        val combine = if (row.combine == TextSlotCombine.MAX) "max" else "sum"
        fun ordAt(index: Int): Int =
            if (row.kind in ADDRESSED_KINDS) row.elements[index].ordinal + elementOrdinalOffset else -1
        val addrFields = if (row.kind == "switchRow") {
            "titleAddr:${ordAt(0)},subAddr:${ordAt(1)}"
        } else {
            "addr:${ordAt(0)}"
        }
        return "{k:${jsStr(row.kind)},g:${row.growthClass.isGrowing},c:${jsStr(combine)}," +
            "texts:$texts,minH:${row.minH},fix:${row.fixedHeightDp},gap:${row.gapAfterDp}," +
            "vp:${row.vPad},n:${row.elements.size},$addrFields}"
    }

    // ===== toolbarPanel / centeredBlock 섹션 데이터 소스 (RowRecorder 부수 출력 재사용) =====

    private fun toolbarPanelSection(
        profile: DesignPreviewDisplayProfile,
        content: DesignPreviewChromeMockupGenerator,
        tab: DesignPreviewChromeMockupGenerator.ChromeTab,
        contentRecords: List<RowRecord>
    ): String {
        var tabRecords: List<RowRecord> = emptyList()
        content.tabRow(tab, recorderOut = { tabRecords = it.records })
        // 탭 밴드와 콘텐츠 영역은 서로 다른 RowRecorder 인스턴스라 서수가 각자 0부터 시작한다
        // — 실 DOM 은 탭 4개가 콘텐츠보다 먼저 emit 되므로, 콘텐츠 행의 서수에는 탭 밴드가
        // 등록한 요소 수(항상 4 — 탭당 1 요소)를 오프셋으로 더해야 `panelEl.children[ord]` 가
        // 올바른 실 DOM 위치를 가리킨다.
        val tabElementOffset = tabRecords.sumOf { it.elements.size }
        val rows = contentRecords.joinToString(",") { row -> rowLiteral(row, elementOrdinalOffset = tabElementOffset) }
        val tabs = tabRecords.joinToString(",") { row -> rowLiteral(row, elementOrdinalOffset = 0) }
        return "{s:${profile.scalePxPerDp},mode:\"toolbarPanel\",pad:$PANEL_PADDING_DP," +
            "tabs:[$tabs],rows:[$rows]}"
    }

    /**
     * `stagePair` 가 스테이지마다 [RowRecorder] 등록 없이 `chrome-badge` div 1개를 먼저 emit
     * 하고(`badge()` — 모든 stage 공통), 이어서 `libraryEmptyState` 가 `libraryAppBar`
     * (`chrome-appbar` 래퍼 div 1개, 내부에 제목만 — `showImportIcon=false`)를 마찬가지로
     * 등록 없이 emit 한다 — icon/title/subtitle 3행의 서수 앞에 그 둘(badge + appbar 래퍼)
     * 만큼 오프셋을 더해야 `stageEl.children[ord]` 가 올바른 실 DOM 위치를 가리킨다.
     */
    private const val LIBRARY_EMPTY_PRECEDING_UNTRACKED_CHILDREN = 2

    private fun centeredBlockSection(profile: DesignPreviewDisplayProfile, records: List<RowRecord>): String {
        check(records.size == 3) { "libraryEmptyState 행 레코드 수가 3이 아니다: ${records.size}" }
        val rows = records.joinToString(",") { row ->
            rowLiteral(row, elementOrdinalOffset = LIBRARY_EMPTY_PRECEDING_UNTRACKED_CHILDREN)
        }
        val centerY = profile.logicalHeightDp / 2.0
        return "{s:${profile.scalePxPerDp},mode:\"centeredBlock\",centerY:$centerY,rows:[$rows]}"
    }

    /** [variant] 하나(단일 [profile])의 GEO 섹션 리터럴 — static 스코프 외 변형은 rows 없는 최소 객체. */
    private fun sectionFor(profile: DesignPreviewDisplayProfile, variant: ChromeStageVariant): String {
        val g = DesignPreviewChromeMockupGenerator(profile)
        fun tb(tab: DesignPreviewChromeMockupGenerator.ChromeTab, records: List<RowRecord>) =
            toolbarPanelSection(profile, g, tab, records)

        return when (variant) {
            ChromeStageVariant.HOME_DEFAULT -> {
                var r: List<RowRecord> = emptyList()
                g.homeTabContent(rowRecorderOut = { r = it.records })
                tb(DesignPreviewChromeMockupGenerator.ChromeTab.HOME, r)
            }
            ChromeStageVariant.DRAW_DEFAULT -> {
                var r: List<RowRecord> = emptyList()
                g.drawTabContent(rowRecorderOut = { r = it.records })
                tb(DesignPreviewChromeMockupGenerator.ChromeTab.DRAW, r)
            }
            ChromeStageVariant.DRAW_HIGHLIGHTER -> {
                var r: List<RowRecord> = emptyList()
                g.drawTabContent(PenConfig().withPenType(PenType.HIGHLIGHTER), rowRecorderOut = { r = it.records })
                tb(DesignPreviewChromeMockupGenerator.ChromeTab.DRAW, r)
            }
            ChromeStageVariant.DRAW_ERASER -> {
                var r: List<RowRecord> = emptyList()
                g.drawTabContent(PenConfig().withPenType(PenType.ERASER), rowRecorderOut = { r = it.records })
                tb(DesignPreviewChromeMockupGenerator.ChromeTab.DRAW, r)
            }
            ChromeStageVariant.INSERT_DEFAULT -> {
                var r: List<RowRecord> = emptyList()
                g.insertTabContent(rowRecorderOut = { r = it.records })
                tb(DesignPreviewChromeMockupGenerator.ChromeTab.INSERT, r)
            }
            ChromeStageVariant.INSERT_SOLID_FILL -> {
                var r: List<RowRecord> = emptyList()
                g.insertTabContent(
                    shapeStyle = ShapeStyle.DEFAULT.withFillType(FillType.SOLID),
                    selectedShapeIndex = 1,
                    rowRecorderOut = { r = it.records }
                )
                tb(DesignPreviewChromeMockupGenerator.ChromeTab.INSERT, r)
            }
            ChromeStageVariant.INSERT_IMAGE_SELECTED -> {
                var r: List<RowRecord> = emptyList()
                g.insertTabContent(
                    selectedImageStyle = ImageStyle(border = LineStyle()),
                    rowRecorderOut = { r = it.records }
                )
                tb(DesignPreviewChromeMockupGenerator.ChromeTab.INSERT, r)
            }
            ChromeStageVariant.LAYOUT_DEFAULT -> {
                var r: List<RowRecord> = emptyList()
                g.layoutTabContent(rowRecorderOut = { r = it.records })
                tb(DesignPreviewChromeMockupGenerator.ChromeTab.LAYOUT, r)
            }
            ChromeStageVariant.LAYOUT_CUSTOM_MARGIN -> {
                var r: List<RowRecord> = emptyList()
                g.layoutTabContent(customMargin = true, rowRecorderOut = { r = it.records })
                tb(DesignPreviewChromeMockupGenerator.ChromeTab.LAYOUT, r)
            }
            ChromeStageVariant.LIBRARY_EMPTY -> {
                var r: List<RowRecord> = emptyList()
                g.libraryEmptyState(recorderOut = { r = it.records })
                centeredBlockSection(profile, r)
            }
            ChromeStageVariant.LIBRARY, ChromeStageVariant.OVERLAYS -> "{mode:\"static\"}"
        }
    }

    // ===== typescale / lineCounts 데이터 테이블 =====

    /** 밀도 160(배율 1.0)의 가상 프로파일 — sp→dp 순수 변환값만 얻기 위한 도구. */
    private val dpOnlyProfile = DesignPreviewDisplayProfile(160)

    private fun typescaleLiteral(): String =
        DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP.entries.joinToString(",\n    ") { (role, sp) ->
            val values = DesignPreviewProfile.FONT_SCALES.map { fs -> DesignPreviewProfile.spToPx(sp, fs, dpOnlyProfile) }
            "${jsStr(role)}:${jsDoubleArray(values)}"
        }

    private fun lineCountsLiteral(): String =
        ChromeFontScaleLineCounts.table.entries.joinToString(",\n    ") { (rowId, cells) ->
            val values = DesignPreviewProfile.FONT_SCALES.map { fs ->
                cells.getValue(fs.toFontScaleToken()).lineCount
            }
            "${jsStr(rowId)}:${jsIntArray(values)}"
        }

    private fun sectionsLiteral(): String =
        DesignPreviewProfile.DISPLAY_PROFILES.flatMap { profile ->
            ChromeStageVariant.entries.map { variant -> sectionFor(profile, variant) }
        }.joinToString(",\n    ")

    /** `GEO.tabBandDeltaDp` — [DesignPreviewGeometryReference.TAB_BAND_GROWTH_DELTA_DP] 를 fsTokens 순서로 직렬화한다(SSoT, 재유도 아님). */
    private fun tabBandDeltaLiteral(): String =
        jsDoubleArray(
            DesignPreviewProfile.FONT_SCALES.map { fs ->
                DesignPreviewGeometryReference.TAB_BAND_GROWTH_DELTA_DP.getValue(fs.toFontScaleToken())
            }
        )

    private fun geoDataLiteral(): String = buildString {
        appendLine("var GEO = {")
        appendLine("  fsTokens: ${jsIntArray(DesignPreviewProfile.FONT_SCALES.map { it.toFontScaleToken() })},")
        appendLine("  typescale: {")
        appendLine("    ${typescaleLiteral()}")
        appendLine("  },")
        appendLine("  lineCounts: {")
        appendLine("    ${lineCountsLiteral()}")
        appendLine("  },")
        appendLine("  tabBandByLc: ${jsDoubleArray(DesignPreviewGeometryReference.TAB_BAND_HEIGHT_BY_LINE_COUNT)},")
        appendLine("  tabBandDeltaDp: ${tabBandDeltaLiteral()},")
        appendLine("  sections: [")
        appendLine("    ${sectionsLiteral()}")
        appendLine("  ]")
        appendLine("};")
    }

    /**
     * `DocunoteGeometryEngine` 엔진 텍스트 — ES5 `function(){}` 작법만 사용한다.
     * `compute(fsToken)` 은 [GEO] 만 입력으로 받는 순수 함수(DOM 무접촉), `apply(fsToken)` 은
     * `compute` 결과를 class+occurrence 주소로 DOM 에 재기입한다. `fsToken` 이 기준점(100)이면
     * `apply` 는 최초 재기입 직전에 캐시한 원본 인라인 **문자열**을 그대로 되써 복원한다
     * (기준점 인라인 선언 문자열까지 원본과 동일 — 수치 왕복 재직렬화 없음). 미등록 fsToken·
     * 주소 해석 실패·뷰어 chrome 루트 부재는 전부 즉시 `throw` 다(fail-loud — 값 층 단독
     * 전환이나 일부 행만 동결된 부분 상태를 무음으로 남기지 않는다).
     */
    private fun engineText(): String = """
        var DocunoteGeometryEngine = (function () {
          function fsIndex(fsToken) {
            var i;
            for (i = 0; i < GEO.fsTokens.length; i++) {
              if (GEO.fsTokens[i] === fsToken) { return i; }
            }
            return -1;
          }

          function lh(role, i) { return GEO.typescale[role][i]; }
          function lc(lcRef, i) { return lcRef ? GEO.lineCounts[lcRef][i] : 1; }
          function textH(t, i) { return lc(t.l, i) * lh(t.r, i); }

          function rowHeightDp(row, i) {
            if (!row.g) { return row.fix; }
            var h = 0;
            var k;
            for (k = 0; k < row.texts.length; k++) {
              var th = textH(row.texts[k], i);
              if (row.c === 'max') { h = Math.max(h, th); } else { h = h + th; }
            }
            return Math.max(row.minH, h + row.vp);
          }

          // 탭 밴드는 rowHeightDp 의 텍스트+vPad 클램프 모델을 쓰지 않는다 — M3 Tab 컨테이너
          // 상수(1줄 48dp/2줄 72dp)의 단순 지배 가정이 실노드 pin(lineCount 고정 구간에서도
          // 연속 성장)으로 반증됐기 때문이다. 대신 lineCount 단계별 상수(GEO.tabBandByLc)와
          // 그 실노드 곡선을 fs=1.0 앵커 대비 델타로 옮긴 성장 하한(GEO.tabBandDeltaDp)을
          // 동시에 만족하는 하한을 쓴다 — Kotlin 참조 DesignPreviewGeometryReference.maxRowHeightDp
          // 와 동형 산식(이식 동등성 대조 대상).
          function tabBandHeightDp(section, i) {
            var maxLc = 1;
            var t, k;
            for (t = 0; t < section.tabs.length; t++) {
              var tabTexts = section.tabs[t].texts;
              for (k = 0; k < tabTexts.length; k++) {
                maxLc = Math.max(maxLc, lc(tabTexts[k].l, i));
              }
            }
            var byLc = GEO.tabBandByLc[maxLc - 1];
            var deltaFloor = GEO.tabBandByLc[0] + GEO.tabBandDeltaDp[i];
            return Math.max(byLc, deltaFloor);
          }

          // 세로 누적(y)·행 높이는 전 산식이 dp 공간에서 진행한다(Kotlin 참조 기하와 동일
          // 좌→우 결합 순서 — IEEE754 상 동일 산출 보장). 최종 px 사상은 이 dp 좌표계 산출이
          // 끝난 뒤, 이 함수들이 반환 직전에 section.s 를 단 한 번만 곱해 수행한다(사상은
          // 섹션 자기 배율 곱 1벌로 5밀도를 커버).

          function computeToolbarSection(section, i) {
            var bandH = tabBandHeightDp(section, i);
            var y = bandH + section.pad;
            var rows = [];
            var r;
            for (r = 0; r < section.rows.length; r++) {
              var row = section.rows[r];
              var rh = rowHeightDp(row, i);
              var entry = { top: y * section.s, height: rh * section.s };
              if (row.k === 'switchRow') {
                var titleH = textH(row.texts[0], i);
                var subH = textH(row.texts[1], i);
                var textTop = y + (rh - (titleH + subH)) / 2;
                entry.titleTop = textTop * section.s;
                entry.titleH = titleH * section.s;
                entry.subTop = (textTop + titleH) * section.s;
                entry.subH = subH * section.s;
              }
              rows.push(entry);
              y = y + rh + row.gap;
            }
            return { bandH: bandH * section.s, rows: rows };
          }

          function computeCenteredBlock(section, i) {
            var heights = [];
            var r;
            for (r = 0; r < section.rows.length; r++) {
              heights.push(rowHeightDp(section.rows[r], i));
            }
            var total = 0;
            for (r = 0; r < section.rows.length; r++) {
              total = total + heights[r];
              if (r < section.rows.length - 1) { total = total + section.rows[r].gap; }
            }
            var y = section.centerY - total / 2;
            var rows = [];
            for (r = 0; r < section.rows.length; r++) {
              rows.push({ top: y * section.s, height: heights[r] * section.s });
              y = y + heights[r] + section.rows[r].gap;
            }
            return { rows: rows };
          }

          function compute(fsToken) {
            var f = Number(fsToken);
            var i = fsIndex(f);
            if (i < 0) { throw new Error('geometry-engine: unknown fsToken ' + f); }
            var out = [];
            var s;
            for (s = 0; s < GEO.sections.length; s++) {
              var section = GEO.sections[s];
              if (section.mode === 'toolbarPanel') {
                out.push(computeToolbarSection(section, i));
              } else if (section.mode === 'centeredBlock') {
                out.push(computeCenteredBlock(section, i));
              } else {
                out.push(null);
              }
            }
            return out;
          }

          // 기준점 복원 캐시는 원본 인라인 문자열 그 자체다 — 수치 파싱·재직렬화 없이 처음
          // 재기입하기 직전의 style.top/style.height 문자열을 그대로 보관했다가 그대로 되쓴다
          // (인라인 선언이 없던 요소는 빈 문자열이 복원되어 CSS class 값으로 되돌아간다).
          function cacheBox(el) {
            if (!el) { throw new Error('geometry-engine: addressed element missing'); }
            if (!el.hasOwnProperty('__dnT')) {
              el.__dnT = el.style.top;
              el.__dnH = el.style.height;
            }
          }

          function restoreBox(el) {
            if (!el) { throw new Error('geometry-engine: addressed element missing'); }
            if (el.hasOwnProperty('__dnT')) {
              el.style.top = el.__dnT;
              el.style.height = el.__dnH;
            }
          }

          function setBox(el, top, height) {
            if (!el) { throw new Error('geometry-engine: addressed element missing'); }
            cacheBox(el);
            el.style.top = top + 'px';
            if (height !== null && height !== undefined) { el.style.height = height + 'px'; }
          }

          // positional order-manifest — 서수는 panelEl(chrome-toolbar 또는 stage) 의 실 DOM
          // 직속 자식 인덱스 그대로다(중첩 div — segmented 형제 항목·shape-btn 아이콘 등 — 는
          // 등록 비대상이라 이 서수 공간에 나타나지 않는다).
          function addressedEl(panelEl, ord) {
            var el = panelEl.children[ord];
            if (!el) { throw new Error('geometry-engine: address miss ord=' + ord); }
            return el;
          }

          function applyToolbarSection(stageEl, section, computed, fsBase) {
            var toolbar = stageEl.getElementsByClassName('chrome-toolbar')[0];
            var t;
            for (t = 0; t < section.tabs.length; t++) {
              var tabEl = addressedEl(toolbar, section.tabs[t].addr);
              if (fsBase) { restoreBox(tabEl); } else { setBox(tabEl, 0, computed.bandH); }
            }
            var r;
            for (r = 0; r < section.rows.length; r++) {
              var row = section.rows[r];
              var e = computed.rows[r];
              if (row.k === 'switchRow') {
                var titleEl = addressedEl(toolbar, row.titleAddr);
                var subEl = addressedEl(toolbar, row.subAddr);
                if (fsBase) { restoreBox(titleEl); restoreBox(subEl); } else {
                  setBox(titleEl, e.titleTop, e.titleH);
                  setBox(subEl, e.subTop, e.subH);
                }
              } else if (row.addr >= 0) {
                var el = addressedEl(toolbar, row.addr);
                if (fsBase) { restoreBox(el); } else { setBox(el, e.top, e.height); }
              }
            }
          }

          function applyCenteredBlock(stageEl, section, computed, fsBase) {
            var r;
            for (r = 0; r < section.rows.length; r++) {
              var row = section.rows[r];
              var e = computed.rows[r];
              var el = addressedEl(stageEl, row.addr);
              if (fsBase) { restoreBox(el); } else { setBox(el, e.top, row.g ? e.height : null); }
            }
          }

          function apply(fsToken) {
            var f = Number(fsToken);
            var fsBase = f === ${DesignPreviewProfile.BASE_FONT_SCALE.toFontScaleToken()};
            var chromeRoot = document.getElementsByClassName('viewer-chrome')[0];
            if (!chromeRoot) { throw new Error('geometry-engine: viewer-chrome root missing'); }
            var stages = chromeRoot.getElementsByClassName('stage');
            var computed = compute(f);
            var s;
            for (s = 0; s < stages.length; s++) {
              var sectionIndex = Math.floor(s / 2);
              var section = GEO.sections[sectionIndex];
              if (!section || computed[sectionIndex] === null) { continue; }
              if (section.mode === 'toolbarPanel') {
                applyToolbarSection(stages[s], section, computed[sectionIndex], fsBase);
              } else if (section.mode === 'centeredBlock') {
                applyCenteredBlock(stages[s], section, computed[sectionIndex], fsBase);
              }
            }
          }

          return { compute: compute, apply: apply };
        })();
    """.trimIndent()

    /** `<script id="geometry-engine">` 블록 전문 — GEO 데이터 리터럴 + 엔진 정의, 뷰어 블록보다 앞. */
    fun scriptHtml(): String = buildString {
        appendLine("<script id=\"geometry-engine\">")
        append(geoDataLiteral())
        appendLine()
        appendLine(engineText())
        appendLine("</script>")
    }
}
