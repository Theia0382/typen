package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * EN-3(세로 용량) 와 EN-3w(영구 RED-witness) — 커밋 산출물의 텍스트-역할 박스가 폰트 스케일
 * 성장분을 수용하는지 검증한다.
 *
 * (가) 순수 JUnit — 커밋본 `docs/design-preview/index.html` 을 직접 로드한다(Robolectric 비의존,
 * `DesignPreviewGeneratorTest` 가 이미 그 파일을 재생성·byte 동일성으로 봉인한 상태를 전제).
 * 추출-평가-역직렬화 경로는 [GeometryEngineBlockExtractor]/[RhinoGeometryEngineBridge] 를
 * 통해 EN-1/EN-4/EN-6 과 공유한다(중복 제거).
 *
 * **EN-3** 는 "박스 height ≥ lineCount(fs) × line-height(role,fs)" 불변식을 검사하는 가드다 —
 * `geometry-engine` 블록을 커밋본에서 byte 추출해 Rhino 로 평가하고, `compute(fsToken)` 산출을
 * (1) 대표 스팟(switchRow 제목, fs=1.15/280dpi) 손계산 리터럴과, (2) 전 성장 행 × 45조합
 * 전수를 [DesignPreviewProfile.spToPx]/[ChromeFontScaleLineCounts] 로 독립 재계산한 요구값과
 * 대조해 GREEN 이다 — `compute()` 만 호출한다(`apply()` DOM 재기입은 이 스위트의 대상이
 * 아니다).
 *
 * **EN-3w** 는 별도의 영구(committed) 위반-단언 테스트다 — 동결된 커밋 DOM 리터럴(fs=1.0)이
 * fs≠1.0 요구값에 못 미친다는 사실 자체를 단언한다. 커밋 DOM 이 기준점 리터럴을 유지하는 한
 * (Preview 규약 C7 — 기준점은 bit-동일) 이 단언은 영구히 성립하므로, "엔진이 왜 필요한가"의
 * 근거가 developer 의 일회성 기록이 아니라 재실행 가능한 커밋 아티팩트로 남는다.
 */
class DesignPreviewGeometryEngineVerticalCapacityGateTest {

    /**
     * 요구값 원천이 커밋 CSS emit(2자리 반올림 문자열, [CssTypescaleLineHeightParser])으로
     * 고정된 뒤(방침 2 ①) 발생하는 여유 — `compute()` 가 산출하는 값은 GEO 의 raw double 이라
     * CSS 2자리 반올림 대비 최대 0.005px 어긋날 수 있고, SUM 결합 행(제목+설명 2슬롯)은 그
     * 오차가 슬롯 수만큼 누적될 수 있다. 등호·하한 대조 전건에 이 여유를 흡수한다.
     */
    private val cssRoundingTolerance = 0.01

    private val committedHtml: String by lazy { GeometryEngineBlockExtractor.committedHtml() }

    /**
     * (fs,ds) 조합에서 [role] 의 자연 라인박스 px — 커밋 산출물 CSS `-line-height` fs 오버라이드
     * 블록을 파싱한 값이다([CssTypescaleLineHeightParser], 교차 게이트와 동일 추출 경로 공유).
     * 원천을 산출물 CSS emit 에 고정해(방침 2 ①) 이 항이 GEO emit 과 함께 재유도되지 않는다 —
     * 2급(emit-emit) 지위.
     */
    private fun cssNaturalLineHeightPx(role: String, fs: Double, profile: DesignPreviewDisplayProfile): Double {
        val cssBlocks = CssTypescaleLineHeightParser.parseFontScaleBlocks(committedHtml)
        val key = CssTypescaleLineHeightParser.FsBlockKey(fs.toFontScaleToken(), profile.densityDpi)
        val block = requireNotNull(cssBlocks[key]) { "CSS fs 오버라이드 블록을 찾지 못했다: fs=${fs.toFontScaleToken()} ds=${profile.densityDpi}" }
        val value = requireNotNull(block[role]) { "CSS 블록에 역할 '$role' line-height 선언이 없다: $key" }
        return CssTypescaleLineHeightParser.parsePx(value)
    }

