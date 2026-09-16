package com.starpiece.docunote.presentation.compose.toolbar

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.domain.layout.model.MarginPreset
import com.starpiece.docunote.domain.layout.model.PageSizePreset
import com.starpiece.docunote.presentation.compose.preview.DesignPreviewFontMetrics
import com.starpiece.docunote.presentation.compose.preview.DesignPreviewGeometryReference
import com.starpiece.docunote.presentation.compose.preview.DesignPreviewProfile
import com.starpiece.docunote.presentation.compose.preview.SwitchRowLineWrapOracle
import org.junit.Test

/**
 * [LayoutTab] 표시 축(앵커·mm 필드·드롭다운 항목·섹션 라벨) hmtx 기반 폭 예산 가드 — 실 노드를
 * 렌더하지 않고, 앱 내장 폰트 자산(`SANS_SERIF` Regular)을 [DesignPreviewFontMetrics] 로 직접
 * 파싱해 각 문자열의 폭을 [SwitchRowLineWrapOracle] 과 같은 모델(`adv/upem × fontSizeDp +
 * trackingDp`, 문자 단위 합)로 산출한 뒤 손유도 예산(dp)과 대조한다.
 *
 * # 네 축의 예산 원천
 *
 * 예산 리터럴은 전부 손유도(forward formula 재유도 금지) — 산출 근거는 클래스 KDoc 각 테스트에
 * 남긴다. 4축의 검사 폭(bodyLarge/bodyMedium/bodySmall/labelMedium)은 `Typography.kt` 값의
 * 손전사이며, 라벨 축(`labelMedium`, weight Medium/500)은 앱 SANS 가 Normal·Bold 2면만
 * 등록해 요청 500 이 Normal 면으로 해상되므로(CSS/Compose 폰트 매칭 규칙 — 요청 가중치
 * 이하를 먼저 탐색) 이 파일 전 축이 공유하는 [DesignPreviewFontMetrics.regular] 로 충분하다
 * (Bold 면 분기가 필요 없다).
 *
 * # 항목 축 문자열은 프로덕션과 독립인 리터럴이다 (R60)
 *
 * `PageSizePreset.displayName` 단축 형태("A4" 등)·치수 부제("210 x 297 mm" 등)는 프로덕션
 * `displayName`/`dimensionLabel()` 을 호출하지 않고 이 파일에 **독립 리터럴**로 기입한다.
 * 리터럴이 실 프로덕션 산출(단축 `displayName`·`dimensionLabel()`)과 실제로 일치하는지는 이
 * 파일이 아니라 `LayoutTabPresetNoticeTest`(T56)가 진다. `MarginPreset` 은 단축 대상이 아니라
 * 그 `displayName`/`descriptionMM` 은 독립 리터럴 없이 기존 심볼을 그대로 참조한다.
 *
 * # 앵커 축은 기존 심볼을 그대로 참조한다
 *
 * 앵커 축은 `PageSizePreset`/`MarginPreset` 의 `displayName`(기존 프로퍼티)을 그대로 읽는다 —
 * 이 가드가 잡는 결함 양식은 그 값이 이름 뒤 괄호 치수가 붙은 장문으로 되돌아가 예산을 넘는
 * 조합이 다수 생기는 회귀다(성질 검사이지 리터럴 pin 이 아니다).
 *
 * # 항목 축 hmtx 모델의 교차 검증 한계
 *
 * 항목 축 hmtx 모델의 교차 검증 경로는 실기기 R-8″ (B)(C) 대조군 하나뿐이다(NATIVE 실노드
 * 오라클 없음) — 이 가드의 GREEN 은 모델이 검증됐음을 뜻하지 않는다.
 */
class LayoutTabDisplayBudgetGuardTest {

