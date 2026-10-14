package com.starpiece.docunote.testing.compose

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.DefaultCameraDistance
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.semantics.SemanticsNode
import com.google.common.truth.Truth.assertWithMessage

/** [ValueElement][androidx.compose.ui.platform.ValueElement] 판별에 쓰는 clip 프로퍼티 이름. */
private const val CLIP_PROPERTY_NAME = "clip"

/** [BlockGraphicsLayerElement][androidx.compose.ui.graphics.BlockGraphicsLayerElement](람다형 graphicsLayer)의 inspector 이름. */
private const val GRAPHICS_LAYER_INSPECTOR_NAME = "graphicsLayer"

/** 람다형 graphicsLayer 원소가 inspector 에 싣는 블록 프로퍼티 이름. */
private const val BLOCK_PROPERTY_NAME = "block"

/** `InspectableValue` 미구현 원소의 폴백 판별에 쓰는 `toString()` 부분 문자열. */
private const val CLIP_TRUE_TOSTRING_FALLBACK = ", clip=true"

/**
 * 조상 1노드의 clip 관측 결과 — [assertNoClipOwningAncestors] 실패 메시지가 열거하는 조상 체인의
 * 단위다. 위반 노드만이 아니라 관측된 조상 **전부**가 이 타입으로 수집되므로, 위반이 하나도 없는
 * 관측 기록(두 목록이 모두 비어 있는 원소)도 정상적인 값이다.
 *
 * @property depth 대상 노드로부터의 조상 거리 — 직계 부모가 0 이고 root 방향으로 1씩 증가한다.
 * @property semanticsId 이 조상 노드의 [androidx.compose.ui.layout.LayoutInfo.getSemanticsId] —
 *   [assertOnlyClipOwningAncestorIs] 가 특정 태그 노드의 semanticsId 와 값으로 대조해 "그 노드가
 *   clip 을 소유한 유일한 조상인가" 를 판별하는 키다.
 * @property nodeDescription 실패 메시지에 싣는 노드 서술(depth·semanticsId·modifier 원소 이름 목록).
 * @property clipOwningElements 그 노드에서 clip 을 표명한 것으로 판별된 원소들의 서술. 비어 있지
 *   않으면 봉인 위반이다.
 * @property indeterminateElements clip 표명 여부를 판정할 수 없는 원소들의 서술(블록을 관측 scope 에서 실행하지
 *   못한 람다형 `graphicsLayer`). 비어 있지 않으면 보수적으로 봉인 위반으로 처분한다.
 */
data class AncestorClipObservation(
    val depth: Int,
    val semanticsId: Int,
    val nodeDescription: String,
    val clipOwningElements: List<String>,
    val indeterminateElements: List<String>
)

/**
 * [node] 를 제외한 상위 조상([LayoutInfo.parentInfo] 체인 — 조상 한정)을 root 방향으로 순회하며
 * 노드별 clip 표명·판정불능 원소를 수집한다. 반환값은 root 까지 관측된 **조상 전체**의 관측
 * 기록이다(위반이 있는 노드만 걸러내지 않는다) — [assertNoClipOwningAncestors] 의 실패 메시지가
 * 조상 체인 전체를 depth 순으로 열거하려면 이 함수가 그 전체 구성을 쥐고 있어야 한다.
 *
 * 이 함수가 판별식의 **단일 정의처**다 — 봉인 단언([assertNoClipOwningAncestors])과 양성·판정불능
 * 대조 레그가 같은 이 함수를 소비한다(판별자 SSoT). 소비 가드가 각자 파일 로컬로 판별식을
 * 복제하면, 한쪽만 갱신되는 순간 복제본을 쓰는 쪽이 조용히 항상-GREEN 이 되는 이 프로젝트의
 * 반복된 false-green 유형이 재발한다.
 *
 * `getModifierInfo()` 가 `emptyList()` 를 반환하는 경우(그 노드의 `NodeChain.current == null`)는
 * "그 노드에 modifier 원소가 없다" = "clip 표명 없다" 로 결론이 같다 — 조용한 false-negative
 * 위험이 없다.
 *
 * @throws IllegalStateException 순회 중 만난 조상이 `isAttached == false` 인 경우(coordinator
 *   없는 노드에서 `getModifierInfo()` 를 호출하면 실제로 `IllegalArgumentException` 이 던져지는
 *   경로가 있다 — 정상 조립에서는 미발생이나, 그 전제가 깨졌다는 신호를 무비용으로 방어한다).
 */
