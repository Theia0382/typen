package com.starpiece.docunote.presentation.compose.preview

import kotlin.math.ceil

/**
 * [RowRecorder] 가 적재한 행 모델 + [ChromeFontScaleLineCounts] 표 + typescale dp 변환
 * ([DesignPreviewProfile.spToPx])을 입력으로, fontScale(fs) 이 기준점(1.0)이 아닌 값일 때
 * chrome 목업의 기하(행 높이 `h(fs)` · [Cursor][DesignPreviewChromeMockupGenerator.Cursor]
 * 누적 진행 · centered block 배치 · 탭 없는 체인 종단 `chainBottom(fs)`)를 산출하는 순수
 * 참조 계산이다.
 *
 * 이 객체는 **truth 가 아니다** — 결정론 JS 엔진의 산출과 이 참조의 산출을 대조하는
 * engine-parity 렌즈 전용이다(이식 동등성 대조의 Kotlin 측 기준). 실측 진실은 실기기 관측이
 * 쥔다 — 이 참조가 소비하는 [ChromeFontScaleLineCounts] 는 현재 `ROBOLECTRIC` 셀 0건이고,
 * DEVICE 계열 21행 전건이 실기기 원천으로 확정된 상태다(screencap 직접 판독
 * [GeometryCellProvenance.DEVICE_OBSERVED] 9행 + 계측 하니스
 * [GeometryCellProvenance.DEVICE_HARNESS] 12행). 이 참조는 그 값을 그대로 소비하므로, 표가
 * 후속에 정정되면 이 참조의 fs≠1.0 산출도 함께 바뀐다(표가 값 SSoT — 이 참조는 스스로
 * 아무것도 관측하지 않는다).
 *
 * [RowRecord.minH] 는 **순수 클램프 하한**이고 [RowRecord.fixedHeightDp] 는 고정 행의 emit
 * 높이다 — fs=1.0 산출이 커밋본과 일치하는 것은 `max` 분기의 결과이지 정의상의 항등이 아니다.
 * 텍스트가 하한을 넘는 행(switchRow 등)에서는 fs=1.0 에서도 결합 높이가 `minH` 를 상회하고,
 * 성장 행 `shapeGridRow` 의 `fixedHeightDp` 는 그리드 전체 체인 진행 폭이라 개별 emit 박스
 * 높이와 다르다. 그 일치 여부는 fs=1.0 계약 게이트가 실 레코드로 판정한다.
 */
object DesignPreviewGeometryReference {

    /**
     * typescale 역할([RowTextSlot.role]) → 그 역할의 line-height sp — `Typography.kt` 값의
     * **손전사 리터럴**이다(반사 스냅샷 `TypeStyleToken.lineHeightSp` 와는 별개 표기 — 순수
     * JUnit 배치라 반사 스냅샷을 직접 소비하지 못한다). drift 는
     * [DesignPreviewGeneratorTest] 의 반사 대조 게이트가 전 역할 sp 동등으로 봉인한다 —
     * `Typography.kt` 가 바뀌면 그 게이트가 RED 로 이 표의 갱신을 강제한다. 여기 등재되지
     * 않은 역할로 [rowHeightDp] 를 호출하면 즉시 예외로 실패한다(fail-loud — 등재 누락을
     * 무음 0 취급하지 않는다).
     */
    val ROLE_LINE_HEIGHT_SP: Map<String, Double> = mapOf(
        "body-medium" to 20.0,
        "body-small" to 16.0,
        "body-large" to 24.0,
        "headline-small" to 32.0,
        "title-small" to 20.0,
        "label-large" to 20.0,
        "label-small" to 16.0,
        "label-medium" to 16.0
    )

    /**
     * typescale 역할([RowTextSlot.role]) → 그 역할의 **fontSize** sp — `Typography.kt` 값의
     * 손전사 리터럴이다([ROLE_LINE_HEIGHT_SP] 와 동형 표기 규약, sp 축만 다르다). 자연
     * 라인박스([naturalLineBoxDp])의 입력은 line-height sp 가 아니라 이 fontSize sp 다 — 폰트
     * 메트릭 기반 라인박스는 글자 크기에서 파생되고, line-height sp 는 다중 줄 가산항의 값
     * 원천이다 — 단일 줄 항과 가산항의 결합은 [textSlotHeightDp] 가 수행한다.
     *
     * drift 는 [DesignPreviewGeneratorTest] 의 반사 대조 게이트가 반사 typescale
     * `TypeStyleToken.sizeSp` 와 전 역할 일치로 봉인한다.
     */
    val ROLE_FONT_SIZE_SP: Map<String, Double> = mapOf(
        "body-medium" to 14.0,
        "body-small" to 12.0,
        "body-large" to 16.0,
        "headline-small" to 24.0,
        "title-small" to 14.0,
        "label-large" to 14.0,
        "label-small" to 11.0,
        "label-medium" to 12.0
    )

    /**
     * 단일 줄 텍스트가 차지하는 폰트 자연 라인박스 dp — `[DesignPreviewFontMetrics.LINE_BOX_RATIO]
     * x fontSizeDp([sizeSp], [fs])`. `fontSizeDp` 는 [sizeSp] 를 [DesignPreviewProfile.spToPx] 로
     * 변환한 순수 dp(밀도 배율 제외)다.
     *
     * 이 함수는 GEO emit·CSS emit·Kotlin 참조가 공유하는 단일 깔때기다 — 세 경로 모두 이 함수를
     * 경유해야 곱 순서(dp 산출 후 밀도 배율 마지막 1회)가 어긋나지 않는다(GEO·CSS 는 role→sizeSp
     * 매핑을 각자 원천[[ROLE_FONT_SIZE_SP]/반사 `TypeStyleToken.sizeSp`]에서 얻은 뒤 이 함수를
     * 호출한다).
     */
    fun naturalLineBoxDp(sizeSp: Double, fs: Double): Double =
        DesignPreviewFontMetrics.LINE_BOX_RATIO * DesignPreviewProfile.spToDp(sizeSp, fs)

    /**
     * [role] 의 자연 라인박스 dp — [ROLE_FONT_SIZE_SP] 로 역할을 fontSize sp 로 해석한 뒤
     * [naturalLineBoxDp] 깔때기에 위임한다. [rowHeightDp]/[textSlotHeightDp] 가 이 함수를
     * 소비한다(단일 줄 높이 항).
     *
     * @throws IllegalStateException [role] 이 [ROLE_FONT_SIZE_SP] 에 없을 때(fail-loud)
     */
    fun naturalLineBoxDp(role: String, fs: Double): Double {
        val sizeSp = ROLE_FONT_SIZE_SP[role]
            ?: error("등재되지 않은 typescale 역할 '$role' — ROLE_FONT_SIZE_SP 갱신 필요")
        return naturalLineBoxDp(sizeSp, fs)
    }