    companion object {
        // ===== typescale (fontSize sp, letterSpacing sp) =====
        // fontSize sp 4축은 [DesignPreviewGeometryReference.ROLE_FONT_SIZE_SP] 를 참조한다 —
        // 그 표는 `Typography.kt` 값의 손전사이며 [DesignPreviewGeneratorTest] 의 반사 대조
        // 게이트가 drift 를 봉인한다(제2의 독립 손전사를 만들지 않는다, R60/DRY). tracking sp 는
        // bodyMedium/bodySmall 이 [SwitchRowLineWrapOracle.TITLE_TRACKING_SP]/
        // [SwitchRowLineWrapOracle.SUBTITLE_TRACKING_SP](역시 [DesignPreviewGeneratorTest] 반사
        // 대조로 봉인)를 참조한다. bodyLarge/labelMedium 의 tracking 0.5 는 공유 봉인 상수가
        // 없어 이 파일 전용 손전사로 남는다 — 이 두 값의 drift 는 **아직 어떤 게이트도 봉인하지
        // 않는다**.
        private val BODY_LARGE_SP = DesignPreviewGeometryReference.ROLE_FONT_SIZE_SP.getValue("body-large")
        private const val BODY_LARGE_TRACKING_SP = 0.5 // 드리프트 미봉인 — 위 KDoc 참조
        private val BODY_MEDIUM_SP = DesignPreviewGeometryReference.ROLE_FONT_SIZE_SP.getValue("body-medium")
        private val BODY_MEDIUM_TRACKING_SP = SwitchRowLineWrapOracle.TITLE_TRACKING_SP
        private val BODY_SMALL_SP = DesignPreviewGeometryReference.ROLE_FONT_SIZE_SP.getValue("body-small")
        private val BODY_SMALL_TRACKING_SP = SwitchRowLineWrapOracle.SUBTITLE_TRACKING_SP
        private val LABEL_MEDIUM_SP = DesignPreviewGeometryReference.ROLE_FONT_SIZE_SP.getValue("label-medium")
        private const val LABEL_MEDIUM_TRACKING_SP = 0.5 // 드리프트 미봉인 — 위 KDoc 참조

        /**
         * 앵커 예산(dp) — `240(EditorScreen.kt 툴바 폭) − 2×16(ToolbarDimens 패널 패딩) −
         * 48(M3 Icon 기본 크기, trailingIcon) − 16(TextField 내부 padding) − 4(16 −
         * HorizontalIconPadding 12)`.
         */
        private const val ANCHOR_BUDGET_DP = 140.0

        /**
         * mm 필드 예산(dp) — `(240 − 2×16 − 8)/2 − 16 − 16`(좌우 두 필드 분할, suffix·trailing
         * 없는 상태 전제). 필드 VALUE 텍스트 자체는 suffix 유무와 무관하게 폭이 같으므로 이 축의
         * 문자열 단언 자체는 이 전제와 무관하게 성립하지만, 68 이라는 예산 **수치**의 타당성은
         * "그 자리에 suffix·trailing 노드가 없다"는 사실에 의존한다 — 그 전제는 이 파일이 아니라
         * `LayoutTabDisplayNodeGuardTest`(T58)의 `onAllNodesWithText("mm")` 0건 leg 가 진다
         * (P96, R97).
         */
        private const val MM_FIELD_BUDGET_DP = 68.0

        /** 항목 예산(dp) — `208(ExposedDropdownMenuItemHorizontalPadding 반영 전 폭) − 2×16`. */
        private const val ITEM_BUDGET_DP = 176.0

        /** 섹션 라벨 예산(dp) — `240 − 2×16`. */
        private const val LABEL_BUDGET_DP = 208.0

        private val ALL_FS = DesignPreviewProfile.FONT_SCALES // 9 단계: 0.8..2.0
        private val FS_LE_1_15 = ALL_FS.filter { it <= 1.15 } // 0.8/0.9/1.0/1.08/1.15 — 5
        private val FS_LE_1_0 = ALL_FS.filter { it <= 1.0 } // 0.8/0.9/1.0 — 3
        private val FS_LE_1_3 = ALL_FS.filter { it <= 1.3 } // 0.8/0.9/1.0/1.08/1.15/1.3 — 6

        /** 앵커 축 면제 셀 — C-4 수용(사용자 정의 fs 2.0 은 +1.07dp 초과를 그대로 둔다). */
        private val ANCHOR_EXEMPT: Set<Pair<String, Double>> = setOf("사용자 정의" to 2.0)

        // ===== 항목 축 문자열군 — 독립 리터럴(단축 이름·치수 부제·D23) + 기존 심볼(MarginPreset) =====

        /**
         * 단축 프리셋 이름 6종(`PageSizePreset.displayName` 과 같은 값 — 정합은
         * `LayoutTabPresetNoticeTest`(T56)가 진다).
         */
        private val ITEM_SHORT_NAMES = listOf("A4", "A5", "B5", "Letter", "Legal", "사용자 정의")

        /** 치수 부제 5종(`dimensionLabel()` 산출 형태 — CUSTOM 은 부제 없음). */
        private val ITEM_DIMENSION_SUBTITLES =
            listOf("210 x 297 mm", "148 x 210 mm", "176 x 250 mm", "216 x 279 mm", "216 x 356 mm")

        /**
         * D23 확정 문면 — 단일 축(용지 축 cap 최댓값 = LEGAL 높이 `(355.6-20)/2=167.8mm` 도달
         * UI 최악 인스턴스).
         */
        private const val D23_SINGLE_AXIS_WORST = "이 용지에선 상하 167.8mm"

        /** D23 두 축 동일 문면의 UI 도달 최악 인스턴스(여백 축 정사각 로드 문서 cap). */
        private const val D23_BOTH_EQUAL_WORST = "이 용지에선 상하·좌우 39.9mm"

        /** D23 두 축 상이 문면의 대표 인스턴스(D20 host 예시: A5 → 상하 95 · 좌우 64). */
        private const val D23_BOTH_DIFF_REPRESENTATIVE = "이 용지에선 상하 95·좌우 64mm"

        /** D23 두 축 상이 문면의 UI 도달 최악 인스턴스 — 1줄 계약 스코프 밖(2줄 허용 자기검증 전용). */
        private const val D23_BOTH_DIFF_WORST = "이 용지에선 상하 167.8·좌우 98.0mm"
    }

