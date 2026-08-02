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
 * 싣는다 — `apply()` 는 그 서수를 `panelEl.children[ord]` 로 직접 해석한다. 탭 밴드
 * ([RowRecorder] 인스턴스 하나)와 콘텐츠 영역(별도 인스턴스)은 서수 공간을 나눠 쓰므로,
 * 콘텐츠 행의 서수에는 탭 밴드가 등록한 요소 수만큼 오프셋을 더해 결합한다(centeredBlock 은
 * `libraryAppBar` 가 emit 하는 비-recorder 래퍼 div 1개만큼 오프셋을 더한다). 서수는 두
 * 경로로 노출된다 — 레거시 축소 노출 `addr`/`titleAddr`/`subAddr`([ADDRESSED_KINDS] 로 한정,
 * EN-4/EN-6 이 소비)와, 그 상위 집합인 `els[]`([RowRecord.elements] 전수, kind 무관 — `apply()`
 * 의 실 재기입 대상은 이 배열이다).
 *
 * **`apply()` 의 재기입 범위 — 전 요소**: switchRow 를 제외한 모든 행은 `els[]` 를 순회해
 * 요소별 [ElementHeightMode] 태그(`n`=top 만, `r`=행 높이 추종, `t:<role>`=자기 typescale
 * role 추종)로 top(+height)을 재기입한다 — 성장 행이든 고정 행이든(구분선·스와치·아이콘
 * 버튼·슬라이더 track/fill/thumb/tick 등) 예외 없이 자기 서수의 top 을 매 `apply()` 호출마다
 * 다시 쓴다("(라) apply 전 요소 전파"). switchRow 는 제목/설명(텍스트 wrap-aware 센터링,
 * 기존 산식 그대로)과 track/thumb(row 성장분의 절반만큼 미는 재센터링 — `entry.trackTop`/
 * `entry.thumbTop`, [RowElement.dyDp] 의 fs=1.0 오프셋 차만으로 유도해 별도 상수 없이
 * 성립한다)를 별도 산식으로 처리한다. `compute()` 는 이 재기입 대상 확장과 무관하게 항상
 * **전 행**(성장·고정 모두)의 세로 누적을 정확히 산출해 왔다 — 이제 `apply()` 가 그 산출을
 * 완전히 반영한다.
 *
 * **Contract C2 의 "단일 점의 정확한 값·기하 동시 보유" 실태 일치 — 세로 축 한정**: 이
 * 전 요소 재기입과 [DesignPreviewGeometryEngineTextRoleCoverageGateTest] 의 텍스트-역할 박스
 * 전수 폐쇄가 결합해, `preview-contract.md` C2 의 "어느 표시 상태에서도 스테이지는 단일 점의
 * 정확한 값·기하를 동시 보유"라는 문면과 산출물 실태가 일치한다 — 단 이 일치는 **top/height
 * (세로) 축에 한한다**. `compute()`/`apply()` 는 세로만 산출·재기입하고, 가로(x/width)는
 * 기준점(fs=1.0) 커밋 좌표를 그대로 유지한다(성장 모델이 세로 성장으로 정의된 의도된 스코프
 * 한정이지, 문면 재개정이 아니다 — Contract 문면 자체에는 축 구분이 없으므로 이 한정을 이
 * KDoc 이 실태로 명시한다). `sectionFor` 가 `mode:"static"` 으로 emit 하는 LIBRARY/OVERLAYS
 * 스코프는 이 엔진이 아예 개입하지 않는 별도 표시 상태인데, 그 스테이지의 텍스트-역할 박스도
 * fs 별 typescale CSS 변수 오버라이드(`body.viewer-fs-*` 블록)는 그대로 받는다 — 즉 static
 * 스코프의 C2 적합은 세로 축에서도 **아직 폐쇄되지 않은 잔여 갭**이다(엔진 재기입 대상이
 * 아니면서 fs 성장은 받으므로). [DesignPreviewGeometryEngineTextRoleCoverageGateTest] 의 면제
 * 목록은 그 박스들이 이 엔진의 검증 스코프 밖임을 선언할 뿐 비성장 실증이 아니며, 이 갭의
 * 확인은 브라우저 재열람·실기기 관측 몫이다.
 */
internal object DesignPreviewGeometryEngineGenerator {

    /** `Column(verticalArrangement = spacedBy(16))` 탭 밴드-콘텐츠 사이 패딩 — 목업 생성기 상수 단일 정의를 직접 공유한다(SSoT). */
    private val PANEL_PADDING_DP = DesignPreviewChromeMockupGenerator.PANEL_PADDING_DP

