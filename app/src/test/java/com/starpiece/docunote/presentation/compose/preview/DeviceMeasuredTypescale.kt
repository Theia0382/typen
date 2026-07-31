package com.starpiece.docunote.presentation.compose.preview

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * `chrome-font-scale-line-counts.json` 의 `witness.continuousAxisSpValuesDp`(실기기 계측
 * 하니스가 산출한 sp→dp 곡선, 4개 sp 앵커 × [DesignPreviewProfile.FONT_SCALES] 9 fs 토큰)를
 * 값 SSoT 로 삼아, 목업 chrome geometry 행 높이 모델(`ROLE_LINE_HEIGHT_SP` 의 typescale
 * line-height sp — 16/20/24/32)이 쓰는 sp→dp 변환을 제공한다.
 *
 * # 이 객체가 [DesignPreviewProfile.spToPx] 와 별개인 이유
 *
 * `spToPx` 는 `FontScaleConverterFactory`(androidx compose-ui 공개 API)를 직접 호출하고, 그
 * 값은 실 `Density.toPx(TextUnit)` 실행값과도(`DesignPreviewProfileFontScaleCrossCheckTest`
 * PX1), 이 JSON 의 4개 sp 앵커 값과도(`ChromeFontScaleHarnessJsonZipGateTest` witness
 * continuousAxis 게이트) tolerance 0.01dp 로 이미 일치한다 — 즉 `spToPx` 자체는 sp→dp 변환
 * 함수로서 틀리지 않았고, 앵커 범위(11~22sp) 밖의 typescale 전 역할(displayLarge 57sp 등)에도
 * 쓰이므로 그 일반 용도를 이 재교정으로 건드리지 않는다. 이 객체는 chrome geometry 행 높이
 * 모델이 실제로 쓰는 4개 sp 값(16/20/24/32)에 **한정**해, 그 값들에 대한 실기기 계측 곡선을
 * 직접 소비한다 — sp=16(census 앵커 자체)은 `spToPx` 와 항등이고, sp=20/24/32(census 밖)는
 * 아래 보간·외삽 산식으로 얻는다.
 *
 * # 보간·외삽 산식
 *
 * 4개 앵커(11.0/14.0/16.0/22.0sp)를 sp 오름차순으로 잇는 구간별 선형 보간이다 — sp 가 두 앵커
 * 사이에 있으면 그 구간의 선형 비례로, 앵커 범위 밖(sp<11 또는 sp>22)이면 가장 가까운 끝
 * 구간(11-14 또는 16-22)의 기울기를 그대로 연장한다. 앵커 값 자체(sp==11/14/16/22)에서는
 * 항상 그 앵커의 실측값과 정확히 일치한다(구간 폭이 0 이 되는 경계 케이스).
 *
 * 전역 단일 곡선(예: 11~22 전체를 관통하는 하나의 회귀선)을 쓰지 않고 **구간별** 선형을 쓰는
 * 이유는, 실측 4점의 구간별 기울기가 균일하지 않기 때문이다(fs=2.0 예: 11→14 기울기
 * 1.33dp/sp, 14→16 기울기 1.00dp/sp, 16→22 기울기 1.17dp/sp — Android 비선형 폰트 스케일
 * 곡선 자체가 구간마다 다른 압축률을 갖는다는 사실과 정합한다). 전역 단일 회귀는 이 구간별
 * 비선형성을 뭉개 앵커 자체에서도 오차를 만든다. sp=22 밖(24/32, body-large/headline-small
 * 역할)의 외삽은 마지막 구간(16-22)의 국소 기울기를 그대로 연장한다 — 첫 구간의 더 가파른
 * 기울기 대신 sp 축에서 더 가까운 구간의 기울기를 쓰는 편이, 큰 sp 로 갈수록 성장이 완만해지는
 * 비선형 스케일링의 일반적 형태(고배율에서 감쇠)와 더 정합한다.
 *
 * # 알려진 잔여 갭 — 이 재교정이 닫지 못하는 것
 *
 * V-M1 실기기 캡처가 관측한 body-large(dropdown 값 텍스트) fs=2.0 Δ+6.29dp 는 이 외삽으로
 * 완전히 해소되지 않는다 — 위 산식은 sp=24 fs=2.0 을 28.0(sp16 실측) + (24−16)/(22−16) ×
 * (35.0−28.0) ≈ 37.33dp 로 추정하는데, dropdown 의 실측 텍스트분(74.29 − vPad 32 =
 * 42.29dp)에는 여전히 못 미친다. `DesignPreviewProfileFontScaleCrossCheckTest` 의 PX1
 * 표본(11/14/16/22/24sp 전 구간)이 `spToPx(24.0, fs, ...)` 를 실 `Density` API 와 tolerance
 * 0.01 로 이미 대조했으므로, 이 잔여 갭의 원인이 sp→dp 곡선 자체의 오차일 가능성은 낮다 —
 * dropdown 의 값 텍스트가 [ChromeFontScaleLineCounts] census 밖(항상 1줄 전제, lcRef 없음)
 * 이라 고배율에서 실제로 wrap 될 가능성이 더 유력한 후보이며, 이는 F-4(도형 grid 적응형
 * 재배치)와 성격이 같은 별개 모델 갭이다 — 이 재교정의 스코프 밖으로 남긴다.
 */
