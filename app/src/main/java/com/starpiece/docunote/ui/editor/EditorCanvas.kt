package com.starpiece.docunote.ui.editor

import android.util.Log
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.runtime.collectAsState
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.presentation.viewmodel.TextInputViewModel
import com.starpiece.docunote.ui.editor.layers.TextLayer
import com.starpiece.docunote.ui.editor.layers.SelectionLayer
import com.starpiece.docunote.ui.editor.layers.ComposingTextLayer
import com.starpiece.docunote.ui.editor.layers.CursorLayer
import com.starpiece.docunote.ui.editor.layers.InkLayer
import com.starpiece.docunote.ui.editor.layers.TextGestureLayer
import com.starpiece.docunote.domain.editor.model.EditorState
import com.starpiece.docunote.domain.editor.model.CursorPosition

/**
 * EditorCanvas: 모든 레이어를 통합하는 최상위 Composable (DOCUNOTE-86 Stage 2)
 *
 * 책임:
 * - BasicTextField 키보드 입력 처리
 * - IME Composing Text 처리 (Stage 9-13, KISS 알고리즘 적용)
 * - 5개 레이어 통합 (TextLayer, SelectionLayer, ComposingTextLayer, InkLayer, CursorLayer)
 * - HandwritingViewModel 통합 (Stage 2)
 * - Context Menu Long Press Gesture Detection (Stage 7)
 * - Z-Order 제어
 * - State 구독 및 자동 recomposition
 *
 * Phase 4: Pure Compose 애플리케이션
 * - AndroidView wrapper 0개
 * - 단일 State 시스템
 * - Compose 네이티브 포커스 시스템
 *
 * Stage 2 완료:
 * - ✅ HandwritingViewModel 파라미터 추가
 * - ✅ InkLayer에 HandwritingViewModel 전달
 * - ✅ 손글씨 스트로크 Document 저장
 *
 * Stage 7 완료:
 * - ✅ Long Press Gesture Detection
 * - ✅ EditorViewModel.showContextMenu() 호출 연결
 * - ✅ LocalView.current를 anchorView로 전달
 *
 * Stage 9 완료 (구 구현, Stage 13에서 KISS로 교체):
 * - ✅ BasicTextField composition 감지
 * - ✅ TextInputViewModel.setComposingText() 연결
 * - ✅ 한글 조합 중 상태 업데이트
 * - ✅ 조합 완료 시 insertText() 호출
 *
 * Stage 10 완료:
 * - ✅ ComposingTextLayer 추가
 * - ✅ 한글 조합 중 화면 표시
 * - ✅ 커서 위치 기반 렌더링
 * - ✅ 밑줄 스타일 적용
 *
 * Stage 13 완료 (KISS 알고리즘 적용):
 * - ✅ previousComposition state 제거
 * - ✅ 복잡한 3-case 로직 → 단순 2-branch 로직 교체
 * - ✅ composition.start 기준 confirmed text 추출
 * - ✅ TextField 즉시 초기화 (composing만 유지)
 * - ✅ Samsung/Gboard 양쪽 호환
 *
 * Stage 13 Hotfix 3 (IME 상태 보존 방식):
 * - ✅ TextField를 IME 전용 버퍼로 사용 (절대 비우지 않음)
 * - ✅ lastCommittedLength로 새 텍스트만 추출
 * - ✅ Composition 완료 시에만 Document 반영
 * - ✅ Composing text는 overlay로만 표시
 * - ✅ 커서 이동 시 버퍼 자동 리셋
 * - ✅ 버퍼 오버플로우 방지 (1000자 제한)
 *
 * Stage 16 완료 (Text Gesture Layer 기본 구조):
 * - ✅ BasicTextField를 off-screen으로 이동 (zIndex=-1f, IME 전용)
 * - ✅ TextGestureLayer 추가 (zIndex=4f, 모든 터치 제스처 처리)
 * - ✅ FocusRequester로 BasicTextField focus 제어
 * - ✅ Z-order 재구성 (TextGestureLayer 최상위)
 *
 * Stage 35 완료 (DOCUNOTE-88 Phase 5 - InputMode State Hoisting):
 * - ✅ inputMode 파라미터 추가 (Backward Compatible)
 * - ✅ 기본값: editorViewModel.viewState에서 가져옴
 * - ✅ 내부 로직에서 파라미터 우선 사용
 *
 * Stage 37 완료 (DOCUNOTE-88 Phase 5 Iteration 6):
 * - ✅ inputMode 기본값 제거 (Required parameter)
 * - ✅ EditorScreen만 inputMode를 제공하도록 강제
 *
 * @param textInputViewModel 텍스트 입력 ViewModel
 * @param editorViewModel 에디터 ViewModel (Document, LayoutEngine 제공)
 * @param renderingViewModel 렌더링 ViewModel (RenderingPipeline, EditorViewState 제공)
 * @param handwritingViewModel 손글씨 ViewModel (스트로크 저장 관리)
 * @param inputMode 현재 입력 모드 (EditorScreen에서 전달, Required)
 * @param modifier Compose Modifier
 */
