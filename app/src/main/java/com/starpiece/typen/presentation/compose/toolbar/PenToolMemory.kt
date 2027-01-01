package com.starpiece.typen.presentation.compose.toolbar

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.Pt
import com.starpiece.typen.domain.handwriting.model.PenConfig

/**
 * 도구(penType)별 마지막 사용 색 · 두께 기억.
 *
 * 도구를 바꿨다 돌아오면 그 도구에서 마지막으로 고른 색과 두께(지우개는 크기 값)가 돌아온다 — 고른 직후 다른 도구에
 * 다녀오면 매번 고른 값이 사라지는 마찰을 없앤다. 색을 갖는 도구는 지우개를 뺀 3종(PEN / PRESSURE_PEN / HIGHLIGHTER),
 * 두께는 4도구 모두라 가변 키 Map 대신 고정 필드로 표현한다.
 *
 * 현재 고른 도구의 값은 [PenConfig] 가, 나머지 도구의 값은 이 기억이 가진다 — 지우개를 고르지 않은 동안에도 지우개
 * 크기는 [widthFor] 로 읽힌다.
 *
 * 문서 데이터가 아니라 편집 화면의 도구 상태다 — domain 무접촉, 편집 화면 `rememberSaveable` 수명(프로세스 종료 후
 * 복원 포함, 편집 화면을 다시 열면 [default]).
 */
internal data class PenToolMemory(
    val penColor: Int,
    val pressurePenColor: Int,
    val highlighterColor: Int,
    val penWidth: Pt,
    val pressurePenWidth: Pt,
    val highlighterWidth: Pt,
    val eraserWidth: Pt,
) {
    /** [type] 이 기억하는 마지막 색. ERASER 는 색을 갖지 않으므로 `null`. */
    fun colorFor(type: PenType): Int? = when (type) {
        PenType.PEN -> penColor
        PenType.PRESSURE_PEN -> pressurePenColor
        PenType.HIGHLIGHTER -> highlighterColor
        PenType.ERASER -> null
    }

    /** [type] 이 기억하는 마지막 두께(pt). ERASER 는 지우개 크기 값이다. */
    fun widthFor(type: PenType): Pt = when (type) {
        PenType.PEN -> penWidth
        PenType.PRESSURE_PEN -> pressurePenWidth
        PenType.HIGHLIGHTER -> highlighterWidth
        PenType.ERASER -> eraserWidth
    }

    /** [config] 의 도구에 그 색(ERASER 제외)과 두께를 기록한 새 인스턴스. */
    fun remembering(config: PenConfig): PenToolMemory = when (config.penType) {
        PenType.PEN -> copy(penColor = config.color, penWidth = config.baseWidth)
        PenType.PRESSURE_PEN -> copy(pressurePenColor = config.color, pressurePenWidth = config.baseWidth)
        PenType.HIGHLIGHTER -> copy(highlighterColor = config.color, highlighterWidth = config.baseWidth)
        PenType.ERASER -> copy(eraserWidth = config.baseWidth)
    }

    companion object {
        /**
         * 각 도구의 초기 기억값 — 색은 해당 factory 기본값, 두께는 [PenType.getDefaultWidth] (사용자 친화 첫 진입).
         *
         * 색 3필드를 factory 에서 파생한다 — 한 필드만 색 상수를 직참조하면 그 factory 의 기본 인자가 바뀔 때 이
         * KDoc 이 조용히 거짓이 된다.
         */
        fun default(): PenToolMemory = PenToolMemory(
            penColor = PenConfig.default().color,
            pressurePenColor = PenConfig.pressurePen().color,
            highlighterColor = PenConfig.highlighter().color,
            penWidth = PenType.PEN.getDefaultWidth(),
            pressurePenWidth = PenType.PRESSURE_PEN.getDefaultWidth(),
            highlighterWidth = PenType.HIGHLIGHTER.getDefaultWidth(),
            eraserWidth = PenType.ERASER.getDefaultWidth(),
        )

        /**
         * 7항목 flat list 직렬화(색 3 Int + 두께 4 Float) — Bundle 직렬화 path 를 통한 process death / configuration
         * change 복원.
         *
         * 복원은 인덱스별 `getOrNull` + 타입 검사 후 [default] 폴백이다 (형제 `PenConfigSaver` 와 동일 견고성 규약).
         * 두께 항목이 생기기 전의 3항목(색만) Bundle 은 색 3개를 그대로, 두께 4개를 기본값으로 복원한다.
         */
        val Saver: Saver<PenToolMemory, Any> = listSaver(
            save = {
                listOf(
                    it.penColor, it.pressurePenColor, it.highlighterColor,
                    it.penWidth.value, it.pressurePenWidth.value, it.highlighterWidth.value, it.eraserWidth.value,
                )
            },
            restore = { saved ->
                val fallback = default()
                PenToolMemory(
                    penColor = saved.getOrNull(0) as? Int ?: fallback.penColor,
                    pressurePenColor = saved.getOrNull(1) as? Int ?: fallback.pressurePenColor,
                    highlighterColor = saved.getOrNull(2) as? Int ?: fallback.highlighterColor,
                    penWidth = savedWidth(saved, 3) ?: fallback.penWidth,
                    pressurePenWidth = savedWidth(saved, 4) ?: fallback.pressurePenWidth,
                    highlighterWidth = savedWidth(saved, 5) ?: fallback.highlighterWidth,
                    eraserWidth = savedWidth(saved, 6) ?: fallback.eraserWidth,
                )
            }
        )

        /** 저장 목록 [index] 자리의 굵기 — 저장은 `Float` 포인트 수로 한다(값 타입은 `Bundle` 에 넣을 수 없다). 없거나 종류가 다르면 null. */
        private fun savedWidth(saved: List<Any>, index: Int): Pt? = (saved.getOrNull(index) as? Float)?.let { Pt(it) }
    }
}

