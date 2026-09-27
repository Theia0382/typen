package com.starpiece.docunote.domain.document.model

import com.google.common.truth.Truth.assertWithMessage
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.serializerOrNull
import kotlin.reflect.full.createType
import org.junit.Test

/**
 * [PageElement] 의 sealed 자식 집합과 각 자식의 직렬화 wire 이름을 수기 리터럴로 봉인하는
 * 트립와이어.
 *
 * 이 테스트는 종류 집합이 바뀌지 않는 한 **GREEN 인 것이 정상**이다 — "고치면 GREEN 이 되는
 * 결함" 을 검사하지 않는다. [PageElement] 에 새 sealed 자식을 추가하면 추상 멤버 미구현과
 * 포괄 갈래 없는 종류 `when` 여러 곳이 먼저 컴파일 오류를 내고, 그 오류를 모두(테스트 소스셋의
 * 종류 `when` 포함) 해소해 컴파일이 통과한 뒤에야 이 테스트가 실행되어 실패한다 — 컴파일
 * 오류가 가리키지 않는 나머지 참여 지점(선택·조작 경로의 도형·이미지 쌍 열거, 생산자의 층 값,
 * wire 전방 호환 등)은 이 테스트의 실패 메시지가 가리키는 가이드를 읽어야 드러난다. 가이드의
 * 안내를 전부 따른 뒤에야 이 테스트의 기대 리터럴(종류 집합·wire 이름 맵)을 새 종류로
 * 갱신한다 — 그 갱신이 마지막 단계다.
 *
 * leg 1 은 종류 집합 자체를, leg 2 는 각 종류의 wire 이름(직렬화 discriminator)을 검사한다.
 * 두 leg 는 독립이다 — `@Serializable` 이 없는 자식은 leg 2 실측이 `null` 이 되고,
 * `@SerialName` 이 없는 자식은 패키지 경로가 붙은 이름이 되어, 어느 쪽이든 기대 리터럴과
 * 어긋난다.
 */
@OptIn(ExperimentalSerializationApi::class)
class PageElementKindTripwireTest {

    @Test
    fun `PageElement 종류 집합은 StrokeElement ShapeElement ImageElement 뿐이다`() {
        val actualKinds = PageElement::class.sealedSubclasses.toSet()
        val expectedKinds = setOf(StrokeElement::class, ShapeElement::class, ImageElement::class)

        assertWithMessage(KIND_CHANGE_MESSAGE)
            .that(actualKinds)
            .containsExactlyElementsIn(expectedKinds)
    }

    @Test
    fun `PageElement 각 종류는 확정된 wire 이름으로 직렬화된다`() {
        val actualWireNames = PageElement::class.sealedSubclasses.associateWith { kind ->
            serializerOrNull(kind.createType())?.descriptor?.serialName
        }
        val expectedWireNames = mapOf(
            StrokeElement::class to "stroke",
            ShapeElement::class to "shape",
            ImageElement::class to "image"
        )

        assertWithMessage(KIND_CHANGE_MESSAGE + WIRE_NAME_LEG_HINT)
            .that(actualWireNames)
            .containsExactlyEntriesIn(expectedWireNames)
    }

    private companion object {
        /**
         * 두 leg 가 공유하는 실패 안내 — 가이드 경로 + 갱신 순서 한 문장. 문자열을 두 테스트에
         * 중복 기술하지 않도록 파일 안 상수 하나로 둔다.
         */
        private const val KIND_CHANGE_MESSAGE =
            "PageElement 종류 집합이 바뀌었다. 새 종류는 컴파일 오류가 가리키지 않는 참여 지점" +
                "(선택·조작 경로의 도형·이미지 쌍 열거, 생산자의 층 값, wire 전방 호환 등)을 함께 " +
                "고쳐야 한다 — Wiki 의 element 종류 추가 가이드(Docs/Guidelines/element종류추가가이드) " +
                "전 행을 확인한 뒤 이 테스트의 기대값을 갱신한다."

        private const val WIRE_NAME_LEG_HINT =
            " null = @Serializable 없음, 패키지 경로가 붙은 이름 = @SerialName 없음."
    }
}