    /**
     * [text] 의 렌더 폭(dp) — [DesignPreviewFontMetrics.regular] 의 hmtx(advance width, cmap
     * 경유)를 문자 단위로 합산한다. [SwitchRowLineWrapOracle.wrapOverflowPercents] 가 쓰는 것과
     * 같은 모델이지만(`adv/upem × fontSizeDp + trackingDp`), 그 함수를 직접 재사용하지 않는다 —
     * 이 함수는 줄바꿈 시뮬레이션이 아니라 예산 초과 여부만 필요하고, 판정 예산도
     * `TEXT_WIDTH_BUDGET_DP`(156, DRAW 탭 전용)와 다른 4개 독립 축이기 때문이다.
     */
    private fun textWidthDp(text: String, fontSizeSp: Double, trackingSp: Double, fs: Double): Double {
        val fontSizeDp = DesignPreviewProfile.spToDp(fontSizeSp, fs)
        val trackingDp = DesignPreviewProfile.spToDp(trackingSp, fs)
        val metrics = DesignPreviewFontMetrics.regular
        var widthDp = 0.0
        for (ch in text) {
            val advanceUnits = metrics.advanceWidthOf(ch.code)
            widthDp += advanceUnits.toDouble() / metrics.unitsPerEm * fontSizeDp + trackingDp
        }
        return widthDp
    }

    // ===== 앵커 축 (140dp, bodyLarge) =====