fun collectAncestorClipObservations(node: SemanticsNode): List<AncestorClipObservation> {
    val observations = mutableListOf<AncestorClipObservation>()
    var info: LayoutInfo? = node.layoutInfo.parentInfo
    var depth = 0
    while (info != null) {
        val currentInfo = info
        check(currentInfo.isAttached) {
            "봉인 전제 파손 — detached 조상(depth=$depth, semanticsId=${currentInfo.semanticsId})" +
                " 을 만났다. attached 조상에서만 getModifierInfo() 호출이 안전하다는 전제가 깨졌다."
        }
        val elements = currentInfo.getModifierInfo().map { it.modifier }
        val elementNames = mutableListOf<String>()
        val clipOwning = mutableListOf<String>()
        val indeterminate = mutableListOf<String>()
        val nodeSize = Size(currentInfo.width.toFloat(), currentInfo.height.toFloat())
        for (element in elements) {
            val descriptor = classifyClipElement(element, nodeSize, currentInfo.density.density, currentInfo.density.fontScale)
            elementNames += descriptor.inspectorName
            when (descriptor.classification) {
                ClipClassification.CLIP_OWNING -> clipOwning += descriptor.detail
                ClipClassification.INDETERMINATE -> indeterminate += descriptor.detail
                ClipClassification.INERT -> Unit
            }
        }
        observations += AncestorClipObservation(
            depth = depth,
            semanticsId = currentInfo.semanticsId,
            nodeDescription = "depth=$depth semanticsId=${currentInfo.semanticsId} 원소=$elementNames",
            clipOwningElements = clipOwning,
            indeterminateElements = indeterminate
        )
        info = currentInfo.parentInfo
        depth++
    }
    return observations
}

