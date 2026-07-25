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
 * **주소화 범위(현 설계의 의도적 축소, 알려진 간극)**: `apply()` 는 텍스트가 폰트 스케일에
 * 따라 실제로 자라는 행(switchRow 제목/설명, outlinedButton, dropdown, segmented 컨테이너,
 * 탭 라벨)의 DOM 요소만 직접 재기입한다 — 이 행들은 각자의 CSS class(`chrome-value`/
 * `chrome-sublabel`/`chrome-outlined-btn`/`chrome-dropdown`/`chrome-segmented`/`chrome-tab`)
 * 내에서 문서 순서 발생 횟수(occurrence index)로 주소화된다(추가 마크업 없이 positional).
 * 성장하지 않는 형제 행(구분선·스와치·아이콘 버튼 등, 계급 C/D)의 하류 y-전파(cursor 재배치)는
 * `apply()` DOM 재기입 대상이 아니다 — 따라서 fs≠1.0 표시 상태에서 성장 행과 비성장 형제 행
 * 사이의 상대 배치는 기준점과 달라질 수 있고, `apply()` 자체가 자동 게이트 비대상(EN 스위트는
 * `compute()` 만 호출)이라 이 간극은 자동 GREEN 으로 덮이지 않는다 — 그 시각 정합의 1차
 * 게이트는 브라우저 재열람(fs≠1.0 수동 확인)이다. `compute()` 는 이 축소와 무관하게 **전 행**
 * (성장·고정 모두)의 세로 누적을 정확히 산출한다 — switchRow 뒤 행의 y 는 앞선 성장분을
 * 반영해 올바르게 계산되고, 다만 그 값이 비성장 형제 행의 DOM top 재기입으로 이어지지 않을
 * 뿐이다.
 */
internal object DesignPreviewGeometryEngineGenerator {

    /** `Column(verticalArrangement = spacedBy(16))` 탭 밴드-콘텐츠 사이 패딩 — 목업 생성기 상수 단일 정의를 직접 공유한다(SSoT). */
    private val PANEL_PADDING_DP = DesignPreviewChromeMockupGenerator.PANEL_PADDING_DP

    private fun jsStr(s: String): String = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    /** [values] 를 라운드트립 정확 표기(`Double.toString()`)로 JS 배열 리터럴 텍스트로 만든다. */
    private fun jsDoubleArray(values: List<Double>): String =
        values.joinToString(prefix = "[", postfix = "]") { it.toString() }

    private fun jsIntArray(values: List<Int>): String = values.joinToString(prefix = "[", postfix = "]")

    // ===== 행 CSS class 주소화 =====

    private data class RowAddress(val cls: String? = null, val idx: Int = -1, val subIdx: Int = -1)

    /**
     * [records] 를 문서 순서로 순회하며 성장 대상 행의 (class, occurrence index) 주소를
     * 계산한다 — `chrome-value`/`chrome-sublabel` 은 switchRow 제목/설명뿐 아니라 valueRow
     * (`chrome-sublabel`)도 공유하므로, 두 class 각각의 누적 카운터를 전 행에 걸쳐 유지해야
     * 뒤에 오는 switchRow 의 occurrence index 가 올바르다(예: DRAW 탭의 switchRow(Section 0)
     * → [valueRow] → switchRow(Section 4) 순서에서 Section 4 설명은 valueRow 가 이미 쓴
     * `chrome-sublabel` occurrence 를 건너뛰어야 한다).
     */
    private fun computeAddresses(records: List<RowRecord>): List<RowAddress> {
        var valueCount = 0
        var sublabelCount = 0
        var outlinedCount = 0
        var dropdownCount = 0
        var segmentedCount = 0
        return records.map { row ->
            when (row.kind) {
                "switchRow" -> RowAddress(idx = valueCount++, subIdx = sublabelCount++)
                "valueRow" -> { sublabelCount++; RowAddress() }
                "outlinedButton" -> RowAddress(cls = "chrome-outlined-btn", idx = outlinedCount++)
                "dropdown" -> RowAddress(cls = "chrome-dropdown", idx = dropdownCount++)
                "segmented" -> RowAddress(cls = "chrome-segmented", idx = segmentedCount++)
                else -> RowAddress()
            }
        }
    }