    /**
     * DRAW 스위치 0(Section 0, "손글씨 입력 모드") 제목 박스의 280dpi 커밋 리터럴 — 고정
     * `class="chrome-value"` div, fs=1.0 titleHeight(bodyMedium 자연 라인박스 20.272dp)×1.75
     * = 35.48px. top(240.16px)은 Cursor 진입 y 가 실 탭 밴드 fs=1.0 높이 + 실 `TabRow` 하단
     * 구분선 두께(F-1, 1.0dp)로 정의돼(더 이상 64dp 고정이 아니다) + switchRow 행 높이가
     * 제목+설명 자연 라인박스 결합(69.648dp)으로 산출돼 나온 값이다
     * (`DesignPreviewChromeMockupGenerator.switchRow`/`tabBandHeightAtBaseDp` 리터럴 손전사,
     * 생성기 상수 재유도 아님). 단일 줄 슬롯이라 인라인 `line-height` 는 기입되지 않고 빈
     * 문자열(trailing space)이 emit 된다(`multiLineInlineLineHeightStyle`).
     */
    private val switch0TitleBoxAt280 =
        "<div class=\"chrome-value\" style=\"left:28.00px; top:240.16px; width:273.00px; " +
            "height:35.48px; \">손글씨 입력 모드</div>"

    /**
     * fs=1.15/280dpi 에서 이 박스가 실제 필요로 하는 최소 높이(px) — bodyMedium(14sp) 자연
     * 라인박스의 커밋 CSS emit 값([cssNaturalLineHeightPx], **2급 emit-emit** 오라클 — 원천을
     * 산출물 CSS 에 고정했다, 방침 2 ①). 단일 줄(lc=1) 슬롯이라 다중 줄 가산항은 관여하지 않는다.
     */
    private val requiredHeightAt115x280 =
        cssNaturalLineHeightPx("body-medium", 1.15, DesignPreviewDisplayProfile(280))

    // ===== 요구값 재유도(다중 줄 가산항만 잔여 3급 — 자연 라인박스 항은 CSS emit 2급) =====

    /**
     * 텍스트 슬롯 하나가 [fs]/[profile] 에서 필요로 하는 px 높이 — 단일 줄(N=1)이면 자연
     * 라인박스의 커밋 CSS emit 값([cssNaturalLineHeightPx], **2급**) 그대로, 다중 줄(N≥2)이면
     * 거기에 `(N−1) x additiveLineHeightDp(role,fs)` 를 더한다. 가산항은 CSS 에 대응 변수가
     * 없어 [DesignPreviewGeometryReference.additiveLineHeightDp] 를 다시 호출하는
     * **transport(3급) 오라클**로 남는다 — GEO emit 과 같은 원천을 재유도하므로 "표 값이 GEO
     * emit 에 정확히 실렸는지"만 확인하고, 그 산식 자체의 정당성은 보지 않는다(오라클 3계급
     * 규칙 — 정당성 판정은 1급 실기기 앵커 축의 몫).
     */
    private fun requiredTextHeightPx(text: JsRowText, fs: Double, profile: DesignPreviewDisplayProfile): Double {
        val lineCount = text.l?.let { lcRef ->
            ChromeFontScaleLineCounts.table.getValue(lcRef).getValue(fs.toFontScaleToken()).lineCount
        } ?: 1
        val naturalPx = cssNaturalLineHeightPx(text.r, fs, profile)
        if (lineCount <= 1) return naturalPx
        val additiveDp = DesignPreviewGeometryReference.additiveLineHeightDp(text.r, fs, profile.densityDpi)
        return naturalPx + (lineCount - 1) * additiveDp * profile.scalePxPerDp
    }

    private fun requiredRowHeightPx(row: JsRow, fs: Double, profile: DesignPreviewDisplayProfile): Double {
        if (!row.g) return row.fix * profile.scalePxPerDp
        val combined = if (row.c == "max") {
            row.texts.maxOf { requiredTextHeightPx(it, fs, profile) }
        } else {
            row.texts.sumOf { requiredTextHeightPx(it, fs, profile) }
        }
        return maxOf(row.minH * profile.scalePxPerDp, combined)
    }

