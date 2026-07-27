package com.starpiece.docunote.presentation.compose.preview

/**
 * `ChromeFontScaleLineCounts` 셀 값의 원천 분류.
 *
 * `ANALYTIC` 은 spToPx 해석 산식으로 산출(계급 B/C/D — 이 표 자체의 대상이 아니다, 참고용
 * 열거). `ROBOLECTRIC` 은 이 Robolectric 환경의 실 노드 `GetTextLayoutResult.lineCount` 로
 * 직접 대조 가능한 셀 — `EN-2` probe 가 이 provenance 셀만 실노드 parity 를 단언한다. `DEVICE`
 * 계열은 이 환경에서 wrap 이 재현되지 않아(구조적 한계, 아래 [ChromeFontScaleLineCounts] KDoc
 * 참고) 실기기 관측이 유일한 진실 원천인 셀이며, 그 진실 원천 종류로 다시 갈린다 —
 * [DEVICE_OBSERVED] 는 사용자 실기기 목시 관측으로 값이 확정된 셀(현재 `tabs.insert`/
 * `tabs.layout` 2행), [DEVICE_HARNESS] 는 androidTest LocalDensity 주입 하니스 계측 또는
 * 동일 실기기 세션의 수동 screencap 판독으로 확정된 값(현재 나머지 27행), [DEVICE_EXTRAPOLATED]
 * 는 하니스 캡처 점 사이를 단조 외삽한 값(하니스 폴백 경로 전용, 정상 경로에서는 0건이 목표
 * 상태)이고, [DEVICE_PROVISIONAL] 은 아직 어느 진실 원천으로도 확정되지 않아 보수적 잠정값(1)을
 * 두는 자리 표시(현재 0건)다. `DEVICE_OBSERVED` 와 `DEVICE_HARNESS` 를 별도 범주로 구분하는
 * 이유는 진실 원천이 다르기 때문이다 — "사용자 목시 관측"과 "계측 하니스 산출"을 하나로 뭉치면
 * 후속 반증 시 오염 범위를 자동 특정할 수 없다.
 */
enum class GeometryCellProvenance {
    ANALYTIC, ROBOLECTRIC,
    DEVICE_OBSERVED,
    DEVICE_HARNESS,
    DEVICE_EXTRAPOLATED,
    DEVICE_PROVISIONAL
}

/**
 * [GeometryCellProvenance] → GEO 데이터 리터럴 provenance 1문자 코드 사상(SSoT) — `o`=OBSERVED,
 * `h`=HARNESS, `e`=EXTRAPOLATED, `p`=PROVISIONAL. `ANALYTIC`/`ROBOLECTRIC` 은 계급 A DEVICE
 * 표(이 사상의 유일한 소비처)에 등장하지 않는 범주라 사상 대상이 아니다 — 호출 시 즉시 실패한다
 * (fail-loud, 범주 오류를 코드 문자로 무음 흡수하지 않는다).
 */
fun GeometryCellProvenance.toGeoCode(): Char = when (this) {
    GeometryCellProvenance.DEVICE_OBSERVED -> 'o'
    GeometryCellProvenance.DEVICE_HARNESS -> 'h'
    GeometryCellProvenance.DEVICE_EXTRAPOLATED -> 'e'
    GeometryCellProvenance.DEVICE_PROVISIONAL -> 'p'
    GeometryCellProvenance.ANALYTIC, GeometryCellProvenance.ROBOLECTRIC ->
        error("GEO provenance 코드 사상 대상이 아닌 범주: $this — 계급 A DEVICE 표 밖")
}

/**
 * 계급 A(텍스트-랩 성장) 행 하나의 특정 fontScale 토큰에서의 lineCount 실측 셀.
 *
 * @property lineCount 그 fontScale 에서의 실제(또는 잠정) 렌더 줄 수
 * @property provenance 이 값의 원천 — [GeometryCellProvenance] 참고
 */
data class LineCountCell(val lineCount: Int, val provenance: GeometryCellProvenance)

