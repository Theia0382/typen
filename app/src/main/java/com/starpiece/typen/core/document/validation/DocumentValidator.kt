package com.starpiece.typen.core.document.validation

import com.starpiece.typen.core.document.exception.DomainInvariantViolation
import com.starpiece.typen.core.document.image.ImageCrop
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.ImageElement

/**
 * Document level 관계 invariant 외부 검증기 — Page-First Domain Model.
 *
 * Page-First Domain Model 의 invariant 검증은 두 layer 로 분배됩니다:
 *
 * 1. **단일 인스턴스 invariant** (12 종): 각 모델 클래스의 `init` 블록에서 검증
 *    (예: I-EP1, I-EP3, I-PE1, I-TF3, I-PA2, I-D5, I-P3, I-P2 등)
 * 2. **관계 invariant** (17 종): 본 [DocumentValidator.validate] 가 [Document] 전체를
 *    순회하며 검증 (예: I-D2, I-D3, I-D4, I-D6, I-D7, I-D8, I-PP2, I-PP3, I-PP4, I-EP2,
 *    I-EP4, I-TF1, I-TF4)
 * 3. **격상 알고리즘 invariant** (5 종, I-FP1~I-FP5): 144-D (LayoutEngine 격상 트랜잭션)
 *    의 책임 — 본 클래스 영역 외.
 *
 * # 호출 책임자
 *
 * 본 검증기는 **시그니처 + 본문 + 단위 테스트**만 책임지며, 호출 site 강제는 각 모듈의 책임입니다:
 * - `.typen` Reader: deserialize 직후 [validate] 호출 (자동 호출 정책)
 * - LayoutEngine: 격상 트랜잭션 종료 후 [validate] 호출
 *
 * # 검증 정책 (First-fail)
 *
 * 첫 번째 invariant 위반 발견 시 즉시 [DomainInvariantViolation] 을 throw 하고 그 이후의
 * 검증은 중단됩니다. 다중 위반의 누적 보고는 본 클래스 영역 외 (호출자가 catch 후 재시도
 * 정책 결정).
 *
 * # 검증 순서 (먼저 발견되는 위반이 우선)
 *
 * 1. I-D2 — `pages.first()` 가 PermanentPage
 * 2. I-D6 — Document 안 PageId / ElementId 유일성
 * 3. I-D7 — Document 안 ParagraphId 유일성
 * 4. I-D8 — Document 안 RunId 유일성
 * 5. I-PP2 — PermanentPage.ephemeralPageIds 의 PageId 가 Document.pages 안 EphemeralPage 인스턴스에 대응
 * 6. I-D5 — PermanentPage.ephemeralPageIds 안 PageId 중복 없음 (init 시점에도 검증되지만 관계 차원 재확인)
 * 7. I-EP2 — EphemeralPage.pageSettings = 부모 PermanentPage.pageSettings (값 동등)
 * 8. I-EP4 — EphemeralPage.flowRange 의 char range 가 부모 paragraphs 안 유효 (char-level)
 * 9. I-PP4 — 같은 PermanentPage 의 자식 EphemeralPage 들의 flowRange 가 char-level 순서대로 정렬, gap / 겹침 없음
 * 10. I-PP3 — PermanentPage 가 직접 표시하는 선두 구간 ∪ 자식 EphemeralPage flowRange 가
 *     parent flow 전체를 cover (마지막 자식 end 검사 — 첫 자식 start 유효 구간은 I-EP3/I-EP4/I-PP4
 *     결합이 함의하므로 별도 검사 없음, 상세는 [validatePermanentPageRelations] KDoc)
 * 11. I-D3 — 모든 EphemeralPage 가 정확히 1 PermanentPage 의 ephemeralPageIds 에 등록
 * 12. I-D4 — Document.pages 안 EphemeralPage 등장 순서 = 부모 PermanentPage.ephemeralPageIds 순서
 * 13. I-TF1 — 각 TextFlow 인스턴스가 정확히 1 PermanentPage 만 owned (instance identity)
 * 14. I-TF4 — 각 Paragraph 인스턴스가 정확히 1 TextFlow 의 paragraphs 안에만 등장 (객체 동일성)
 *
 * # 순서 정책
 *
 * - **I-D7 / I-D8** 는 I-PP / I-EP / I-TF 보다 먼저 (Document 차원 식별자 충돌이 가장 critical)
 * - **I-TF4** 는 마지막 (instance identity 기반 — 다른 invariant 통과 후 검증)
 *
 * # message 형식
 *
 * `"Invariant ${invariantId} violation: ${context}"`
 *
 * # 본 클래스 영역 외
 *
 * - I-D1 (`pages` 비어있을 수 있음): 검증 0 또는 단순 — `Document.pages` 가 nullable
 *   아닌 [List] 이므로 컴파일 타임 보장. 빈 List 도 허용 (spec §5.1 I-D1).
 * - I-PP1 (`flow` not-null): 컴파일 타임 강제 ([PermanentPage.flow] 가 nullable 아님).
 * - I-FP1~5 (격상 algorithm): 144-D 책임.
 * - I-PE3 (`zOrder` writer 정책 — reader 비강제): writer 는
 *   `zOrder == StackingTier.of(element).zOrder` 로 기록하나, 모델 차원 강제는 0 —
 *   `.typen` reader 가 로드 시 관용 정규화한다(domain-model Spec §5.8 명시).
 * - I-PE4 (합성 순서 = 리스트 순서): 같은 겹침 층 안 순서는 `overlays` 리스트 순서 —
 *   모델 차원 강제 0 (domain-model Spec §5.8 명시).
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. JVM 표준 라이브러리 (`kotlin.collections`,
 * `java.util.IdentityHashMap`) 만 사용.
 *
 * @see Document
 * @see DomainInvariantViolation
 * @see <a href="docs/Specs/domain-model/domain-model-spec.md">Domain Model Spec §5</a>
 */
