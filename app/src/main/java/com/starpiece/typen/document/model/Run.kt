package com.starpiece.typen.document.model

import com.starpiece.typen.document.DomainInvariantViolation
import com.starpiece.typen.document.FormulaPiece
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.model.domain.model.TextRunConstructor
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * Run — [Paragraph] 안의 텍스트 조각 (text + format), 또는 수식 한 자리.
 *
 * Page-First Domain Model 의 leaf entity 입니다. 동일한
 * [TextFormat] 을 공유하는 텍스트 조각을 표현합니다. [Paragraph] 가 sealed
 * `ParagraphElement` 분기 없이 `runs: List<Run>` 을 직접 보유하므로, Run 은 sealed interface 의
 * 자식이 아닌 독립 클래스입니다.
 *
 * # 수식 Run
 *
 * [formula] 가 있으면 수식 한 자리다(ADR-0281) — [text] 는 대체 문자 [FORMULA_CHAR] 정확히 1 자이고, 그 자리의
 * 측정 · 렌더는 수식 조각이 정한다. 수식인지는 [formula] 하나가 정한다 — [FORMULA_CHAR] 글자만으로는 수식이 아니다(붙여넣기 ·
 * IME · 기존 문서의 U+FFFC 는 텍스트 Run 안의 평범한 글자). 수식 Run 은 이웃 Run 과 병합되지 않는 원자다. 표시 형식이
 * 인라인이면 문단 안 글자 자리이고, 블록이면 그 Run 하나만 담은 블록 수식 문단이다([Paragraph] 의 I-PA4).
 *
 * # 설계
 *
 * - `: ParagraphElement` 구현이 없습니다 (sealed 분기 없음).
 * - domain-model Spec §3.8 일치. 모든 필드가 `val` (immutable).
 *   호출처(편집 엔진의 문단 Run 수술 `ParagraphRunEdits` — 삽입 · 한 글자 삭제 · 서식 적용)는
 *   immutable copy 패턴으로 처리합니다 — 기존 Run 을 다시 만드는 자리는 [slice] · [withFormat] 으로 수식 조각을 잇는다.
 * - [formula] 는 기본값 없는 필수 인자다 — Run 을 새로 만드는 자리가 수식 조각을 빠뜨리면 컴파일 오류가 난다. 세 인자
 *   생성자는 테스트 전용([TextRunConstructor]).
 * - wire 는 [Serializer] 가 정한다 — 텍스트 Run 은 `formula` 키를 쓰지 않고(형식 4.0 까지와 같은 바이트), 키가 없는
 *   구 문서는 텍스트 Run 으로 읽는다(ADR-0286).
 *
 * # invariant
 *
 * - **I-R1 / I-R2** (Run 시그니처 검증): 단일 인스턴스 시점 자연 만족 — 별도 init 코드
 *   불필요. 빈 [text] (`""`) 는 빈 [Paragraph] 의 문자 서식 carrier 로 허용됩니다 — 문단당
 *   최대 1 개이며, `.typen` 에 그대로 실립니다. 비어있지 않은 문단에서는 차기 삽입 시 정리됩니다.
 * - **I-R3** (수식 Run 의 텍스트): [formula] 가 있으면 [text] 는 [FORMULA_CHAR] 1 자 — init 에서 검증, 위반 시
 *   [DomainInvariantViolation] (`invariantId = "I-R3"`). 역직렬화도 이 생성자를 거친다.
 * - **I-PA2** ([RunId] 유일성): [Paragraph] 의 init 블록에서 검증.
 * - **I-D8** ([RunId] Document 안 유일): 모든 [Paragraph.runs] 안 [RunId] 가 Document 차원에서
 *   유일해야 합니다 (spec §5.1). 본 클래스 단독으로는 검증 불가 — `DocumentValidator`
 *   가 Document level 에서 검증합니다 (ParagraphId / PageId / ElementId 와 동일한
 *   Document-level 유일성 패턴, I-D6 / I-D7 과 일관).
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. 부모를 가리키는 역참조를 두지 않아 직렬화 뒤 참조 복원
 * 단계가 없습니다.
 *
 * @property id Run 식별자 ([RunId], Paragraph 안 유일 — I-PA2, Document 안 유일 — I-D8)
 * @property text 텍스트 내용 (immutable). 빈 문자열은 빈 [Paragraph] 의 문자 서식 carrier 를
 *   표현합니다 (문단당 최대 1 개). 수식 Run 이면 [FORMULA_CHAR] 1 자.
 * @property format 텍스트 서식 ([TextFormat], immutable). 수식 Run 은 글자 크기 · 색만 수식에 쓴다
 * @property formula 수식 조각. 텍스트 Run 이면 null
 *
 * @see Paragraph
 * @see TextFormat
 * @see RunId
 * @see FormulaPiece
 * @see <a href="docs/Specs/domain-model/domain-model-spec.md">Domain Model Spec §3.8 / §5.7</a>
 */
