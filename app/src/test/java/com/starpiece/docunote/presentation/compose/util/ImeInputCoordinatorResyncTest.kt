package com.starpiece.docunote.presentation.compose.util

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorPrecedingText
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.DefaultUndoStack
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.fixtures.CountingUndoGroupEditorEngine
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * [ImeInputCoordinator] 의 모델 관측 재동기 회귀 방지 하니스 — 실 [EditorViewModel] + 실
 * [EditorEngineImpl] + [UnconfinedTestDispatcher] 로 구동한다.
 *
 * [ImeInputCoordinatorTest]/[ImeInputCoordinatorEchoSuppressionTest] 와 같은 검증 전략(콜백을
 * fake 로 채우지 않고 실 프로덕션 경로를 그대로 구동)을 공유하되, 본 파일은 coordinator 가
 * `observeModel` 로 읽은 모델 스냅샷을 근거로 IME 값을 거부하거나(`Reject`) 자기 dispatch 뒤
 * buffer 가 모델 tail 과 어긋난(창 정규화 접미 불성립) 시나리오(RS-1/RS-2/RS-3/RS-9/RS-11/RS-12)
 * 를 전담한다.
 *
 * `dispatch` 는 실 [EditorViewModel.dispatch] 로 위임하면서 동시에 호출 목록에 기록하는 spy
 * 람다다 — 거부된 값이 dispatch 를 유발하지 않음을 델타로 관측한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ImeInputCoordinatorResyncTest {

    private lateinit var viewModel: EditorViewModel
    private lateinit var coordinator: ImeInputCoordinator
    private lateinit var countingEngine: CountingUndoGroupEditorEngine
    private val dispatched = mutableListOf<EditorCommand>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        dispatched.clear()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun buildCoordinator(paragraphTexts: List<String>): Cursor {
        val built = EditorEngineFixtures.singlePagePhraseDocument(paragraphTexts)
        val stubLayoutEngine = StubLayoutEngine().apply {
            stubCaretPosition = CaretPosition(
                pageId = built.permanentPageIds.first(),
                rect = RectEMU(left = 0L, top = 0L, right = 0L, bottom = 0L),
                baselineOffsetEmu = 0L
            )
        }
        val realEngine = EditorEngineImpl(
            layoutEngine = stubLayoutEngine,
            undoStack = DefaultUndoStack(bufferWindowMs = 0L)
        )
        countingEngine = CountingUndoGroupEditorEngine(realEngine)
        viewModel = EditorViewModel(editorEngine = countingEngine, initialDocument = built.document)
        coordinator = ImeInputCoordinator(
            dispatch = { command -> dispatched += command; viewModel.dispatch(command) },
            notifyComposing = viewModel::notifyComposingStateChanged,
            observeModel = {
                val ownerCursor = viewModel.cursor.value
                ImeModelObservation(
                    cursor = ownerCursor,
                    documentVersion = viewModel.documentVersion.value,
                    textBeforeCursor = CursorPrecedingText.textBefore(
                        document = viewModel.document.value,
                        cursor = ownerCursor,
                        maxChars = IME_PRECEDING_TEXT_WINDOW,
                    ),
                    windowChars = IME_PRECEDING_TEXT_WINDOW,
                )
            },
        )
        return Cursor(built.paragraphIds.last(), 0)
    }

    // ========================================
    // RS-1 — M 형(coordinator 우회 Undo 뒤 밖에서 바뀐 모델 위의 제거)
    // ========================================

    /**
     * 문단 3개(앞 둘 비어 있지 않음) 셋째 문단에서 조합 "가나다" 뒤 `viewModel.undo()`(coordinator
     * 우회)가 셋째 문단을 다시 비운다. 그 사이 coordinator 는 아무것도 관측하지 못했으므로
     * 뒤이어 도착하는 "가나달"(제거 동반)은 밖에서 바뀐 모델(OUT_OF_BAND_REMOVAL) 위의 편집으로
     * 거부돼야 한다 — 거부하지 않으면 셋째 문단이 비어 있는 상태에서 DeleteBackward 가 앞 문단과
     * 병합을 일으킨다(M 형 손상).
     */
    @Test
    fun `RS-1 — coordinator 우회 Undo 뒤 제거 동반 값이 거부되어 문단 병합이 발생하지 않는다`() =
        runTest {
            val thirdParagraphCursor = buildCoordinator(listOf("가나", "다라", ""))
            viewModel.setDocument(
                viewModel.document.value,
                thirdParagraphCursor,
                Selection.collapsed(thirdParagraphCursor),
            )

            coordinator.onImeValueChange(TextFieldValue(text = "가나다", composition = TextRange(0, 3)))
            assertEquals("가나다", thirdParagraphText())

            viewModel.undo() // coordinator 우회 — 셋째 문단이 다시 "" 로 비워진다.
            assertEquals("", thirdParagraphText())

            val dispatchedBefore = dispatched.size
            coordinator.onImeValueChange(TextFieldValue(text = "가나달", composition = TextRange(2, 3)))

            assertEquals(
                "밖에서 바뀐 모델 위의 제거는 거부되어 문단 수가 3개로 유지돼야 한다",
                3,
                paragraphTexts().size
            )
            assertEquals("거부된 편집은 셋째 문단을 건드리지 않아야 한다", "", thirdParagraphText())
            assertEquals(
                "거부된 값은 dispatch 를 유발하지 않아야 한다",
                dispatchedBefore,
                dispatched.size
            )
            assertEquals("거부 뒤 buffer 는 재동기로 빈 상태여야 한다", "", coordinator.bufferValue.text)

            coordinator.onImeValueChange(TextFieldValue(text = "라", composition = null))
            assertEquals("재동기 뒤 새 입력은 정상 착지해야 한다", "라", thirdParagraphText())
        }

    // ========================================
    // RS-2 — U6 형(selection-only 이동 뒤 중간 삽입)
    // ========================================

    /**
     * "안녕하세요" 확정 뒤 IME 가 `setSelection` 으로 자기 커서만 옮기고(U6) 이어서 중간에 문자를
     * 끼워 넣은 값 "안녕ㄱ하세요" 가 도착하면, 그 편집은 버퍼 끝이 아닌 중간에서 일어난
     * 것이라(`MID_BUFFER_EDIT`) 거부돼야 한다.
     */
    @Test
    fun `RS-2 — 버퍼 중간 삽입이 거부되어 모델이 침범되지 않는다`() = runTest {
        buildCoordinator(listOf(""))

        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = null))
        assertEquals("안녕하세요", thirdParagraphText())

        val dispatchedBefore = dispatched.size
        coordinator.onImeValueChange(TextFieldValue(text = "안녕ㄱ하세요", composition = null))

        assertEquals(
            "버퍼 중간 삽입은 거부되어 모델이 그대로 유지돼야 한다",
            "안녕하세요",
            thirdParagraphText()
        )
        assertEquals(
            "거부된 값은 dispatch 를 유발하지 않아야 한다",
            dispatchedBefore,
            dispatched.size
        )
        assertEquals("거부 뒤 buffer 는 재동기로 빈 상태여야 한다", "", coordinator.bufferValue.text)
    }

    // ========================================
    // RS-3 — P18 형(텍스트 채널 개행 뒤 stale 버퍼)
    // ========================================

    /**
     * "안녕하세요" 확정 뒤 Gboard 형 `commitText("\n")` 가 "안녕하세요\n" 로 도착하면 순수 삽입이라
     * dispatch 되고, 도메인 개행 SSoT 가 새 문단을 만들어 자기 dispatch 가 문단 경계를 넘는다 —
     * 그 사실을 관측한 coordinator 가 buffer 를 즉시 빈 값으로 재동기해야 한다(현행은 버퍼가
     * "안녕하세요\n" 길이 6으로 남아 HoneyBoard 복귀 시 skew 를 만든다).
     */
    @Test
    fun `RS-3 — 문단 경계를 넘는 자기 dispatch 뒤 buffer 가 즉시 빈 값으로 재동기된다`() = runTest {
        buildCoordinator(listOf(""))

        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = null))
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요\n", composition = null))

        assertEquals("개행 뒤 문단이 2개로 나뉘어야 한다", 2, paragraphTexts().size)
        val secondParagraphId = (viewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs[1].id
        assertEquals(Cursor(secondParagraphId, 0), viewModel.cursor.value)
        assertEquals(
            "문단 경계를 넘은 자기 dispatch 뒤 buffer 는 즉시 빈 값으로 재동기돼야 한다(현행은 len 6 잔존)",
            "",
            coordinator.bufferValue.text
        )
    }

    // ========================================
    // RS-4 — (iii) PermanentPage 첫 문자 stale 삭제
    // ========================================

    /**
     * 첫(유일한) PermanentPage 문단의 첫 문자 위치에서, coordinator 를 우회한 Undo 로 모델이 다시
     * 비워진 뒤 도착하는 stale 제거는 거부돼야 한다 — 거부하지 않으면 이전 PermanentPage 가 없는
     * 자리에서 DeleteBackward 가 [com.starpiece.docunote.domain.editor.ExecutionOutcome.BackspaceNoOp]
     * 를 낳고, buffer 만 비워진 채 모델과 격차가 남는다(P12 (iii)).
     */
    @Test
    fun `RS-4 — PermanentPage 첫 문자에서 stale 삭제가 거부되어 BackspaceNoOp 격차가 없다`() = runTest {
        buildCoordinator(listOf(""))

        coordinator.onImeValueChange(TextFieldValue(text = "가", composition = null))
        assertEquals("가", thirdParagraphText())

        viewModel.undo() // coordinator 우회 — 문단이 다시 "" 로 비워진다.
        assertEquals("", thirdParagraphText())

        val dispatchedBefore = dispatched.size
        coordinator.onImeValueChange(TextFieldValue(text = "", composition = null))

        assertEquals(
            "PermanentPage 첫 문자의 stale 삭제는 거부돼 BackspaceNoOp 를 유발하지 않아야 한다",
            dispatchedBefore,
            dispatched.size
        )
        assertEquals("거부 뒤 문단은 여전히 빈 상태여야 한다", "", thirdParagraphText())
        assertEquals(
            "거부 뒤 buffer 격차가 없어야 한다(모델과 동일하게 빈 상태)",
            thirdParagraphText(),
            coordinator.bufferValue.text
        )
    }

    // ========================================
    // RS-5 — 정상 한글 조합 연쇄 무거부(회귀 봉인)
    // ========================================

    /**
     * 정상적인 한글 조합·확정 연쇄 100회는 거부를 유발하지 않는다 — 매 라운드 interim(자모) →
     * final(음절) 전이를 보내고, 라운드가 끝날 때마다 모델이 그 라운드까지의 누적 커밋 텍스트와
     * 정확히 일치하는지 확인한다(거부가 한 번이라도 있으면 그 라운드에서 즉시 어긋난다).
     */
    @Test
    fun `RS-5 — 정상 한글 조합 100회 연쇄가 거부 없이 모델과 buffer 를 일치시킨다`() = runTest {
        buildCoordinator(listOf(""))

        val syllables = listOf('가', '나', '다', '라', '마')
        var committed = ""
        repeat(100) { round ->
            val finalChar = syllables[round % syllables.size]
            coordinator.onImeValueChange(
                TextFieldValue(
                    text = committed + "ㄱ",
                    composition = TextRange(committed.length, committed.length + 1),
                )
            )
            coordinator.onImeValueChange(
                TextFieldValue(
                    text = committed + finalChar,
                    composition = TextRange(committed.length, committed.length + 1),
                )
            )
            committed += finalChar
            assertEquals("라운드 $round 뒤 모델이 누적 커밋과 일치해야 한다(거부 없음)", committed, thirdParagraphText())
        }

        assertEquals(committed, thirdParagraphText())
        assertEquals(committed, coordinator.bufferValue.text)
    }

    // ========================================
    // RS-6 — Redo 뒤 IME 입력
    // ========================================

    /**
     * coordinator 를 우회한 Undo→Redo 뒤에도 순수 삽입은 D7 규칙(⑤)에 따라 무조건 착지하고,
     * 제거를 동반한 값은 밖에서 바뀐 모델 위의 편집으로 거부된다.
     */
    @Test
    fun `RS-6 — Undo 뒤 Redo 이후 순수 삽입은 착지하고 제거는 거부된다`() = runTest {
        // (a) 순수 삽입 착지.
        buildCoordinator(listOf(""))
        coordinator.onImeValueChange(TextFieldValue(text = "가나", composition = null))
        viewModel.undo() // coordinator 우회.
        viewModel.redo() // coordinator 우회 — 모델은 "가나" 로 복원되나 coordinator 는 관측하지 못했다.

        coordinator.onImeValueChange(TextFieldValue(text = "가나다", composition = null))
        assertEquals("Redo 뒤 순수 삽입은 기대 불일치와 무관하게 착지해야 한다", "가나다", thirdParagraphText())

        // (b) 제거 동반 값 거부 — 별도의 신선한 상태에서 확인한다.
        buildCoordinator(listOf(""))
        coordinator.onImeValueChange(TextFieldValue(text = "가나", composition = null))
        viewModel.undo()
        viewModel.redo()

        val dispatchedBefore = dispatched.size
        coordinator.onImeValueChange(TextFieldValue(text = "가다", composition = TextRange(1, 2))) // "나"→"다" 치환 형
        assertEquals(
            "Redo 뒤 제거를 동반한 값은 밖에서 바뀐 모델 위의 편집으로 거부돼야 한다",
            dispatchedBefore,
            dispatched.size
        )
        assertEquals("거부 뒤 모델은 Redo 결과 그대로여야 한다", "가나", thirdParagraphText())
    }

    // ========================================
    // RS-7 — documentVersion 만 전진(R16) + D7 잔여 방어
    // ========================================

    /**
     * 텍스트·커서는 그대로 두고 문서 인스턴스만 재설정해(R16 — 페이지 설정 등 텍스트 무관 변경도
     * documentVersion 을 전진시킨다) 기대 상태와 문서 버전만 불일치시킨 뒤에도, 순수 삽입은 D7
     * 규칙(⑤)에 따라 무조건 착지하며 그 dispatch 가 기대 상태를 재기준선한다. 이후 접미가
     * 일치하는 정상 제거는 착지하지만, coordinator 를 다시 우회해 모델이 바뀐 뒤 도착하는 제거는
     * D7 이 순수 삽입만 면제할 뿐 여전히 거부한다.
     */
    @Test
    fun `RS-7 — documentVersion 만 전진한 모델 위에서도 순수 삽입은 착지하고 제거는 계속 지켜진다`() =
        runTest {
            val cursor = buildCoordinator(listOf(""))
            val pristineDocument = viewModel.document.value

            coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = null))
            assertEquals("안녕하세요", thirdParagraphText())

            // 텍스트 무관 재설정 — documentVersion 만 전진(R16), 커서·텍스트는 불변.
            viewModel.setDocument(
                viewModel.document.value,
                viewModel.cursor.value,
                Selection.collapsed(viewModel.cursor.value),
            )

            // ① 순수 삽입 — 기대 불일치와 무관하게 D7 규칙 ⑤ 로 항상 착지한다.
            coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요ㄱ", composition = null))
            assertEquals("안녕하세요ㄱ", thirdParagraphText())

            // ② 1회차 제거 — ①의 dispatch 가 재기준선을 최신화했으므로 접미 일치 제거는 착지한다.
            coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = null))
            assertEquals("안녕하세요", thirdParagraphText())

            // ② 2회차 제거 — coordinator 를 다시 우회해 모델을 되돌린 뒤(밖에서 바뀐 모델) 도착하는
            //   제거는 D7 아래에서도 여전히 거부된다(순수 삽입만 면제 대상).
            viewModel.setDocument(pristineDocument, cursor, Selection.collapsed(cursor))
            val dispatchedBefore = dispatched.size
            coordinator.onImeValueChange(TextFieldValue(text = "안녕하", composition = null))

            assertEquals(
                "밖에서 바뀐 모델 위의 제거는 D7 아래에서도 여전히 거부돼야 한다",
                "",
                thirdParagraphText()
            )
            assertEquals(dispatchedBefore, dispatched.size)
            assertEquals("", coordinator.bufferValue.text)
        }

    // ========================================
    // RS-8 — Handle 경로 뒤 재기준선(최대 오탐 방지)
    // ========================================

    /**
     * Handle 경로(finalize → dispatch DeleteBackward → reset)가 `resetBuffer` 의 재기준선을
     * 남기므로, 그 뒤 이어지는 정상적인 조합·제거 연쇄가 거짓 거부(false rejection)를 겪지 않는다.
     */
    @Test
    fun `RS-8 — Handle Backspace 뒤 재기준선 위에서 후속 조합·제거가 거부되지 않는다`() = runTest {
        buildCoordinator(listOf(""))
        coordinator.onImeValueChange(TextFieldValue(text = "안녕", composition = null))
        assertEquals("안녕", thirdParagraphText())

        // Handle 분기 — finalize(no-op) → dispatch(coordinator 우회) → resetBuffer.
        coordinator.finalizeComposingIfActive()
        viewModel.dispatch(EditorCommand.DeleteBackward)
        coordinator.resetBuffer()
        assertEquals("안", thirdParagraphText())
        assertEquals("", coordinator.bufferValue.text)

        // 후속 조합 — 재기준선 위에서 정상 착지한다.
        coordinator.onImeValueChange(TextFieldValue(text = "가", composition = TextRange(0, 1)))
        assertEquals("안가", thirdParagraphText())

        // 후속 제거 — composing field 자체에서 방금 조합한 "가" 를 지운다(buffer 는 model 과
        //   별개로 필드 자체의 내용만 담으므로 "" 로 돌아간다). 재기준선이 최신화돼 있지 않으면
        //   밖에서 바뀐 모델 위의 편집으로 오인돼 거짓 거부될 수 있다.
        val dispatchedBefore = dispatched.size
        coordinator.onImeValueChange(TextFieldValue(text = "", composition = null))

        assertEquals("후속 제거는 거부되지 않고 착지해야 한다", "안", thirdParagraphText())
        assertTrue(
            "후속 제거는 dispatch 를 유발해야 한다(거부되지 않음)",
            dispatched.size > dispatchedBefore
        )
    }

    // ========================================
    // RS-10 — P16 group 처분(재동기의 set→null 이 이미 닫힌 group 을 다시 닫지 않는다)
    // ========================================

    /**
     * 조합 중 AppBar Undo(coordinator 우회)가 group 을 자동 commit 한 뒤, 뒤이어 도착하는 제거
     * 동반 값이 밖에서 바뀐 모델 위의 편집으로 거부돼 `resyncBufferToModel` 의 set→null 전이가
     * 일어난다 — 그 전이는 이미 닫힌 group 을 다시 닫는 것이 아니라 no-op 이어야 한다(commit
     * 증가 0). 재시작 뒤 새 조합의 첫 값은 null→set 전이로 새 group 을 정상적으로 연다(begin +1).
     */
    @Test
    fun `RS-10 — 재동기의 set에서 null 전이가 이미 닫힌 group 을 다시 닫지 않는다`() = runTest {
        buildCoordinator(listOf(""))

        coordinator.onImeValueChange(TextFieldValue(text = "가", composition = TextRange(0, 1)))
        coordinator.onImeValueChange(TextFieldValue(text = "가나", composition = TextRange(1, 2)))
        coordinator.onImeValueChange(TextFieldValue(text = "가나다", composition = TextRange(2, 3)))
        assertTrue("조합 중에는 group 이 열려 있어야 한다", countingEngine.isUndoGroupActive)

        viewModel.undo() // AppBar Undo(coordinator 우회) — 엔진이 열린 group 을 자동 commit 한다.
        assertTrue(
            "AppBar Undo 가 열린 group 을 자동 commit 해야 한다",
            !countingEngine.isUndoGroupActive
        )
        val commitCountAfterUndo = countingEngine.commitCount
        val beginCountAfterUndo = countingEngine.beginCount

        // 제거 동반 값 — 밖에서 바뀐 모델 위의 편집으로 거부되어 resyncBufferToModel 이
        //   set→null 전이(composition (2,3) 비널 → 빈 값 대입 composition null)를 만든다.
        coordinator.onImeValueChange(TextFieldValue(text = "가나달", composition = TextRange(2, 3)))

        assertEquals(
            "재동기의 set→null 전이는 이미 닫힌 group 을 다시 닫지 않아야 한다(commit 증가 0)",
            commitCountAfterUndo,
            countingEngine.commitCount
        )

        // 재시작 뒤 새 조합 첫 값 — null→set 전이로 새 group 을 연다.
        coordinator.onImeValueChange(TextFieldValue(text = "라", composition = TextRange(0, 1)))

        assertEquals(
            "새 조합의 첫 값은 null→set 전이로 새 group 을 begin 해야 한다(+1)",
            beginCountAfterUndo + 1,
            countingEngine.beginCount
        )
    }

    // ========================================
    // RS-9 — 재동기 직후 배치 잔존물(P29 봉인)
    // ========================================

    /**
     * RS-2(중간 삽입 거부) 직후, 거부 전 이미 모델과 정합돼 있던 텍스트("안녕하세요")가 배치
     * 잔존물로 한 번 더 도착한다. `resyncBufferToModel` 이 자기가 비운 텍스트를 무장하지 않으면
     * 이 재도착분이 빈 버퍼 기준 순수 삽입으로 재dispatch 되어 모델에 중복 삽입된다(원 증상과
     * 같은 클래스의 stale 삽입) — 무장돼 있으면 [isExpectedEcho] 가 그대로 흡수한다.
     */
    @Test
    fun `RS-9 — 재동기 직후 배치 잔존물이 무장으로 억제되어 중복 삽입이 발생하지 않는다`() = runTest {
        buildCoordinator(listOf(""))

        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = null))
        coordinator.onImeValueChange(TextFieldValue(text = "안녕ㄱ하세요", composition = null)) // RS-2 형 거부

        val dispatchedBefore = dispatched.size
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = null)) // 배치 잔존물 재도착

        assertEquals(
            "재동기가 무장한 텍스트의 재도착은 모델을 바꾸지 않아야 한다(중복 삽입 없음)",
            "안녕하세요",
            thirdParagraphText()
        )
        assertEquals(
            "재동기 직후 배치 잔존물은 dispatch 를 유발하지 않아야 한다",
            dispatchedBefore,
            dispatched.size
        )
        assertEquals("억제된 값은 buffer 대입을 일으키지 않아야 한다", "", coordinator.bufferValue.text)
    }

    // ========================================
    // RS-11 — 페이지 전체 대체 뒤 조합 연속성(ADR-0092 전면 치환, editor Spec §25.3)
    // ========================================

    /**
     * 3문단 페이지를 [EditorCommand.SelectPageText] 로 전체 선택하면 커서가 선택 종료점인
     * 마지막 문단에 놓인다. 조합을 시작하면 대체 dispatch 가 접합 문단(문서 순서 첫 문단)에
     * 착지해, dispatch 전후로 커서의 문단 ID 가 반드시 달라진다 — 문단 ID 비교로 재동기하던
     * 기존 술어는 이 형을 매 조합마다 오탐(false positive)해 buffer 를 비우고 조합을 끊었다
     * (①②③④⑤ 축 전건 RED). 접미 정합 술어(ADR-0092)는 buffer 가 실제로 모델 tail 과 어긋나지
     * 않는 한 재동기하지 않으므로 조합이 안전하게 이어진다.
     *
     * JVM 은 실 IME 의 방어적 `finish` 반응을 재현하지 못한다 — 본 테스트는 "재동기 미발화 →
     * 빈 값 대입 없음 → IME 재시작 없음" 의 필요조건만 증명하며, 조합 연속성 자체의 1차 근거는
     * 실기기 검증 항목(페이지 전체 대체 뒤 첫 조합)이다.
     */
    @Test
    fun `RS-11 — 페이지 전체 대체 뒤 첫 조합이 접합 문단으로 넘어가도 재동기 없이 이어진다`() = runTest {
        buildCoordinator(listOf("alpha", "beta", "gamma"))
        viewModel.dispatch(EditorCommand.SelectPageText)
        coordinator.finalizeComposingIfActive()
        coordinator.resetBuffer()

        // ① 조합 유지 — 재동기가 buffer 를 비우면 composition 이 사라진다.
        coordinator.onImeValueChange(
            TextFieldValue(text = "ㄱ", selection = TextRange(1), composition = TextRange(0, 1))
        )
        assertEquals("첫 조합 뒤 buffer 가 재동기로 비워지지 않아야 한다", "ㄱ", coordinator.bufferValue.text)
        assertTrue(
            "첫 조합 뒤 composition 이 재동기로 끊기지 않아야 한다",
            coordinator.bufferValue.composition != null
        )

        // ② 모델 1음절 — 재동기가 끼어들면 무장된 "ㄱ" 위에 순수 삽입되어 "ㄱ가" 로 어긋난다.
        coordinator.onImeValueChange(
            TextFieldValue(text = "가", selection = TextRange(1), composition = TextRange(0, 1))
        )
        assertEquals(
            "자모→음절 확정 뒤 페이지가 한 음절 문단으로 접혀야 한다",
            listOf("가"),
            paragraphTexts()
        )

        // ③ group 입도 — 재동기의 set→null 전이가 조기 commit 을 일으키지 않는다.
        assertEquals("조합 종료 전에는 commit 이 없어야 한다", 0, countingEngine.commitCount)
        coordinator.finalizeComposingIfActive()
        assertEquals("finalize 뒤 group 이 정확히 1회 begin 돼야 한다", 1, countingEngine.beginCount)
        assertEquals("finalize 뒤 group 이 정확히 1회 commit 돼야 한다", 1, countingEngine.commitCount)

        // ④ 단일 undo — 대체 + 조합이 한 entry 로 묶여 Undo 1회로 원 페이지가 복원된다.
        viewModel.undo()
        assertEquals(
            "Undo 1회로 원 페이지 3문단이 복원돼야 한다",
            listOf("alpha", "beta", "gamma"),
            paragraphTexts()
        )

        // ⑤ dispatch 열 — 재동기가 buffer 를 비우면 값 2 가 빈 버퍼 기준 순수 삽입으로 오판된다.
        assertEquals(
            "대체 dispatch 열은 자모 삽입 → 치환(DeleteBackward+InsertText) 이어야 한다",
            listOf(
                EditorCommand.InsertText("ㄱ"),
                EditorCommand.DeleteBackward,
                EditorCommand.InsertText("가"),
            ),
            dispatched
        )
    }

    // ========================================
    // RS-12 — 같은 문단 stale(NoOp 강등) 재동기 봉인(ADR-0092 안전 측 확장, editor Spec §25.3)
    // ========================================

    /**
     * 커서가 가리키는 문단이 out-of-band(coordinator 우회 [EditorViewModel.setDocument])로
     * 사라진 뒤 도착하는 순수 삽입은 제거 동반 한정 거부 규칙(ADR-0085, editor Spec §25.3)으로 무조건 dispatch 되지만, 엔진은
     * `cursor-paragraph-unresolvable` 로 NoOp 강등한다 — 모델은 바뀌지 않는데 buffer 는
     * "old+ins" 로 앞서 나간다. dispatch 전후로 coordinator 커서의 문단 ID 자체는 바뀌지
     * 않으므로(NoOp 이 커서를 그대로 보존), 문단 ID 비교로 재동기하던 기존 술어는 "같은
     * 문단" 이라는 이유만으로 이 stale 을 놓쳤다. 접미 정합 술어(ADR-0092)는 dispatch 뒤 커서
     * 문단을 다시 해상하지 못해([CursorPrecedingText.textBefore] 가 `null`) fail-closed 로
     * 재동기한다 — 문단 정보를 아예 보지 않는 것이 아니라, 해상 실패라는 별개 신호로도 안전
     * 측에 선다(전면 치환의 안전 측 확장). tail 불일치(커서 해상은 가능하나 모델이 실제로
     * 바뀌지 않은) 갈래는 이 coordinator 층 하니스가 아니라 순수 판정층
     * ([ImeBufferGuardsTest])이 소유한다.
     */
    @Test
    fun `RS-12 — 커서 문단이 out-of-band 로 사라진 NoOp 강등 뒤 buffer 가 재동기로 비워진다`() = runTest {
        val staleCursor = buildCoordinator(listOf("alpha", "beta"))
        val replacement = EditorEngineFixtures.singlePagePhraseDocument(listOf("only"))
        viewModel.setDocument(replacement.document, staleCursor, Selection.collapsed(staleCursor))

        val dispatchedBefore = dispatched.size
        coordinator.onImeValueChange(TextFieldValue(text = "b", composition = null))

        assertEquals(
            "건전한 순수 삽입은 dispatch 를 유발해야 한다(제거 동반 한정 거부 규칙(ADR-0085, editor Spec §25.3))",
            1,
            dispatched.size - dispatchedBefore
        )
        assertEquals(
            "NoOp 강등(커서 문단 미해상)은 모델 문단 수를 바꾸지 않아야 한다",
            listOf("only"),
            paragraphTexts()
        )
        assertEquals(
            "NoOp 강등 뒤 buffer 는 재동기로 비워져야 한다 — 문단 ID 비교 술어는 dispatch 전후로 " +
                "문단 ID 가 바뀌지 않는다는 이유만으로 이 stale 을 놓쳤다",
            "",
            coordinator.bufferValue.text
        )
    }

    // ========================================
    // RS-13 — collapse 착지 위의 순수 삽입 자기 치유(editor Spec §24.5)
    // ========================================

    /**
     * chrome 트리거 [EditorViewModel.collapseSelectionIfActive] 는 coordinator 를 거치지
     * 않고 [EditorViewModel.dispatch] 를 직접 부른다 — 이 테스트도 그 경로를 그대로
     * 재현한다(coordinator 우회, [RS-1]/[RS-10]/[RS-12] 와 동형). `ExtendSelection` 으로
     * 비-collapsed 선택을 세운 뒤 [ImeInputCoordinator.resetBuffer] 로 buffer 를 비우고
     * (I-EE7 — 실제 소비자는 selection 성립 시 이미 buffer 를 비운다) collapse 하면, 착지는
     * 선택의 Document 순서 시작점이다(editor Spec §24.5). 그 위에 도착하는 첫 IME 값은 diff 상 순수
     * 삽입이라 [expectedModel] 이 옛 커서를 가리키고 있어도 무조건 dispatch 되고([judgeImeValue]
     * 의 제거 동반 갈래만 대조), 그 삽입은 collapse 가 옮긴 새 착지에서 이뤄져야 한다.
     */
    @Test
    fun `RS-13 — collapse 뒤 첫 IME 값이 새 착지에서 순수 삽입으로 dispatch 된다`() = runTest {
        buildCoordinator(listOf("alpha", "beta"))
        val firstParagraphId = (viewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs.first().id

        repeat(3) {
            viewModel.dispatch(
                EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
            )
        }
        assertTrue(
            "ExtendSelection 3 회 후 selection 이 비-collapsed 여야 한다",
            !viewModel.selection.value.isCollapsed
        )

        coordinator.resetBuffer()
        viewModel.collapseSelectionIfActive() // coordinator 우회 — dispatch 는 VM 자체 메서드다.

        assertEquals(
            "collapse 는 cursor 를 선택의 Document 순서 시작점(문단 시작)에 둬야 한다",
            Cursor(firstParagraphId, 0),
            viewModel.cursor.value
        )

        val dispatchedBefore = dispatched.size
        coordinator.onImeValueChange(TextFieldValue(text = "X", composition = null))

        assertEquals(
            "collapse 뒤 빈 buffer 위의 첫 값은 순수 삽입이라 거부 없이 dispatch 돼야 한다",
            listOf(EditorCommand.InsertText("X")),
            dispatched.subList(dispatchedBefore, dispatched.size)
        )
        assertEquals(
            "삽입은 collapse 가 옮긴 새 착지(문단 시작)에서 이뤄져야 한다",
            listOf("Xalpha", "beta"),
            paragraphTexts()
        )
        assertEquals(
            "순수 삽입은 거부되지 않으므로 buffer 가 입력값 그대로 유지돼야 한다(재동기 미발생)",
            "X",
            coordinator.bufferValue.text
        )
    }

    // ========================================
    // 헬퍼
    // ========================================

    private fun paragraphTexts(): List<String> =
        (viewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs
            .map { paragraph -> paragraph.runs.joinToString("") { it.text } }

    private fun thirdParagraphText(): String = paragraphTexts().last()

}
