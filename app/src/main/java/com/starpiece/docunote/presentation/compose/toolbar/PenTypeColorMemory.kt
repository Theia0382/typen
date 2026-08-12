package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType

/**
 * 도구(penType)별 마지막 사용 색 기억.
 *
 * 색 보유 penType 은 ERASER 를 제외한 3종(PEN/PRESSURE_PEN/HIGHLIGHTER)으로 닫혀 있어 가변 키
 * Map 대신 고정 arity 3필드로 표현한다. domain 무접촉 — presentation 순수 상태다.
 */
internal data class PenTypeColorMemory(
    val penColor: Int,
    val pressurePenColor: Int,
    val highlighterColor: Int,
) {
    /** [type] 이 기억하는 마지막 색. ERASER 는 색을 갖지 않으므로 `null`. */
    fun colorFor(type: PenType): Int? = when (type) {
        PenType.PEN -> penColor
        PenType.PRESSURE_PEN -> pressurePenColor
        PenType.HIGHLIGHTER -> highlighterColor
        PenType.ERASER -> null
    }

    /** [type] 의 기억색을 [color] 로 갱신한 새 인스턴스. ERASER 는 기록 대상이 아니라 자기 자신을 반환. */
    fun remembering(type: PenType, color: Int): PenTypeColorMemory = when (type) {
        PenType.PEN -> copy(penColor = color)
        PenType.PRESSURE_PEN -> copy(pressurePenColor = color)
        PenType.HIGHLIGHTER -> copy(highlighterColor = color)
        PenType.ERASER -> this
    }

    companion object {
        /**
         * 각 도구의 초기 기억색 — 해당 factory 기본값과 동일 (사용자 친화 첫 진입).
         *
         * 3필드 전부를 factory 에서 파생한다 — 한 필드만 색 상수를 직참조하면 그 factory 의
         * 기본 인자가 바뀔 때 이 KDoc 이 조용히 거짓이 된다.
         */
        fun default(): PenTypeColorMemory = PenTypeColorMemory(
            penColor = PenConfig.default().color,
            pressurePenColor = PenConfig.pressurePen().color,
            highlighterColor = PenConfig.highlighter().color,
        )

        /**
         * 3-Int flat list 직렬화 — Bundle 직렬화 path 를 통한 process death / configuration
         * change 복원.
         *
         * 복원은 인덱스별 `getOrNull` + 타입 검사 후 [default] 폴백이다 (형제
         * `PenConfigSaver` 와 동일 견고성 규약) — arity 가 늘어난 뒤 구버전 Bundle 이 복원되는
         * 앱 업데이트 경계에서 예외 대신 기본값으로 수렴한다.
         */
        val Saver: Saver<PenTypeColorMemory, Any> = listSaver(
            save = { listOf(it.penColor, it.pressurePenColor, it.highlighterColor) },
            restore = { saved ->
                val fallback = default()
                PenTypeColorMemory(
                    penColor = saved.getOrNull(0) as? Int ?: fallback.penColor,
                    pressurePenColor = saved.getOrNull(1) as? Int ?: fallback.pressurePenColor,
                    highlighterColor = saved.getOrNull(2) as? Int ?: fallback.highlighterColor,
                )
            }
        )
    }
}

/**
 * penType 전환에 따른 도구별 색 기억 정규화.
 *
 * 같은 타입 내 변경이면 [incoming] 을 그대로 적용하며 memory 를 그 색으로 갱신한다. 타입 전환이면
 * [memory] 에 기억된 그 타입의 색이 있는 경우(ERASER 제외 전량) 그 색으로 [incoming] 을 교체해
 * 적용하고 memory 는 변경하지 않는다 — ERASER 로의 전환·ERASER 로부터의 복귀 모두 이 규칙으로
 * 자연히 처리된다(ERASER 는 기록도 복원도 없음).
 *
 * @return (적용할 [PenConfig], 갱신된 [PenTypeColorMemory])
 */
internal fun resolvePenConfigChange(
    old: PenConfig,
    incoming: PenConfig,
    memory: PenTypeColorMemory,
): Pair<PenConfig, PenTypeColorMemory> {
    if (incoming.penType == old.penType) {
        return incoming to memory.remembering(incoming.penType, incoming.color)
    }

    val rememberedColor = memory.colorFor(incoming.penType)
    val resolvedConfig = if (rememberedColor != null) incoming.withColor(rememberedColor) else incoming
    return resolvedConfig to memory
}