internal object DeviceMeasuredTypescale {

    @Serializable
    private data class Witness(val continuousAxisSpValuesDp: Map<String, List<Double>>)

    @Serializable
    private data class HarnessJsonBody(val fsTokens: List<Int>, val witness: Witness)

    private val json = Json { ignoreUnknownKeys = true }

    private val harness: HarnessJsonBody by lazy {
        val stream = javaClass.classLoader?.getResourceAsStream("chrome-font-scale-line-counts.json")
            ?: error(
                "chrome-font-scale-line-counts.json 리소스를 classpath 에서 찾지 못했다 — " +
                    "app/src/test/resources/ 커밋 누락(스킵 금지, fail-loud)"
            )
        json.decodeFromString(HarnessJsonBody.serializer(), stream.bufferedReader(Charsets.UTF_8).readText())
    }

    /** sp 오름차순 (sp, fsToken 순 dp 배열) 앵커 목록 — [dpFor] 의 구간 탐색 입력. */
    private val anchors: List<Pair<Double, List<Double>>> by lazy {
        harness.witness.continuousAxisSpValuesDp.entries
            .map { (spText, dpValues) -> spText.toDouble() to dpValues }
            .sortedBy { it.first }
            .also { require(it.size >= 2) { "DeviceMeasuredTypescale: continuousAxisSpValuesDp 앵커가 2개 미만이다" } }
    }

    private val fsTokens: List<Int> by lazy { harness.fsTokens }

    /**
     * [sp] 를 [fsToken] 시점의 실기기 계측 곡선으로 변환한 순수 dp 값(밀도 배율 제외).
     *
     * @throws IllegalArgumentException [fsToken] 이 [DesignPreviewProfile.FONT_SCALES] 파생
     * 토큰 집합(JSON `fsTokens`)에 없을 때 — fs 축은 항상 9 토큰 중 하나와 정확히 일치해야
     * 하므로(fs 축 자체의 보간은 하지 않는다), 미등재 토큰은 즉시 실패한다(fail-loud)
     */
    fun dpFor(sp: Double, fsToken: Int): Double {
        val fsIndex = fsTokens.indexOf(fsToken)
        require(fsIndex >= 0) { "DeviceMeasuredTypescale: 미등재 fsToken $fsToken (JSON fsTokens=$fsTokens)" }

        val list = anchors
        val lastIndex = list.size - 1
        // sp 이하인 마지막 앵커 인덱스 — 없으면(sp 가 최소 앵커보다 작음) 첫 구간으로,
        // 마지막 앵커 이상이면 마지막 구간으로 묶어 그 구간의 기울기를 연장(외삽)한다.
        val loIdx = list.indexOfLast { it.first <= sp }.let { idx ->
            when {
                idx < 0 -> 0
                idx >= lastIndex -> lastIndex - 1
                else -> idx
            }
        }
        val (loSp, loValues) = list[loIdx]
        val (hiSp, hiValues) = list[loIdx + 1]
        val loDp = loValues[fsIndex]
        val hiDp = hiValues[fsIndex]
        val t = (sp - loSp) / (hiSp - loSp)
        return loDp + t * (hiDp - loDp)
    }
}