    /**
     * [role] 의 다중 줄 가산항 dp — 줄 하나가 늘 때마다 더해지는 잉크 pitch. 실기기 계측
     * (`DesignPreviewLineBoxDeviceMeasurementGateTest` 14/14 확정)이 확정한 법칙은
     * "line-height sp 를 fs 곡선에서 독립적으로 변환한 값"이 아니라 **fontSize sp 의 변환값에
     * M3 선언 비율(line-height sp / fontSize sp)을 곱한 뒤 ceil** 이다 —
     * `ceil(fontSizePx(role, fs, densityDpi) × (ROLE_LINE_HEIGHT_SP[role] / ROLE_FONT_SIZE_SP[role])) / scalePxPerDp`.
     * 단일 줄 자연 라인박스([naturalLineBoxDp])와는 별개 항이다 — CSS 는 역할당 line-height
     * 변수 하나만 가져 이 값을 별도 변수로 emit 하지 않으므로, 엔진이 다중 줄 상태의 lcRef
     * 슬롯에만 인라인 `line-height` 로 기입해 잉크 pitch 를 이 값으로 맞춘다.
     *
     * # 밀도별 정확 ceil — dp 산출×배율 1회 계약의 축 한정 예외
     *
     * 이 축은 [naturalLineBoxDp] 를 포함한 이 파일 전체가 지키는 "dp 공간에서 산출한 뒤
     * [densityDpi] 배율을 마지막 1회만 곱한다"는 곱 순서 계약의 **유일한 예외**다.
     * 실기기 확정 법칙은 캡처 밀도 자신의 **픽셀 공간에서** `ceil` 을 적용한 값이라(다른 밀도의
     * dp 공간에서 `ceil` 한 뒤 선형 배율하면, 두 `ceil` 이 서로 다른 정수로 반올림돼 최대 거의
     * 1dp 까지 벌어질 수 있다), 이 함수는 [densityDpi] 자신의 px 로 먼저 변환해 그 px
     * 공간에서 `ceil` 한 뒤에야 [DesignPreviewDisplayProfile.scalePxPerDp] 로 나눠 dp 로
     * 되돌린다. 반환값을 호출부가 그 [densityDpi] 의 배율로 다시 곱하면 정확히 그 밀도의
     * `ceil` px 가 복원되므로, 나머지 다중 줄 조립 산식([textSlotHeightDp] 이하)의 "dp 공간에서
     * 조립 후 배율 1회" 형태 자체는 깨지지 않는다 — 이 함수가 반환하는 "dp" 값 자체가
     * 이미 그 밀도에 종속적이라는 점만 예외다.
     *
     * # 미실측 밀도의 외삽 지위
     *
     * 다중 줄 실기기 계측(`DesignPreviewLineBoxDeviceMeasurementGateTest`)은 캡처 밀도
     * 280dpi 한 점에서만 이뤄졌다 — 240/320/360/420dpi 에서 이 함수가 산출하는 값은
     * **검증된 패러다임(밀도별 px 공간 반올림, 단일 줄 축의 `round` 2회 45/45 확정과 동형)의
     * 외삽**이지, 그 밀도 자체의 1급 실측 확정이 아니다. 280dpi 산출만 1급 실측
     * ([DesignPreviewLineBoxDeviceAnchorGateTest])의 대조를 받는다.
     *
     * @throws IllegalStateException [role] 이 [ROLE_LINE_HEIGHT_SP]/[ROLE_FONT_SIZE_SP] 에
     * 없을 때(fail-loud)
     */
    fun additiveLineHeightDp(role: String, fs: Double, densityDpi: Int): Double {
        val lineHeightSp = ROLE_LINE_HEIGHT_SP[role]
            ?: error("등재되지 않은 typescale 역할 '$role' — ROLE_LINE_HEIGHT_SP 갱신 필요")
        val fontSizeSp = ROLE_FONT_SIZE_SP[role]
            ?: error("등재되지 않은 typescale 역할 '$role' — ROLE_FONT_SIZE_SP 갱신 필요")
        val profile = DesignPreviewDisplayProfile(densityDpi)
        val fontSizePx = DesignPreviewProfile.spToPx(fontSizeSp, fs, profile)
        val additivePx = ceil(fontSizePx * (lineHeightSp / fontSizeSp))
        return additivePx / profile.scalePxPerDp
    }

    /**
     * [role] 의 단일 줄 텍스트 슬롯 높이 dp — [naturalLineBoxDp]`(role, fs)` 그대로다. 생성기
     * 쪽 직접 소비처 4지점(`LABEL_HEIGHT_DP`·floating label 높이·Library 빈 상태
     * title/subtitle·card-meta 이름/크기·수정일 행)이 [naturalLineBoxDp] 를 각자 호출하는 대신
     * 이 함수 하나를 경유해, 그 범위 안에서 "단일 줄 텍스트 슬롯 높이" 정의가 소비처에 따라
     * 갈리지 않게 하는 깔때기다.
     *
     * 깔때기의 범위는 생성기 소비처까지다 — GEO emit(기하 엔진 생성기의 typescale 항)·CSS
     * emit(HTML 생성기의 line-height 항)·행 모델의 단일 줄 항([textSlotHeightDp] 의 줄 수 1
     * 분기)은 [naturalLineBoxDp] 를 직접 호출한다. 값이 동일해 산출은 갈리지 않지만, 구조상
     * 이 함수를 경유하지는 않는다.
     *
     * # 오라클 계급
     *
     * 이 함수 자신은 1급 실측 앵커의 대조 대상이 **아니다** — [DesignPreviewLineBoxDeviceAnchorGateTest]
     * 가 읽는 것은 커밋 산출물의 GEO typescale 이고, 그 emit 경로는 [naturalLineBoxDp] 다.
     * 따라서 이 함수 본체만 다른 산식으로 되돌리면 앵커 게이트는 GREEN 을 유지하고, 산출물
     * 재생성 시의 byte round-trip(2급 자기 대조)만이 그 변경을 검출한다.
     *
     * # 자연 라인박스 단독 채택 근거
     *
     * `round(ascenderRatio x F) + round(descenderRatio x F)`(`F` = fontSize 의 sp→px 변환,
     * 소스는 hhea 파싱값) 형태의 자연 라인박스는 대표 sp 5종 x fs 9토큰 45셀 전건에서 px 공간
     * 실기기 실측과 정확히 일치한다(단일 줄 축 45/45 확정). 같은 산식이 emit 되는 GEO
     * typescale 을 대조하는 [DesignPreviewLineBoxDeviceAnchorGateTest] 의 1급 실측 앵커
     * 46점(대표 역할 5종 x fs 9토큰 + 교차 밀도 1점, 무면제 대조)도 같은 자연 라인박스와
     * 근사 상한(밀도당 `1 / scalePxPerDp`) 이내로 **전건(46/46) 일치**한다.
     *
     * 반면 "단일 줄 높이 = `max(자연 라인박스, `[additiveLineHeightDp]`)`" 형태의 규칙은 같은
     * 46점 앵커 대조에서 **11점이 근사 상한을 벗어난다** — 대표 역할 body-large(sp16) 는 9개
     * fs 토큰 중 8개(fs=1.08 만 상한 이내), label-small(sp11) 은 9개 중 3개(fs=0.8/1.3/1.7)가
     * 이탈한다(예: body-large fs=1.0/d=280 실측 22.857dp 대비 자연 라인박스 23.168dp 는
     * 0.311dp 로 상한 이내, `max` 값 24.000dp 는 1.143dp 로 상한 초과 — tol 0.5714dp). 그
     * 규칙의 근거였던 별건 실기기 잔차(아래 참고)는 여전히 실측 사실이지만, 대표 역할
     * 자신의 1급 앵커 46점과 상충해 전 역할 일반화 근거로 채택하지 않는다 — 이 함수는 자연
     * 라인박스만 반환한다(`max` 분기를 두지 않는다).
     *
     * # 미해명 — 드롭다운 행 높이 잔차
     *
     * 실기기에서 드롭다운(`ExposedDropdownMenuBox`+`OutlinedTextField`, `LayoutTab.kt` 용지
     * 크기·여백 선택) 값 텍스트(body-large) 행의 (측정 높이 − 수직 padding 32dp) 가
     * fs=1.15/2.0(d=280)·fs=1.15(d=420) 3개 조합에서 이 함수의 자연 라인박스보다
     * +1.220~+1.742dp 크게 실측됐다. 같은 body-large 역할을 쓰는 다른 소비처(도구모음 sp16
     * 박스 높이 계측 슬롯 — 동일하게 `MaterialTheme.typography.bodyLarge` 소비)는 46점 앵커
     * 전건이 자연 라인박스와 일치해, 이 잔차가 텍스트 스타일 자체(선언 line-height·폰트
     * 메트릭)의 차이로는 설명되지 않는다. 배제한 후보: 테두리 1dp(고정, fs 무관) · trailing
     * 아이콘 24dp(dp 고정 — fontScale 은 sp 에만 적용돼 무관) · 수직 padding 32dp(고정 상수,
     * fs 무관). `OutlinedTextField` 내부(`BasicTextField`) 의 단일 줄 높이 산출 경로가 일반
     * `Text` 배치와 어떻게 다른지는 실기기·런타임 계측 없이 정적 분석만으로 확정할 수 없어,
     * 원인 미규명 상태로 둔다 — 이 잔차를 근거로 자연 라인박스 규칙을 되돌리지 않는다.
     *
     * 자연 라인박스는 밀도 불변이라 이 함수에는 밀도 인자가 없다 — [additiveLineHeightDp] 처럼
     * 밀도에 의존하는 단일 줄 함수와 시그니처를 맞추려고 쓰이지 않는 인자를 두면, 소비처마다
     * 서로 다른 밀도를 넘기면서도 아무 차이가 없는 상태가 만들어져 그 인자가 언젠가 살아날 때
     * 조용히 갈린다.
     */
    fun singleLineBoxDp(role: String, fs: Double): Double = naturalLineBoxDp(role, fs)