    @Test
    fun `앵커 축 예산 위반이 면제 키 1건이 걸리는 2셀을 제외한 88셀 전 구간에서 0건이다`() {
        // 용지 6 + 여백 4 = 10 문자열 × 9 fs = 90 셀. "사용자 정의" 는 PageSizePreset.CUSTOM 과
        // MarginPreset.CUSTOM 두 카탈로그가 같은 문자열을 쓰므로 면제 키 1건("사용자 정의" × 2.0)이
        // 셀 2개에 걸린다 — 검사 셀은 90 − 2 = 88 이고, 면제로 건너뛴 셀 수를 함께 pin 한다.
        val strings = PageSizePreset.entries.map { it.displayName } +
            MarginPreset.entries.map { it.displayName }
        var checkedCells = 0
        var exemptedCells = 0
        val violations = mutableListOf<String>()
        for (text in strings) {
            for (fs in ALL_FS) {
                if (text to fs in ANCHOR_EXEMPT) {
                    exemptedCells++
                    continue
                }
                checkedCells++
                val width = textWidthDp(text, BODY_LARGE_SP, BODY_LARGE_TRACKING_SP, fs)
                if (width > ANCHOR_BUDGET_DP) {
                    violations += "\"$text\" @ fs=$fs -> %.2fdp".format(width)
                }
            }
        }

        assertWithMessage("면제 키 수가 1 이 아니다 — 면제 확장이 스코프를 조용히 축소시켰다")
            .that(ANCHOR_EXEMPT).hasSize(1)
        assertWithMessage(
            "면제로 건너뛴 셀이 2(용지 CUSTOM·여백 CUSTOM 이 공유하는 \"사용자 정의\" × fs 2.0)가 아니다"
        ).that(exemptedCells).isEqualTo(2)
        assertWithMessage("검사 셀 수가 10문자열x9fs−2=88 이 아니다 — 스코프 붕괴")
            .that(checkedCells).isEqualTo(88)
        assertWithMessage(
            "앵커 축 예산(${ANCHOR_BUDGET_DP}dp) 초과 — ${violations.joinToString()}"
        ).that(violations).isEmpty()
    }

    @Test
    fun `면제 셀 사용자 정의 fs=2-0 이 실제로 앵커 예산을 넘는다 (면제 자기검증)`() {
        val width = textWidthDp("사용자 정의", BODY_LARGE_SP, BODY_LARGE_TRACKING_SP, 2.0)
        assertWithMessage(
            "면제 셀 \"사용자 정의\"(fs=2.0) 이 더 이상 앵커 예산(${ANCHOR_BUDGET_DP}dp) 을 넘지 " +
                "않는다(실측 ${width}dp) — 면제가 낡았다(C-4 재검토 필요)"
        ).that(width).isGreaterThan(ANCHOR_BUDGET_DP)
    }

    @Test
    fun `앵커 축 인접 안전 대조 - 사용자 정의 fs 1-7 이하 8셀은 면제 전에도 예산 안이다`() {
        var checkedCells = 0
        val violations = mutableListOf<String>()
        for (fs in ALL_FS.filter { it <= 1.7 }) {
            checkedCells++
            val width = textWidthDp("사용자 정의", BODY_LARGE_SP, BODY_LARGE_TRACKING_SP, fs)
            if (width > ANCHOR_BUDGET_DP) {
                violations += "fs=$fs -> %.2fdp".format(width)
            }
        }

        assertWithMessage("검사 셀 수가 8(9 fs 단계 중 2.0 을 뺀 전부) 이 아니다 — 스코프 붕괴")
            .that(checkedCells).isEqualTo(8)
        assertWithMessage(
            "\"사용자 정의\" fs<=1.7 은 pre-fix·post-fix 공히 앵커 예산(${ANCHOR_BUDGET_DP}dp) 안이어야 " +
                "하는 인접 안전 대조다 — ${violations.joinToString()}"
        ).that(violations).isEmpty()
    }

    // ===== mm 필드 축 (68dp, bodyLarge) =====