/**
 * 실 chrome Toolbar 계급 A(텍스트-랩 성장) 행의 fontScale(fs) 별 lineCount 실측표.
 *
 * 키는 `{탭}.{행 식별자}.{텍스트 부분}` 형태의 행 인스턴스 주소(rowId), 값은 fs 토큰
 * (80/90/100/108/115/130/150/170/200 — [DesignPreviewProfile.FONT_SCALES] 와 동일 축을
 * ×100 정수로 표기) 별 [LineCountCell].
 *
 * # 이 환경의 wrap 재현 한계 — RT-1/RT-3 을 넘어 계급 A 전반으로 확인됨
 *
 * `ToolbarPanelFontScaleProbeTest`(RT-1, fontScale 축 9단계 스윕)와
 * `SwitchRowWrapPreProbeTest`(RT-3 switchRow subtitle, width 축 스윕)가 각각 독립적으로
 * "이 Robolectric 환경은 텍스트 폭 제약 기반 자동 wrap 을 계산하지 않는다"는 동일 구조적
 * 한계를 확인했다(둘 다 명시적 개행 문자열에서는 정상적으로 다중 줄을 보고해, 결여된 것이
 * `GetTextLayoutResult` 측정 메커니즘 자체가 아니라 폭 기반 자동 wrap 계산뿐임을 통제 실험으로
 * 격리했다). 이 표를 구축한 실측(`ChromeFontScaleLineCountProbeTest`)은 RT-3 나머지 셀 +
 * RT-4(Segmented 내부 텍스트) + RT-8(버튼 라벨) 전 인스턴스로 이 한계 확인을 확장했고,
 * fontScale 2.0(가장 큰 성장)까지 포함한 9단계 전 구간에서 예외 없이 동일 한계가 재확인됐다
 * — 계급 A 전 행 타입에 걸쳐 `ROBOLECTRIC` provenance 셀이 0건인 이유다. 정확한 lineCount(fs)
 * 진실은 실기기 관측·계측에 종속된다 — 자동 측정이 재현하지 못하는 셀은 DEVICE 계열
 * ([GeometryCellProvenance.DEVICE_OBSERVED]/[GeometryCellProvenance.DEVICE_HARNESS]/
 * [GeometryCellProvenance.DEVICE_EXTRAPOLATED]/[GeometryCellProvenance.DEVICE_PROVISIONAL])로
 * 분류한다.
 *
 * # 현재 확정 상태
 *
 * 29행 전체가 실기기 진실 원천으로 확정됐다 — `tabs.insert`/`tabs.layout` 2행은 실기기 screencap
 * 재관측([GeometryCellProvenance.DEVICE_OBSERVED]), 나머지 27행(243셀)은 androidTest
 * `ChromeFontScaleLineCountHarnessTest` 계측(18행) 또는 동일 실기기 세션의 수동 screencap
 * 판독(9행) 으로 확정됐다([GeometryCellProvenance.DEVICE_HARNESS]). [DEVICE_PROVISIONAL]/
 * [DEVICE_EXTRAPOLATED] 셀은 0건이다([provisionalCells] 가 공집합을 기계 재확인).
 *
 * `tabs.insert`/`tabs.layout` 은 최초 목시 관측(fs≥1.15 에서 2줄)이 실 M3 `Tab` 라벨 슬롯의
 * 좌우 16dp 패딩(실효 폭 60dp−2×16dp=28dp, material3 1.3.0 바이트코드 실측)을 반영하지 못한
 * 목업 60dp 박스 거동의 산물로 판명돼(오귀속), 이 patch 에서 재확정 곡선(`tabs.insert`
 * fs=1.0→2줄·fs=1.15→3줄, `tabs.layout` 은 fs=1.0/1.15 모두 3줄, 두 탭 모두 fs=2.0 에서 5·6줄)
 * 으로 교체됐다 — 이 오귀속 정정은 `DesignPreviewChromeMockupGenerator` 의 `.chrome-tab` 좌우
 * 패딩 반영과 함께 집행됐다(값 SSoT 는 이 표 하나).
 *
 * lineCount **측정 의미론은 실기기 truth 단독**이다 — 이 표가 값 SSoT 이고, CSS 목업(`α` 경로,
 * `overflow-wrap: anywhere`)은 그 값이 정한 박스 안에서 글리프가 시각적으로 근사 배치되도록
 * 보조할 뿐 truth 원천이 아니다. 이모지·심볼 글리프의 SVG 미러 전환(cmap 부재 14종), 한글
 * 서브셋 재추출, 세그먼트 선택 셀의 접두 아이콘 Check SVG 전환, `.chrome-segment--selected`
 * font-weight 리터럴 제거(base var 단일 굵기로 선택/비선택 통일), quadruple 짝 선언(size·
 * line-height·weight·tracking)의 세그먼트 적용이 모두 집행된 현재, `α` 근사가 실기기 실측과
 * 갈라지던 요인은 전부 소거됐다 — 브라우저 `α` 근사의 절단점과 실기기 실측 절단점 사이의 분기는
 * 소멸했다. 남는 잔여 계상은 하나뿐이다: 실기기의 sp-절대 tracking(값 SSoT 사슬이 읽는 실 M3
 * 토큰)과 목업의 em-비례 tracking 사상(C2) 사이에, 비선형 fontScale 변환 구간(f≥1.03)에서
 * 발생하는 2차 항 근사 오차 — px 단위로는 미세해 육안 절단점에는 영향하지 않는다.
 */