    /**
     * [slot] 이 [fs] 에서 차지하는 줄 수 — [RowTextSlot.lcRef] 가 있으면
     * [ChromeFontScaleLineCounts.table] 조회, 없으면(census 비대상) 항상 1(fs=1.0 전제 유지).
     *
     * @throws NoSuchElementException [slot.lcRef] 가 [ChromeFontScaleLineCounts.table] 에 없거나
     * 그 fs 토큰 셀이 없을 때 — 등재 누락을 1줄로 조용히 대체하지 않는다(fail-loud)
     */
    private fun lineCount(slot: RowTextSlot, fs: Double): Int {
        val lcRef = slot.lcRef ?: return 1
        val fsToken = fs.toFontScaleToken()
        return ChromeFontScaleLineCounts.table.getValue(lcRef).getValue(fsToken).lineCount
    }

    /**
     * [slot] 이 [fs]/[densityDpi] 에서 차지하는 높이(dp) = 단일 줄이면 자연 라인박스
     * ([naturalLineBoxDp]) 그대로, 다중 줄(N≥2)이면
     * `naturalLineBoxDp(role, fs) + (lineCount(fs) − 1) x additiveLineHeightDp(role, fs, densityDpi)`
     * — EN-1(parity 게이트)의 switchRow 내부 박스 대조도 이 함수를 직접 소비한다(산식 사본
     * 이중화 방지, internal 노출). JS 엔진의 `textH(t, i, di)` 가 이식 동등성 대조 대상이다.
     *
     * [densityDpi] 는 다중 줄 가산항([additiveLineHeightDp])에만 영향한다(단일 줄 항은 밀도
     * 불변) — 기본값은 [DesignPreviewProfile.BASE] 의 물리 밀도이고, 밀도별 정확성이 필요한
     * 호출부(엔진 다중 밀도 emit·다중 밀도 대조 게이트)만 명시 인자를 넘긴다.
     */
    internal fun textSlotHeightDp(
        slot: RowTextSlot,
        fs: Double,
        densityDpi: Int = DesignPreviewProfile.BASE.densityDpi
    ): Double {
        val lc = lineCount(slot, fs)
        val natural = naturalLineBoxDp(slot.role, fs)
        if (lc <= 1) return natural
        return natural + (lc - 1) * additiveLineHeightDp(slot.role, fs, densityDpi)
    }

    /**
     * [row] 의 텍스트 슬롯들을 [RowRecord.combine] 방식으로 결합한 높이(dp) — fs=1.0 계약
     * 게이트(`DesignPreviewGeometryEngineRealNodeFloorGateTest`)가 실 레코드의
     * `combined + vPad` 대 `minH` 등호/부등식 대조에 직접 소비한다(internal 노출).
     *
     * [densityDpi] 기본값·의미는 [textSlotHeightDp] 와 동일하다(다중 줄 가산항에만 영향).
     */
    internal fun combinedTextHeightDp(
        row: RowRecord,
        fs: Double,
        densityDpi: Int = DesignPreviewProfile.BASE.densityDpi
    ): Double {
        if (row.texts.isEmpty()) return 0.0
        val heights = row.texts.map { textSlotHeightDp(it, fs, densityDpi) }
        return when (row.combine) {
            TextSlotCombine.SUM -> heights.sum()
            TextSlotCombine.MAX -> heights.max()
        }
    }

    /**
     * 행 하나의 [fs] 시점 높이(dp) — `h(fs)`.
     *
     * 성장 행([RowGrowthClass.isGrowing])은 `max(클램프 하한, 텍스트 슬롯 결합 높이 +
     * [RowRecord.vPad])`, 고정 행은 [RowRecord.fixedHeightDp] 그대로다. fs=[DesignPreviewProfile.BASE_FONT_SCALE]
     * 에서 이 산출이 `minH` 와 일치할지는 행마다 다르다 — 클램프가 지배하는 행은 `minH` 와
     * 같고, 텍스트가 하한을 넘는 행(switchRow 등)은 결합 높이 + `vPad` 가 그대로 행 높이다.
     *
     * 탭 행(`kind == "tab"`)은 이 산식의 대상이 아니다 — 탭 밴드의 단일 진실 경로는
     * [tabBandHeightDp](lineCount 단계 상수 + 실노드 성장 하한 결합 모델)이고, 두 모델은
     * fs≥1.08 구간에서 서로 다른 값을 낸다. 호출부 규율이 아니라 이 require 가 오용을 막는다.
     */
    fun rowHeightDp(row: RowRecord, fs: Double, densityDpi: Int = DesignPreviewProfile.BASE.densityDpi): Double {
        require(row.kind != "tab") { "tab 행 높이는 tabBandHeightDp(탭 밴드 모델)가 단일 진실 경로다" }
        return if (row.growthClass.isGrowing) {
            maxOf(row.minH, combinedTextHeightDp(row, fs, densityDpi) + row.vPad)
        } else {
            row.fixedHeightDp
        }
    }

