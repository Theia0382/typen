package com.starpiece.docunote.presentation.compose.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 외부 열기(ACTION_VIEW)로 가져와 등재된 항목 id 의 순서 있는 대기열 — 앱 수명 단일 객체. 소비자는 내비게이션 호스트 하나다.
 *
 * 캡처한 intent 는 하나도 버리지 않는다. 각 intent 의 가져오기는 앱 수명에서 끝까지 가고, 끝날 때마다 그 항목 id 를 넣는다.
 * 호스트는 머리부터 하나씩 Editor 로 열고([openEditorReplacingStack]), 연 그 id 하나만 꺼낸다([consumed]) — 대기열 전체를 비우지
 * 않으므로 처리하는 동안 들어온 id 가 사라지지 않는다. 여러 문서가 끝난 순서대로 열려 마지막에 끝난 문서가 화면에 남는다.
 *
 * 앱 수명이라 Activity 가 없을 때 끝난 가져오기의 id 도 남는다 — 다음에 호스트가 수집을 시작하면 그 문서가 열린다. 대기열은
 * 프로세스 메모리에 있어 프로세스가 끝나면 남은 id 도 사라진다.
 */
class ExternalOpenRequests {

    private val _pending = MutableStateFlow<List<String>>(emptyList())

    /** 열 차례를 기다리는 항목 id — 먼저 끝난 것이 앞이다. */
    val pending: StateFlow<List<String>> = _pending.asStateFlow()

    /** 등재가 끝난 항목 [itemId] 를 대기열 끝에 넣는다. 어느 스레드에서 불러도 된다. */
    fun offer(itemId: String) {
        _pending.update { it + itemId }
    }

    /** 연 항목 [itemId] 하나를 대기열에서 꺼낸다 — 없으면 아무것도 하지 않는다. */
    fun consumed(itemId: String) {
        _pending.update { queue ->
            val index = queue.indexOf(itemId)
            if (index < 0) queue else queue.toMutableList().apply { removeAt(index) }
        }
    }
}