    /**
     * `addr`/`titleAddr`/`subAddr`(레거시 축소 노출, 행당 최대 2주소) 를 emit 받는 행 종류 —
     * toolbarPanel 컨텍스트의 성장 행 5종(switchRow/outlinedButton/dropdown/segmented/tab) +
     * centeredBlock 컨텍스트의 3행 전부(libraryEmptyIcon 은 고정이지만 이 컨텍스트에서는 항상
     * 주소를 싣는다). **콘텐츠 행**의 재기입은 `els[]`(kind 무관, [RowRecord.elements] 전수)가
     * 담당하고 이 집합의 addr 는 `DesignPreviewGeometryEngineManifestGateTest`(EN-4)/
     * `DesignPreviewGeometryEngineBaseEquivalenceGateTest`(EN-6)가 소비하는 fs=1.0 실 DOM 값
     * zip 축소 노출로 남아 있다 — 단 **탭 밴드만은 예외**로, `applyToolbarSection` 이 여전히
     * `section.tabs[t].addr` 로 밴드 높이를 재기입한다(탭 요소의 els[0].o 와 addr 는 같은
     * 서수라 값 층 이중성은 없다). 다중 요소 행(valueRow/textFieldGridRow/textFieldGridLabelRow/
     * shapeGridRow)은 단일/이중 필드로 표현 불가라 애초에 이 집합에 들지 않는다.
     */
    internal val ADDRESSED_KINDS = setOf(
        "switchRow", "outlinedButton", "dropdown", "segmented", "tab",
        "libraryEmptyIcon", "libraryEmptyTitle", "libraryEmptySubtitle"
    )

    private fun jsStr(s: String): String = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    /**
     * [ElementHeightMode] 를 `els[].m` 압축 문자열로 인코딩한다 — `apply()` 의 generic 요소
     * 루프가 이 문자열 접두로 분기한다(`"n"`=top 만, `"r"`=행 높이 추종, `"t:<role>"`=자기
     * typescale role 추종). [ElementHeightMode.SwitchRowSpecial] 은 switchRow 전용 4요소용
     * 마커로만 emit 될 뿐 generic 루프가 소비하지 않는다(별도 track/thumb 재센터링 산식).
     */
    private fun modeTag(mode: ElementHeightMode): String = when (mode) {
        ElementHeightMode.None -> "n"
        ElementHeightMode.Row -> "r"
        is ElementHeightMode.Text -> "t:${mode.role}"
        ElementHeightMode.SwitchRowSpecial -> "s"
    }

    /** [NestedCell.heightMode] 를 `els[].kids[].m` 압축 문자열로 인코딩한다(현재 `"r"`=`ROW` 단일). */
    private fun nestedModeTag(mode: NestedCellHeightMode): String = when (mode) {
        NestedCellHeightMode.ROW -> "r"
    }

    /** [values] 를 라운드트립 정확 표기(`Double.toString()`)로 JS 배열 리터럴 텍스트로 만든다. */
    private fun jsDoubleArray(values: List<Double>): String =
        values.joinToString(prefix = "[", postfix = "]") { it.toString() }

    private fun jsIntArray(values: List<Int>): String = values.joinToString(prefix = "[", postfix = "]")

    /**
     * [row] 하나의 GEO 리터럴 — [row.elements] 가 이미 보유한 전역 서수에 [elementOrdinalOffset]
     * 을 더한 두 표기를 함께 emit 한다: 레거시 축소 노출 `addr`/`titleAddr`+`subAddr`
     * ([ADDRESSED_KINDS] 밖은 `-1`, EN-4/EN-6 전용) 와, `apply()` 가 실제로 순회하는 `els[]`
     * (kind 무관 전 요소, 서수+[RowElement.dyDp]+[modeTag] 인코딩).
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
        // kind·addr 노출 여부와 무관하게 이 행이 등록한 패널-직속 요소 전수를 노출한다 —
        // apply() 의 전 요소 전파("(라)")가 addr 축소 노출이 아니라 이 배열을 순회한다.
        // nestedCells 가 있으면(segmented 컨테이너) kids 필드를 병기한다(D74=A) — 비어 있으면
        // 필드 자체를 생략해 기존 pin 정규식·산출물 크기를 보존한다.
        val els = row.elements.joinToString(prefix = "[", postfix = "]") { el ->
            val kidsField = if (el.nestedCells.isEmpty()) {
                ""
            } else {
                val kids = el.nestedCells.joinToString(prefix = "[", postfix = "]") { cell ->
                    "{ci:${cell.childIndex},m:${jsStr(nestedModeTag(cell.heightMode))}}"
                }
                ",kids:$kids"
            }
            val gridField = if (el.gridRowIndex == 0) "" else ",gr:${el.gridRowIndex}"
            "{o:${el.ordinal + elementOrdinalOffset},dy:${el.dyDp},m:${jsStr(modeTag(el.heightMode))}$gridField$kidsField}"
        }
        return "{k:${jsStr(row.kind)},g:${row.growthClass.isGrowing},c:${jsStr(combine)}," +
            "texts:$texts,minH:${row.minH},fix:${row.fixedHeightDp},gap:${row.gapAfterDp}," +
            "vp:${row.vPad},fl:${row.layoutFloorDp},n:${row.elements.size},$addrFields,els:$els}"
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
        val di = DesignPreviewProfile.DISPLAY_PROFILES.indexOf(profile)
        // 미등재 밀도는 -1 을 그대로 실어 GEO.typescaleLine[role][-1] → undefined/NaN 으로
        // 무음 전파되므로 emit 시점에 막는다.
        require(di >= 0) { "미등재 밀도 프로파일 ${profile.densityDpi} — DISPLAY_PROFILES 에 없다" }
        return "{s:${profile.scalePxPerDp},di:$di,mode:\"toolbarPanel\",pad:$PANEL_PADDING_DP," +
            "tabs:[$tabs],rows:[$rows]}"
    }

    /**
     * `stagePair` 가 스테이지마다 [RowRecorder] 등록 없이 `chrome-badge` div 1개를 먼저 emit
     * 하고(`badge()` — 모든 stage 공통), 이어서 `libraryEmptyState` 가 상태바 div 1개
     * (`statusBar()`, D123=B) 와 `libraryAppBar`(`chrome-appbar` 래퍼 div 1개, 내부에 제목만 —
     * `showImportIcon=false`)를 마찬가지로 등록 없이 emit 한다 — icon/title/subtitle 3행의
     * 서수 앞에 그 셋(badge + 상태바 + appbar 래퍼) 만큼 오프셋을 더해야 `stageEl.children[ord]`
     * 가 올바른 실 DOM 위치를 가리킨다.
     */
    private const val LIBRARY_EMPTY_PRECEDING_UNTRACKED_CHILDREN = 3