    /** GEO.sections 는 밀도-major/변형-minor 순서다 — 변형 수로 나눠 밀도 프로파일을 얻는다(리터럴 12 미고정). */
    private fun profileForSectionIndex(index: Int): DesignPreviewDisplayProfile =
        DesignPreviewProfile.DISPLAY_PROFILES[index / DesignPreviewChromeMockupGenerator.ChromeStageVariant.entries.size]

    /**
     * EN-3 — `compute(115)` 가 산출한 DRAW switch0 제목 박스(280dpi) 높이가 손계산 요구값과
     * 동등하다(41.56px). 섹션 인덱스 13 = 밀도 280(`DesignPreviewProfile.DISPLAY_PROFILES`
     * 인덱스 1) × 12변형 + `ChromeStageVariant.DRAW_DEFAULT`(인덱스 1) — GEO.sections 순서
     * 산식의 손전사(생성기 상수 재유도 아님).
     */
    @Test
    fun `EN-3 세로 용량 — switchRow 제목 박스가 fs=1_15 280dpi 요구 line-height 를 충족한다`() {
        RhinoGeometryEngineBridge.withEngine(GeometryEngineBlockExtractor.extractEngineBlock(committedHtml)) { bridge ->
            val sections = bridge.sections
            val drawDefaultAt280SectionIndex = 13
            val section = sections[drawDefaultAt280SectionIndex]
            assertWithMessage("섹션 13 이 toolbarPanel 이 아니다 — GEO.sections 순서가 바뀌었다")
                .that(section.mode).isEqualTo("toolbarPanel")
            val switchRowIndex = requireNotNull(section.rows).indexOfFirst {
                it.k == "switchRow" && it.texts.first().l == "draw.switch0.title"
            }
            assertWithMessage("draw.switch0.title switchRow 를 GEO.sections[13] 에서 찾지 못했다")
                .that(switchRowIndex).isAtLeast(0)

            val computed = bridge.compute(115)
            val entry = requireNotNull(computed[drawDefaultAt280SectionIndex]).rows[switchRowIndex]

            assertWithMessage(
                "compute(115) 의 switchRow 제목 titleH(${entry.titleH}) 가 손계산 요구값" +
                    "($requiredHeightAt115x280) 과 다르다"
            ).that(requireNotNull(entry.titleH)).isWithin(cssRoundingTolerance).of(requiredHeightAt115x280)

            assertWithMessage(
                "compute(115) 의 switchRow 제목 titleH(${entry.titleH}) 가 fs=1.15/280dpi 요구값" +
                    "($requiredHeightAt115x280 px) 미만이다"
            ).that(entry.titleH).isAtLeast(requiredHeightAt115x280 - cssRoundingTolerance)
        }
    }