@Serializable(with = Run.Serializer::class)
class Run(
    val id: RunId,
    val text: String,
    val format: TextFormat,
    val formula: FormulaPiece?
) {

    init {
        // I-R3: 수식 Run 의 텍스트는 대체 문자 1 자
        if (formula != null && (text.length != 1 || text[0] != FORMULA_CHAR)) {
            throw DomainInvariantViolation(
                message = "formula Run text must be exactly U+FFFC (run=${id.raw}, length=${text.length})",
                invariantId = "I-R3"
            )
        }
    }

    /** 텍스트 Run — 테스트 전용 생성자. main 은 넷째 인자를 명시하거나 [slice] · [withFormat] 을 쓴다. */
    @TextRunConstructor
    constructor(id: RunId, text: String, format: TextFormat) : this(id, text, format, null)

    /** 수식 한 자리인가 — 표시 형식(인라인 · 블록)과 무관하다. */
    val isFormula: Boolean get() = formula != null

    /**
     * [text] 의 `[start, end)` 조각 Run — id 는 [id], 서식 · 수식 조각은 그대로 잇는다.
     *
     * 수식 Run 은 1 자라 비지 않은 조각은 Run 전체다. 수식 Run 의 빈 조각은 계약 위반이다 — 빈 carrier 는 수식 조각 없이
     * (`formula = null`) 새로 만든다.
     */
    fun slice(start: Int, end: Int, id: RunId = this.id): Run {
        require(formula == null || (start == 0 && end == text.length)) {
            "formula Run slices only as a whole (run=${this.id.raw}, range=[$start, $end))"
        }
        return Run(id = id, text = text.substring(start, end), format = format, formula = formula)
    }

    /** 서식만 [format] 으로 바꾼 Run — id · 텍스트 · 수식 조각은 그대로. */
    fun withFormat(format: TextFormat): Run = Run(id = id, text = text, format = format, formula = formula)

    /** 수식 조각만 [formula] 로 바꾼 수식 Run. */
    fun withFormula(formula: FormulaPiece): Run {
        require(isFormula) { "withFormula on a text Run (run=${id.raw})" }
        return Run(id = id, text = text, format = format, formula = formula)
    }

    companion object {
        /** 수식 자리의 대체 문자 U+FFFC OBJECT REPLACEMENT CHARACTER. */
        const val FORMULA_CHAR: Char = '\uFFFC'
    }

    /**
     * [Run] 의 커스텀 [KSerializer] — 생성자의 필수 넷째 인자와 wire 의 선택 키를 잇는 유일 지점이다.
     *
     * 두 판의 reader(2.x · 3.0 컨테이너)가 같은 [Run] 직렬화기를 거치므로 구 문서 수용은 이 한 곳에서 끝난다.
     */
    internal object Serializer : KSerializer<Run> {
        override val descriptor: SerialDescriptor = RunWire.serializer().descriptor

        override fun serialize(encoder: Encoder, value: Run) {
            encoder.encodeSerializableValue(
                RunWire.serializer(),
                RunWire(id = value.id, text = value.text, format = value.format, formula = value.formula)
            )
        }

        override fun deserialize(decoder: Decoder): Run {
            val wire = decoder.decodeSerializableValue(RunWire.serializer())
            return Run(id = wire.id, text = wire.text, format = wire.format, formula = wire.formula)
        }
    }
}

/**
 * [Run] wire 형상 — `formula` 키는 수식 Run 에만 쓴다(`@EncodeDefault(NEVER)`).
 *
 * 이 클래스가 Run wire 스키마의 유일 정의다. 키가 없는 Run(형식 4.0 이하 문서 · 텍스트 Run)은 `formula = null` 로 읽는다.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
private class RunWire(
    val id: RunId,
    val text: String,
    val format: TextFormat,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val formula: FormulaPiece? = null
)

