package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * `EditorScreenHost` 의 호스트 경계 인셋 소비 신고 결선 존재를 소스 구조로 봉인하는 게이트
 * (§6.7 폴백 T5′ — 구조 게이트).
 *
 * # 배경 — 왜 소스 텍스트 게이트인가
 *
 * `EditorInsetSingleCountGuardTest`(실 `EditorScreenHost` 조립 + Robolectric 인셋 주입 +
 * 4변 오라클) 로 이 결선의 **행동** 을 실측하는 시도가 이 Stage 에서 있었으나, 실 Koin DI
 * 그래프(`dataModule`/`domainModule`/`presentationModule`/`viewModelModule`) 를 통해
 * `produceState`+`withContext(Dispatchers.IO)` 안에서 `DnoteDocumentSerializer.deserialize`
 * (manifest+document 순차 `Json.decodeFromStream` 후 `DocumentValidator.validate`) 를 호출하면,
 * `androidx.compose.ui.test.junit4.createComposeRule` 하네스가 `android.view.ViewRootImpl.
 * CalledFromWrongThreadException` → `SlotTable` 손상(`ArrayIndexOutOfBoundsException`) 순으로
 * 재현 가능하게 실패한다(14 회 이상의 격리 실측 — Stage Worklog 채록). 격리 결과:
 * - `produceState`+`Dispatchers.IO` 만(실 작업 없음, `Thread.sleep` 최대 2000ms 포함) — 안전
 * - `Json.decodeFromStream<Document>` 단독, `Json.decodeFromStream<DnoteManifest>` 단독,
 *   `DocumentValidator.validate` 단독 — 각각 안전
 * - manifest decode + document **decode**(= `Document.createEmpty()` 아님) + validate 를
 *   **함께** 실행 — 재현 가능하게 실패 (Koin 경유 여부 무관)
 *
 * 이는 이 이슈의 fix 대상(`EditorScreenHost.kt:272` 의 인셋 소비 결선)과 **무관한** 별도의
 * Robolectric/Compose/coroutines/kotlinx-serialization 환경 상호작용이다 — 결함 원인이
 * `EditorScreenHost`/`EditorScreen` 의 인셋 처리 로직이 아니라 `EditorScreenHost` 의 문서 로드
 * 경로(§6.5 조립 사다리가 전제한 실 DI 조립 자체)에 있으므로, Planning §6.7 폴백 발동 조건
 * 2 항("Stage 2 조립 불성립 — 실 호스트가 Robolectric 에서 구동 불가")에 해당한다고 판정했다.
 *
 * # 오라클 성격
 *
 * "호스트 경계에 인셋 소비 신고 결선이 **존재하는가**" 만 구조적으로 잰다 — denylist 가 아니라
 * `.padding(padding)` 직후 `.consumeWindowInsets(padding)` 이 이어지는 **형태** 매칭이므로,
 * 결선을 지우거나 다른 표현(예: 상수 padding 으로 치환)으로 퇴화시키면 매칭이 깨진다. 4변
 * 소거의 **기하 실측**(콘텐츠 원점 top/left/right/bottom 이 실제로 단일 계상되는가)은 이
 * 게이트의 책임이 아니다 — 그 책임은 T2′(instrumented, `EditorScreenHostInsetSingleCountDeviceTest`)
 * 가 분담한다. 단독 GREEN 을 AC3 충족으로 계상하지 않는다(Planning D3 (b)).
 *
 * @see EditorScreenHostInsetSingleCountDeviceTest T2′ — 실기기 기하 실측 (실행은 Phase 경계 실기기 세션)
 */
class EditorScreenHostInsetConsumptionStructuralGateTest {

    private val editorScreenHostSource: String by lazy { File(EDITOR_SCREEN_HOST_SOURCE_PATH).readText() }

    @Test
    fun editorScreenHostImportsConsumeWindowInsets() {
        assertWithMessage(
            "EditorScreenHost.kt 가 androidx.compose.foundation.layout.consumeWindowInsets 를" +
                " import 하지 않는다 — 호스트 경계 인셋 소비 신고 결선이 없다"
        ).that(editorScreenHostSource)
            .contains("import androidx.compose.foundation.layout.consumeWindowInsets")
    }

    /**
     * `EditorScreen(` 호출부에 넘기는 `modifier` 체인에서 `.padding(padding)` 직후(공백/개행
     * 허용) `.consumeWindowInsets(padding)` 가 이어지는 구조적 형태를 단언한다.
     */
    @Test
    fun editorScreenModifierChainConsumesPaddingImmediatelyAfterApplyingIt() {
        val chainPattern = Regex(
            """\.padding\(\s*padding\s*\)\s*\n?\s*\.consumeWindowInsets\(\s*padding\s*\)"""
        )
        assertWithMessage(
            "EditorScreenHost.kt 의 modifier 체인에서 .padding(padding) 직후" +
                " .consumeWindowInsets(padding) 결선이 발견되지 않는다 — 호스트 경계 소비 신고" +
                " 누락(DOCUNOTE-221 중첩 Scaffold 인셋 이중 계상 회귀). 소스:\n$editorScreenHostSource"
        ).that(chainPattern.containsMatchIn(editorScreenHostSource)).isTrue()
    }

    private companion object {
        private const val EDITOR_SCREEN_HOST_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt"
    }
}
