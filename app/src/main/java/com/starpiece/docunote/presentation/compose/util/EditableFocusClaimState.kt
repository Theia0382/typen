/**
 * 편집형 양보(claim) 카운터의 산식 · 상태 · hoist — 생산자 관용구 [editableFocusClaim] 과 같은
 * 패키지에 둔다. 카운터를 쓰는 편집 화면(편집 진입 호스트의 진입 홀더 `EditorFocusEntry` 가 보유하고
 * EditorScreen 과 호스트의 진입 리다이렉트가 읽는다)과 필드가 있는 툴바 탭(LayoutTab 의 지역 집계)이
 * 모두 이 파일의 심볼만 참조하며, 신호 생산(modifier)과 집계(이 파일)가 한 패키지 안에서
 * 짝을 이룬다.
 */
package com.starpiece.docunote.presentation.compose.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * 편집형 양보(claim) 카운터 증감 — 순서 무관 net 보존.
 *
 * 같은 focus 트랜잭션 안에서 필드 A 의 해제와 필드 B 의 획득이 순서 미보장으로 발화해도
 * (예: A→false, B→true 또는 그 역순) 최종 settled 값이 보존된다 — composition 은 과도 상태를
 * 읽지 않고 두 갱신이 모두 적용된 이후의 값만 관측하기 때문이다. 하한 0 은 이중 release 방어
 * (belt — 정상 경로는 호출부의 `claiming` 플래그 대조로 이미 방지된다).
 *
 * @param current 갱신 전 claim 카운터.
 * @param focused 이 전이가 획득(true)인지 해제(false)인지.
 * @return 갱신된 claim 카운터 (0 이상).
 */
internal fun applyEditableFocusClaimDelta(current: Int, focused: Boolean): Int =
    (current + if (focused) 1 else -1).coerceAtLeast(0)

/**
 * 편집형 양보(claim) 카운터 보유.
 *
 * 화면 단위 SSoT 인스턴스는 편집 진입 호스트가 만드는 진입 홀더(`EditorFocusEntry`)가 보유하며,
 * EditorScreen 이 IME 기본 focus 재획득 판단에, 호스트의 진입 리다이렉트가 빈 focus 진입 판정에
 * 같은 인스턴스를 쓴다. 툴바 탭이 자기 하위 필드의 양보 상태를 함께 집계할 때는 같은 클래스의
 * **별도 인스턴스**를 두고 신호를 tee 한다(editor Spec §18.2) — 그 집계는 상향 신호를 대체하지
 * 않는다.
 *
 * write 는 [onClaimChanged] 단 1경로다. Boolean 이 아니라 카운터인 이유는
 * [applyEditableFocusClaimDelta] 의 문서를 참조 — 필드 간 focus 이동이 순서 미보장으로
 * 발화해도 settled 값이 보존되기 위함이다.
 */
@Stable
internal class EditableFocusClaimState {
    var claims: Int by mutableIntStateOf(0)
        private set

    fun onClaimChanged(focused: Boolean) {
        claims = applyEditableFocusClaimDelta(claims, focused)
    }
}

/** [EditableFocusClaimState] 를 composition 에 hoist 한다. */
@Composable
internal fun rememberEditableFocusClaimState(): EditableFocusClaimState =
    remember { EditableFocusClaimState() }
