package com.starpiece.docunote.presentation.compose.preview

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
 * `DEVICE` 29행 중 실기기 관측 확정은 `tabs.insert`/`tabs.layout` 2행뿐이며 나머지 27행은
 * 실기기 캡처 전까지의 보수적 잠정값(1, 자리표시)이다. 이 참조는 그 잠정값을 그대로 소비
 * 하므로, 잠정 셀이 실기기 관측으로 정정되면 이 참조의 fs≠1.0 산출도 함께 바뀐다(표가 값
 * SSoT — 이 참조는 스스로 아무것도 관측하지 않는다).
 *
 * fs=1.0 에서는 모든 [RowRecord] 의 클램프 하한([RowRecord.minH])·고정 높이
 * ([RowRecord.fixedHeightDp]) 가 실 emit 값 그 자체이므로, 이 참조의 산출은 항상 커밋본의
 * fs=1.0 기하와 정확히 일치한다(구조적 귀결 — 별도 대조 없이도 성립).
 */
object DesignPreviewGeometryReference {

    /** 밀도 160(배율 정확히 1.0)의 가상 프로파일 — sp→dp 순수 변환값만 얻기 위한 도구. */
    private val dpOnlyProfile = DesignPreviewDisplayProfile(160)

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
        "label-small" to 16.0
    )

    /** [sp] 를 [fs] 에서 [DesignPreviewProfile.spToPx] 로 변환한 dp 값(밀도 배율 제외 순수 dp). */
    private fun lineHeightDp(sp: Double, fs: Double): Double =
        DesignPreviewProfile.spToPx(sp, fs, dpOnlyProfile)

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
     * [slot] 이 [fs] 에서 차지하는 높이(dp) = `lineCount(fs) x line-height(role, fs)` —
     * EN-1(parity 게이트)의 switchRow 내부 박스 대조도 이 함수를 직접 소비한다(산식 사본
     * 이중화 방지, internal 노출).
     */
    internal fun textSlotHeightDp(slot: RowTextSlot, fs: Double): Double {
        val sp = ROLE_LINE_HEIGHT_SP[slot.role]
            ?: error("등재되지 않은 typescale 역할 '${slot.role}' — ROLE_LINE_HEIGHT_SP 갱신 필요")
        return lineCount(slot, fs) * lineHeightDp(sp, fs)
    }

    /** [row] 의 텍스트 슬롯들을 [RowRecord.combine] 방식으로 결합한 높이(dp). */
    private fun combinedTextHeightDp(row: RowRecord, fs: Double): Double {
        if (row.texts.isEmpty()) return 0.0
        val heights = row.texts.map { textSlotHeightDp(it, fs) }
        return when (row.combine) {
            TextSlotCombine.SUM -> heights.sum()
            TextSlotCombine.MAX -> heights.max()
        }
    }

    /**
     * 행 하나의 [fs] 시점 높이(dp) — `h(fs)`.
     *
     * 성장 행([RowGrowthClass.isGrowing])은 `max(클램프 하한, 텍스트 슬롯 결합 높이)`,
     * 고정 행은 [RowRecord.fixedHeightDp] 그대로다. fs=[DesignPreviewProfile.BASE_FONT_SCALE]
     * 에서는 [RowRecord.minH] 가 실 emit 시 쓰인 값 그 자체라 이 산식이 항상 그 값과 일치한다.
     */
    fun rowHeightDp(row: RowRecord, fs: Double): Double =
        if (row.growthClass.isGrowing) {
            maxOf(row.minH, combinedTextHeightDp(row, fs))
        } else {
            row.fixedHeightDp
        }

    /**
     * [rows] 를 [Cursor][DesignPreviewChromeMockupGenerator.Cursor] 의 `advance` 산술과 동일한
     * 순서로 누적한 [fs] 시점 종단 y(dp, 컨테이너 상대) — `chainBottom(fs)`.
     *
     * 각 행마다 `y += h(fs) + gapAfterDp` 를 순차 적용한다(`Cursor.advance` 의
     * `y += height + spacing` 과 정확히 동형 — 마지막 행 뒤에도 간격을 더해 보수적(더 큰)
     * 종단을 낸다, [DesignPreviewChromeMockupGenerator.nonScrollingTabChainBottomDp] KDoc 과
     * 동일 계약).
     *
     * @param initialY 컨테이너 진입 시점 y(dp) — 탭 콘텐츠라면 탭 밴드 높이 + 패널 패딩
     */
    fun chainBottomDp(rows: List<RowRecord>, initialY: Double, fs: Double): Double =
        rows.fold(initialY) { y, row -> y + rowHeightDp(row, fs) + row.gapAfterDp }

    /**
     * [rows] 가 같은 y 를 공유하는 병렬 행(예: 탭 밴드의 탭 4개)일 때, 그 밴드가 [fs] 에서
     * 필요로 하는 공용 높이(dp) — 자식 중 가장 큰 `h(fs)` 를 그 밴드 전체가 수용해야 한다.
     */
    fun maxRowHeightDp(rows: List<RowRecord>, fs: Double): Double =
        rows.maxOf { rowHeightDp(it, fs) }

    /**
     * [rows] 를 세로로 쌓은 뒤 [centerYDp] 기준으로 센터링하는 centered block(Library 빈
     * 상태)의 총 높이(dp) — 행 사이 [RowRecord.gapAfterDp] 만 합산하고, **마지막 행 뒤의
     * 간격은 포함하지 않는다**(실 `Column(verticalArrangement = Center)` 은 자식 사이에만
     * 간격을 두고 마지막 자식 뒤에는 두지 않는다 — [chainBottomDp] 의 보수적 트레일링 관례와
     * 다른 계약이다).
     */
    private fun centeredBlockTotalHeightDp(rows: List<RowRecord>, fs: Double): Double {
        var total = 0.0
        rows.forEachIndexed { index, row ->
            total += rowHeightDp(row, fs)
            if (index < rows.lastIndex) total += row.gapAfterDp
        }
        return total
    }

    /**
     * [rows](icon → title → subtitle 순) 를 [centerYDp] 기준으로 수직 센터링했을 때 첫 행의
     * top(dp) — `blockTop(fs) = centerY − Σh(fs)/2`([DesignPreviewChromeMockupGenerator.libraryEmptyState]
     * 산식의 fs-파라메트릭 확장).
     */
    fun centeredBlockTopDp(centerYDp: Double, rows: List<RowRecord>, fs: Double): Double =
        centerYDp - centeredBlockTotalHeightDp(rows, fs) / 2.0
}