    /**
     * EN-3 45조합 — `compute(fsToken)` 산출의 전 성장 행(switchRow/outlinedButton/dropdown/
     * segmented/tab/label/valueRow/textFieldGridRow/shapeGridRow/libraryEmptyTitle·Subtitle,
     * toolbarPanel+centeredBlock 스코프)이 45조합(fs 9 × ds 5) 전수에서
     * [requiredRowHeightPx] 독립 재계산 요구값 이상이다.
     *
     * **실 검출 표면의 정직한 한정**: 이 가드는 `row.g == true`(성장 분류) 행만 순회한다 —
     * 성장 행 내부에서는 엔진 산식과 요구값 산식이 구조를 공유하므로, 이 축이 새로 증명하는
     * 것은 산식의 정당성이 아니라 **표 값이 GEO emit 에 정확히 실렸는지**다. 그 표
     * (`ChromeFontScaleLineCounts`)는 이제 29행 전건이 실기기 원천으로 확정된 상태이고
     * (screencap 직접 판독 11행 + 계측 하니스 18행), 이 가드는 그 확정 표와 typescale 변환
     * (`DesignPreviewProfile.spToPx`)을 GEO emit 과 무관하게 독립 재호출해 대조한다 — 즉
     * 요구값 쪽 입력이 잠정 추정이 아니라 실측 truth 라서, emit 값 손상·표 오기재가 실기기
     * 기준으로 판정된다.
     * **성장 행을 고정(계급 C/D)으로 오분류한 결함**(이 가드는 `g:false` 로 emit 된 행을
     * 순회에서 건너뛰므로 원리적으로 보지 못한다)은 [DesignPreviewGeometryEngineTextRoleCoverageGateTest]
     * (EN-3 축①)가 별도로 폐쇄한다 — 커밋 산출물 CSS 에서 `font-size` 를 보유한 `.chrome-*`
     * class 전수를 구조적으로 유도해, 그 대상 집합의 매 박스가 용량 커버(heightMode 로 fs
     * 성장을 실제로 추종) 아니면 file:line 사유의 폐쇄 면제(vacuous 가드 동반) 어느 하나여야
     * 함을 강제한다. 이 클래스는 그 등록·면제 판정이 아니라, 등록된 성장 행이 실제로 요구
     * line-height 를 충족하는지의 수치 축만 담당한다. 남는 자기 대조 한계(성장 행 내부에서
     * 엔진 산식과 요구값 산식이 같은 형태를 공유하는 것)의 truth 는 EN-7(실노드 성장 하한,
     * `DesignPreviewGeometryEngineRealNodeFloorGateTest`)·1급 실측 앵커 게이트
     * (`DesignPreviewLineBoxDeviceAnchorGateTest`)·FS2 스팟
     * (`DesignPreviewFontScaleBlockGateTest`)·실기기 캡처·브라우저 재열람이 담당한다 — 이
     * 클래스의 요구값 축은 전량 커밋 CSS emit 파싱값이라 그 자체가 truth 는 아니다.
     */
    @Test
    fun `EN-3 45조합 — 전 성장 행이 fs,ds 45조합 전수에서 line-height 요구값을 충족한다`() {
        RhinoGeometryEngineBridge.withEngine(GeometryEngineBlockExtractor.extractEngineBlock(committedHtml)) { bridge ->
            val sections = bridge.sections
            assertWithMessage("GEO.sections 개수가 60(밀도5 x 변형12) 이 아니다").that(sections).hasSize(60)
            var checkedGrowingRows = 0

            for (fs in DesignPreviewProfile.FONT_SCALES) {
                val fsToken = fs.toFontScaleToken()
                val computed = bridge.compute(fsToken)

                for ((sectionIndex, section) in sections.withIndex()) {
                    if (section.mode == "static") continue
                    val profile = profileForSectionIndex(sectionIndex)
                    val computedSection = requireNotNull(computed[sectionIndex]) {
                        "섹션 $sectionIndex(fs=$fsToken) compute 결과가 null 이다"
                    }

                    if (section.mode == "toolbarPanel") {
                        val requiredBand = requireNotNull(section.tabs).maxOf { requiredRowHeightPx(it, fs, profile) }
                        assertWithMessage("섹션 $sectionIndex(fs=$fsToken) 탭 밴드 높이 부족")
                            .that(requireNotNull(computedSection.bandH)).isAtLeast(requiredBand - cssRoundingTolerance)
                        checkedGrowingRows++
                    }

                    val rows = section.rows ?: continue
                    for ((rowIndex, row) in rows.withIndex()) {
                        if (!row.g) continue
                        val entry = computedSection.rows[rowIndex]
                        if (row.k == "switchRow") {
                            val reqTitle = requiredTextHeightPx(row.texts[0], fs, profile)
                            val reqSub = requiredTextHeightPx(row.texts[1], fs, profile)
                            assertWithMessage("섹션 $sectionIndex 행 $rowIndex(fs=$fsToken) switchRow 제목 높이 부족")
                                .that(requireNotNull(entry.titleH)).isAtLeast(reqTitle - cssRoundingTolerance)
                            assertWithMessage("섹션 $sectionIndex 행 $rowIndex(fs=$fsToken) switchRow 설명 높이 부족")
                                .that(requireNotNull(entry.subH)).isAtLeast(reqSub - cssRoundingTolerance)
                        } else {
                            val req = requiredRowHeightPx(row, fs, profile)
                            assertWithMessage("섹션 $sectionIndex 행 $rowIndex(fs=$fsToken, kind=${row.k}) 높이 부족")
                                .that(entry.height).isAtLeast(req - cssRoundingTolerance)
                        }
                        checkedGrowingRows++
                    }
                }
            }

            // 정확 총량 pin — 3960 = (성장 행 395 + toolbarPanel 밴드 45) x fs 9. 성장 행
            // 395 의 산출물 기반 독립 유도: GEO 의 g:true 행 총수 575 − 탭 행 180(45섹션 × 4,
            // 탭은 밴드 축으로 별도 계상) = 395. label/valueRow/textFieldGridRow/shapeGridRow
            // 의 성장 행 편입으로 155 → 400 이 된 구성이었으나, `shapeGrid()` 가 그리드
            // 전체를 단일 성장 행으로 통합해(행별 별도 레코드 폐기 — F-4 세로 census 반영)
            // INSERT×3 변형 × 5밀도 = 15 섹션에서 각 1개씩 shapeGridRow 레코드가 사라져
            // 580 → 565, 400 → 385 로 축소됐다. `textFieldGrid()` 가 그리드 행당 단일
            // 레코드에서 label 행 + field 행 2레코드로 분해되며, LAYOUT 사용자 정의 여백
            // 변형(1개) × 2그리드 행 × 5밀도 = 10 성장 행이 늘어 565 → 575, 385 → 395 가
            // 됐다. 스코프가 부분 붕괴(행·섹션 누락)해도 GREEN 으로 남지 않게 한다.
            assertWithMessage("검사된 성장 행(밴드 포함) 수가 정확 총량 pin(3960) 과 다르다")
                .that(checkedGrowingRows).isEqualTo(3960)
        }
    }