/**
 * penType 전환에 따른 도구별 색 · 두께 기억 정규화.
 *
 * 같은 타입 안 변경(색 · 두께 · 필압 스위치)이면 [incoming] 을 그대로 적용하며 memory 에 그 도구의 색 · 두께를 기록한다.
 * 타입 전환이면 [incoming](`withPenType` 결과 — 두께는 그 도구 기본값)에 [memory] 에 기억된 그 도구의 색(ERASER 는
 * 없음)과 두께를 덮어 적용하고 memory 는 바꾸지 않는다. 그 밖의 필드(지우개 필압 반영 등)는 [incoming] 그대로다.
 *
 * @return (적용할 [PenConfig], 갱신된 [PenToolMemory])
 */
internal fun resolvePenConfigChange(
    old: PenConfig,
    incoming: PenConfig,
    memory: PenToolMemory,
): Pair<PenConfig, PenToolMemory> {
    if (incoming.penType == old.penType) {
        return incoming to memory.remembering(incoming)
    }

    val rememberedColor = memory.colorFor(incoming.penType)
    val withColor = if (rememberedColor != null) incoming.withColor(rememberedColor) else incoming
    return withColor.withWidth(memory.widthFor(incoming.penType)) to memory
}

/**
 * 지우개 입력(스타일러스 지우개 끝 · 측면 버튼을 누른 스타일러스)이 쓸 설정 — 지금 지우개 도구를 고르면 적용될 설정이다.
 *
 * 지금 도구가 지우개면 [current] 그대로다. 아니면 도구 전환 해상([resolvePenConfigChange])으로 지우개를 고른 결과를 낸다 —
 * 지우개 크기는 이 기억의 지우개 크기([PenToolMemory.widthFor]), 필압 반영([PenConfig.eraserPressureEnabled])은 도구와
 * 무관하게 유지되는 값 그대로다. 지우개 입력은 펜 설정 · 입력 모드와 무관하게 이 설정으로 지운다.
 *
 * @param current 지금 도구의 설정
 * @param memory 도구별 마지막 색 · 두께 기억
 * @return 지우개 설정(`penType` 은 ERASER)
 */
internal fun eraserTipConfig(current: PenConfig, memory: PenToolMemory): PenConfig =
    if (current.penType == PenType.ERASER) {
        current
    } else {
        resolvePenConfigChange(current, current.withPenType(PenType.ERASER), memory).first
    }