    private fun centeredBlockSection(profile: DesignPreviewDisplayProfile, records: List<RowRecord>): String {
        check(records.size == 3) { "libraryEmptyState 행 레코드 수가 3이 아니다: ${records.size}" }
        val rows = records.joinToString(",") { row ->
            rowLiteral(row, elementOrdinalOffset = LIBRARY_EMPTY_PRECEDING_UNTRACKED_CHILDREN)
        }
        // 상태바+AppBar 밴드 아래 가시 영역의 중점 — 프레임 전체 절반이 아니다(D123=B, SSoT
        // DesignPreviewGeometryReference.centerY).
        val centerY = DesignPreviewGeometryReference.centerY(profile.densityDpi, profile.logicalHeightDp)
        val di = DesignPreviewProfile.DISPLAY_PROFILES.indexOf(profile)
        // 미등재 밀도는 -1 을 그대로 실어 GEO.typescaleLine[role][-1] → undefined/NaN 으로
        // 무음 전파되므로 emit 시점에 막는다.
        require(di >= 0) { "미등재 밀도 프로파일 ${profile.densityDpi} — DISPLAY_PROFILES 에 없다" }
        return "{s:${profile.scalePxPerDp},di:$di,mode:\"centeredBlock\",centerY:$centerY,rows:[$rows]}"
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

    /**
     * `GEO.typescale` — 역할별 단일 줄 자연 라인박스 dp 9배열
     * ([DesignPreviewGeometryReference.naturalLineBoxDp], 폰트 메트릭 파생 [DesignPreviewFontMetrics.LINE_BOX_RATIO]
     * x fontSizeDp). 역할 집합은 [DesignPreviewGeometryReference.ROLE_FONT_SIZE_SP] 8종 그대로다.
     */
    private fun typescaleLiteral(): String =
        DesignPreviewGeometryReference.ROLE_FONT_SIZE_SP.keys.joinToString(",\n    ") { role ->
            val values = DesignPreviewProfile.FONT_SCALES.map { fs ->
                DesignPreviewGeometryReference.naturalLineBoxDp(role, fs)
            }
            "${jsStr(role)}:${jsDoubleArray(values)}"
        }

    /**
     * `GEO.typescaleLine` — 역할별 **밀도별** 다중 줄 가산항 dp 배열(역할 → 밀도 인덱스(`di`,
     * [DesignPreviewProfile.DISPLAY_PROFILES] 순서) → fs 9배열의 2단 구조).
     * [DesignPreviewGeometryReference.additiveLineHeightDp] 가 밀도 자신의 px 공간에서
     * 정확한 `ceil` 을 적용해 산출한다(fontSize sp 변환값 x M3 선언 비율(line-height sp /
     * fontSize sp) 뒤 ceil, 실기기 확정 법칙 — [typescaleLiteral] 의 [GEO.typescale] 은 단일
     * 줄 항이라 밀도 불변 1단 배열로 남지만, 이 축만 밀도별 정확 ceil 을 위해 2단으로
     * 확장한다). [typescaleLiteral] 과 같은 역할 집합을 공유한다.
     */
    private fun typescaleLineLiteral(): String =
        DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP.keys.joinToString(",\n    ") { role ->
            val perDensity = DesignPreviewProfile.DISPLAY_PROFILES.joinToString(",") { profile ->
                val values = DesignPreviewProfile.FONT_SCALES.map { fs ->
                    DesignPreviewGeometryReference.additiveLineHeightDp(role, fs, profile.densityDpi)
                }
                jsDoubleArray(values)
            }
            "${jsStr(role)}:[$perDensity]"
        }

    private fun lineCountsLiteral(): String =
        ChromeFontScaleLineCounts.table.entries.joinToString(",\n    ") { (rowId, cells) ->
            val values = DesignPreviewProfile.FONT_SCALES.map { fs ->
                cells.getValue(fs.toFontScaleToken()).lineCount
            }
            "${jsStr(rowId)}:${jsIntArray(values)}"
        }

    /**
     * `GEO.provenance` — [ChromeFontScaleLineCounts.table] 각 행의 fs 토큰 순 provenance를
     * [GeometryCellProvenance.toGeoCode] SSoT 사상으로 압축한 9자 코드 문자열(D86=A). 데이터
     * 리터럴 키 emit 뿐이다 — 엔진 텍스트(`compute`/`apply`)는 이 필드를 멤버 접근으로 읽지
     * 않는다(provisional badge 문구는 [DesignPreviewViewerGenerator] 가 이 Kotlin 표를 생성
     * 시점에 직접 소비해 산출하고, 그 산출을 뷰어가 다시 브라우저에서 읽지 않는다 — "뷰어 계산
     * 0"). 따라서 `EngineAllowlistScanner.ALLOWED_GENERIC_MEMBERS` 증설 대상이 아니다 —
     * kids·ci 동형 파급이 성립하려면 `.provenance` 점 표기 멤버 접근이 실재해야 하는데, 이
     * 필드는 객체 리터럴 키로만 emit·소비되어 그 조건이 성립하지 않는다.
     */
    private fun provenanceLiteral(): String =
        ChromeFontScaleLineCounts.table.entries.joinToString(",\n    ") { (rowId, cells) ->
            val code = DesignPreviewProfile.FONT_SCALES.joinToString("") { fs ->
                cells.getValue(fs.toFontScaleToken()).provenance.toGeoCode().toString()
            }
            "${jsStr(rowId)}:${jsStr(code)}"
        }

    private fun sectionsLiteral(): String =
        DesignPreviewProfile.DISPLAY_PROFILES.flatMap { profile ->
            ChromeStageVariant.entries.map { variant -> sectionFor(profile, variant) }
        }.joinToString(",\n    ")

    /**
     * `GEO.gridRowCount` — [DesignPreviewGeometryReference.SHAPE_GRID_ROW_COUNT](도형 grid
     * DEVICE census)를 fsTokens 순서로 직렬화한다(SSoT, 재유도 아님) — 엔진의
     * `shapeGridChainHeightDp` 가 이 배열을 소비해 `shapeGridRow` 의 체인 진행 폭을 산출한다.
     */
    private fun gridRowCountLiteral(): String =
        jsIntArray(
            DesignPreviewProfile.FONT_SCALES.map { fs ->
                DesignPreviewGeometryReference.SHAPE_GRID_ROW_COUNT.getValue(fs.toFontScaleToken())
            }
        )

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
        appendLine(
            "  baseFsIndex: ${DesignPreviewProfile.FONT_SCALES.indexOf(DesignPreviewProfile.BASE_FONT_SCALE)},"
        )
        appendLine("  typescale: {")
        appendLine("    ${typescaleLiteral()}")
        appendLine("  },")
        appendLine("  typescaleLine: {")
        appendLine("    ${typescaleLineLiteral()}")
        appendLine("  },")
        appendLine("  lineCounts: {")
        appendLine("    ${lineCountsLiteral()}")
        appendLine("  },")
        appendLine("  provenance: {")
        appendLine("    ${provenanceLiteral()}")
        appendLine("  },")
        appendLine("  tabBandByLc: ${jsDoubleArray(DesignPreviewGeometryReference.TAB_BAND_HEIGHT_BY_LINE_COUNT)},")
        appendLine("  tabBandDeltaDp: ${tabBandDeltaLiteral()},")
        appendLine("  gridRowCount: ${gridRowCountLiteral()},")
        appendLine("  sections: [")
        appendLine("    ${sectionsLiteral()}")
        appendLine("  ]")
        appendLine("};")
    }