@Composable
fun EditorCanvas(
    textInputViewModel: TextInputViewModel,
    editorViewModel: com.starpiece.docunote.presentation.viewmodel.EditorViewModel,
    renderingViewModel: com.starpiece.docunote.presentation.viewmodel.RenderingViewModel,
    handwritingViewModel: com.starpiece.docunote.presentation.viewmodel.HandwritingViewModel,
    inputMode: com.starpiece.docunote.presentation.input.InputMode,
    modifier: Modifier = Modifier
) {
    // Task 5.1: State 수집 (StateFlow → Compose State)
    val document by editorViewModel.document.collectAsState()
    val editorViewState by editorViewModel.viewState.collectAsState()

    // Stage 10: TextInputViewState 수집 (ComposingTextLayer용)
    val textInputViewState by textInputViewModel.inputState.collectAsState()

    // Task 4.1: BasicTextField value state
    var textFieldValue by remember { mutableStateOf(TextFieldValue("")) }

    // Stage 13 Hotfix 3: IME 버퍼 관리용 state
    var lastCommittedLength by remember { mutableIntStateOf(0) }

    // Stage 16: FocusRequester for BasicTextField (off-screen, IME only)
    val focusRequester = remember { FocusRequester() }

    // Task 5.1: EditorState (domain) 생성 (TextLayer 호환성)
    // TextLayer는 EditorState(domain)를 기대하지만 현재 EditorViewState(presentation)만 있음
    // 임시 변환: CursorPosition 생성 (editorViewState.cursorPosition이 null일 수 있음)
    val editorState = remember(editorViewState.cursorPosition) {
        val cursorPos = editorViewState.cursorPosition
        if (cursorPos != null && cursorPos.paragraph != null) {
            EditorState(
                cursorPosition = CursorPosition(
                    section = cursorPos.section,
                    paragraph = cursorPos.paragraph,
                    offset = cursorPos.offset
                ),
                selection = null,  // TODO: EditorViewState.selectionState → EditorState.selection 변환
                currentFormat = editorViewState.currentFormat
            )
        } else {
            // 기본값: 첫 Section, 첫 Paragraph, offset 0
            val firstSection = document.sections.firstOrNull()
            val firstParagraph = firstSection?.paragraphs?.firstOrNull()
            if (firstSection != null && firstParagraph != null) {
                EditorState(
                    cursorPosition = CursorPosition(
                        section = firstSection,
                        paragraph = firstParagraph,
                        offset = 0
                    ),
                    selection = null,
                    currentFormat = editorViewState.currentFormat
                )
            } else {
                null
            }
        }
    }

    // Task 5.1: Recomposition 추적 (디버깅용)
    SideEffect {
        if (BuildConfig.DEBUG) {
            Log.d("EditorCanvas", "[Task 5.1] EditorCanvas recomposed")
            Log.d("EditorCanvas", "  - document sections: ${document.sections.size}")
            Log.d("EditorCanvas", "  - editorViewState.renderVersion: ${editorViewState.renderVersion}")
            Log.d("EditorCanvas", "  - editorViewState.cursorPosition: ${editorViewState.cursorPosition}")
            Log.d("EditorCanvas", "  - editorState: $editorState")
        }
    }

    // Stage 13 Hotfix 3: 커서 이동 시 TextField 버퍼 리셋
    LaunchedEffect(editorViewState.cursorPosition) {
        if (textFieldValue.text.isNotEmpty()) {
            if (BuildConfig.DEBUG) {
                Log.d("EditorCanvas", "[Hotfix 3] Cursor moved, resetting TextField buffer")
            }
            textFieldValue = TextFieldValue("")
            lastCommittedLength = 0
            textInputViewModel.setComposingText("")
        }
    }

    // Stage 17: LocalView for Context Menu anchor
    val currentView = LocalView.current

    // Stage 16: Box는 레이어 컨테이너로만 사용 (제스처 처리는 TextGestureLayer로 이동)
    Box(modifier = modifier.fillMaxSize()) {
        // Task 5.1: Z-Order 0 - TextLayer (텍스트 렌더링)
        if (editorState != null) {
            TextLayer(
                editorState = editorState,
                document = document,
                getParagraphBounds = { paragraph ->
                    editorViewModel.layoutEngine.getParagraphBounds(paragraph)
                },
                renderingViewModel = renderingViewModel,
                modifier = Modifier.zIndex(0f)
            )
        }

        // Task 5.1: Z-Order 1 - SelectionLayer (선택 영역)
        SelectionLayer(
            selectionState = editorViewState.selectionState,
            positionCalculator = editorViewModel.positionCalculator,
            modifier = Modifier.zIndex(1f)
        )

        // Stage 10: Z-Order 1.5 - ComposingTextLayer (한글 조합 중)
        ComposingTextLayer(
            composingText = textInputViewState.composingText,
            cursorPosition = editorViewState.cursorPosition,
            positionCalculator = editorViewModel.positionCalculator,
            modifier = Modifier.zIndex(1.5f)
        )

        // Stage 2, Stage 28: Z-Order 2 - InkLayer (손글씨, HandwritingViewModel 통합)
        // Stage 28: detectTapGestures 제거 - 손글씨 입력 복구 (Stage 25 롤백)
        // Stage 35: inputMode 파라미터 우선 사용
        InkLayer(
            inputMode = inputMode,
            handwritingViewModel = handwritingViewModel,
            modifier = Modifier.fillMaxSize().zIndex(2f)
        )

        // Task 5.1: Z-Order 3 - CursorLayer (커서)
        CursorLayer(
            cursorPosition = editorViewState.cursorPosition,
            positionCalculator = editorViewModel.positionCalculator,
            modifier = Modifier.zIndex(3f)
        )

        // Stage 16-17, Stage 25: Z-Order 4 - TextGestureLayer (터치 제스처, 조건부 렌더링)
        // Stage 25: TextInput 모드에서만 렌더링 (HandwritingInput 모드에서는 InkLayer가 Tap 처리)
        // Stage 35: inputMode 파라미터 우선 사용
        // Stage 38: inputMode를 TextGestureLayer에 명시적으로 전달
        if (inputMode == com.starpiece.docunote.presentation.input.InputMode.TextInput) {
            TextGestureLayer(
                editorViewModel = editorViewModel,
                inputMode = inputMode,
                focusRequester = focusRequester,
                anchorView = currentView,
                modifier = Modifier.zIndex(4f)
            )
        }

        // Stage 16: BasicTextField - Off-screen, IME only
        // - 화면 밖 위치 (offset(-1000.dp, -1000.dp))
        // - 최소 크기 (size(1.dp))
        // - 최하위 레이어 (zIndex = -1f)
        // - FocusRequester로 제어 (Stage 17에서 사용)
        BasicTextField(
            value = textFieldValue,
            onValueChange = { newValue ->
                // Stage 13 Hotfix 3: IME 상태 보존 방식 (TextField를 IME 전용 버퍼로 사용)
                if (BuildConfig.DEBUG) {
                    Log.d("EditorCanvas", "[Hotfix 3] onValueChange: text='${newValue.text}', composition=${newValue.composition}")
                }

                // 1. TextField는 IME가 주도 - 그대로 받아들임
                textFieldValue = newValue

                val composition = newValue.composition

                if (composition == null) {
                    // 2. Composition 완료 (null) - 새 텍스트를 Document에 커밋
                    val newTextLength = newValue.text.length

                    if (newTextLength < lastCommittedLength) {
                        // 사용자가 Backspace로 TextField 내용 삭제
                        // Document는 건드리지 않고 버퍼만 리셋
                        if (BuildConfig.DEBUG) {
                            Log.d("EditorCanvas", "[Hotfix 3] TextField cleared by user (backspace)")
                        }
                        lastCommittedLength = newTextLength
                    } else if (newTextLength > lastCommittedLength) {
                        // 정상 커밋: 새 텍스트만 추출
                        val newText = newValue.text.substring(lastCommittedLength)
                        if (BuildConfig.DEBUG) {
                            Log.d("EditorCanvas", "[Hotfix 3] Committing new text: '$newText'")
                        }
                        textInputViewModel.insertText(newText)
                        lastCommittedLength = newTextLength
                    }

                    // Composing text 종료
                    textInputViewModel.setComposingText("")

                    // 버퍼 오버플로우 방지: 1000자 이상이면 리셋
                    if (newValue.text.length > 1000) {
                        if (BuildConfig.DEBUG) {
                            Log.d("EditorCanvas", "[Hotfix 3] Buffer overflow, resetting")
                        }
                        textFieldValue = TextFieldValue("")
                        lastCommittedLength = 0
                    }
                } else {
                    // 3. Composing 중 - overlay 렌더링만 (Document 업데이트 안 함)
                    val composingText = newValue.text.substring(
                        composition.start,
                        composition.end
                    )
                    if (BuildConfig.DEBUG) {
                        Log.d("EditorCanvas", "[Hotfix 3] Composing: '$composingText'")
                    }
                    textInputViewModel.setComposingText(composingText)
                }
            },
            modifier = Modifier
                .size(1.dp)  // 최소 크기
                .offset(x = (-1000).dp, y = (-1000).dp)  // 화면 밖
                .zIndex(-1f)  // 최하위 레이어
                .focusRequester(focusRequester),  // Stage 17에서 focus 제어
            textStyle = TextStyle.Default,
            keyboardOptions = KeyboardOptions(
                imeAction = ImeAction.Default
            ),
            keyboardActions = KeyboardActions(
                onDone = {
                    // Enter 키는 "\n" 문자로 insertText에 전달됨
                    // TextInputViewModel.insertText()가 "\n" 감지 시
                    // createNewParagraph() 자동 호출
                }
            )
        )
    }

    // Stage 16, Stage 25, Stage 35: Z-Order 검증 로그 (TextGestureLayer 조건부 렌더링)
    SideEffect {
        if (BuildConfig.DEBUG) {
            Log.d("EditorCanvas", "[Stage 35] Z-Order verification (Conditional layer rendering, inputMode parameter):")
            Log.d("EditorCanvas", "  - BasicTextField: zIndex=-1f (off-screen, IME only)")
            Log.d("EditorCanvas", "  - TextLayer: zIndex=0f (텍스트 렌더링)")
            Log.d("EditorCanvas", "  - SelectionLayer: zIndex=1f (선택 영역 하이라이트)")
            Log.d("EditorCanvas", "  - ComposingTextLayer: zIndex=1.5f (한글 조합 중, composingText='${textInputViewState.composingText}')")
            Log.d("EditorCanvas", "  - InkLayer: zIndex=2f (손글씨, InputMode=$inputMode, tapGesture=${inputMode == com.starpiece.docunote.presentation.input.InputMode.HandwritingInput})")
            Log.d("EditorCanvas", "  - CursorLayer: zIndex=3f (커서)")
            Log.d("EditorCanvas", "  - TextGestureLayer: zIndex=4f (${if (inputMode == com.starpiece.docunote.presentation.input.InputMode.TextInput) "ACTIVE" else "DISABLED"}, 터치 제스처 처리)")
        }
    }
}