    /**
     * [row] 가 [Cursor][DesignPreviewChromeMockupGenerator.Cursor] 진행·chainBottom 누적에서
     * 실제로 예약하는 세로 슬롯(dp) — `max(row.layoutFloorDp, `[rowHeightDp]`(row, fs))`.
     * [RowRecord.layoutFloorDp] 가 0.0(기본값 — 접근성 터치 타깃 레이아웃 하한을 부여받지 않은
     * 전 행)이면 항상 [rowHeightDp] 와 같다 — 그 행들에서는 이 함수와 [rowHeightDp] 가 항등이다.
     * 갈리는 행의 식별 기준은 kind 목록이 아니라 이 술어(`layoutFloorDp > 0`) 자신이다.
     *
     * 가시 박스([rowHeightDp])와 레이아웃 슬롯(이 함수)이 갈리는 행은, 그 차이의 절반만큼
     * 가시 박스가 슬롯 안에서 아래로 밀려 중앙 정렬된다(엔진 JS `computeRowElements` 의
     * `centerOff` — 단일 진실 산식은 그 함수, 이 KDoc 은 계약만 명시).
     */
    fun rowLayoutHeightDp(row: RowRecord, fs: Double, densityDpi: Int = DesignPreviewProfile.BASE.densityDpi): Double =
        if (row.layoutFloorDp > 0.0) {
            maxOf(row.layoutFloorDp, rowHeightDp(row, fs, densityDpi))
        } else {
            rowHeightDp(row, fs, densityDpi)
        }

    /**
     * 탭 밴드 캡처 픽셀 판독의 물리적 불확실성(dp) — 판독 경계(색 전이 픽셀)의 안티에일리어싱
     * 때문에 생기는 ±1 물리 픽셀 오차를, [DesignPreviewProfile.BASE] 배율(280dpi = 1.75px/dp)
     * 로 dp 환산한 값이다(`1.0 / 1.75 ≈ 0.5714`).
     *
     * [TAB_BAND_HEIGHT_BY_LINE_COUNT]/[TAB_BAND_GROWTH_DELTA_DP] 의 리터럴은 소수점 둘째
     * 자리까지(예: `78.86`) 표기돼 있지만, 그 표기 정밀도가 곧 측정 정밀도는 아니다 — 실제
     * 픽셀 판독은 이 상수가 나타내는 규모의 오차를 항상 동반한다(예: fs=0.8 지점의 실측
     * 47.43dp 가 물리 하한 48.0dp 에 못 미치는 것은 정확히 이 규모의 판독 오차다). 이 상수는
     * 그 오차 규모를 코드로 명시해, 향후 재캡처 값을 이 필드들과 대조할 때 0.01dp 급 tolerance
     * 를 쓰지 않도록 한다(`DesignPreviewGeometryReferenceCaptureToleranceTest` 가 이 상수의
     * 파생·자릿수를 pin 한다).
     */
    const val TAB_BAND_CAPTURE_PIXEL_TOLERANCE_DP: Double = 1.0 / 1.75

    /**
     * 탭 밴드 lineCount(1-base) 별 컨테이너 **안전 하한** 상수(dp) — 인덱스 `lc-1`(1줄 48dp ~
     * 6줄 256dp). [tabBandHeightDp] 의 `hByLc` 항.
     *
     * Kotlin 참조 [tabBandHeightDp] 는 인덱스 0(`hByLc[0]`)만 소비한다 — [TAB_BAND_GROWTH_DELTA_DP]
     * 가 캡처 절대 높이를 `hByLc[0]` 대비 델타로 역산한 곡선이라 9 fs 토큰 전 구간에서 델타 항이
     * 이 상수를 상회하기 때문이다. 탭 행은 아이콘 전용(D5=A1)이 되어 텍스트 슬롯이 lineCount 참조를
     * 갖지 않으므로(`RowRecorderGeometryReferenceTest` 의 `tabRow` lcRef 전건 null 가드) 밴드의
     * lineCount 는 구조적으로 1 에 고정되고, `hByLc[1..5]` 는 이 함수에 도달할 수 없다.
     * 인덱스 1~5 는 JS 이식본이 안전망 항으로 보유하는 데이터다.
     *
     * 1줄 값은 M3 `Tab` 컨테이너 하한 상수
     * [DesignPreviewChromeMockupGenerator.TAB_ROW_HEIGHT_DP] 에서 직접 파생한다(SSoT —
     * `PANEL_PADDING_DP` 공유 선례와 동형, 두 곳 독립 리터럴 drift 차단). 이 상수는 현재
     * `tabRow` 의 emit 높이로 직접 쓰이지는 않는다 — emit 은 [tabBandHeightDp] 산출을 쓴다.
     *
     * 2~6줄(인덱스 1~5) 값은 실기기 캡처(SM-X910, density 280 = 1.75px/dp, LAYOUT 탭
     * "LAY/OU/T" 계열이 각 lineCount 로 처음 접히는 fs 지점의 밴드 스크린샷 — capture-session/
     * layout/fs{080,100,150,170,200}-crop.png)에서, 탭 밴드 상단(패널 진입 y)부터 탭 밴드 바로
     * 아래 전체 폭 구분선까지의 픽셀 거리를 측정해 dp 로 환산한 값을 내림한 것이다(2줄=fs=0.8
     * 47.43dp→48(=[TAB_ROW_HEIGHT_DP], 실측이 minH 하한 미만으로 나온 것은 픽셀 경계 판독
     * 오차 — minH 하한으로 clamp), 3줄=fs=1.0 78.86dp→78, 4줄=fs=1.5 151.43dp→151, 5줄=fs=1.7
     * 197.14dp→197, 6줄=fs=2.0 256.57dp→256). 이 값들은 "그 lineCount 가 처음 성립하는 지점의
     * 하한"일 뿐이며, 같은 lineCount 구간 안에서 fs 가 더 자랄 때의 연속 성장은 [tabBandHeightDp]
     * 가 [TAB_BAND_GROWTH_DELTA_DP] 항과 함께 취하는 `max` 가 담당한다(아래 참고).
     *
     * **기준점(280dpi × fs=1.0)의 실제 탭 밴드 높이는 48dp 가 아니다.** `.chrome-tab` 좌우
     * 16dp 패딩을 반영하면 `tabs.layout` 이 fs=1.0 에서도 3줄로 접히므로, 기준점 밴드 높이는
     * 캡처 실측 78.86dp 다(위 근거). 기준점 좌표축 자체는 그대로이고 그 지점의 높이 값만
     * 실측으로 확정된 상태다.
     *
     * # 측정 규약·재판독 재현
     *
     * 측정 규약은 "밴드 상단 = 탭 행 배경(panel-entry) 시작 px, 밴드 하단 = 탭 행 바로 아래
     * 전체 폭 구분선 시작 px"다. 이 규약을 `capture-session/layout/fs{080,090,100,108,115,
     * 130,150,170,200}-crop.png` 9장에 대해 독립 픽셀 스캔(panel 배경색 `rgb(243,248,253)`
     * 최초 등장 y, 구분선 색 `rgb(224,224,224)` 최초 등장 y 를 각 crop 의 여러 x 열에서
     * 다수결로 확정)으로 재현한 결과, 9개 fs 토큰 전 구간에서 밴드 상단은 물리 68px 로 불변,
     * 밴드 하단은 fs 별로 151/162/206/220/227/248/333/413/517px 였다 — dp 환산(÷1.75)하면
     * 기존 리터럴(47.43/53.71/78.86/86.86/90.86/102.86/151.43/197.14/256.57)과 **정확히
     * 일치**한다. 즉 측정 박스가 탭 컨테이너 밖(다른 요소)을 포함하는 오귀속은 없다 — 기존
     * 상수는 이 규약으로 정확히 재유도된다. 재판독 근거 crop 은
     * `docs/design-preview/evidence/tab-band-fs{080,090,100,108,115,130,150,170,200}.png`
     * 에 커밋돼 있다(밴드 영역만 축소).
     *
     * fs=0.8 지점(47.43dp)이 물리 하한 48.0dp 에 못 미치는 정도(0.57dp)는 정확히
     * [TAB_BAND_CAPTURE_PIXEL_TOLERANCE_DP](±1 물리 픽셀)와 같다 — 판독 경계의 안티에일리어싱
     * 오차로 설명되는 규모이지, 측정 박스 오류의 징후가 아니다.
     *
     * # 잔차(밴드 − lc×line-height)는 미분해 상태다
     *
     * "밴드 높이 − lc × role line-height" 잔차가 fs=0.8→2.0 구간에서 15.43dp → 52.57dp 로
     * 커진다(`DesignPreviewProfile.spToPx(20.0, fs, ...)` 로 역산한 role line-height 와 위
     * 절대 곡선으로 직접 계산 가능). 같은 lineCount 구간 안에서도(예: fs=1.0→1.08, 둘 다 lc=3)
     * 잔차가 18.86→23.98dp 로 변해, "M3 컨테이너 수직 패딩(dp 고정 상수)" 단독 가설과는 맞지
     * 않는다 — 두 점만으로 회귀선을 세우면 절편이 음의 dp 로 나오는 등 잔차를 몇 개의 성분으로
     * 나누는 시도는 현재 데이터로 뒷받침되지 않는다.
     *
     * 이 잔차를 고정 패딩과 fs-비례 오버헤드로 분해하는 모델은 **확정되지 않았다** — 관측 절대
     * 곡선([TAB_BAND_HEIGHT_BY_LINE_COUNT]/[TAB_BAND_GROWTH_DELTA_DP]) 자체가 값 SSoT 이고,
     * [tabBandHeightDp] 는 그 곡선을 성분 분해 없이 그대로 소비한다. 성분 분해는 잔여 항으로
     * 남겨 두고, 필요해지면 재캡처와 함께 별도로 검증한다.
     */
    val TAB_BAND_HEIGHT_BY_LINE_COUNT: List<Double> =
        listOf(DesignPreviewChromeMockupGenerator.TAB_ROW_HEIGHT_DP, 48.0, 78.0, 151.0, 197.0, 256.0)