    /**
     * `DocunoteGeometryEngine` 엔진 텍스트 — ES5 `function(){}` 작법만 사용한다.
     * `compute(fsToken)` 은 [GEO] 만 입력으로 받는 순수 함수(DOM 무접촉), `apply(fsToken)` 은
     * `compute` 결과를 positional order-manifest 서수로 DOM 에 재기입한다 — switchRow 를
     * 제외한 모든 행은 `els[]` 전 요소를 순회해 top(+height)을 재기입한다("(라) apply 전 요소
     * 전파"). `fsToken` 이 기준점(100)이면 `apply` 는 최초 재기입 직전에 캐시한 원본 인라인
     * **문자열**을 그대로 되써 복원한다(기준점 인라인 선언 문자열까지 원본과 동일 — 수치 왕복
     * 재직렬화 없음). 미등록 fsToken·주소 해석 실패·뷰어 chrome 루트 부재는 전부 즉시 `throw`
     * 다(fail-loud — 값 층 단독 전환이나 일부 행만 동결된 부분 상태를 무음으로 남기지 않는다).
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
          // di(밀도 인덱스, DesignPreviewProfile.DISPLAY_PROFILES 순서) — 다중 줄 가산항만
          // 밀도별 정확한 ceil 을 쓰므로(Kotlin 참조 DesignPreviewGeometryReference.additiveLineHeightDp
          // KDoc "밀도별 정확 ceil" 참고) GEO.typescaleLine 은 role -> [di][i] 2단 구조다.
          function lhAdd(role, i, di) { return GEO.typescaleLine[role][di][i]; }
          function lc(lcRef, i) { return lcRef ? GEO.lineCounts[lcRef][i] : 1; }
          // 단일 줄(N=1) 은 자연 라인박스 그대로, 다중 줄(N>=2) 은 자연 라인박스 + (N-1) x
          // 가산항 — Kotlin 참조 DesignPreviewGeometryReference.textSlotHeightDp 와 동형
          // 산식(이식 동등성 대조 대상).
          function textH(t, i, di) {
            var n = lc(t.l, i);
            var base = lh(t.r, i);
            if (n <= 1) { return base; }
            return base + (n - 1) * lhAdd(t.r, i, di);
          }

          function rowHeightDp(row, i, di) {
            if (!row.g) { return row.fix; }
            var h = 0;
            var k;
            for (k = 0; k < row.texts.length; k++) {
              var th = textH(row.texts[k], i, di);
              if (row.c === 'max') { h = Math.max(h, th); } else { h = h + th; }
            }
            return Math.max(row.minH, h + row.vp);
          }

          // row 가 Cursor 진행·chainBottom 누적에서 실제로 예약하는 세로 슬롯(dp) —
          // row.fl(layoutFloorDp) > 0 인 행(outlinedButton/segmented, F-2)만 rowHeightDp
          // (가시 높이)와 갈린다. Kotlin 참조 DesignPreviewGeometryReference.rowLayoutHeightDp
          // 와 동형 산식(이식 동등성 대조 대상).
          function rowLayoutHeightDp(row, i, di) {
            var rh = rowHeightDp(row, i, di);
            return row.fl > 0 ? Math.max(row.fl, rh) : rh;
          }

          // shapeGridRow 전체 그리드 footprint(dp) — gridRowCount(fs) x rowHeightDp(row,i,di,
          // 단일 셀 모델 그대로) + (gridRowCount(fs)-1) x SHAPE_GRID_GAP_DP. 개별 셀 top/height
          // (rh, computeRowElements)는 이 함수와 무관하고, 체인 진행 폭(rowChainAdvanceDp 의
          // JS 이식 대응 분기)만 이 값을 쓴다 — Kotlin 참조 DesignPreviewGeometryReference.shapeGridChainHeightDp
          // 와 동형 산식(이식 동등성 대조 대상).
          function shapeGridChainHeightDp(row, i, di) {
            var rh = rowHeightDp(row, i, di);
            var rowCount = GEO.gridRowCount[i];
            if (rowCount === undefined) {
              throw new Error('geometry-engine: grid row count missing for fs index ' + i);
            }
            return rh + (rowCount - 1) * (rh + ${DesignPreviewChromeMockupGenerator.SHAPE_GRID_GAP_DP});
          }

          // 탭 밴드는 rowHeightDp 의 텍스트+vPad 클램프 모델을 쓰지 않는다 — M3 Tab 컨테이너
          // 상수(1줄 48dp/2줄 72dp)의 단순 지배 가정이 실노드 pin(lineCount 고정 구간에서도
          // 연속 성장)으로 반증됐기 때문이다. 대신 lineCount 단계별 상수(GEO.tabBandByLc)와
          // 그 실노드 곡선을 fs=1.0 앵커 대비 델타로 옮긴 성장 하한(GEO.tabBandDeltaDp)을
          // 동시에 만족하는 하한을 쓴다. Kotlin 참조 DesignPreviewGeometryReference.tabBandHeightDp
          // 와 **값은 동등하되 형태는 다르다** — 참조는 델타 항이 전 fs 구간에서 lineCount 단계
          // 상수를 지배한다는 실측 사실을 반영해 단일식(hByLc[0] + delta)이고, 이 이식본은
          // lineCount 단계 상수를 안전망 항으로 유지한다. 이식 동등성 대조는 두 산출값 사이에서
          // 성립한다(형태 동일성이 아니라 값 동등성이 계약이다).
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
            // Kotlin 참조와 동형의 fail-loud — lineCount 미등재를 undefined→NaN 으로 무음
            // 전파하면 뷰어 전 행 top 이 'NaNpx' 로 조용히 붕괴한다(실기기 캡처가 잠정
            // lineCount 셀을 3 이상으로 정정하면 실제로 도달하는 경로).
            if (byLc === undefined) {
              throw new Error('geometry-engine: tab band lineCount ' + maxLc + ' has no hByLc entry');
            }
            var deltaFloor = GEO.tabBandByLc[0] + GEO.tabBandDeltaDp[i];
            if (GEO.tabBandDeltaDp[i] === undefined) {
              throw new Error('geometry-engine: tab band growth delta missing for fs index ' + i);
            }
            return Math.max(byLc, deltaFloor);
          }

          // 세로 누적(y)·행 높이는 전 산식이 dp 공간에서 진행한다(Kotlin 참조 기하와 동일
          // 좌→우 결합 순서 — IEEE754 상 동일 산출 보장). 최종 px 사상은 이 dp 좌표계 산출이
          // 끝난 뒤, 이 함수들이 반환 직전에 section.s 를 단 한 번만 곱해 수행한다(사상은
          // 섹션 자기 배율 곱 1벌로 5밀도를 커버).

          // row.els[] 전 요소의 (top, height|null) — [dp] 공간에서 top = y + el.dy(y 는 호출부가
          // 이미 centerOff 를 더해 넘긴다 — computeToolbarSection 참고), height 는 heightMode
          // 태그(els[].m)로 분기한다: 'r'(행 높이 rh 추종) / 't:<role>'(자기 typescale role 의
          // 단일 줄 높이 lh(role,i) 추종, lc 는 role 슬롯이 lcRef 를 두지 않으므로 항상 1) /
          // 'n'(top 만, height 는 emit 시점 값 유지) / 's'(switchRow 전용 마커 — 이 함수가
          // 아니라 computeToolbarSection 의 switchRow 분기가 처리하므로 건너뛴다). els[].kids 가
          // 있으면(segmented 컨테이너) 중첩 셀 산출도 병기한다 — 현재 ROW 단일 모드라
          // 셀 height 는 항상 rh*s(소속 행 높이 균일 기입, top 은 컨테이너-상대 0 불변이라
          // 산출하지 않는다 — 부모 컨테이너 자체가 centerOff 만큼 이미 밀렸으므로 자식은 추가
          // 보정이 불필요하다). 반환 직전 section.s 를 곱해 px 로 사상한다.
          function computeRowElements(row, y, rh, i, s) {
            var out = [];
            var k;
            for (k = 0; k < row.els.length; k++) {
              var el = row.els[k];
              if (el.m === 's') { continue; }
              // 격자 셀(gr>0)은 자기 DOM 행 인덱스와 fs 시점 셀 pitch 의 곱만큼 내려간다 —
              // Kotlin 참조 DesignPreviewGeometryReference.elementDyDp 와 동형(이식 동등성 대조 대상).
              var gridOff = el.gr ? el.gr * (rh + ${DesignPreviewChromeMockupGenerator.SHAPE_GRID_GAP_DP}) : 0;
              var top = (y + el.dy + gridOff) * s;
              var height = null;
              if (el.m === 'r') {
                height = rh * s;
              } else if (el.m.indexOf('t:') === 0) {
                height = lh(el.m.substring(2), i) * s;
              }
              var entry = { o: el.o, top: top, height: height };
              if (el.kids) {
                var kids = [];
                var j;
                for (j = 0; j < el.kids.length; j++) {
                  kids.push({ ci: el.kids[j].ci, height: rh * s });
                }
                entry.kids = kids;
              }
              out.push(entry);
            }
            return out;
          }

          function computeToolbarSection(section, i) {
            var di = section.di;
            var bandH = tabBandHeightDp(section, i);
            // F-1 — 실 TabRow 하단 구분선(HorizontalDivider 기본 두께) 만큼 콘텐츠 진입 y 가
            // 밴드 하단보다 더 내려간다(밴드 자체의 높이·경계 판정에는 영향하지 않는다).
            var y = bandH + ${DesignPreviewChromeMockupGenerator.TAB_ROW_DIVIDER_HEIGHT_DP} + section.pad;
            var rows = [];
            var r;
            for (r = 0; r < section.rows.length; r++) {
              var row = section.rows[r];
              var rh = rowHeightDp(row, i, di);
              var lh = rowLayoutHeightDp(row, i, di);
              // centerOff — 레이아웃 슬롯(lh)이 가시 높이(rh)보다 큰 행(row.fl>0, F-2)에서만
              // 0 이 아니다. row 수준 entry.top 은 addr 기반 소비처(EN-4/EN-6 — 실 DOM 박스와
              // 직접 대조)가 읽는 "이 행의 단일 박스 top" 이라, els[]-level top(computeRowElements)
              // 과 동일한 중앙 정렬 오프셋을 적용해야 두 표현이 정합한다.
              var centerOff = (lh - rh) / 2;
              var entry = { top: (y + centerOff) * section.s, height: rh * section.s };
              if (row.k === 'switchRow') {
                var titleLc = lc(row.texts[0].l, i);
                var subLc = lc(row.texts[1].l, i);
                var titleH = textH(row.texts[0], i, di);
                var subH = textH(row.texts[1], i, di);
                var textTop = y + (rh - (titleH + subH)) / 2;
                entry.titleTop = textTop * section.s;
                entry.titleH = titleH * section.s;
                entry.subTop = (textTop + titleH) * section.s;
                entry.subH = subH * section.s;
                // 다중 줄(N>=2) 슬롯만 잉크 pitch 를 가산항으로 인라인 고정한다 —
                // CSS `-line-height` 변수는 자연 라인박스로 재정의돼 단일 줄 잉크와는 이미
                // 일치하지만, 다중 줄 잉크는 가산항 pitch 로 그려야 박스 모델(자연 + (N-1)x가산항)
                // 과 정합한다. 단일 줄(N=1) 은 null 로 둬 CSS class 기본값(자연 라인박스)을
                // 그대로 쓴다.
                // 배선 범위 = switchRow title/subtitle 4역할 인스턴스로 축소 확정(사용자
                // 추인을 거친 표현).
                entry.titleLineHeight = titleLc > 1 ? lhAdd(row.texts[0].r, i, di) * section.s : null;
                entry.subLineHeight = subLc > 1 ? lhAdd(row.texts[1].r, i, di) * section.s : null;
                // track/thumb 은 자기 크기가 fs 와 무관한 고정 widget 이라, 행이 자랄 때
                // "중심을 유지한 채 fs=1.0 대비 성장분의 절반만큼 밀린다" — fs=1.0 시점의
                // dy(el.dy, emit 시점 divTop-rowTop)는 이미 그 시점의 rh(baseFsIndex)를
                // 반영한 오프셋이므로, 여기 더할 항은 rh(fs) 자체가 아니라 rh(fs)와
                // rh(baseFsIndex)의 차이의 절반이어야 이중 계상이 없다(row.minH 는 순수
                // 클램프 하한일 뿐 fs=1.0 rh 와 같다는 보장이 없다 — SWITCH_ROW_MIN_HEIGHT_DP
                // 처럼 텍스트가 기준점에서 이미 하한을 넘는 행이 실재한다). switchRow 는
                // row.fl 을 쓰지 않으므로(F-2 대상 밖) lh === rh 가 항상 성립한다.
                var half = (rh - rowHeightDp(row, GEO.baseFsIndex, di)) / 2;
                entry.trackTop = (y + row.els[2].dy + half) * section.s;
                entry.thumbTop = (y + row.els[3].dy + half) * section.s;
              } else {
                entry.els = computeRowElements(row, y + centerOff, rh, i, section.s);
              }
              rows.push(entry);
              // shapeGridRow 만 체인 진행 폭이 rowLayoutHeightDp(lh, 개별 셀 rh 기반)가 아니라
              // shapeGridChainHeightDp(그리드 전체 census footprint)다 — centerOff/entry 계산은
              // 위에서 이미 lh(개별 셀 기준, F-2 layoutFloorDp 미해당이라 rh 와 항등)로 끝났으므로
              // 이 대체는 다음 행 진입 y 에만 영향한다(Kotlin 참조 rowChainAdvanceDp 와 동형).
              var chainAdvance = row.k === 'shapeGridRow' ? shapeGridChainHeightDp(row, i, di) : lh;
              y = y + chainAdvance + row.gap;
            }
            return { bandH: bandH * section.s, rows: rows };
          }

          function computeCenteredBlock(section, i) {
            var di = section.di;
            var heights = [];
            var r;
            for (r = 0; r < section.rows.length; r++) {
              heights.push(rowHeightDp(section.rows[r], i, di));
            }
            var total = 0;
            for (r = 0; r < section.rows.length; r++) {
              total = total + heights[r];
              if (r < section.rows.length - 1) { total = total + section.rows[r].gap; }
            }
            var y = section.centerY - total / 2;
            var rows = [];
            for (r = 0; r < section.rows.length; r++) {
              var row = section.rows[r];
              var h = heights[r];
              rows.push({
                top: y * section.s,
                height: h * section.s,
                els: computeRowElements(row, y, h, i, section.s)
              });
              y = y + h + row.gap;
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
          // 기준점 복원 캐시는 top/height 뿐 아니라 인라인 line-height 문자열도 함께 보관한다
          // (다중 줄 잉크 인라인 기입의 왕복 대상 — kids 캐시 확장 선례와 동형).
          function cacheBox(el) {
            if (!el) { throw new Error('geometry-engine: addressed element missing'); }
            if (!el.hasOwnProperty('__dnT')) {
              el.__dnT = el.style.top;
              el.__dnH = el.style.height;
              el.__dnLh = el.style.lineHeight;
            }
          }

          function restoreBox(el) {
            if (!el) { throw new Error('geometry-engine: addressed element missing'); }
            if (el.hasOwnProperty('__dnT')) {
              el.style.top = el.__dnT;
              el.style.height = el.__dnH;
              el.style.lineHeight = el.__dnLh;
            }
          }

          // lineHeight 가 undefined 면 인라인 line-height 를 건드리지 않는다(스위치 title/subtitle
          // 밖의 일반 setBox 호출부는 이 인자를 넘기지 않아 기존 동작이 그대로 보존된다). null 이면
          // 인라인 값을 비워 CSS class 기본값(자연 라인박스)으로 되돌린다.
          function setBox(el, top, height, lineHeight) {
            if (!el) { throw new Error('geometry-engine: addressed element missing'); }
            cacheBox(el);
            el.style.top = top + 'px';
            if (height !== null && height !== undefined) { el.style.height = height + 'px'; }
            if (lineHeight !== undefined) {
              el.style.lineHeight = lineHeight === null ? '' : (lineHeight + 'px');
            }
          }

          // 중첩 셀(segmented 형제 항목) 전용 — top 은 컨테이너-상대 0 불변이라 재기입
          // 대상에 두지 않는다(top 을 쓰는 코드 경로 자체를 두지 않아 좌표공간 오적용을 구조로
          // 봉쇄한다, C1:41). setBox 와 별개 함수인 이유가 그 top 무접촉 보장이다. `el` null
          // 가드는 두지 않는다 — 유일 호출부(`applyRowElements`)가 `kidEl` 을 이미
          // `if (!kidEl) throw` 로 검증한 뒤에만 이 함수를 호출해, 그 검증을 이 함수 안에서
          // 되풀이하는 가드는 항상 통과만 하는 도달 불가 코드였다.
          function setKidHeight(el, h) {
            cacheBox(el);
            el.style.height = h + 'px';
          }

          // positional order-manifest — 서수는 panelEl(chrome-toolbar 또는 stage) 의 실 DOM
          // 직속 자식 인덱스 그대로다. 중첩 div 는 이 패널-직속 서수 공간에 나타나지 않는다 —
          // segmented 형제 항목은 (부모 서수, ci) 2단 주소로 별도 등록되고, shape-btn 내부
          // 아이콘처럼 등록 자체가 없는 장식 자식은 어느 축에도 들지 않는다.
          function addressedEl(panelEl, ord) {
            var el = panelEl.children[ord];
            if (!el) { throw new Error('geometry-engine: address miss ord=' + ord); }
            return el;
          }

          // row.els[]/computed 의 els[] 를 함께 순회하며 요소별 setBox/restoreBox 를 적용한다
          // — switchRow 를 제외한 모든 행이 이 경로 하나로 재기입된다(고정 행도 top 만 다시
          // 쓰인다, "(라) apply 전 요소 전파"). ce.kids 가 있으면(segmented 컨테이너)
          // 그 요소의 실 DOM 직속 자식(children[kid.ci])까지 2단 주소로 재기입한다 — 미해석
          // 주소는 즉시 throw(fail-loud, positional order-manifest 계약 동형).
          function applyRowElements(panelEl, computedEls, fsBase) {
            var k;
            for (k = 0; k < computedEls.length; k++) {
              var ce = computedEls[k];
              var el = addressedEl(panelEl, ce.o);
              if (fsBase) { restoreBox(el); } else { setBox(el, ce.top, ce.height); }
              if (ce.kids) {
                var j;
                for (j = 0; j < ce.kids.length; j++) {
                  var kid = ce.kids[j];
                  var kidEl = el.children[kid.ci];
                  if (!kidEl) { throw new Error('geometry-engine: nested address miss ci=' + kid.ci); }
                  if (fsBase) { restoreBox(kidEl); } else { setKidHeight(kidEl, kid.height); }
                }
              }
            }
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
                var titleEl = addressedEl(toolbar, row.els[0].o);
                var subEl = addressedEl(toolbar, row.els[1].o);
                var trackEl = addressedEl(toolbar, row.els[2].o);
                var thumbEl = addressedEl(toolbar, row.els[3].o);
                if (fsBase) {
                  restoreBox(titleEl); restoreBox(subEl); restoreBox(trackEl); restoreBox(thumbEl);
                } else {
                  setBox(titleEl, e.titleTop, e.titleH, e.titleLineHeight);
                  setBox(subEl, e.subTop, e.subH, e.subLineHeight);
                  setBox(trackEl, e.trackTop, null);
                  setBox(thumbEl, e.thumbTop, null);
                }
              } else {
                applyRowElements(toolbar, e.els, fsBase);
              }
            }
          }

          function applyCenteredBlock(stageEl, section, computed, fsBase) {
            var r;
            for (r = 0; r < section.rows.length; r++) {
              applyRowElements(stageEl, computed.rows[r].els, fsBase);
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