/**
 * 세로·가로 fit-floor 결선 판별 가드가 공유하는 **조상 clip 봉인**의 단언 본체이자, 그 봉인
 * 설계의 소유처다.
 *
 * # 무엇을 봉인하는가
 *
 * "[nodeLabel] 이 가리키는 [node] 의 상위 조상 LayoutNode 에, modifier 원소로 표명된 clip 을
 * 소유한 노드가 0 이고, clip 표명 여부를 판정할 수 없는 원소를 가진 노드도 0 이다." 이 명제는
 * 대상 노드 **자신의** clip 존재(결선 명제)를 다루지 않는다 — 그것은 각 소비 가드의 B형 값 동치
 * 단언(가로 가드 `VIEWPORT_BOX modifier 체인에 clipToBounds 가 결선돼 있어야 한다`)이 소유한다.
 * caller 주입 clip 도 조상이 아니라 대상 노드의 자기 체인이라 이 봉인의 반경 밖이다(같은 B형
 * 단언이 그 노드의 결선을 소유).
 *
 * "조상이 clip 하지 않는다" 가 아니라 "**표명된** clip 소유 0" 으로 축소 진술하는 이유는 아래
 * 사각 열거의 (i)·(ii) 다 — 관측면이 보증할 수 없는 것을 과잉 진술하지 않는다.
 *
 * 실패 시 관측된 조상 체인 **전체**를 depth 순으로 열거한다(위반 노드만이 아니다) — 첫 실패가
 * 어느 조상·어느 원소인지 즉시 지목하는 진단력과 함께, 직접 호스팅 조립의 조상 구성 실상을 항상
 * 드러낸다. 관측 창 자체가 비어 있으면(조상 0) 위반 목록도 항상 비어 음성 단언이 공허하게
 * 통과하므로, 위반 검사에 앞서 관측 창의 비-공허를 먼저 단언한다(window-empty vacuity 차단 —
 * 인접 선례 [assertNoDrawInvalidationIsolation] 과 같은 형태).
 *
 * # 판별 축 반전 사유 — 값 축이되 값 참까지 요구
 *
 * 인접 선례 [isDrawInvalidationIsolationElement] 는 음성 격리 단언이라 값 동치를 배격하고 타입
 * 접미사 family 를 쓴다. 이 봉인은 실패 모드 방향이 그 반대다 — **과검출은 시끄러운 RED(무해)이고
 * 미검출은 조용한 GREEN(치명)** 이므로, 넓게 잡는 값 축(`clip` 프로퍼티가 `== true`인 원소, 또는
 * `InspectableValue` 미구현 원소의 폴백 `", clip=true"`)이 정당하다. 다만 값 축이되 **값이 참인
 * 것까지 요구**한다 — `GraphicsLayerElement.toString()` 은 `", clip=" + clip값` 형태로 clip 값을
 * 그대로 인쇄하므로(예: `", clip=false"`), 부분 문자열 `", clip="` 만으로 판별하면 `clip = false` 인
 * 무해한 조상(알파·회전만 부여한 파라미터형 `graphicsLayer(...)`)까지 clip 표명으로 오판해 봉인이
 * 잘못 FAIL 한다. 판별식 문면은 이 파일 전역에서 `", clip=true"` 로 통일한다.
 *
 * # 판별식 포함 관계
 *
 * 세 판별식이 같은 원소군(GraphicsLayerElement 계열)을 다르게 분류하며 `testing.compose` 한
 * 패키지 안에 공존한다 — 표류를 막기 위해 관계를 명기한다.
 * 가로 가드 B형 값 동치(`contains(Modifier.clipToBounds())` — **결선 명제**에 정확) ⊂ 본 파일의
 * 봉인 clip family(`name == "clip" && value == true`, 람다형은 블록 실행 결과의 `clip == true` — **전제 명제**에 정확) ⊂
 * [isDrawInvalidationIsolationElement] 의 `GraphicsLayerElement` 타입 family(**격리 명제**에
 * 정확). 세 판별식 중 하나를 다른 명제에 쓰면 그 명제에 대해 과소·과잉 판별이 된다.
 *
 * # 사각 열거 — 관측 가능한 불확정은 FAIL, 관측 불가능한 사각은 KDoc
 *
 * (i) **람다형 `Modifier.graphicsLayer { … }`** — `BlockGraphicsLayerElement` 를 만드는데, 그
 * `inspectableProperties` 는 이름 "graphicsLayer" + 프로퍼티 "block"(그 람다) 하나만 실어 clip 값을 값으로 싣지 않는다
 * (1.7.3 바이트코드 실측 — 파라미터형 `GraphicsLayerElement` 는 "clip" 프로퍼티를 싣지만 block 형은 싣지 않는다).
 * 그래서 [collectAncestorClipObservations] 는 그 블록을 **실행해** clip 값을 읽는다 — 실제 layer 갱신처럼 그 조상 노드의
 * 측정 크기 · 밀도를 실은 관측 scope([ClipObservationGraphicsLayerScope])를 만들어 블록을 부르고, 실행 뒤 `clip` 이
 * 참이면 clip 소유, 거짓이면 무해로 분류한다. 블록 실행이 예외를 던지거나 "block" 값이 함수가 아니면 `indeterminate` 로
 * 두고 이 단언은 **보수적으로 FAIL** 한다(처분 안내 문구 동반).
 * (ii) **배치 단계 layer**(`placeWithLayer { clip = true }` · 명시 `GraphicsLayer` 를 받는 `placeWithLayer(layer)`) —
 * modifier 원소가 아예 아니라 `getModifierInfo()` 로 원리상 관측 불가하다. 콘텐츠 캔버스의 inner Box 가 이 형태다 — 변환을
 * layout 블록의 배치 단계에서 명시 `GraphicsLayer` 에 쓰고 그 layer 로 놓는다. 그 layer 의 clip 은
 * `ContentTransformLayerSealTest` 가 맡는다(속성을 쓰는 지점이 `applyContentTransform` 하나뿐이라는 소스 봉인 + 그 함수가
 * clip 을 켜지 않는다는 값 봉인). 그 밖의 배치 단계 layer 는 KDoc 명기로만 처분한다.
 * (iii) **caller 주입 clip** — 조상이 아니라 대상 노드의 자기 체인이라 이 봉인(조상 한정)의
 * 반경 밖이다. 그 노드의 결선은 각 소비 가드의 B형 단언이 소유한다.
 * (iv) **관측 scope 와 실제 layer 갱신의 입력 차이** — 관측 scope 는 노드 크기 · 밀도를 싣지만, 블록이 읽는 State 는
 * 관측 시점의 값이다. 관측 뒤에 바뀌는 State 로 clip 을 켜는 블록(예: 어떤 모드에서만 `clip = true`)은 그 순간의 값만
 * 보인다. 이 사각은 KDoc 명기로만 처분한다 — 블록이 clip 을 State 에 기대어 켜는 형태를 들일 때는 소비 가드가 그 State 의
 * 양쪽 값에서 관측하는 레그를 함께 둔다.
 *
 * # 양성 대조 레그가 필요한 이유 (소비 가드가 지목하는 채택 사유)
 *
 * 이 봉인은 순회·판정불능 분기·실패 메시지 조립을 자체 보유하므로, 얇은 wrapper 인 인접 선례
 * ([assertNoDrawInvalidationIsolation])와 달리 **단언 본체 자신이 조용히 죽을 수 있다** — 조건
 * 반전이나 잘못된 필드 검사로 이 함수가 더는 throw 하지 않게 되면 상시 단언은 영구 GREEN 이 된다.
 * [collectAncestorClipObservations] 의 검출만 확인하는 대조로는 그 유형을 잡지 못하므로, 소비
 * 가드의 양성 대조 레그는 **판별자 검출과 단언 본체의 실제 FAIL·체인 열거를 같은 실행 안에서
 * 함께** 확인한다. 판정불능 분기도 스스로 세운 안전망이라 실행되는 시나리오가 없으면 조용히
 * 죽으므로, 세로 가드가 그 분기의 대조 레그를 단독 소유한다(공용 분기의 생존 증명이라 파일마다
 * 반복하지 않는다).
 *
 * # Compose UI 버전 전제 — 이 파일의 관측면 결합만
 *
 * 이 절은 이 파일의 관측면 결합만 소유한다(일반 버전 전제의 재서술이 아니다). `getModifierInfo()`
 * 조상 순회의 일반 도달성 전제는 [isDrawInvalidationIsolationElement] 가 있는
 * `DrawInvalidationIsolationAssertions.kt` 의 "Compose UI 버전 전제" 절이 이미 소유하므로 여기서
 * 재서술하지 않는다. 이 파일이 새로 결합하는 것은 `InspectableValue.inspectableElements` 가 clip
 * 프로퍼티를 싣는 형태(이름 "clip", 값 `Boolean`), 람다형 원소가 블록을 싣는 형태(이름 "block", 값
 * `(GraphicsLayerScope) -> Unit`)와 `GraphicsLayerElement.toString()` 이 `", clip="` + boolean 을 잇는 형식뿐이다 —
 * 셋 다 Compose UI 1.7.3(Compose BOM 2024.09.03) 기준 바이트코드 실측이다. BOM 상향 시 이 결합이 유지되는지 재확인한다 — 재확인의 방아쇠는 각 소비 가드가 같은
 * 실행 안에 두는 양성·판정불능 대조 레그다.
 */
