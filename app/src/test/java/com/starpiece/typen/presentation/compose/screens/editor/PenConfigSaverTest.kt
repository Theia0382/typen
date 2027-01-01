package com.starpiece.typen.presentation.compose.screens.editor

import androidx.compose.runtime.saveable.SaverScope
import com.starpiece.typen.document.PenType
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.handwriting.model.PenConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.starpiece.typen.document.Pt

/**
 * [PenConfigSaver] 단위 테스트 (D15=B).
 *
 * [PenConfig] 6필드(지우개 필압 반영 포함) 왕복, 옛 Bundle(5필드 · alpha 를 6번째에 둔 6필드)로부터의
 * 안전한 복원, 크기 부족·타입 불일치·범위 초과 ordinal 에 대한 기본값 폴백을 검증한다.
 *
 * `restore` 의 폴백 분기는 4갈래(인덱스 결손 / 원소 타입 불일치 / `PenType` ordinal 범위 초과 /
 * 정상)이며, 형상 변경과 함께 신설된 분기가 미검증으로 남지 않도록 전 갈래를 친다.
 */
class PenConfigSaverTest : BaseTest() {

    private val fakeScope = SaverScope { true }

    @Test
    fun `save produces exactly 6 fields`() {
        val config = PenConfig(
            penType = PenType.PRESSURE_PEN,
            color = 0xFFFF0000.toInt(),
            baseWidth = Pt(3.0f),
            minWidth = Pt(1.5f),
            maxWidth = Pt(4.5f),
        )

        val saved = PenConfigSaver.run { with(fakeScope) { save(config) } } as List<*>

        assertEquals("PenConfigSaver 는 6필드만 저장해야 한다", 6, saved.size)
    }

    @Test
    fun `save then restore round trips all 6 fields`() {
        val original = PenConfig(
            penType = PenType.ERASER,
            color = 0xFF00FF00.toInt(),
            baseWidth = Pt(7.0f),
            minWidth = Pt(10.0f),
            maxWidth = Pt(10.0f),
            eraserPressureEnabled = true,
        )

        val saved = PenConfigSaver.run { with(fakeScope) { save(original) } }
        val restored = PenConfigSaver.restore(saved!!)

        assertEquals(original, restored)
    }

    @Test
    fun `restore ignores legacy 6th alpha element`() {
        // alpha 필드가 있던 구버전이 저장한 6필드 Bundle 시뮬레이션 — 6번째 alpha 값(범위 밖이어도)은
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
        assertEquals(Pt(2.0f), restored?.baseWidth)
        assertEquals("6번째 자리의 Int alpha 는 필압 반영으로 읽히지 않는다", false, restored?.eraserPressureEnabled)
        assertTrue("legacy 6번째 alpha 값과 무관하게 restore 는 항상 유효해야 한다", restored?.validate() == true)
    }

    @Test
    fun `restore of a 5 field bundle leaves eraser pressure off`() {
        // 필압 반영 필드가 생기기 전의 5필드 Bundle — 6번째가 없으면 기본값(꺼짐).
        val fiveFieldList = listOf(PenType.ERASER.ordinal, 0xFF000000.toInt(), 9.0f, 15.0f, 15.0f)

        val restored = PenConfigSaver.restore(fiveFieldList)

        assertEquals(PenType.ERASER, restored?.penType)
        assertEquals(Pt(9.0f), restored?.baseWidth)
        assertEquals(false, restored?.eraserPressureEnabled)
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

    @Test
    fun `restore falls back to full defaults on empty list`() {
        val restored = PenConfigSaver.restore(emptyList<Any>())

        assertEquals("빈 리스트는 전 필드가 기본값이어야 한다", PenConfig.default(), restored)
    }

    @Test
    fun `restore falls back to default penType on out of range ordinal`() {
        // 구버전이 더 많은 PenType 을 저장한 뒤 enum 이 축소된 시나리오 — 범위 초과 ordinal.
        val outOfRange = listOf(999, 0xFF123456.toInt(), 2.0f, 1.0f, 4.0f)

        val restored = PenConfigSaver.restore(outOfRange)

        assertEquals(
            "범위 초과 ordinal 은 PenConfig.default().penType 으로 폴백해야 한다",
            PenConfig.default().penType,
            restored?.penType
        )
        assertEquals("나머지 필드는 저장값 그대로여야 한다", 0xFF123456.toInt(), restored?.color)
    }

    @Test
    fun `restore falls back to default color on type mismatch`() {
        // Bundle 왕복에서 원소 타입이 어긋난 경우(인덱스 1 이 Int 가 아님).
        val typeMismatch = listOf(PenType.PEN.ordinal, "not-an-int", 2.0f, 1.0f, 4.0f)

        val restored = PenConfigSaver.restore(typeMismatch)

        assertEquals(PenType.PEN, restored?.penType)
        assertEquals(
            "타입 불일치 원소는 PenConfig.default() 값으로 폴백해야 한다",
            PenConfig.default().color,
            restored?.color
        )
    }
}