/**
 * 키보드 입력 처리 헬퍼 함수 (Task 4.2-4.3)
 *
 * 책임:
 * - 텍스트 추가 감지 → insertText() 호출
 * - Backspace 감지 → deleteText() 호출
 * - Enter 키는 "\n" 문자로 insertText()에 전달 (자동 처리)
 *
 * @param oldValue 이전 TextFieldValue
 * @param newValue 새 TextFieldValue
 * @param textInputViewModel 텍스트 입력 ViewModel
 */
private fun handleKeyboardInput(
    oldValue: TextFieldValue,
    newValue: TextFieldValue,
    textInputViewModel: TextInputViewModel
) {
    when {
        // Task 4.2: 텍스트 추가
        newValue.text.length > oldValue.text.length -> {
            val insertedText = newValue.text.substring(oldValue.text.length)
            if (BuildConfig.DEBUG) {
                Log.d("EditorCanvas", "Text changed: '${oldValue.text}' → '${newValue.text}'")
                Log.d("EditorCanvas", "insertText called: '$insertedText'")
            }
            textInputViewModel.insertText(insertedText)
        }
        // Task 4.3: Backspace (텍스트 삭제)
        newValue.text.length < oldValue.text.length -> {
            if (BuildConfig.DEBUG) {
                Log.d("EditorCanvas", "Backspace pressed, deleteBackward called")
            }
            textInputViewModel.deleteText()  // defaults to BACKWARD
        }
    }
}