fun assertNoClipOwningAncestors(nodeLabel: String, node: SemanticsNode) {
    val observations = collectAncestorClipObservations(node)
    assertWithMessage(
        "$nodeLabel 의 조상 관측 창이 비어 있다(조상 0) — 위반 목록도 항상 비어 봉인 단언이" +
            " 공허하게 통과한다. 대상 노드가 root 로 바뀌었거나 태그가 다른 노드를 가리킬 수 있다."
    ).that(observations).isNotEmpty()

    val violating = observations.filter {
        it.clipOwningElements.isNotEmpty() || it.indeterminateElements.isNotEmpty()
    }
    val chain = observations.joinToString(separator = "\n") { observation ->
        buildString {
            append("  ").append(observation.nodeDescription)
            if (observation.clipOwningElements.isNotEmpty()) {
                append(" clip표명=").append(observation.clipOwningElements)
            }
            if (observation.indeterminateElements.isNotEmpty()) {
                append(" 판정불능=").append(observation.indeterminateElements)
            }
        }
    }
    val dispositions = buildList {
        if (violating.any { it.clipOwningElements.isNotEmpty() }) {
            add("clip 을 표명한 조상이 발견됐다 — $nodeLabel 콘텐츠가 이 조상의 clip 면으로 선절단될 수 있다")
        }
        if (violating.any { it.indeterminateElements.isNotEmpty() }) {
            add("판정 불능 — 람다형 graphicsLayer 조상의 블록을 관측 scope 에서 실행하지 못했다(예외 · 블록 부재). 조상 체인 검토 후 처분하라")
        }
    }
    assertWithMessage(
        "$nodeLabel 의 조상 clip 봉인이 깨졌다 — ${dispositions.joinToString(" / ")}" +
            "\n조상 체인(depth 순, root 방향):\n$chain"
    ).that(violating).isEmpty()
}