object ChromeFontScaleLineCounts {

    private fun deviceRow(provenance: GeometryCellProvenance, vararg lineCounts: Int): Map<Int, LineCountCell> =
        DesignPreviewProfile.FONT_SCALES.map { Math.round(it * 100).toInt() }
            .zip(lineCounts.toList())
            .associate { (fs, lc) -> fs to LineCountCell(lc, provenance) }

    /**
     * androidTest 하니스 계측(`ChromeFontScaleLineCountHarnessTest`, `ANDROID_TEST_ROW_IDS`
     * 18행) 또는 동일 실기기 세션의 수동 screencap 판독(`MANUAL_CAPTURE_ROW_IDS` 9행)으로
     * 확정된 lineCount 곡선 — 9개 fs 토큰(80/90/100/108/115/130/150/170/200) 순.
     */
    private fun harnessRow(vararg lineCounts: Int): Map<Int, LineCountCell> =
        deviceRow(GeometryCellProvenance.DEVICE_HARNESS, *lineCounts)

    /** RT-1 INSERT — 실기기 재관측 확정 곡선(위 클래스 KDoc — 오귀속 정정). */
    private fun tabInsertRow(): Map<Int, LineCountCell> =
        deviceRow(GeometryCellProvenance.DEVICE_OBSERVED, 2, 2, 2, 2, 3, 3, 3, 4, 5)

    /** RT-1 LAYOUT — 실기기 재관측 확정 곡선(위 클래스 KDoc — 오귀속 정정). */
    private fun tabLayoutRow(): Map<Int, LineCountCell> =
        deviceRow(GeometryCellProvenance.DEVICE_OBSERVED, 2, 2, 3, 3, 3, 3, 4, 5, 6)

