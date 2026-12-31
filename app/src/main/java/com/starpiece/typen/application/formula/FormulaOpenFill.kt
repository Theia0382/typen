package com.starpiece.typen.application.formula

import com.starpiece.typen.core.document.FormulaLayoutFill
import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.formula.FormulaFontIdentity
import com.starpiece.typen.core.document.formula.FormulaRequest
import com.starpiece.typen.core.document.formula.FormulaTypesetter
import com.starpiece.typen.core.document.model.Document
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * 편집 화면 열기 · 복구 읽기의 수식 결과 채움 — 작업 스레드에서만 부른다.
 *
 * 조판 결과는 문서에 저장되는 그림의 정본이라, 결과가 없거나 무효인 수식만 편집 화면의 첫 레이아웃 전에 조판해 채운다
 * (ADR-0280 · ADR-0287). 채운 결과는 문서 값에만 들고 이것만으로 저장하지 않는다 — 다음 편집 저장에 함께 실린다. 편집 화면
 * 밖 경로(가져오기 썸네일 · Library PDF 등)는 이 채움을 거치지 않고 유효한 결과 또는 자리 표지를 그린다.
 *
 * 레이아웃이 유효 판정에 쓰는 폰트 digest(폰트 바이트 전체의 해시)는 결과가 있는 수식이 있을 때 [fill] 이 이 작업 스레드에서
 * 먼저 계산한다 — 편집 화면의 첫 레이아웃(메인 스레드)이 그 계산을 떠안지 않는다.
 *
 * @property typesetter 조판 포트
 * @property fonts 유효 판정의 폰트 정체 — 레이아웃의 텍스트 측정과 같은 인스턴스여야 한다
 */
class FormulaOpenFill(
    private val typesetter: FormulaTypesetter,
    private val fonts: FormulaFontIdentity,
) {

    private val layoutFill = FormulaLayoutFill.create(typesetter)

    /**
     * 결과가 없거나 무효인 수식을 채운 문서 — 수식이 없거나 모두 유효하면 [document] 그대로(수식이 없으면 폰트 digest 도
     * 읽지 않는다). 수식을 조판하기 전마다 호출 코루틴의 취소를 확인한다 — 진행 중인 조판 하나는 시간 제한까지 기다린다.
     */
    suspend fun fill(document: Document): Document {
        val job = currentCoroutineContext()[Job]
        return layoutFill.fillInvalid(document, fonts) { job?.ensureActive() }
    }

    /**
     * 수식이 든 문서면 엔진 적재 · World 생성을 미리 끝낸다 — 작은 조판 요청 하나를 보내고 결과는 버린다. 수식이 없으면 아무것도
     * 하지 않는다.
     *
     * 글자 크기를 바꾸는 서식 명령은 크기가 바뀐 수식을 명령 안(메인 스레드)에서 다시 조판하므로(ADR-0282), 그 첫 조판이 엔진
     * 적재 비용을 떠안지 않게 열기 뒤 작업 스레드에서 부른다. 열기를 기다리게 하지 않는다.
     */
    fun warmUp(document: Document) {
        if (!document.containsFormula()) return
        warmUpEngine()
    }

    /**
     * 문서와 무관하게 엔진 적재 · World 생성을 미리 끝낸다 — 작은 조판 요청 하나를 보내고 결과는 버린다. 작업 스레드에서만 부른다.
     *
     * 수식 편집 패널이 열릴 때 부른다 — 수식이 없던 문서의 첫 미리보기가 엔진 적재 비용을 떠안지 않게 한다. 이미 적재됐으면
     * 작은 조판 한 번이다.
     */
    fun warmUpEngine() {
        typesetter.typeset(FormulaRequest(WARM_UP_SOURCE, FormulaDisplay.INLINE, WARM_UP_FONT_SIZE_HALF_POINTS))
    }

    private companion object {
        /** 엔진 선적재 요청의 소스 — 가장 단순한 수식. */
        const val WARM_UP_SOURCE = "x"

        /** 엔진 선적재 요청의 글자 크기(반 포인트 — 11pt). */
        const val WARM_UP_FONT_SIZE_HALF_POINTS = 22
    }
}
