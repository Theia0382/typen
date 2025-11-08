package com.starpiece.docunote.ui.editor

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.zIndex
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.presentation.viewmodel.TextInputViewModel

/**
 * EditorCanvas: 모든 레이어를 통합하는 최상위 Composable (Phase 4 Stage 4-5)
 *
 * 책임:
 * - BasicTextField 키보드 입력 처리 (Stage 4)
 * - 4개 레이어 통합 (TextLayer, SelectionLayer, InkLayer, CursorLayer) - Stage 5 예정
 * - Z-Order 제어
 * - State 구독 및 자동 recomposition
 *
 * Phase 4: Pure Compose 애플리케이션
 * - AndroidView wrapper 0개
 * - 단일 State 시스템
 * - Compose 네이티브 포커스 시스템
 *
 * Phase 3.5 교훈 적용:
 * - ✅ BasicTextField + Canvas 패턴 (Compose 네이티브)
 * - ✅ 투명 BasicTextField (alpha = 0f)
 * - ✅ State Hoisting 패턴
 * - ✅ BuildConfig.DEBUG 조건부 로그
 * - ❌ InvisibleIMEEditText 사용 금지 (완전 제거 대상)
 * - ❌ setContent 타이밍 의존성 금지
 *
 * @param textInputViewModel 텍스트 입력 ViewModel
 * @param modifier Compose Modifier
 *
 * Stage 4 Tasks:
 * - Task 4.1: BasicTextField 기본 구현 (투명, 전체 화면, Z-Order 최상위)
 * - Task 4.2: 키보드 입력 처리 (onValueChange → TextInputViewModel 연결)
 * - Task 4.3: 특수 키 처리 (Backspace, Enter)
 *
 * Stage 5 Tasks (예정):
 * - Task 5.1: 4개 레이어 Box 통합
 * - Task 5.2: Z-Order 제어 및 검증
 * - Task 5.3: InteractiveHandwritingCanvas (InkLayer) 통합
 */
@Composable
fun EditorCanvas(
    textInputViewModel: TextInputViewModel,
    modifier: Modifier = Modifier
) {
    // Task 4.1: BasicTextField value state
    var textFieldValue by remember { mutableStateOf(TextFieldValue("")) }

    // Task 4.1: Recomposition 추적 (디버깅용)
    SideEffect {
        if (BuildConfig.DEBUG) {
            Log.d("EditorCanvas", "EditorCanvas composed")
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Task 4.1: BasicTextField 기본 구현
        // - 투명 처리 (alpha = 0f)
        // - 전체 화면 크기 (fillMaxSize())
        // - Z-Order 최상위 (zIndex = 4f)
        BasicTextField(
            value = textFieldValue,
            onValueChange = { newValue ->
                // Task 4.2: 키보드 입력 처리
                handleKeyboardInput(
                    oldValue = textFieldValue,
                    newValue = newValue,
                    textInputViewModel = textInputViewModel
                )
                textFieldValue = newValue
            },
            modifier = Modifier
                .fillMaxSize()
                .alpha(0f)  // 투명 (키보드 입력만 수신)
                .zIndex(4f),  // 최상위 레이어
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

    // Task 4.1: 포커스 상태 추적
    SideEffect {
        if (BuildConfig.DEBUG) {
            Log.d("EditorCanvas", "BasicTextField focus requester ready")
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