/**
 * 대상 [node] 의 조상 clip 소유 집합이 정확히 `{`[allowedTagNode]`}` 하나여야 한다는 등호 단언
 * (포함형 배격) — [assertNoClipOwningAncestors] 의 "조상 clip 소유 0" 명제를 "조상 clip 소유는
 * 정확히 이 한 노드뿐" 으로 일반화한 자매 단언이다.
 *
 * 콘텐츠 캔버스 노드 extent 예산 절사 발동 구간에서, 절사 자체가 새로운 clip 조상을 만들지 않고
 * (`wrapContentSize`/`requiredSize`/`size` 는 clip 을 표명하지 않는 layout 전용 원소다) 여전히
 * viewport clip(`VIEWPORT_BOX`, `clipToBounds()`) 만이 대상 노드 콘텐츠를 자를 수 있다는 것을
 * 봉인한다 — 절사가 clip 소유 구조를 조용히 바꾸면(예: 절사 구현이 실수로 또 다른 조상에
 * `clipToBounds()`를 얹으면) 이 등호가 즉시 깨진다.
 *
 * [allowedTagNode] 의 판별 키는 값(clip 표명)이 아니라 신원(`semanticsId`)이다 —
 * [collectAncestorClipObservations] 가 순회하는 조상 [LayoutInfo][androidx.compose.ui.layout.LayoutInfo]
 * 체인 원소는 testTag 문자열을 직접 노출하지 않으므로(`getModifierInfo()` 는 modifier 원소만
 * 나열한다), 호출부가 `composeTestRule.onNodeWithTag(...).fetchSemanticsNode()` 로 미리 얻은
 * [allowedTagNode] 의 [SemanticsNode.getLayoutInfo] `.semanticsId` 를 신원 앵커로 받는다 —
 * 같은 [LayoutNode][androidx.compose.ui.node.LayoutNode] 를 가리키는 두 [SemanticsNode] 인스턴스
 * (조상 순회로 얻은 것과 `onNodeWithTag` 로 얻은 것)는 같은 semanticsId 를 낸다.
 *
 * @param nodeLabel 실패 메시지에 싣는 대상 [node] 서술(예: "CONTENT_ANCHOR").
 * @param node 조상 clip 소유 집합을 검사할 대상 노드.
 * @param allowedTagLabel 실패 메시지에 싣는 [allowedTagNode] 서술(예: "VIEWPORT_BOX").
 * @param allowedTagNode clip 을 소유해도 되는 유일한 조상 노드(그 자신을 조회한 [SemanticsNode]).
 */
