package com.starpiece.docunote.presentation.compose.util

import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.editor.CursorPrecedingText

/**
 * 테스트 하니스가 [ImeInputCoordinator] 의 `observeModel` 에 결선하는 관측 공급자.
 *
 * 이 [EditorViewModel] 의 실 `StateFlow`(커서 · 문서 세대 · 문서)와 실 [CursorPrecedingText] 로
 * [ImeModelObservation] 을 조립하는 무인자 람다를 돌려준다. 람다는 호출될 때마다 그 시점의
 * 값을 읽는다 — coordinator 가 사용 시점에 동기로 관측한다는 계약 그대로다. 조립 형태는 편집
 * 화면(`EditorScreen`)이 프로덕션 coordinator 에 결선하는 관측 공급자와 같다. 프로덕션 쪽 결선
 * 문면은 `EditorImeFieldContractSourceGateTest` 가 지킨다.
 *
 * [precedingTextSuffix] 는 dispatch 를 기록 람다로 바꿔 모델이 실제로 바뀌지 않는 하니스에서,
 * 그 dispatch 가 만들었어야 할 커서 앞 텍스트를 실 모델 스냅샷 뒤에 덧붙인다. 기본값(빈
 * 문자열)이면 실 모델 스냅샷을 그대로 돌려준다.
 */
internal fun EditorViewModel.imeModelObserver(
    precedingTextSuffix: () -> String = { "" },
): () -> ImeModelObservation = {
    val ownerCursor = cursor.value
    ImeModelObservation(
        cursor = ownerCursor,
        documentVersion = documentVersion.value,
        textBeforeCursor = CursorPrecedingText.textBefore(
            document = document.value,
            cursor = ownerCursor,
            maxChars = IME_PRECEDING_TEXT_WINDOW,
        )?.plus(precedingTextSuffix()),
        windowChars = IME_PRECEDING_TEXT_WINDOW,
    )
}
