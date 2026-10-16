package com.starpiece.docunote.presentation.compose.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp

/**
 * 라벨 위 여백 — 떠오른 라벨이 외곽선 윗변에 걸쳐 절반만큼 칸 위로 올라가는 자리(본문 소형 줄
 * 높이 16sp 의 절반)다. 글꼴 배율을 따르며, 측정 단계에서 sp 를 화면 px 로 바로 반올림해 칸
 * 위에 둔다. dp 변환은 콘텐츠 캔버스 노드 바인딩 관문에서만 쓰고, 이 값은 그 관문을 거치지 않는
 * 노드 치수라 이 코드는 dp 값을 만들어 넘기지 않는다 — sp 를 px 로 바꾸는 안쪽의 dp 단계는 측정
 * 스코프의 밀도 변환이 내부에서 끝낸다. Material 3 외곽선 필드가 같은 여백을 dp 패딩으로 주는
 * 것과 모든 밀도·글꼴 배율에서 같은 정수 px 에 이른다.
 */
private val OutlinedStateTextFieldLabelTopPadding = 8.sp

/**
 * 상태 기반 한 줄 외곽선 텍스트 필드 — [TextFieldState] 를 받는 Material 3 외곽선 필드 결선을 공개
 * API 로 재현한다.
 *
 * **왜 상태 기반인가** — 값 문자열을 받는 텍스트 필드는 IME 편집 명령을 별도 버퍼에 적용해 값을
 * 만들고, 그 버퍼는 다음 재구성 때에야 새 값으로 재설정된다. 하드웨어 Ctrl+V · 텍스트 메뉴 붙여넣기
 * · 잘라내기 · 필드 되돌리기는 그 버퍼를 거치지 않고 값만 바꾸므로, 다음 재구성 전에 IME 편집
 * 명령이 오면 버퍼에 남은 이전 텍스트가 다시 올라와 편집이 사라진다. 상태 기반 필드는 붙여넣기 ·
 * IME · 하드웨어 키 · 되돌리기가 모두 한 상태를 편집하고 IME 연결이 그 상태를 직접 읽고 쓰므로 그
 * 경로가 구조적으로 없다. 앱의 편집 가능한 한 줄 텍스트 입력 칸(LAYOUT 탭 mm 필드 · 이름 바꾸기
 * 칸 · 색상 코드 칸 · HOME 탭 줄 간격 칸)은 이 결선을 쓴다 — 편집이 없는 드롭다운 앵커와, 칸이 아니라 문서 편집의 IME
 * 통로인 보이지 않는 필드는 대상이 아니다.
 *
 * **외형** — Material 3 1.3 에는 [TextFieldState] 를 받는 외곽선 필드가 없어 결선을 재현한다:
 * 공유 [MutableInteractionSource] 하나를 [BasicTextField] · [OutlinedTextFieldDefaults.DecorationBox]
 * · focus 색 판정이 함께 쓰고, 글꼴은 [LocalTextStyle] 에 텍스트 색(오류 · focus · 기본 순, 이 칸은
 * 늘 활성이라 비활성 색 분기가 없다)을 병합하며, 커서 색은 오류 여부로 고르고, 선택 색을 제공한다.
 * 라벨이 있으면 라벨 위 여백은 [OutlinedStateTextFieldLabelTopPadding] 으로 Material 3 외곽선 필드와 같은 자리를
 * 비운다. 의미 속성은 칸 하나로 병합해(라벨 글자로 칸을 찾을 수 있다) 오류 상태면 [errorMessage]
 * 를 오류 의미 속성 · 보조 문구로 함께 단다.
 *
 * 칸마다 다른 것(입력 변환 · 확정 시점 · 재동기 · 오류 판정 · 접두 · 폭 · 테스트 태그 · 키보드 ·
 * 완료 처리)은 호출부가 정한다.
 *
 * @param state 칸의 텍스트 상태.
 * @param label 떠오르는 라벨 문구. `null` 이면 라벨이 없다(칸 위에 제목을 따로 둔 칸).
 * @param modifier 칸 노드에 적용할 [Modifier] — 폭 · 테스트 태그 등.
 * @param inputTransformation 사용자 조작에 적용할 변환 — 텍스트가 바뀐 편집(입력 · 붙여넣기 · IME)뿐
 *   아니라 텍스트는 그대로이고 선택만 바뀐 조작(tap 커서 배치 · 화살표 키 · 전체 선택 · focus 상실의
 *   선택 접기)과 결과 텍스트가 같은 편집에도 불린다. 텍스트가 바뀌었을 때만 판정하려면 변환이 편집 전
 *   텍스트와 스스로 비교해야 한다. 프로그램 쓰기(`setTextAndPlaceCursorAtEnd` 등)는 거치지 않는다.
 * @param keyboardOptions 소프트 키보드 종류 · IME 동작.
 * @param onKeyboardAction IME 동작(완료 등)과 한 줄 칸의 하드웨어 Enter 에서 부를 처리. `null` 이면
 *   IME 동작의 기본 처리를 따른다.
 * @param isError 오류 표시 여부 — 오류 색 · 오류 의미 속성 · 보조 문구를 켠다.
 * @param errorMessage 오류일 때의 보조 문구 · 오류 의미 속성 문구. `null` 이면 보조 문구를 두지 않는다.
 * @param prefix 값 앞에 붙는 접두 문구(예: `#`). `null` 이면 접두가 없다.
 * @param trailingIcon 칸 끝 자리에 둘 컴포저블(예: 프리셋 메뉴를 여는 버튼). `null` 이면 끝 자리가 없다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OutlinedStateTextField(
    state: TextFieldState,
    label: String?,
    modifier: Modifier = Modifier,
    inputTransformation: InputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    isError: Boolean = false,
    errorMessage: String? = null,
    prefix: String? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val colors = OutlinedTextFieldDefaults.colors()
    val focused by interactionSource.collectIsFocusedAsState()
    val baseTextStyle = LocalTextStyle.current
    val textColor = baseTextStyle.color.takeOrElse {
        when {
            isError -> colors.errorTextColor
            focused -> colors.focusedTextColor
            else -> colors.unfocusedTextColor
        }
    }
    val mergedTextStyle = baseTextStyle.merge(TextStyle(color = textColor))
    val shownErrorMessage = if (isError) errorMessage else null

    CompositionLocalProvider(LocalTextSelectionColors provides colors.textSelectionColors) {
        BasicTextField(
            state = state,
            modifier = modifier
                .semantics(mergeDescendants = true) {}
                .layout { measurable, constraints ->
                    // 라벨이 없으면 떠오를 라벨도 없어 위 여백을 두지 않는다(Material 3 외곽선 필드와 같다)
                    val top = if (label != null) OutlinedStateTextFieldLabelTopPadding.roundToPx() else 0
                    val placeable = measurable.measure(constraints.offset(vertical = -top))
                    layout(
                        constraints.constrainWidth(placeable.width),
                        constraints.constrainHeight(placeable.height + top),
                    ) {
                        placeable.place(0, top)
                    }
                }
                .then(if (shownErrorMessage != null) Modifier.semantics { error(shownErrorMessage) } else Modifier)
                .defaultMinSize(
                    minWidth = OutlinedTextFieldDefaults.MinWidth,
                    minHeight = OutlinedTextFieldDefaults.MinHeight,
                ),
            inputTransformation = inputTransformation,
            textStyle = mergedTextStyle,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            lineLimits = TextFieldLineLimits.SingleLine,
            interactionSource = interactionSource,
            cursorBrush = SolidColor(if (isError) colors.errorCursorColor else colors.cursorColor),
            decorator = TextFieldDecorator { innerTextField ->
                OutlinedTextFieldDefaults.DecorationBox(
                    value = state.text.toString(),
                    innerTextField = innerTextField,
                    enabled = true,
                    singleLine = true,
                    visualTransformation = VisualTransformation.None,
                    interactionSource = interactionSource,
                    isError = isError,
                    label = label?.let { { Text(it) } },
                    prefix = prefix?.let { { Text(it) } },
                    trailingIcon = trailingIcon,
                    supportingText = shownErrorMessage?.let { { Text(it) } },
                    colors = colors,
                )
            },
        )
    }
}