    /**
     * 탭 밴드 실측 h(fs) **절대** 높이(dp) — fontScale 토큰(×100 정수) 별, clamp 이전 원천
     * 값이다. [TAB_BAND_GROWTH_DELTA_DP] 는 이 맵에서 `hByLc[0]`(48.0)을 뺀 값으로 파생되므로
     * (하한 clamp 만 별도 적용), 재캡처로 이 맵이 갱신되면 델타 맵과 그 값을 소비하는 모든 테스트
     * 리터럴이 함께 따라간다 — 이 맵이 단일 원천이다.
     *
     * 원천은 실기기 캡처(SM-X910, density 280, capture-session/layout/fs{080..200}
     * -crop.png 9종 전 구간, 재판독 근거는 [TAB_BAND_HEIGHT_BY_LINE_COUNT] KDoc 참고) — 탭 밴드
     * 상단부터 바로 아래 구분선까지의 픽셀 거리를 1.75px/dp 로 환산한 값이다.
     */
    internal val TAB_BAND_ABSOLUTE_CAPTURE_DP: Map<Int, Double> = mapOf(
        80 to 47.43, 90 to 53.71, 100 to 78.86, 108 to 86.86, 115 to 90.86,
        130 to 102.86, 150 to 151.43, 170 to 197.14, 200 to 256.57
    )

    /**
     * [TAB_BAND_ABSOLUTE_CAPTURE_DP] 를 `hByLc[0]`(48dp) 대비 델타로 옮긴 값 — [tabBandHeightDp]
     * 의 `Δnode(fs)` 항, `deltaFloor(fs) = hByLc[0] + Δnode(fs)` 가 그 fs 시점의 실측 절대 밴드
     * 높이와 정확히 같아지도록 파생했다(raw 절대값을 직접 소비하지 않고 델타만 쓴다는
     * delta-정규화 규율은 그대로 유지 — 계산 산식만 이렇게 노출한다).
     *
     * fs=0.8 지점만 원천(47.43)이 [TAB_ROW_HEIGHT_DP] 하한(48.0) 미만이라(픽셀 경계 판독 오차 —
     * [TAB_BAND_CAPTURE_PIXEL_TOLERANCE_DP] 규모, 측정 박스 오류 아님) 델타를 0.0 으로 clamp
     * 한다 — 실 M3 `Tab` 컨테이너가 48dp 미만으로 줄어들 수는 없으므로 이 하한 clamp 는 모델의
     * 안전 불변식이다.
     *
     * 이 곡선은 lineCount 가 몇 줄이든(같은 lc 구간 안에서도) fs 증가에 따라 계속 자라는 연속
     * 성장을 담아, [tabBandHeightDp] 가 lc 구간 경계 내부에서도 fs 증가에 단조 비감소로 반응하게
     * 한다 — lineCount 단계 상수만으로는(같은 lc 구간에서 상수이므로) 이 연속성이 성립하지
     * 않는다. 잔차 성분 분해는 미확정 상태다([TAB_BAND_HEIGHT_BY_LINE_COUNT] KDoc "잔차" 절).
     *
     * [DesignPreviewGeometryEngineRealNodeFloorGateTest] 의 탭 밴드 EN-7 축이 Robolectric 실노드
     * 성장 곡선을 별도 오라클로 보유하며, 이 실측 곡선이 그 값을 항상 상회함을 대조한다(두 독립
     * 원천 사이의 실 하한 대조).
     */
    val TAB_BAND_GROWTH_DELTA_DP: Map<Int, Double> =
        TAB_BAND_ABSOLUTE_CAPTURE_DP.mapValues { (_, absoluteDp) ->
            // 소수 둘째 자리로 반올림한다 — 원천·산출 리터럴 모두 소수 둘째 자리 표기라, 반올림
            // 없이 그대로 빼면 이진 부동소수 표현 오차(예: 53.71 − 48.0 = 5.710000000000001)가
            // 하위 소비처(GEO.tabBandDeltaDp 직렬화 등)에 그대로 전파돼 커밋 산출물이 표기상
            // 동일한 값인데도 byte 단위로 갈라진다.
            val delta = absoluteDp - TAB_BAND_HEIGHT_BY_LINE_COUNT[0]
            maxOf(0.0, Math.round(delta * 100) / 100.0)
        }

