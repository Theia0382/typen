package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.runtime.saveable.SaverScope
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.presentation.compose.editor.PenConfigSaver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [PenConfigSaver] 단위 테스트 (D15=B).
 *
 * [PenConfig] 가 alpha 필드를 잃은 뒤의 5필드 왕복, 구버전(6필드) Bundle 로부터의 안전한 복원,
 * 크기 부족 리스트에 대한 기본값 폴백을 검증한다.
 */
class PenConfigSaverTest : BaseTest() {

    private val fakeScope = SaverScope { true }

    @Test
    fun `save produces exactly 5 fields`() {
        val config = PenConfig(
            penType = PenType.PRESSURE_PEN,
            color = 0xFFFF0000.toInt(),
            baseWidth = 3.0f,
            minWidth = 1.5f,
            maxWidth = 4.5f,
        )

        val saved = PenConfigSaver.run { with(fakeScope) { save(config) } } as List<*>

        assertEquals("PenConfigSaver 는 5필드만 저장해야 한다", 5, saved.size)
    }

    @Test
    fun `save then restore round trips all 5 fields`() {
        val original = PenConfig(
            penType = PenType.HIGHLIGHTER,
            color = 0xFF00FF00.toInt(),
            baseWidth = 10.0f,
            minWidth = 10.0f,
            maxWidth = 10.0f,
        )

        val saved = PenConfigSaver.run { with(fakeScope) { save(original) } }
        val restored = PenConfigSaver.restore(saved!!)

        assertEquals(original, restored)
    }

    @Test
    fun `restore ignores legacy 6th alpha element`() {
        // 구버전(D15 이전)이 저장한 6필드 Bundle 시뮬레이션 — 6번째 alpha 값(범위 밖이어도)은
        // 무시되고 나머지 5필드만으로 유효한 PenConfig 가 복원돼야 한다.
        val legacySixFieldList = listOf(
            PenType.PEN.ordinal,
            0xFF000000.toInt(),
            2.0f,
            1.0f,
            4.0f,
            999, // 구버전 alpha — 범위를 벗어나도 무시돼야 함
        )

        val restored = PenConfigSaver.restore(legacySixFieldList)

        assertEquals(PenType.PEN, restored?.penType)
        assertEquals(0xFF000000.toInt(), restored?.color)
        assertEquals(2.0f, restored?.baseWidth)
        assertTrue("legacy 6번째 alpha 값과 무관하게 restore 는 항상 유효해야 한다", restored?.validate() == true)
    }

    @Test
    fun `restore falls back to defaults on undersized list`() {
        val shortList = listOf(PenType.PRESSURE_PEN.ordinal, 0xFFABCDEF.toInt())

        val restored = PenConfigSaver.restore(shortList)

        assertEquals(PenType.PRESSURE_PEN, restored?.penType)
        assertEquals(0xFFABCDEF.toInt(), restored?.color)
        assertEquals(
            "누락된 baseWidth 는 PenConfig.default() 값으로 폴백해야 한다",
            PenConfig.default().baseWidth,
            restored?.baseWidth
        )
        assertEquals(
            "누락된 minWidth 는 PenConfig.default() 값으로 폴백해야 한다",
            PenConfig.default().minWidth,
            restored?.minWidth
        )
        assertEquals(
            "누락된 maxWidth 는 PenConfig.default() 값으로 폴백해야 한다",
            PenConfig.default().maxWidth,
            restored?.maxWidth
        )
    }
}
