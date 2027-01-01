package com.starpiece.typen.application.viewmodel

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.absolutePoints
import io.mockk.every
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.Pt

/**
 * 단위 테스트 — [HandwritingViewModel.endLiveStroke] 가 본문 저장소에 고정하는 획 원본의 점 목록은 진행 중
 * 목록([LiveStrokePoints])이 아니라 같은 원소(원점 기준 상대 좌표)의 정확한 크기 새 목록이다. 진행 중 목록은 여분 용량을
 * 가진 저장소를 공유하므로, 그대로 원본에 넣으면 원본이 그 저장소를 쥔다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HandwritingViewModelCommittedPointsTest : BaseTest() {

    private lateinit var handwritingViewModel: HandwritingViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        // 확정한 획의 원본은 테스트 공용 저장소에 고정한다 — 문서 반영(dispatch)은 관측하지 않는다.
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.bodyPinning } returns TestBodies.store
        handwritingViewModel = HandwritingViewModel(editorViewModel)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `확정한 획의 점 목록은 진행 중 목록이 아니고 원소가 같다`() {
        val points = (0L until 5L).map { StrokePoint(x = Emu(it * 10), y = Emu(it * 20), pressure = 0.5f, timestamp = it) }
        handwritingViewModel.startLiveStroke(PageId.generate(), points[0])
        points.drop(1).forEach { handwritingViewModel.continueLiveStroke(it) }

        val element = handwritingViewModel.endLiveStroke(PenType.PEN, 0xFF000000.toInt(), Pt(2.0f))

        assertNotNull(element)
        val committed = TestBodies.store.peek(element!!.body)!!.points
        assertFalse(committed is LiveStrokePoints)
        assertEquals(points, element.absolutePoints)
    }
}
