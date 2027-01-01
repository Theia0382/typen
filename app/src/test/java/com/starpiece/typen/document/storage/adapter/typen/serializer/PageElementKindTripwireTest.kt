package com.starpiece.typen.document.storage.adapter.typen.serializer

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeType
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.PageElementSerializer
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.testOverlayWriteJson
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.reflect.KClass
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
 * leg 1 은 종류 집합 자체를, leg 2 는 각 종류의 wire 이름(`document.json` overlay 객체의 `"type"` 값)을 검사한다.
 * 두 leg 는 독립이다 — leg 2 는 각 종류의 표본 element 를 생산 `document.json` 쓰기 Json 으로 써서 `"type"` 을 읽는다.
 * 표본을 만들 줄 모르는 새 종류는 실측이 `null` 이 되어 기대 리터럴과 어긋난다.
 */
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
            sampleOf(kind)?.let { sample ->
                testOverlayWriteJson().encodeToJsonElement(PageElementSerializer, sample)
                    .jsonObject["type"]?.jsonPrimitive?.contentOrNull
            }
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

    /** [kind] 의 표본 element — 새 종류는 `null`(표본을 만들 줄 모른다). */
    private fun sampleOf(kind: KClass<out PageElement>): PageElement? {
        val bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(1000), bottom = Emu(1000))
        return when (kind) {
            StrokeElement::class -> testStroke(
                id = ElementId("stroke"), bounds = bounds, zOrder = 1, penType = PenType.PEN, color = 0, baseWidth = 1.0f,
                points = listOf(StrokePoint(x = Emu(0), y = Emu(0), pressure = 0.5f, timestamp = 0L), StrokePoint(x = Emu(1000), y = Emu(1000), pressure = 0.5f, timestamp = 8L))
            )
            ShapeElement::class -> ShapeElement(
                id = ElementId("shape"), bounds = bounds, zOrder = 0, shapeType = ShapeType.RECTANGLE,
                geometry = ShapeGeometry(vertices = listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(1000), Emu(1000))))
            )
            ImageElement::class -> testImage(
                id = ElementId("image"), bounds = bounds, zOrder = 0, media = testMedia("media/img-tripwire.png"), mimeType = "image/png"
            )
            else -> null
        }
    }

    private companion object {
        /**
         * 두 leg 가 공유하는 실패 안내 — 가이드 경로 + 갱신 순서 한 문장. 문자열을 두 테스트에
         * 중복 기술하지 않도록 파일 안 상수 하나로 둔다.
         */
        private const val KIND_CHANGE_MESSAGE =
            "PageElement 종류 집합이 바뀌었다. 새 종류는 컴파일 오류가 가리키지 않는 참여 지점" +
                "(선택·조작 경로의 도형·이미지 쌍 열거, 생산자의 층 값, wire 전방 호환 등)을 함께 " +
                "고쳐야 한다 — Wiki 의 element 종류 추가 가이드(Guidelines/element종류추가가이드) " +
                "전 행을 확인한 뒤 이 테스트의 기대값을 갱신한다."

        private const val WIRE_NAME_LEG_HINT =
            " null = 이 테스트가 표본을 만들 줄 모르는 종류(sampleOf 에 갈래 추가), 다른 이름 = overlay 직렬화기의 갈래 이름 변경."
    }
}