    val table: Map<String, Map<Int, LineCountCell>> = mapOf(
        // RT-1 — 탭 행 라벨 (harness 계측 2행 + 실기기 재관측 확정 2행)
        "tabs.home" to harnessRow(2, 2, 2, 2, 2, 2, 4, 4, 4),
        "tabs.draw" to harnessRow(2, 2, 2, 2, 2, 2, 3, 4, 4),
        "tabs.insert" to tabInsertRow(),
        "tabs.layout" to tabLayoutRow(),

        // RT-3 — DrawTab 스위치 행 (Section 0 / Section 4) 제목·설명 — harness 계측
        "draw.switch0.title" to harnessRow(1, 1, 1, 1, 1, 1, 1, 2, 2),
        "draw.switch0.subtitle" to harnessRow(1, 1, 1, 1, 1, 1, 1, 2, 2),
        "draw.switch4.title" to harnessRow(1, 1, 1, 1, 1, 2, 2, 2, 2),
        "draw.switch4.subtitle" to harnessRow(1, 1, 2, 2, 2, 2, 2, 2, 3),

        // RT-4 — DrawTab 펜 타입 Segmented 라벨 — harness 계측
        "draw.pentype.pen" to harnessRow(1, 1, 1, 1, 1, 1, 1, 1, 1),
        "draw.pentype.pressurePen" to harnessRow(2, 2, 2, 2, 3, 3, 3, 3, 3),
        "draw.pentype.highlighter" to harnessRow(2, 2, 2, 2, 3, 3, 3, 3, 3),
        "draw.pentype.eraser" to harnessRow(2, 2, 2, 2, 3, 3, 3, 3, 3),

        // RT-4 — LayoutTab 용지 방향 Segmented 라벨 — 실기기 수동 screencap 판독
        "layout.orientation.portrait" to harnessRow(1, 1, 1, 1, 1, 1, 1, 1, 1),
        "layout.orientation.landscape" to harnessRow(1, 1, 1, 1, 1, 1, 1, 1, 1),

        // RT-4 — InsertTab 도형 선 패턴 Segmented 라벨 — solid/dash/dot 은 harness 계측,
        // dashDot 은 실기기 수동 screencap 판독
        "insert.shapeLineDash.solid" to harnessRow(1, 1, 1, 1, 1, 1, 2, 2, 2),
        "insert.shapeLineDash.dash" to harnessRow(1, 1, 1, 1, 1, 1, 2, 2, 2),
        "insert.shapeLineDash.dot" to harnessRow(1, 1, 1, 1, 1, 1, 2, 2, 2),
        "insert.shapeLineDash.dashDot" to harnessRow(1, 1, 1, 1, 1, 1, 2, 2, 2),

        // RT-4 — InsertTab 도형 채우기 타입 Segmented 라벨 — 실기기 수동 screencap 판독
        "insert.shapeFillType.none" to harnessRow(1, 1, 1, 1, 1, 1, 1, 1, 1),
        "insert.shapeFillType.solid" to harnessRow(1, 1, 1, 1, 1, 1, 1, 1, 1),

        // RT-4 — InsertTab 이미지 테두리 유무 토글 라벨 — 실기기 수동 screencap 판독
        "insert.imageBorderToggle.none" to harnessRow(1, 1, 1, 1, 1, 1, 1, 1, 1),
        "insert.imageBorderToggle.exists" to harnessRow(1, 1, 1, 1, 1, 1, 1, 1, 1),

        // RT-4 — InsertTab 이미지 테두리 패턴 Segmented 라벨 — solid/dash 는 harness 계측,
        // dot/dashDot 은 실기기 수동 screencap 판독
        "insert.imageBorderDash.solid" to harnessRow(1, 1, 1, 1, 1, 1, 2, 2, 2),
        "insert.imageBorderDash.dash" to harnessRow(1, 1, 1, 1, 1, 1, 2, 2, 2),
        "insert.imageBorderDash.dot" to harnessRow(1, 1, 1, 1, 1, 1, 2, 2, 2),
        "insert.imageBorderDash.dashDot" to harnessRow(1, 1, 1, 1, 1, 1, 2, 2, 2),

        // RT-8 — InsertTab 버튼 라벨 — harness 계측
        "insert.pageBreakButton" to harnessRow(1, 1, 1, 1, 1, 1, 1, 2, 2),
        "insert.imageInsertButton" to harnessRow(1, 1, 1, 1, 1, 1, 2, 2, 2),
        "insert.cropToggleButton" to harnessRow(1, 1, 1, 1, 1, 1, 1, 1, 1)
    )

    /** [table] 이 등재한 행 인스턴스 전수(census — RT-1 4 + RT-3 4 + RT-4 18 + RT-8 3 = 29). */
    const val ROW_COUNT: Int = 29

    /**
     * [GeometryCellProvenance.DEVICE_PROVISIONAL] 셀 전수를 (rowId, fontScale 토큰) 쌍으로
     * 기계 열거한다 — 하니스 세션의 표 patch 후 미갱신 잔여를 자동 보고하는 지점이다(patch 가
     * 셀을 [GeometryCellProvenance.DEVICE_HARNESS](표준 경로) 또는
     * [GeometryCellProvenance.DEVICE_OBSERVED](목시 관측 한정 경로)로 전환하면 그 셀은 이
     * 목록에서 자동으로 빠진다 — 산문 열거에 의존하지 않는다).
     */
    fun provisionalCells(): List<Pair<String, Int>> =
        table.flatMap { (rowId, cells) ->
            cells.filterValues { it.provenance == GeometryCellProvenance.DEVICE_PROVISIONAL }
                .keys.map { fsToken -> rowId to fsToken }
        }
}