fun assertOnlyClipOwningAncestorIs(
    nodeLabel: String,
    node: SemanticsNode,
    allowedTagLabel: String,
    allowedTagNode: SemanticsNode
) {
    val allowedSemanticsId = allowedTagNode.layoutInfo.semanticsId
    val observations = collectAncestorClipObservations(node)
    assertWithMessage(
        "$nodeLabel 의 조상 관측 창이 비어 있다(조상 0) — 위반 목록도 항상 비어 봉인 단언이" +
            " 공허하게 통과한다. 대상 노드가 root 로 바뀌었거나 태그가 다른 노드를 가리킬 수 있다."
    ).that(observations).isNotEmpty()

    val indeterminate = observations.filter { it.indeterminateElements.isNotEmpty() }
    val chain = observations.joinToString(separator = "\n") { observation ->
        buildString {
            append("  ").append(observation.nodeDescription)
            if (observation.clipOwningElements.isNotEmpty()) {
                append(" clip표명=").append(observation.clipOwningElements)
            }
            if (observation.indeterminateElements.isNotEmpty()) {
                append(" 판정불능=").append(observation.indeterminateElements)
            }
        }
    }
    assertWithMessage(
        "$nodeLabel 의 조상에 판정 불능(블록을 실행하지 못한 람다형 graphicsLayer) 원소가 있다 — clip 값을 몰라" +
            " 아래 등호 단언이 신뢰할 수 없다. 조상 체인 검토 후 처분하라.\n조상 체인(depth 순, root" +
            " 방향):\n$chain"
    ).that(indeterminate).isEmpty()

    val owningIds = observations
        .filter { it.clipOwningElements.isNotEmpty() }
        .map { it.semanticsId }
        .toSet()
    assertWithMessage(
        "$nodeLabel 의 조상 clip 소유 집합이 {$allowedTagLabel} 정확히 하나가 아니다 — " +
            "실측 소유 집합(semanticsId)=$owningIds, 기대={$allowedSemanticsId}($allowedTagLabel)." +
            " 포함형(⊂)이 아니라 등호를 요구한다 — 절사 도입이 새 clip 조상을 만들었거나," +
            " $allowedTagLabel 자신의 clip 결선이 소실됐을 수 있다.\n조상 체인(depth 순, root 방향):\n$chain"
    ).that(owningIds).isEqualTo(setOf(allowedSemanticsId))
}

private enum class ClipClassification { CLIP_OWNING, INDETERMINATE, INERT }

private data class ClipElementDescriptor(
    val inspectorName: String,
    val classification: ClipClassification,
    val detail: String
)

/**
 * 원소 판별식 — [assertNoClipOwningAncestors] KDoc 의 "판별 축 반전 사유"·"사각 열거" 절을 그대로
 * 구현한다.
 * 1. `InspectableValue.inspectableElements` 에 `name == "clip" && value == true` 가 있으면
 *    clip family 전원(파라미터형 `graphicsLayer(clip=true)`·`clipToBounds()`·`clip(shape)`)이
 *    걸린다 — [CLIP_OWNING].
 * 2. `InspectableValue` 미구현 원소는 `toString()` 의 `", clip=true"` 폴백으로 판별한다 — 1.7.3
 *    에서 clip 가능 원소는 전부 `ModifierNodeElement`(= `InspectableValue`)라 실질 도달이 없다
 *    (버전 전제 절에 귀속).
 * 3. inspector 이름이 "graphicsLayer" 인데 "clip" 프로퍼티가 없으면(= `BlockGraphicsLayerElement`,
 *    람다형) "block" 프로퍼티의 람다를 [ClipObservationGraphicsLayerScope]([nodeSize] · [density] · [fontScale] — 그
 *    조상 노드의 값)에서 실행해 `clip` 이 참이면 [CLIP_OWNING], 거짓이면 [INERT]. 실행이 예외를 던지거나 "block" 이
 *    함수가 아니면 [INDETERMINATE] — 보수적으로 판정불능 처리한다.
 * 4. 그 밖은 [INERT].
 */