    /**
     * fs 토큰 → 도형 grid DEVICE census 행 수 — 실기기 계측 하니스 채취값(세션 ①,
     * `chrome-font-scale-line-counts.json` 의 `gridRowCount` 필드, 커밋본과
     * [ChromeFontScaleHarnessJsonZipGateTest] 가 zip 대조) 그대로다.
     *
     * `shapeGrid()` 는 fs 와 무관하게 항상 [DesignPreviewChromeMockupGenerator.TOOLBAR_WIDTH_DP]
     * 기준 2행 고정 레이아웃(가로 배열 동결 — 셀 재배치 emit 없음)으로 emit 되지만, 실기기는
     * `FlowRow` 의 폭 기반 wrap 이 fs≥1.3 에서 라벨 폭 성장으로 조기 발동해 3행이 된다 — 이
     * 표가 그 행 수 진실을 담아 [shapeGridChainHeightDp] 의 세로 체인 성장에 반영한다.
     * fs=1.0 값(2)은 `shapeGrid()` 의 구조적 DOM 행 수(`items.size`/`itemsPerRow` 산출)와
     * 항상 일치해야 한다 — 이 불변식의 문면 SSoT 는 이 KDoc 이고, 다른 지점의 서술은 여기에
     * 종속된다. 어긋남의 1차 검출은 chainBottom parity 게이트(`RowRecorderGeometryReferenceTest`)
     * 가 참조 체인과 emit 진행의 불일치로 fail-loud 하게 수행하며,
     * [ChromeFontScaleHarnessJsonZipGateTest] 의 산출물 DOM 행 수 pin 은 같은 등가성을 산출물
     * 면에서 한 번 더 보는 이중화다(증분 검출력은 0 에 수렴한다 — 새 사각을 여는 축이 아니다).
     */
    val SHAPE_GRID_ROW_COUNT: Map<Int, Int> = mapOf(
        80 to 2, 90 to 2, 100 to 2, 108 to 2, 115 to 2, 130 to 3, 150 to 3, 170 to 3, 200 to 3
    )

    /**
     * [row]([RowRecord.kind] == `"shapeGridRow"` 전용) 의 [fs] 시점 도형 grid **전체** 세로
     * footprint(dp) — `gridRowCount(fs) x rowHeightDp(row,fs) + (gridRowCount(fs)-1) x SHAPE_GRID_GAP_DP`.
     * `gridRowCount(fs)` 는 [SHAPE_GRID_ROW_COUNT] DEVICE census, 셀 높이는 [rowHeightDp] 가
     * 산출하는 단일 셀 모델(변경 없음, growthClass B 클램프+텍스트) 그대로다.
     *
     * `shapeGrid()` 의 emit 은 항상 fs=1.0 기준 고정 레이아웃을 유지하므로(셀 재배치 없음),
     * 이 함수의 산출은 [rowChainAdvanceDp] 를 통한 **체인 진행·chainBottom 누적 전용**이고
     * 개별 셀 가시 박스 크기([rowHeightDp], `ElementHeightMode.Row` 추종)와는 독립이다 — 이
     * kind 의 성장 계약이 "행당"(개별 DOM 행이 자기 텍스트만큼 자란다)에서 "그리드당"(그리드
     * 전체가 행 수 census 를 반영해 자란다)으로 전환된 지점이다.
     *
     * @throws IllegalArgumentException [row] 가 `shapeGridRow` 가 아닐 때
     * @throws IllegalStateException [fs] 가 [SHAPE_GRID_ROW_COUNT] 에 없을 때(fail-loud)
     */
    fun shapeGridChainHeightDp(row: RowRecord, fs: Double, densityDpi: Int = DesignPreviewProfile.BASE.densityDpi): Double {
        require(row.kind == "shapeGridRow") {
            "shapeGridChainHeightDp 는 shapeGridRow 전용이다 — 전달된 kind: ${row.kind}"
        }
        val rowCount = SHAPE_GRID_ROW_COUNT[fs.toFontScaleToken()]
            ?: error("도형 grid 행 수 census 에 fontScale $fs(토큰 ${fs.toFontScaleToken()}) 가 등재되지 않았다")
        val cellHeight = rowHeightDp(row, fs, densityDpi)
        return cellHeight + (rowCount - 1) * shapeGridCellPitchDp(row, fs, densityDpi)
    }

    /**
     * 도형 grid 의 한 DOM 행에서 다음 DOM 행 상단까지의 세로 pitch(dp) —
     * `rowHeightDp(row, fs) + SHAPE_GRID_GAP_DP`. 셀 높이가 fs 를 따라 자라므로 pitch 도 함께
     * 자란다. [RowElement.gridRowIndex] 가 0 이 아닌 요소의 실 수직 오프셋은 이 pitch 의 정수배다
     * — 그래야 인접 DOM 행의 가시 박스가 겹치지 않는다(pitch ≥ 셀 높이 + 양의 간격, 구조적 보장).
     * [shapeGridChainHeightDp] 도 같은 pitch 를 소비해 그리드 전체 footprint 를 산출한다(SSoT).
     */
    fun shapeGridCellPitchDp(row: RowRecord, fs: Double, densityDpi: Int = DesignPreviewProfile.BASE.densityDpi): Double {
        require(row.kind == "shapeGridRow") {
            "shapeGridCellPitchDp 는 shapeGridRow 전용이다 — 전달된 kind: ${row.kind}"
        }
        return rowHeightDp(row, fs, densityDpi) + DesignPreviewChromeMockupGenerator.SHAPE_GRID_GAP_DP
    }

    /**
     * [element] 의 [fs] 시점 실 수직 오프셋(dp, 행 top 대비) — 대다수 요소는
     * [RowElement.dyDp] 그대로지만, [RowElement.gridRowIndex] 가 0 이 아닌 격자 셀은
     * `dyDp + gridRowIndex x` [shapeGridCellPitchDp] 로 셀 높이 성장을 추종한다.
     */
    fun elementDyDp(
        row: RowRecord,
        element: RowElement,
        fs: Double,
        densityDpi: Int = DesignPreviewProfile.BASE.densityDpi
    ): Double =
        if (element.gridRowIndex == 0) {
            element.dyDp
        } else {
            element.dyDp + element.gridRowIndex * shapeGridCellPitchDp(row, fs, densityDpi)
        }