    @Test
    fun `mm 필드 축 폭이 UI 도달 대표 3종x9fs + D15 로드 표시 2종x6fs=39셀 전 구간에서 예산 68dp 안이다`() {
        var checkedCells = 0
        val violations = mutableListOf<String>()

        fun check(text: String, fsList: List<Double>) {
            for (fs in fsList) {
                checkedCells++
                val width = textWidthDp(text, BODY_LARGE_SP, BODY_LARGE_TRACKING_SP, fs)
                if (width > MM_FIELD_BUDGET_DP) {
                    violations += "\"$text\" @ fs=$fs -> %.2fdp".format(width)
                }
            }
        }

        // UI 도달 집합(4자 이하) — 입력 채널은 정수 mm 만 받으므로 화면 입력 최대는 "1500" 4자이고,
        // 숫자 advance 가 tabular(아래 pin)라 4자리 정수는 전부 "1500" 과 폭이 같다. "12.7" 은
        // NARROW 프리셋 표시값(비정수 저장값의 실값 표시)으로 도달하는 4자 대표다.
        val digitAdvances = ('0'..'9').map { DesignPreviewFontMetrics.regular.advanceWidthOf(it.code) }.distinct()
        assertWithMessage(
            "숫자 0~9 의 advance 가 단일값이 아니다(${digitAdvances}) — 대표 문자열이 4자리 정수 전수를 " +
                "대표한다는 전제가 깨졌다(대표 집합 재유도 필요)"
        ).that(digitAdvances).hasSize(1)
        listOf("100", "1500", "12.7").forEach { check(it, ALL_FS) }
        // 5~6자 표시 — D15 로드 값("4166.7"·"2777.8")으로만 도달한다(화면 입력으로는 불가).
        // 두 값은 5숫자+'.' 로 폭 등가라 대표로 충분하다.
        listOf("4166.7", "2777.8").forEach { check(it, FS_LE_1_3) }

        assertWithMessage("검사 셀 수가 3x9+2x6=39 가 아니다 — 스코프 붕괴")
            .that(checkedCells).isEqualTo(39)
        assertWithMessage(
            "mm 필드 축 예산(${MM_FIELD_BUDGET_DP}dp) 초과 — ${violations.joinToString()}"
        ).that(violations).isEmpty()
    }

    // ===== 항목 축 (176dp, 문자열별 1줄 계약 구간 — "x 9 fs 전 구간" 아님, R95) =====

    @Test
    fun `항목 축 1줄 계약 구간 161셀에서 예산 176dp 위반이 0건이다`() {
        var checkedCells = 0
        val violations = mutableListOf<String>()

        fun check(text: String, fontSizeSp: Double, trackingSp: Double, fsList: List<Double>) {
            for (fs in fsList) {
                checkedCells++
                val width = textWidthDp(text, fontSizeSp, trackingSp, fs)
                if (width > ITEM_BUDGET_DP) {
                    violations += "\"$text\" @ fs=$fs -> %.2fdp".format(width)
                }
            }
        }

        // 단축 이름 6종(bodyMedium) — 9 fs 전 구간(176/69.04=2.55 여유).
        ITEM_SHORT_NAMES.forEach { check(it, BODY_MEDIUM_SP, BODY_MEDIUM_TRACKING_SP, ALL_FS) }
        // 치수 부제 5종(bodySmall) — 9 fs 전 구간(176/81.02=2.17 여유).
        ITEM_DIMENSION_SUBTITLES.forEach { check(it, BODY_SMALL_SP, BODY_SMALL_TRACKING_SP, ALL_FS) }
        // MarginPreset.displayName 4종(bodyMedium, 기존 심볼) — 9 fs 전 구간.
        MarginPreset.entries.map { it.displayName }
            .forEach { check(it, BODY_MEDIUM_SP, BODY_MEDIUM_TRACKING_SP, ALL_FS) }
        // MarginPreset.descriptionMM 3종(비-CUSTOM, bodySmall, 기존 심볼) — fs ≤ 1.15(WIDE 는
        // fs 1.3 에서 187.0 > 176 이라 그 이상은 계약 밖 — 2줄 허용 자기검증으로 별도 확인).
        MarginPreset.entries.filter { it != MarginPreset.CUSTOM }.map { it.descriptionMM }
            .forEach { check(it, BODY_SMALL_SP, BODY_SMALL_TRACKING_SP, FS_LE_1_15) }
        // D23 단일 축 UI 최악 인스턴스(bodySmall) — fs ≤ 1.15.
        check(D23_SINGLE_AXIS_WORST, BODY_SMALL_SP, BODY_SMALL_TRACKING_SP, FS_LE_1_15)
        // D23 두 축 동일 UI 최악 인스턴스(bodySmall) — fs ≤ 1.0(fs 1.08 에서 180.7 > 176).
        check(D23_BOTH_EQUAL_WORST, BODY_SMALL_SP, BODY_SMALL_TRACKING_SP, FS_LE_1_0)
        // D23 두 축 상이 대표 인스턴스(bodySmall) — fs ≤ 1.0(최악 인스턴스는 계약 밖, 아래 별도).
        check(D23_BOTH_DIFF_REPRESENTATIVE, BODY_SMALL_SP, BODY_SMALL_TRACKING_SP, FS_LE_1_0)

        assertWithMessage(
            "검사 셀 수가 161(=6x9+5x9+4x9+3x5+1x5+1x3+1x3) 이 아니다 — 스코프 붕괴(표 행 소실 방지 계수 단언)"
        ).that(checkedCells).isEqualTo(161)
        assertWithMessage(
            "항목 축 예산(${ITEM_BUDGET_DP}dp) 초과 — ${violations.joinToString()}"
        ).that(violations).isEmpty()
    }