    /**
     * EN-3w — 영구 RED-witness. 동결 커밋 DOM(fs=1.0 리터럴)이 fs=1.15/280dpi 요구 line-height
     * 를 충족하지 못한다는 사실 자체를 단언한다(위반이 실재함을 확인하는 결함 문서화형 테스트).
     *
     * 이 메서드는 [switch0TitleBoxAt280] 이 커밋 DOM 에 fs=1.0 고정 리터럴로 남아있는 한 영구히
     * GREEN 이다 — 기하 엔진이 배선된 뒤에도(그 엔진은 `apply()` DOM 재기입 시점에만 height 를
     * 바꾸고, 이 테스트가 읽는 정적 커밋 리터럴 자체는 Preview 규약 C7 기준점 bit-동일 요구사항
     * 때문에 앞으로도 계속 35.48px 로 남는다) — 엔진이 왜 필요한지의 근거(동결 기하가 fs≠1.0
     * 요구값에 못 미친다는 사실)를 developer 의 일회성 기록이 아니라 재현 가능한 커밋
     * 아티팩트로 보존한다.
     */
    @Test
    fun `EN-3w RED-witness — 동결 커밋 DOM 은 fs=1_15 280dpi 요구 line-height 를 충족하지 못한다`() {
        assertWithMessage("커밋본에서 DRAW switch0 제목 박스(280dpi) 리터럴을 찾지 못했다")
            .that(committedHtml).contains(switch0TitleBoxAt280)

        val frozenHeight = 35.48

        assertWithMessage(
            "EN-3w 위반이 사라졌다 — 동결 커밋 리터럴($frozenHeight px) 이 fs=1.15/280dpi 요구값" +
                "($requiredHeightAt115x280 px) 을 충족한다. switch0 제목 박스의 fs=1.0 emit " +
                "높이(bodyMedium 자연 라인박스 20.272dp x 1.75 = 35.48px)가 바뀌었다면 이 witness 를 의식적으로 갱신하라"
        ).that(frozenHeight).isLessThan(requiredHeightAt115x280)
    }
}