    /**
     * [row] 가 [Cursor][DesignPreviewChromeMockupGenerator.Cursor] 진행·chainBottom 누적에서
     * 다음 행 진입까지 실제로 소비하는 세로 폭(dp) — 대다수 행은 [rowLayoutHeightDp] 그대로지만,
     * `kind == "shapeGridRow"` 는 [shapeGridChainHeightDp](그리드 전체 footprint, "그리드당"
     * 성장)로 대체된다. 개별 요소 top/height(rh, centerOff)는 이 대체와 무관하게
     * [rowLayoutHeightDp]/[rowHeightDp] 그대로다 — 체인 진행 폭만 그리드 행 수 성장을 반영한다.
     *
     * 그리드 전체 행 높이를 체인 진행에만 반영하고 셀 rh/centerOff 는 단일 셀 크기로 유지하는
     * 이 분리 표현은 사용자 추인을 거친 확정 표현이다 — 결정 원장은 Iteration 10 Planning
     * 문서의 사후 추인 기록 절에 있다(심의 이력은 그 원장 소관이다).
     */
    fun rowChainAdvanceDp(row: RowRecord, fs: Double, densityDpi: Int = DesignPreviewProfile.BASE.densityDpi): Double =
        if (row.kind == "shapeGridRow") {
            shapeGridChainHeightDp(row, fs, densityDpi)
        } else {
            rowLayoutHeightDp(row, fs, densityDpi)
        }

    /**
     * [rows] 를 [Cursor][DesignPreviewChromeMockupGenerator.Cursor] 의 `advance` 산술과 동일한
     * 순서로 누적한 [fs] 시점 종단 y(dp, 컨테이너 상대) — `chainBottom(fs)`.
     *
     * 각 행마다 좌→우 fold `(y + rowChainAdvanceDp(fs)) + gapAfterDp` 를 순차 적용한다 —
     * `Cursor.advance` 가 공유하는 `advanceY` 헬퍼(`(y + height) + gap`)와 결합 순서가
     * 정확히 동일하다(부동소수점 덧셈은 결합 법칙이 성립하지 않으므로 순서 일치가 리터럴
     * 일치의 전제다). 마지막 행 뒤에도 간격을 더해 보수적(더 큰) 종단을 낸다(`RowRecorderGeometryReferenceTest`
     * 가 `chainBottomDpOut` emit-side 값과의 parity 로 이 계약을 봉인한다). badge 세로 예산
     * 부기는 이 보수적 종단이 아니라 [naturalChainBottomDp] 를 쓴다 — 두 함수의 차이(마지막
     * 행 뒤 간격 유무)가 badge 산출 기준이다.
     *
     * @param initialY 컨테이너 진입 시점 y(dp) — 탭 콘텐츠라면 탭 밴드 높이 + 패널 패딩
     */
    fun chainBottomDp(
        rows: List<RowRecord>,
        initialY: Double,
        fs: Double,
        densityDpi: Int = DesignPreviewProfile.BASE.densityDpi
    ): Double =
        rows.fold(initialY) { y, row -> y + rowChainAdvanceDp(row, fs, densityDpi) + row.gapAfterDp }

    /**
     * [rows] 를 [fs] 시점 **모델 자연 체인 하단**(dp, 컨테이너 상대) — [chainBottomDp] 의
     * 보수적 트레일링 관례(마지막 행 뒤에도 간격을 더하는)에서 그 마지막 간격만 제외한
     * 값이다. `centeredBlockTotalHeightDp` 와 "마지막 행 뒤 간격 미포함" 계약을 공유하지만,
     * 그 함수와 달리 [initialY] 를 받아 탭 밴드 하단 등 임의 원점에서 시작하는 체인에
     * 재사용된다.
     *
     * badge 세로 예산 부기([DesignPreviewChromeMockupGenerator.badgeTextFor]·
     * [DesignPreviewChromeMockupGenerator.badgeFsSpansFor])의 산출 기준이다 — [chainBottomDp]
     * 의 보수적 여유(마지막 행 뒤 간격)를 badge 산출에 그대로 반영하면 실 콘텐츠 종단보다
     * 한 행 간격만큼 더 낮은 지점을 "체인 하단"으로 보고해, badge 가 표시하는 세로 예산
     * 초과분이 실기기 실측 "모델 자연 체인 하단"보다 그 간격만큼 커지는 모델 내부 오차를
     * 만든다.
     *
     * @throws IllegalStateException [rows] 가 비어 있을 때(빈 체인은 자연 종단이 정의되지 않는다)
     */
    fun naturalChainBottomDp(
        rows: List<RowRecord>,
        initialY: Double,
        fs: Double,
        densityDpi: Int = DesignPreviewProfile.BASE.densityDpi
    ): Double {
        val lastRow = rows.lastOrNull() ?: error("naturalChainBottomDp — 빈 rows 는 자연 종단이 정의되지 않는다")
        return chainBottomDp(rows, initialY, fs, densityDpi) - lastRow.gapAfterDp
    }

    /**
     * **탭 밴드 전용** — 같은 y 를 공유하는 탭 행 [rows](탭 4개, 전 행 `kind == "tab"`)가
     * [fs] 에서 필요로 하는 공용 밴드 높이(dp) — `bandH(fs) = hByLc[0] + Δnode(fs)`.
     *
     * lineCount 단계(1~6줄)별 컨테이너 하한 상수([TAB_BAND_HEIGHT_BY_LINE_COUNT])와 실측 절대
     * 밴드 높이 곡선을 `hByLc[0]` 대비 델타로 옮긴 성장 하한([TAB_BAND_GROWTH_DELTA_DP])을 함께
     * `max` 로 취하던 이전 형태는, `Δnode` 곡선이 캡처 절대 높이의 역산값이라 9 fs 토큰 전 구간에서
     * `max` 의 lineCount 단계 하한 항이 구조적으로 이길 수 없음이 재확인돼 죽은 항으로 확정됐다 —
     * 이 함수는 이제 살아있는 항(`Δnode`)만 남긴 단일식이다. 탭 아이콘화(D5=A1) 이후로는 그
     * 지배가 값 비교에 앞서 구조로 성립한다 — 탭 텍스트 슬롯이 lineCount 참조를 갖지 않아
     * (`RowRecorderGeometryReferenceTest` 의 `tabRow` lcRef 전건 null 가드) 밴드 lineCount 가
     * 1 에 고정되므로 `hByLc` 항은 인덱스 0 밖으로 나갈 수 없다.
     *
     * [TAB_BAND_HEIGHT_BY_LINE_COUNT] 는 인덱스 0(`hByLc[0]`)만 이 함수가 계속 소비한다 — 나머지
     * lineCount 단계 값(인덱스 1~5)은 이 함수 밖(JS 이식 엔진의 `GEO.tabBandByLc` 데이터·EN-7
     * 오라클)에서만 참조되는 별도 안전망 데이터로 존치한다.
     *
     * 이 산식은 [rows] 의 `minH`/`vPad`/결합 높이/텍스트 슬롯을 일절 소비하지 않는다 — 탭이 아닌
     * 병렬 밴드(valueRow 류)에 재사용하면 그 행 내용과 무관한 상수 곡선이 나온다. require 가 그
     * 오용을 차단한다(JS 이식 대응물 `tabBandHeightDp` 와 이름·계약 대칭 — JS 측은 안전망 항을
     * 유지하며 그 쪽 처분은 이 함수와 별개다).
     */
    fun tabBandHeightDp(rows: List<RowRecord>, fs: Double): Double {
        require(rows.isNotEmpty() && rows.all { it.kind == "tab" }) {
            "tabBandHeightDp 는 탭 행 전용 밴드 모델이다 — 전달된 kind: ${rows.map { it.kind }}"
        }
        val delta = TAB_BAND_GROWTH_DELTA_DP[fs.toFontScaleToken()]
            ?: error("탭 밴드 실노드 성장분 표에 fontScale $fs(토큰 ${fs.toFontScaleToken()}) 가 등재되지 않았다")
        return TAB_BAND_HEIGHT_BY_LINE_COUNT[0] + delta
    }