    @Test
    fun `2줄 허용 셀 자기검증 - MarginPreset WIDE descriptionMM 이 fs=1-3 에서 실제로 176dp 를 넘는다`() {
        val width = textWidthDp(MarginPreset.WIDE.descriptionMM, BODY_SMALL_SP, BODY_SMALL_TRACKING_SP, 1.3)
        assertWithMessage(
            "MarginPreset.WIDE.descriptionMM(\"${MarginPreset.WIDE.descriptionMM}\") 이 fs=1.3 에서 " +
                "더 이상 항목 예산(${ITEM_BUDGET_DP}dp) 을 넘지 않는다(실측 ${width}dp) — 2줄 허용 제외가 낡았다"
        ).that(width).isGreaterThan(ITEM_BUDGET_DP)
    }

    @Test
    fun `2줄 허용 셀 자기검증 - D23 두 축 상이 최악 인스턴스가 fs=1-0 에서도 176dp 를 넘는다`() {
        val width = textWidthDp(D23_BOTH_DIFF_WORST, BODY_SMALL_SP, BODY_SMALL_TRACKING_SP, 1.0)
        assertWithMessage(
            "D23 두 축 상이 최악 인스턴스(\"$D23_BOTH_DIFF_WORST\") 가 fs=1.0 에서 더 이상 항목 예산" +
                "(${ITEM_BUDGET_DP}dp) 을 넘지 않는다(실측 ${width}dp) — 2줄 허용 제외가 낡았다"
        ).that(width).isGreaterThan(ITEM_BUDGET_DP)
    }

    // ===== 섹션 라벨 축 (208dp, labelMedium — Normal 면 해상, R91) =====

    @Test
    fun `섹션 라벨 축 폭이 2문자열x9fs=18셀 전 구간에서 예산 208dp 안이다`() {
        var checkedCells = 0
        val violations = mutableListOf<String>()
        for (label in listOf("용지 크기 (mm)", "여백 (mm)")) {
            for (fs in ALL_FS) {
                checkedCells++
                val width = textWidthDp(label, LABEL_MEDIUM_SP, LABEL_MEDIUM_TRACKING_SP, fs)
                if (width > LABEL_BUDGET_DP) {
                    violations += "\"$label\" @ fs=$fs -> %.2fdp".format(width)
                }
            }
        }

        assertWithMessage("검사 셀 수가 2x9=18 이 아니다 — 스코프 붕괴").that(checkedCells).isEqualTo(18)
        assertWithMessage(
            "섹션 라벨 축 예산(${LABEL_BUDGET_DP}dp) 초과 — ${violations.joinToString()}"
        ).that(violations).isEmpty()
    }
}
