package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * 게이트 — [DeviceMeasuredTypescale] 이 `chrome-font-scale-line-counts.json` 의
 * `witness.continuousAxisSpValuesDp` 를 값 SSoT 로 정확히 반영하는지(결속), 그리고 앵커 밖
 * sp(20/24/32, chrome geometry `ROLE_LINE_HEIGHT_SP` 실사용 값)의 보간·외삽이 독립 손계산
 * 리터럴과 정합하는지 확인한다.
 *
 * JSON 로딩은 [ChromeFontScaleHarnessJsonZipGateTest] 와 별개 파서 인스턴스(이 파일 자체
 * 로딩)로 수행한다 — [DeviceMeasuredTypescale] 이 소비하는 로딩 경로와는 같은 파일을 읽지만
 * 별도 데이터 클래스로 재파싱하므로, [DeviceMeasuredTypescale] 내부 파싱 로직의 버그(예: 키
 * 오독)를 이 결속 대조가 잡을 수 있다.
 */
class DeviceMeasuredTypescaleTest {

    @Serializable
    private data class Witness(val continuousAxisSpValuesDp: Map<String, List<Double>>)

    @Serializable
    private data class HarnessJsonBody(val fsTokens: List<Int>, val witness: Witness)

    private val json = Json { ignoreUnknownKeys = true }

    private fun loadIndependently(): HarnessJsonBody {
        val stream = javaClass.classLoader?.getResourceAsStream("chrome-font-scale-line-counts.json")
            ?: error("chrome-font-scale-line-counts.json 리소스를 classpath 에서 찾지 못했다")
        return json.decodeFromString(
            HarnessJsonBody.serializer(),
            stream.bufferedReader(Charsets.UTF_8).readText()
        )
    }

    /**
     * 결속 게이트 — 4개 앵커 sp(11/14/16/22) × 9 fsToken = 36 셀 전부에서
     * [DeviceMeasuredTypescale.dpFor] 가 JSON 원본값과 tolerance 0(정확 일치)이다. 앵커
     * 자체에서 보간 산식의 경계(t=0/1) 처리가 올바른지를 함께 확인한다 — 경계 처리가
     * 잘못되면 앵커에서도 오차가 생긴다.
     */
    @Test
    fun `앵커 36셀이 JSON continuousAxisSpValuesDp 와 tolerance 0 으로 일치한다`() {
        val parsed = loadIndependently()
        var checked = 0
        val mismatches = mutableListOf<String>()
        for ((spText, values) in parsed.witness.continuousAxisSpValuesDp) {
            val sp = spText.toDouble()
            parsed.fsTokens.forEachIndexed { index, fsToken ->
                val actual = DeviceMeasuredTypescale.dpFor(sp, fsToken)
                val expected = values[index]
                if (actual != expected) {
                    mismatches += "sp=$sp fsToken=$fsToken actual=$actual expected=$expected"
                }
                checked++
            }
        }
        assertWithMessage("앵커 결속 불일치 ${mismatches.size}건:\n${mismatches.joinToString("\n")}")
            .that(mismatches).isEmpty()
        assertWithMessage("앵커 대조 셀 수가 36(sp 4 x fsToken 9) 이 아니다").that(checked).isEqualTo(36)
    }

    /**
     * sp=20(label-large/title-small/body-medium 역할) — 앵커 16/22 사이 보간. 독립 손계산:
     * `28.0 + (20-16)/(22-16) * (35.0-28.0)` = `28.0 + 0.666667 * 7.0` ≈ `32.666667`
     * (fs=200 열의 JSON 리터럴 28.0/35.0 을 직접 대입 — [DeviceMeasuredTypescale] 코드를
     * 재호출하지 않는 독립 계산이다).
     */
    @Test
    fun `sp=20 fs=200 보간이 독립 손계산과 tolerance 0_001 로 일치한다`() {
        val expected = 28.0 + (20.0 - 16.0) / (22.0 - 16.0) * (35.0 - 28.0)
        val actual = DeviceMeasuredTypescale.dpFor(20.0, 200)
        assertThat(actual).isWithin(0.001).of(expected)
        assertThat(expected).isWithin(0.001).of(32.666667)
    }

    /**
     * sp=24(body-large 역할) — 앵커 22 밖(외삽), 마지막 구간(16-22) 기울기 연장. 독립 손계산:
     * `28.0 + (24-16)/(22-16) * (35.0-28.0)` = `28.0 + 1.333333 * 7.0` ≈ `37.333333`.
     */
    @Test
    fun `sp=24 fs=200 외삽이 독립 손계산과 tolerance 0_001 로 일치한다`() {
        val expected = 28.0 + (24.0 - 16.0) / (22.0 - 16.0) * (35.0 - 28.0)
        val actual = DeviceMeasuredTypescale.dpFor(24.0, 200)
        assertThat(actual).isWithin(0.001).of(expected)
        assertThat(expected).isWithin(0.001).of(37.333333)
    }

    /**
     * sp=32(headline-small 역할) — 앵커 22 밖(외삽), 같은 마지막 구간 기울기를 더 멀리 연장.
     * 독립 손계산: `28.0 + (32-16)/(22-16) * (35.0-28.0)` = `28.0 + 2.666667 * 7.0` ≈ `46.666667`.
     */
    @Test
    fun `sp=32 fs=200 외삽이 독립 손계산과 tolerance 0_001 로 일치한다`() {
        val expected = 28.0 + (32.0 - 16.0) / (22.0 - 16.0) * (35.0 - 28.0)
        val actual = DeviceMeasuredTypescale.dpFor(32.0, 200)
        assertThat(actual).isWithin(0.001).of(expected)
        assertThat(expected).isWithin(0.001).of(46.666667)
    }

    /**
     * fs=1.0(선형 구간) 에서는 앵커 sp 가 아니어도 `sp * fontScale` 항등이 유지된다 —
     * 4앵커 전부가 fs=1.0 에서 `sp` 값 그대로(11/14/16/22)이므로, 그 구간의 선형 보간·외삽도
     * 자동으로 `sp * 1.0 = sp` 항등을 만족해야 한다(모델의 자기 정합 확인, 독립 리터럴 sp=20).
     */
    @Test
    fun `fs=100 선형 구간에서 sp=20 보간이 sp 항등과 일치한다`() {
        val actual = DeviceMeasuredTypescale.dpFor(20.0, 100)
        assertThat(actual).isWithin(0.0001).of(20.0)
    }

    /**
     * 미등재 fsToken 은 fail-loud 로 즉시 실패한다 — 무음으로 0 이나 근사값을 반환하지 않는다.
     */
    @Test
    fun `미등재 fsToken 은 즉시 실패한다`() {
        assertThrows(IllegalArgumentException::class.java) {
            DeviceMeasuredTypescale.dpFor(16.0, 999)
        }
    }

    private fun assertThrows(expected: Class<out Throwable>, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            assertWithMessage("던진 예외 타입이 ${expected.name} 이 아니다: ${t::class.java.name}")
                .that(expected.isInstance(t)).isTrue()
            return
        }
        throw AssertionError("예외가 던져지지 않았다 — ${expected.name} 기대")
    }
}