    /**
     * [rows] 를 세로로 쌓은 뒤 [centerYDp] 기준으로 센터링하는 centered block(Library 빈
     * 상태)의 총 높이(dp) — 행 사이 [RowRecord.gapAfterDp] 만 합산하고, **마지막 행 뒤의
     * 간격은 포함하지 않는다**(실 `Column(verticalArrangement = Center)` 은 자식 사이에만
     * 간격을 두고 마지막 자식 뒤에는 두지 않는다 — [chainBottomDp] 의 보수적 트레일링 관례와
     * 다른 계약이다).
     */
    private fun centeredBlockTotalHeightDp(
        rows: List<RowRecord>,
        fs: Double,
        densityDpi: Int = DesignPreviewProfile.BASE.densityDpi
    ): Double {
        var total = 0.0
        rows.forEachIndexed { index, row ->
            total += rowHeightDp(row, fs, densityDpi)
            if (index < rows.lastIndex) total += row.gapAfterDp
        }
        return total
    }

    /**
     * 중첩 셀(segmented 형제 항목, D74=A) 높이(dp) — 소속 행의 fs-파라메트릭 높이 [rowHeightDp]
     * 를 그대로 추종한다([NestedCellHeightMode.ROW] 단일 모드의 항등 사상). EN-1(parity 게이트)의
     * kids 축 대조 대상 — 엔진 JS `computeRowElements` 의 `rh*s` 산출과 이식 동등성을 대조한다.
     */
    fun nestedCellHeightDp(row: RowRecord, fs: Double, densityDpi: Int = DesignPreviewProfile.BASE.densityDpi): Double =
        rowHeightDp(row, fs, densityDpi)

    // ===== 상태바 + AppBar 밴드 — 프레임 미러 스테이지 콘텐츠 원점 =====

    /**
     * M3 small TopAppBar `ContainerHeight` 실측 미러 dp — Editor AppBar 밴드와 Library AppBar
     * 밴드가 공유하는 밀도 불변 상수다. 밀도 인자를 다루는 이 참조 모델이 SSoT 소유자이고
     * [DesignPreviewChromeMockupGenerator] 는 이 값을 소비만 한다(복제 방지 — 밴드 산식
     * ([appBarBandDp])이 이 상수를 참조하므로, 생성기가 별도 리터럴을 두면 그 자체가 복제다).
     */
    const val APPBAR_HEIGHT_DP: Double = 64.0

    /**
     * 시스템 상태바가 AppBar 위에서 차지하는 밀도별 세로 인셋(dp) — 프레임 미러 스테이지
     * (`chrome-appbar` 를 emit 하는 스테이지: Library 카드 목록 · Library 빈 상태 · Editor
     * 3패널 9변형)의 콘텐츠 원점이 `0` 이 아니라 이 값(+ [APPBAR_HEIGHT_DP])부터 시작하는
     * 근거다. `OVERLAYS`(컴포넌트 카탈로그, appbar 미emit)는 이 상수를 소비하지 않는다 — 그
     * 스테이지는 상태바/앱바 밴드 개념이 부적용이다(프레임 미러가 아니라 컴포넌트 카탈로그).
     *
     * 280dpi·420dpi 는 실기기(SM-X910) 캡처 실측(53.0px/79.0px 정합)이고, 나머지 3밀도는 dp
     * 평값(30.2) 외삽이 아니라 **밀도별 정수 px 고정 → dp 역산**으로 정의한다 —
     * `round(30.2 × s(d)) / s(d)`(240 → 45px/1.5 · 320 → 60px/2.0 · 360 → 68px/2.25). 실
     * 상태바는 정수 px 높이이고, dp 평값을 그대로 두면 밀도별로 비정수 px 가 나와 sub-px
     * 임계(1.0px) 판정에 상시 sub-px 잔차를 주입하기 때문이다.
     */
    val STATUS_BAR_INSET_DP: Map<Int, Double> = mapOf(
        240 to 30.0,        // round(30.2×1.5)=45px / 1.5 — 외삽(정수 px 고정 규약)
        280 to 30.286,      // 실측(SM-X910, 53.0005px → 53.0px 정합)
        320 to 30.0,        // round(30.2×2.0)=60px / 2.0 — 외삽
        360 to 68.0 / 2.25, // round(30.2×2.25)=68px / 2.25 — 외삽(30.222…)
        420 to 30.095       // 실측(SM-X910, 78.999375px → 79.0px 정합)
    )

    /**
     * [densityDpi] 의 상태바+AppBar 결합 밴드(dp) — 프레임 미러 스테이지의 콘텐츠 원점
     * `band(d) = inset(d) + `[APPBAR_HEIGHT_DP]. 생산(생성기 콘텐츠 원점·Editor 패널 top/height
     * 원자 전환)과 검증([centerY] 을 경유하는 2급 등가성 가드) 양측이 이 함수 하나로만 밴드
     * 값을 읽는다 — 복제 재신설 금지.
     *
     * @throws IllegalStateException [densityDpi] 가 [STATUS_BAR_INSET_DP] 에 없을 때(fail-loud)
     */
    fun appBarBandDp(densityDpi: Int): Double {
        val insetDp = STATUS_BAR_INSET_DP[densityDpi]
            ?: error("등재되지 않은 밀도 $densityDpi — STATUS_BAR_INSET_DP 갱신 필요")
        return insetDp + APPBAR_HEIGHT_DP
    }

    /**
     * [densityDpi]·[logicalHeightDp] 시점 centered block(Library 빈 상태) 센터링 기준
     * y(dp) — `centerY(d) = (`[appBarBandDp]`(d) + logicalHeightDp) / 2`. 콘텐츠가 프레임
     * 전체가 아니라 AppBar 밴드 **아래** 가시 영역([appBarBandDp]~`logicalHeightDp`) 안에서
     * 센터링되도록 기준점을 그 구간의 중점으로 둔다 — 프레임 전체의 절반이 아니다.
     *
     * 생산(엔진 생성기 centeredBlock 섹션·생성기 `libraryEmptyState`)과 검증이 이 함수 하나로만
     * 값을 읽는다 — 복제 재신설을 막는다.
     */
    fun centerY(densityDpi: Int, logicalHeightDp: Double): Double =
        (appBarBandDp(densityDpi) + logicalHeightDp) / 2.0

    /**
     * [rows](icon → title → subtitle 순) 를 [centerYDp] 기준으로 수직 센터링했을 때 첫 행의
     * top(dp) — `blockTop(fs) = centerY − Σh(fs)/2`([DesignPreviewChromeMockupGenerator.libraryEmptyState]
     * 산식의 fs-파라메트릭 확장).
     */
    fun centeredBlockTopDp(
        centerYDp: Double,
        rows: List<RowRecord>,
        fs: Double,
        densityDpi: Int = DesignPreviewProfile.BASE.densityDpi
    ): Double = centerYDp - centeredBlockTotalHeightDp(rows, fs, densityDpi) / 2.0
}