interface DocumentValidator {

    /**
     * 주어진 [document] 의 관계 invariant 를 검증합니다.
     *
     * 첫 위반 발견 시 즉시 [DomainInvariantViolation] 을 throw 하고 검증을 중단합니다
     * (first-fail 정책). 모든 invariant 통과 시 정상 반환 (`Unit`).
     *
     * @throws DomainInvariantViolation invariant 위반 시. [DomainInvariantViolation.invariantId]
     *   에 위반 ID (예: `"I-D2"`, `"I-D7"`, `"I-D8"`, `"I-EP4"`, `"I-PP4"`, `"I-TF4"`) 가 명시됨.
     */
    fun validate(document: Document)

    /**
     * [ImageElement.style] 의 [ImageCrop] 계약 위반을 **비-throw 로 진단**합니다 (advisory).
     *
     * # [validate] 와의 분리 근거
     *
     * [validate] 는 first-fail-throw 정책([DomainInvariantViolation])입니다. crop invariant 를
     * 거기에 넣으면 계약 범위 밖 malformed crop 을 담은 `.typen` 역직렬화가 로드 실패로 이어져
     * **Loose forward 호환이 파손**됩니다. 따라서 crop 진단은 [validate] 경로에 넣지 않고, 본
     * **비-throw 분리 경로**로 제공합니다. 계약 clamp / 정규화는 생산자(편집 커밋, application)의
     * 책임이며, 본 메서드는 참고용 진단만 반환합니다 (throw 없음).
     *
     * # 진단 계약
     *
     * [com.starpiece.typen.core.document.image.ImageStyle.crop] 이 non-null 인 모든 [ImageElement] 를 순회하며 의미 계약
     * (네 꼭짓점 `[0, 1]²` 안 · 변 길이와 넓이가 0 이 아님 · 유한) 위반 시 [CropAdvisory] 를
     * 누적합니다. crop == null (무-crop) 및 계약 만족 crop 은 advisory 를 발생시키지 않습니다.
     * 어떤 입력에도 예외를 throw 하지 않습니다.
     *
     * @param document 진단 대상 [Document].
     * @return 계약 위반 [CropAdvisory] 목록. 위반 0 이면 빈 목록.
     */
    fun adviseImageCrop(document: Document): List<CropAdvisory>

    companion object {
        /** 문서 관계 invariant 검사기 — 상태가 없어 한 인스턴스를 어디서나 함께 쓸 수 있다. */
        fun create(): DocumentValidator = DocumentInvariantValidator()
    }
}

/**
 * [ImageCrop] 의미 계약 위반 진단 항목 ([DocumentValidator.adviseImageCrop] 결과 원소).
 *
 * 비-throw advisory 전용 — 로드된 crop 의 계약 위반을 보고할 뿐, 강제 / 수정하지 않습니다.
 *
 * @property elementId 위반 crop 을 보유한 [ImageElement] 의 식별자.
 * @property crop 계약을 위반한 원본 [ImageCrop] 값 (진단용, 원본 그대로).
 * @property message 위반 사유 (사람이 읽을 수 있는 형태).
 */
data class CropAdvisory(
    val elementId: ElementId,
    val crop: ImageCrop,
    val message: String
)
