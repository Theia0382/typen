package com.starpiece.docunote.domain.image

/**
 * 픽셀 크기 — 두 변 모두 1 이상.
 *
 * @property width 폭 (px).
 * @property height 높이 (px).
 * @throws IllegalArgumentException 한 변이라도 1 미만인 경우.
 */
data class PixelSize(val width: Int, val height: Int) {
    init {
        require(width >= 1 && height >= 1) { "PixelSize must be >= 1 (got ${width}x$height)" }
    }
}

/**
 * 이미지 긴 변 상한 산식 — 삽입 배치 크기와 비트맵 디코드가 이 한 곳의 산식으로 크기를 정한다. 상한은 인자로 받으므로
 * 다른 긴 변으로 비례 축소하는 쪽도 같은 산식을 쓴다.
 *
 * # 목표 크기 ([targetSize])
 *
 * 두 변 중 하나라도 상한을 넘으면 비율을 유지해 긴 변을 상한으로 줄인 크기, 아니면 원본 크기다. 축척은
 * `min(상한 / 폭, 상한 / 높이)` 를 Float 로 구해 각 변에 곱한 뒤 버리고, 최소 1 이다. 단정도 곱이 상한보다 아주 조금
 * 작게 나오는 원본(예: 2213 × 1000 → 2047 × 925)은 긴 변이 상한보다 1 작다 — 긴 변은 언제나 상한 이하다. 같은 원본이면
 * 배치 크기와 디코드 크기가 같은 픽셀 값이 된다.
 *
 * # 표본 배율 ([sampleSize])
 *
 * 디코드는 2 의 거듭제곱 표본으로 먼저 읽은 뒤 목표 크기로 정확히 줄인다. 표본 배율은 표본 디코드의 두 변(정수 나눗셈)이
 * 모두 목표 이상으로 남는 가장 큰 2 의 거듭제곱이다 — 줄이기만 하고 키우지 않으며, 표본만으로 상한을 맞출 때처럼
 * 상한을 겨우 넘는 이미지가 상한의 절반 근처까지 떨어지지 않는다. 코덱이 표본 크기를 올림으로 만들어도 정수 나눗셈
 * 이상이므로 같은 성질이 성립한다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. 산술은 IEEE 단정도 나눗셈 · 곱과 정수 나눗셈이라 기기와 무관하게 같은 값이다.
 *
 * @see ImagePlacement.naturalSize
 */
object ImageDownscale {

    /** 편집 · 배치 이미지의 긴 변 상한 (px). */
    const val MAX_DIMENSION: Int = 2048

    /**
     * [source] 를 긴 변 상한 [maxDimension] 안으로 줄인 목표 크기. 상한 이하면 [source] 그대로.
     *
     * @param source 원본 픽셀 크기.
     * @param maxDimension 긴 변 상한 (1 이상) — 기본값은 편집 · 배치 상한 [MAX_DIMENSION]. 다른 긴 변으로 줄이는 쪽은 그 긴 변을 넘긴다.
     * @return 목표 픽셀 크기 (두 변 모두 1 이상, 둘 다 [maxDimension] 이하).
     * @throws IllegalArgumentException [maxDimension] 이 1 미만인 경우.
     */
    fun targetSize(source: PixelSize, maxDimension: Int = MAX_DIMENSION): PixelSize {
        require(maxDimension >= 1) { "maxDimension must be >= 1 (got $maxDimension)" }
        if (source.width <= maxDimension && source.height <= maxDimension) return source
        val scale = minOf(maxDimension.toFloat() / source.width, maxDimension.toFloat() / source.height)
        return PixelSize(
            width = (source.width * scale).toInt().coerceAtLeast(1),
            height = (source.height * scale).toInt().coerceAtLeast(1)
        )
    }

    /**
     * [source] 를 [target] 으로 줄일 때의 디코드 표본 배율 — `source / 배율`(정수 나눗셈)의 두 변이 모두 [target] 이상으로
     * 남는 가장 큰 2 의 거듭제곱.
     *
     * @param source 원본 픽셀 크기.
     * @param target 목표 픽셀 크기 — 보통 [targetSize] 의 결과.
     * @return 1 이상의 2 의 거듭제곱. [target] 이 [source] 보다 한 변이라도 크면 1.
     */
    fun sampleSize(source: PixelSize, target: PixelSize): Int {
        var sample = 1
        while (source.width / (sample * 2) >= target.width && source.height / (sample * 2) >= target.height) {
            sample *= 2
        }
        return sample
    }
}