    private fun rowLiteral(row: RowRecord, addr: RowAddress): String {
        val texts = row.texts.joinToString(prefix = "[", postfix = "]") { t ->
            "{r:${jsStr(t.role)},l:${t.lcRef?.let { jsStr(it) } ?: "null"}}"
        }
        val combine = if (row.combine == TextSlotCombine.MAX) "max" else "sum"
        val cls = if (row.kind == "switchRow") "\"chrome-value\"" else (addr.cls?.let { jsStr(it) } ?: "null")
        return "{k:${jsStr(row.kind)},g:${row.growthClass.isGrowing},c:${jsStr(combine)}," +
            "texts:$texts,minH:${row.minH},fix:${row.fixedHeightDp},gap:${row.gapAfterDp}," +
            "cls:$cls,idx:${addr.idx},subIdx:${addr.subIdx}}"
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
        val addresses = computeAddresses(contentRecords)
        val rows = contentRecords.zip(addresses).joinToString(",") { (row, addr) -> rowLiteral(row, addr) }
        val tabs = tabRecords.joinToString(",") { rowLiteral(it, RowAddress()) }
        return "{s:${profile.scalePxPerDp},mode:\"toolbarPanel\",pad:$PANEL_PADDING_DP," +
            "tabs:[$tabs],rows:[$rows]}"
    }

    private fun centeredBlockSection(profile: DesignPreviewDisplayProfile, records: List<RowRecord>): String {
        check(records.size == 3) { "libraryEmptyState 행 레코드 수가 3이 아니다: ${records.size}" }
        val addresses = listOf(
            RowAddress(cls = "chrome-empty-icon", idx = 0),
            RowAddress(cls = "chrome-value", idx = 1),
            RowAddress(cls = "chrome-sublabel", idx = 0)
        )
        val rows = records.zip(addresses).joinToString(",") { (row, addr) -> rowLiteral(row, addr) }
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

    private fun geoDataLiteral(): String = buildString {
        appendLine("var GEO = {")
        appendLine("  fsTokens: ${jsIntArray(DesignPreviewProfile.FONT_SCALES.map { it.toFontScaleToken() })},")
        appendLine("  typescale: {")
        appendLine("    ${typescaleLiteral()}")
        appendLine("  },")
        appendLine("  lineCounts: {")
        appendLine("    ${lineCountsLiteral()}")
        appendLine("  },")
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
            return Math.max(row.minH, h);
          }

          // 세로 누적(y)·행 높이는 전 산식이 dp 공간에서 진행한다(Kotlin 참조 기하와 동일
          // 좌→우 결합 순서 — IEEE754 상 동일 산출 보장). 최종 px 사상은 이 dp 좌표계 산출이
          // 끝난 뒤, 이 함수들이 반환 직전에 section.s 를 단 한 번만 곱해 수행한다(사상은
          // 섹션 자기 배율 곱 1벌로 5밀도를 커버).

          function computeToolbarSection(section, i) {
            var bandH = 0;
            var t;
            for (t = 0; t < section.tabs.length; t++) {
              bandH = Math.max(bandH, rowHeightDp(section.tabs[t], i));
            }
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

          function addressed(scopeEl, cls, idx) {
            var list = scopeEl.getElementsByClassName(cls);
            if (!list[idx]) { throw new Error('geometry-engine: address miss ' + cls + ' #' + idx); }
            return list[idx];
          }

          function applyToolbarSection(stageEl, section, computed, fsBase) {
            var toolbar = stageEl.getElementsByClassName('chrome-toolbar')[0];
            var tabEls = toolbar.getElementsByClassName('chrome-tab');
            var t;
            for (t = 0; t < tabEls.length; t++) {
              if (fsBase) { restoreBox(tabEls[t]); } else { setBox(tabEls[t], 0, computed.bandH); }
            }
            var r;
            for (r = 0; r < section.rows.length; r++) {
              var row = section.rows[r];
              var e = computed.rows[r];
              if (row.k === 'switchRow') {
                var titleEl = addressed(toolbar, 'chrome-value', row.idx);
                var subEl = addressed(toolbar, 'chrome-sublabel', row.subIdx);
                if (fsBase) { restoreBox(titleEl); restoreBox(subEl); } else {
                  setBox(titleEl, e.titleTop, e.titleH);
                  setBox(subEl, e.subTop, e.subH);
                }
              } else if (row.cls) {
                var el = addressed(toolbar, row.cls, row.idx);
                if (fsBase) { restoreBox(el); } else { setBox(el, e.top, e.height); }
              }
            }
          }

          function applyCenteredBlock(stageEl, section, computed, fsBase) {
            var r;
            for (r = 0; r < section.rows.length; r++) {
              var row = section.rows[r];
              var e = computed.rows[r];
              var el = addressed(stageEl, row.cls, row.idx);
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