private fun classifyClipElement(
    modifier: Modifier,
    nodeSize: Size,
    density: Float,
    fontScale: Float
): ClipElementDescriptor {
    val inspectableValue = modifier as? InspectableValue
    if (inspectableValue == null) {
        val text = modifier.toString()
        return if (text.contains(CLIP_TRUE_TOSTRING_FALLBACK)) {
            ClipElementDescriptor(
                inspectorName = modifier.javaClass.simpleName,
                classification = ClipClassification.CLIP_OWNING,
                detail = "$text(폴백 판별 — InspectableValue 미구현)"
            )
        } else {
            ClipElementDescriptor(modifier.javaClass.simpleName, ClipClassification.INERT, text)
        }
    }
    val inspectorName = inspectableValue.nameFallback ?: modifier.javaClass.simpleName
    val clipProperty = inspectableValue.inspectableElements.firstOrNull { it.name == CLIP_PROPERTY_NAME }
    return when {
        clipProperty != null && clipProperty.value == true ->
            ClipElementDescriptor(inspectorName, ClipClassification.CLIP_OWNING, "$inspectorName(clip=true)")
        clipProperty != null ->
            ClipElementDescriptor(inspectorName, ClipClassification.INERT, "$inspectorName(clip=false)")
        inspectorName == GRAPHICS_LAYER_INSPECTOR_NAME ->
            classifyBlockGraphicsLayer(inspectorName, inspectableValue, nodeSize, density, fontScale)
        else -> ClipElementDescriptor(inspectorName, ClipClassification.INERT, inspectorName)
    }
}

/** 람다형 graphicsLayer 의 블록을 관측 scope 에서 실행해 clip 값으로 분류한다 — [classifyClipElement] 3항. */
private fun classifyBlockGraphicsLayer(
    inspectorName: String,
    inspectableValue: InspectableValue,
    nodeSize: Size,
    density: Float,
    fontScale: Float
): ClipElementDescriptor {
    @Suppress("UNCHECKED_CAST")
    val block = inspectableValue.inspectableElements
        .firstOrNull { it.name == BLOCK_PROPERTY_NAME }?.value as? Function1<GraphicsLayerScope, Unit>
        ?: return ClipElementDescriptor(
            inspectorName = inspectorName,
            classification = ClipClassification.INDETERMINATE,
            detail = "$inspectorName(clip · block 프로퍼티 부재 — 판정불능)"
        )
    val scope = ClipObservationGraphicsLayerScope(nodeSize, density, fontScale)
    try {
        block(scope)
    } catch (e: Exception) {
        return ClipElementDescriptor(
            inspectorName = inspectorName,
            classification = ClipClassification.INDETERMINATE,
            detail = "$inspectorName(블록 실행 실패 ${e.javaClass.simpleName} — 판정불능, 람다형 graphicsLayer)"
        )
    }
    return if (scope.clip) {
        ClipElementDescriptor(inspectorName, ClipClassification.CLIP_OWNING, "$inspectorName(블록 실행 clip=true)")
    } else {
        ClipElementDescriptor(inspectorName, ClipClassification.INERT, "$inspectorName(블록 실행 clip=false)")
    }
}

/**
 * 람다형 graphicsLayer 블록의 clip 관측 scope — 실제 layer 갱신이 블록에 싣는 노드 크기 · 밀도를 싣는다(공개 팩토리
 * `GraphicsLayerScope()` 의 scope 는 `size` 가 지정되지 않아, 크기에 기대어 clip 을 정하는 블록을 다르게 관측한다).
 * 나머지 속성의 초기값은 layer 의 기본값이다.
 */
internal class ClipObservationGraphicsLayerScope(
    override val size: Size,
    override val density: Float,
    override val fontScale: Float
) : GraphicsLayerScope {
    override var scaleX: Float = 1f
    override var scaleY: Float = 1f
    override var alpha: Float = 1f
    override var translationX: Float = 0f
    override var translationY: Float = 0f
    override var shadowElevation: Float = 0f
    override var rotationX: Float = 0f
    override var rotationY: Float = 0f
    override var rotationZ: Float = 0f
    override var cameraDistance: Float = DefaultCameraDistance
    override var transformOrigin: TransformOrigin = TransformOrigin.Center
    override var shape: Shape = RectangleShape
    override var clip: Boolean = false
}
