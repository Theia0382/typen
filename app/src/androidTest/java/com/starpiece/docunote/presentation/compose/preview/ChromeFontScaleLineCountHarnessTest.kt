package com.starpiece.docunote.presentation.compose.preview

import android.app.UiAutomation
import android.content.Context
import android.content.res.Configuration
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.fontscaling.FontScaleConverterFactory
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.application.viewstate.FormattingViewState
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.shape.model.LineStyle
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.compose.toolbar.DrawTab
import com.starpiece.docunote.presentation.compose.toolbar.InsertTab
import com.starpiece.docunote.presentation.compose.toolbar.LayoutTab
import com.starpiece.docunote.presentation.compose.toolbar.ToolbarPanel
import com.starpiece.docunote.presentation.compose.toolbar.ToolbarRenderingState
import com.starpiece.docunote.presentation.input.InputMode
import org.junit.AfterClass
import org.junit.Before
import org.junit.BeforeClass
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.junit.runners.model.Statement
import java.io.File
import kotlin.math.abs

/**
 * D88=B — `ChromeFontScaleLineCounts` 행의 lineCount(fs) truth 를 실기기 계측으로 채취하는
 * androidTest 하니스. D89=A 에 따라 이 하니스는 전 29행 중 **`ANDROID_TEST_ROW_IDS` 18행**만
 * 측정·기록한다 — `CONFIRMED_ROW_IDS` 2행(`tabs.insert`/`tabs.layout`)은 실기기 screencap
 * 재관측으로 확정됐고(축① 대조 기준으로 이 하니스가 계속 계측한다), `MANUAL_CAPTURE_ROW_IDS`
 * 9행은 실기기 세션에서 사용자 목시 캡처로 별도 확정한다.
 *
 * # fs 변이(D88=B) — shell 전역 `settings put system font_scale`, LocalDensity override 폐지
 *
 * 이 하니스는 [FontScaleShellMutationRule] 이 `UiAutomation.executeShellCommand("settings put
 * system font_scale <값>")` 으로 **전역** font_scale 을 변이한다 — fixture 는 `LocalDensity` 를
 * override 하지 않고 실제(전역 변이가 반영된) ambient 밀도를 그대로 사용한다.
 *
 * ## Activity/composition 반영 확인 — 3단 게이트
 *
 * 프로세스 전역 `Resources.Configuration`(측정 대상 [Context] 가 [InstrumentationRegistry]
 * `targetContext`) 이 변이를 반영했다는 사실이, 그 시점에 이미 **살아있는** `Activity` 인스턴스가
 * 동일 변이를 반영했다는 사실을 보장하지 않는다 — 개별 `Activity` 는 자신이 attach 될 때의
 * `Configuration` 스냅샷을 들고 있고, 시스템 config-change 콜백 전달은 비동기다. 이 간극(stale
 * Activity racing)을 좁히기 위해 [FontScaleShellMutationRule] 은 세 단계로 확인한다:
 *
 * 1. [waitForGlobalFontScaleReflected] — 전역(프로세스) `Resources.Configuration.fontScale` 이
 *    목표값에 도달할 때까지 폴링 대기.
 * 2. `composeTestRule.activityRule.scenario.recreate()` — (1) 확인 이후, 호스트 `Activity` 를
 *    강제 재생성한다. 재생성된 `Activity` 는 그 시점의 시스템 `Configuration` 을 다시 읽으므로,
 *    선행 launch 시점이 변이 반영 이전이었는지 여부와 무관하게 최신 값을 보장받는다.
 * 3. [waitForActivityFontScaleReflected] — 재생성된 `Activity` 자신의
 *    `activity.resources.configuration.fontScale` 이 목표값에 도달했는지 `ActivityScenario.onActivity`
 *    로 직접 폴링 확인.
 *
 * 이 세 단계가 모두 통과한 뒤에야 `@Test` 메서드 본문(fixture `setContent`)이 실행된다 —
 * [FontScaleShellMutationRule] 이 [composeTestRule] 을 감싸는 순서(아래 KDoc 참고)가 이를 강제한다.
 *
 * fixture 컴포지션 내부에서는 [CaptureInTreeWitness]/[waitForInTreeWitnessMatch] 가 네 번째
 * 확인을 더한다 — `LocalDensity.current.fontScale` 이 목표값과 일치할 때까지 `waitForIdle()` 을
 * 반복 재시도하고(타임아웃 시 fail-loud), 이후에야 [lineCountOfText]/[lineCountOfTag] 로 실제
 * 측정을 진행한다. 이 네 겹 확인(전역 Resources → Activity 재생성 → Activity Resources →
 * in-tree composition)이 D88=B 의 configuration 동기화 게이트다.
 *
 * 원본 font_scale 은 [saveOriginalFontScale]([BeforeClass])에서 저장하고
 * [restoreOriginalFontScale]([AfterClass])에서 반드시 원복한다 — JUnit4 는 `@AfterClass` 메서드
 * 전건을 개별 try/catch 로 실행하므로([writeJsonResults] 가 던져도) 원복은 실패 중단 경로에서도
 * 보장된다.
 *
 * # fixture — `Modifier.width(FIXTURE_WIDTH_DP.dp)` 폭 SSoT
 *
 * [ChromeFontScaleLineCountProbeTest] 그룹 1~3(Robolectric)을 이식하고, RT-1 [ToolbarPanel] 실
 * 컴포저블을 신규 호스팅해 HOME/DRAW/INSERT/LAYOUT 4탭 라벨을 계측한다. lineCount 오라클은
 * probe 와 동일한 실 노드 `GetTextLayoutResult.lineCount` 다. 이식은 fixture 컴포저블과 조회
 * 헬퍼에 한정한다 — probe `assertCell` 의 표 값 커플링(특히 `measured == 1` 환경 불변식)은
 * 이식하지 않는다. 이 하니스는 측정값을 **기록만** 한다(표 대조는 하지 않는다 — androidTest
 * 소스셋은 `ChromeFontScaleLineCounts` 를 참조할 수 없다).
 *
 * ## 폭 SSoT 와 소스셋 경계
 *
 * androidTest 는 Robolectric qualifiers 통제가 없어 미구속 fixture 는 액티비티 전폭으로
 * 측정된다. 이 하니스는 probe 와 동일한 `TOOLBAR_WIDTH_DP`(240.0,
 * `DesignPreviewChromeMockupGenerator.kt`) 를 [FIXTURE_WIDTH_DP] 로 손전사해 폭을 명시
 * 구속한다. androidTest ↔ test 소스셋 사이에는 공유 배선이 전무해(`sourceSets`/`srcDir`/
 * `testFixtures` 선언 0건) 이 값을 상수 참조로 파생할 수 없다 — 대신
 * `ChromeFontScaleHarnessSourceDriftGateTest`(test 소스셋)가 이 파일의 소스 텍스트를
 * 구조적 정규식으로 파싱해 [FIXTURE_WIDTH_DP]·[FS_TOKENS]/[FS_VALUES]·[ANDROID_TEST_ROW_IDS]/
 * [MANUAL_CAPTURE_ROW_IDS]/[CONFIRMED_ROW_IDS] 를 `TOOLBAR_WIDTH_DP`(internal)·
 * `DesignPreviewProfile.FONT_SCALES`·`ChromeFontScaleLineCounts.table` 키 집합과 tolerance 0
 * 으로 대조한다(R11 — 이탈은 즉시 RED). **교정 통과 목적의 fixture 폭·패딩 조정 금지** — 불일치는
 * 표 patch 가 아니라 사용자 보고 후 처분 대상이다.
 *
 * # positive control — 측정 채널 생존 + fs 반영 증거
 *
 * 표 잠정값이 전건 1 이므로, 채널이 죽은 채(폭 과대·wrap 미발생 호스팅) HARNESS 로 승격되면
 * placeholder 와 동일 값인데 provenance 만 승격되는 false-green 이 성립한다. 각 fixture(RT-1·
 * 그룹 1~3, [POSITIVE_CONTROL_TEXT] 2자 + [POSITIVE_CONTROL_WIDTH_DP] 좁은 폭 노드)는 fs 경계
 * 민감형 강제 wrap 대조 노드를 함께 호스팅해, fs=0.8 에서 1줄·fs=2.0 에서 ≥2줄을 각 fixture
 * 서브트리에서 직접 단언한다([assertPositiveControlBoundary]).
 *
 * # in-tree 주입 도달 단언
 *
 * [assertGlobalFontScaleMutationApplied] 는 fixture 렌더 **이전**에 이 프로세스 전역
 * `Configuration.fontScale` 이 목표값에 도달했음을 확인하지만, 그 값이 실제로 fixture
 * **컴포지션 내부**(ambient `LocalDensity`)에 도달했는지는 별도로 증명해야 한다.
 * [CaptureInTreeWitness] 가 각 fixture 트리 내부에서 `LocalDensity.current.fontScale` 과 대표
 * sp 1건([WITNESS_SAMPLE_SPS] 첫 값)의 sp→dp 값을 읽고, [waitForInTreeWitnessMatch] 가 그 값이
 * 목표 토큰과 일치할 때까지 `waitForIdle()` 을 반복 재시도한 뒤(타임아웃 시
 * [assertInTreeWitnessMatchesInjection] 이 fail-loud) 측정으로 넘어간다 — `Activity` 재생성
 * 직후 첫 컴포지션 프레임이 아직 최신 밀도를 완전히 반영하지 못한 경우를 흡수한다.
 *
 * # 교정 게이트 — witness 2축
 *
 * - **축① lineCount** — RT-1 fixture 의 `tabs.insert`/`tabs.layout` 계측값을, 실기기 재관측으로
 *   확인된 fs 9토큰 전건([OBSERVED_INSERT_CURVE]/[OBSERVED_LAYOUT_CURVE] — density 280,
 *   Material3 `Tab` 라벨 슬롯 좌우 16dp 패딩으로 60dp 탭의 실효 폭이 28dp 임을 반영, `tabs.insert`
 *   는 fs=1.0→2줄·fs=1.15→3줄, `tabs.layout` 은 fs=1.0/1.15 모두 3줄 — 두 탭의 접힘 수가 서로
 *   달라 탭별 곡선으로 분리)에 대해 정확값으로 대조한다. `ChromeFontScaleLineCounts` 표의
 *   `tabs.insert`/`tabs.layout` 셀과 같은 원천(LAYOUT 탭 라벨 줄수 캡처 세션)이라, 표가 후속에
 *   정정되면 `ChromeFontScaleHarnessSourceDriftGateTest`(test 소스셋)가 두 리터럴 사이 이탈을
 *   즉시 RED 로 잡는다. 그 외 측정 18행은 [isLineCountCurveNonDecreasing] 이 9 fs 토큰 전 구간의
 *   lineCount 곡선이 fs 증가에 따라 비감소(non-decreasing)함을 구조적으로 검증한다 — 정확한
 *   줄바꿈 경계를 모르는 행에서도 Activity 재생성 경합 등으로 곡선이 역행하는 결함을 잡아낸다.
 * - **축② 연속 수치(선형/비선형 판별)** — [verifyContinuousAxis] 가 대표 sp 4건
 *   ([WITNESS_SAMPLE_SPS]) × 9 fs 토큰 = 36건을, 값 SSoT 와 동일한 2분기 사상
 *   ([expectedSpToDp] — `isNonLinearFontScalingActive` 판정 위임, `DesignPreviewProfile.kt:
 *   83-96` 과 동형 산식)과 tolerance 0.01dp 로 대조한다. 이 축은 `Density(context.
 *   createConfigurationContext(...))` 로 각 fs 값의 **순수 sp→dp 변환 산식**을 검증하는
 *   계산이며 `setContent` 를 호출하지 않는다.
 * - **채택 기준**: 축① 관측 9토큰(tabs.insert/tabs.layout 각) 전건 일치 AND 측정 20행 전건의
 *   곡선 단조 비감소 AND 축② 36/36 전건 일치. 하나라도 불일치 시 채취 중단 — [HarnessResults] 가
 *   실패를 기록하고, [writeJsonResults] 가 완료성 검사에서 이를 감지해 JSON 을 기록하지 않는다
 *   (fail-loud, 부분 산출 금지).
 *
 * ## JSON `witness.lineCountAxis` 는 `body` 의 사본이다(구조 공시)
 *
 * [buildResultJson] 이 emit 하는 `witness.lineCountAxis`(`tabs.insert`/`tabs.layout` 두 행)와
 * `body` 의 같은 두 행은 이 클래스의 같은 [rt1] 실행에서 얻은 **동일 계측값**을 두 JSON 필드에
 * 나눠 기록한 것이다 — 서로 다른 원천이 아니다. 그래서 `ChromeFontScaleHarnessJsonZipGateTest`
 * 가 JSON 내부에서 `witness.lineCountAxis` 를 표와 대조하는 테스트는 "JSON 저작이 자기
 * 일관됐는가"를 확인할 뿐, 이 하니스의 계측 자체가 실제로 옳은지를 독립적으로 담보하지 않는다.
 * 그 독립 축은 이 파일의 [OBSERVED_INSERT_CURVE]/[OBSERVED_LAYOUT_CURVE] **소스 리터럴**을
 * `ChromeFontScaleHarnessSourceDriftGateTest`(test 소스셋)가 표와 대조하는 축이다 — 그 리터럴은
 * 실기기 screencap 재관측으로 이 JSON 산출 경로와 완전히 독립적으로 작성됐다.
 *
 * ## 선행 실행의 구조 강제
 *
 * `@Before`([verifyCalibrationBeforeCollection])가 축②를 매 테스트 실행 전 전량
 * 재검증한다(순수 계산 — [Context] 만 필요, 컴포지션 불요이므로 `setContent` 1회 제약과
 * 무관하다). 축①은 RT-1 fixture 호스팅이 필요해(순수 계산 불가) `@Before` 에서 직접 재계측할
 * 수 없다 — 대신 `@FixMethodOrder(NAME_ASCENDING)` 로 RT-1 테스트(`aRt1_*`)가 그룹
 * 테스트(`bGroup1_*`/`cGroup2_*`/`dGroup3_*`)보다 먼저 실행되도록 강제하고, RT-1 테스트 자신이
 * 계측 직후 축①을 단언해 [HarnessResults] 에 결과를 기록하며, 이후 모든 테스트의 `@Before`
 * 는 그 기록이 실패였으면 즉시 차단한다.
 *
 * # 조회 헬퍼 구조 단언 — 병합 노드 오검출 차단
 *
 * [lineCountOfText]/[lineCountOfTag]/[boxHeightPxOfText] 는 모두 `useUnmergedTree = true` 로
 * 질의한다 — 병합 트리 질의는 `mergeDescendants` 조상 노드(예: 선택 가능한 Row)를 반환할 수
 * 있고, 그 노드는 자식 텍스트가 합쳐진 하나의 semantics 노드라 개별 텍스트 조회 의도와 어긋난다.
 * 두 구조 단언이 이 오검출을 fail-loud 로 잡는다: ① [assertSingleTextLayoutResult] — 조회된
 * 노드의 `GetTextLayoutResult` 액션이 정확히 1건의 [TextLayoutResult] 를 반환하는지(병합 노드는
 * 자식 수만큼 반환할 수 있다) ② [assertQueriedNodeOwnTextMatches] — 조회된 노드 자신의
 * [SemanticsProperties.Text] 가 질의 문자열과 정확히 같은지(병합 노드는 자식 텍스트가 이어붙어
 * 질의 문자열과 달라진다). 두 단언 모두 개별 텍스트를 올바르게 가리키는 정상 경로에서는 항상
 * 참이라 회귀 감지 전용이다.
 *
 * # 박스 높이 계측 축
 *
 * [boxHeightPxOfText]/[boxHeightPxOfTag] 는 조회 노드의 `size.height`(px, layout 박스 높이 —
 * ascent/descent 만 보는 `TextLayoutResult` 와 달리 패딩을 포함한 실제 배치 높이)를 그대로
 * 반환한다. [BoxHeightAxisProbe] 가 [BOX_HEIGHT_SP_SLOT_IDS] 5슬롯([MaterialTheme] typography
 * 대표 롤 — labelSmall(11sp)/bodySmall(12sp)/bodyMedium(14sp)/bodyLarge(16sp)/
 * headlineSmall(24sp), fontSize 축이 쓰는 고유 sp 값 전 우주)을 [rt1] 컴포지션에 동거 호스팅해
 * fs 9토큰 전 구간의 단일 줄 박스 높이를 채취하고, [group1] 은 [Group1Tab.DRAW] 상태에서
 * 기존 다중 줄 후보 행([BOX_HEIGHT_MULTILINE_ROW_IDS] — `draw.switch0.subtitle`/
 * `draw.switch4.subtitle`, 라틴·숫자·괄호 혼재 문자열 포함)의 박스 높이를 lineCount 와 동일
 * 노드에서 병행 채취한다. `size` 는 일반적으로 표시 여부와 무관하지만, 조회 노드가 뷰포트
 * 스크롤 가시 영역 밖이면 0 이하로 측정될 수 있다는 사실이 실기기 재현으로 확인됐다 — [rt1]
 * 은 `ToolbarPanel` 과 [BoxHeightAxisProbe] 가 동거 stacked 호스팅돼 fs 확대 시 뒤이은 sp
 * 슬롯이 밀려날 수 있고, [group1] 의 `DrawTab` 다중 줄 후보 행도 같은 위험을 공유한다. 두
 * 컴포지션 모두 `verticalScroll` 로 감싸고, [boxHeightPxOfText]/[boxHeightPxOfTag] 가
 * `performScrollTo()` → `assertIsDisplayed()` → 측정값 0 이하 배제 순서로 동형 가드한다.
 *
 * # 그리드 행 수 계측 축
 *
 * [measureShapeGridRowCount] 는 [group1] 이 [Group1Tab.INSERT] 상태에서 호스팅하는 실
 * `InsertTab` 도형 타입 그리드([SHAPE_TYPE_LABELS] 6개 라벨)의 `boundsInRoot.top` 을
 * [shapeGridLabelTop] 으로 라벨별로 읽어 근접 그룹으로 묶어 행 수를 구조적으로 산정한다(같은
 * 행의 버튼은 높이가 같아 top 이 실질적으로 같다 — 라벨 사이 간격이 [ROW_GROUPING_EPSILON_PX]
 * 를 넘으면 다른 행으로 판정). fs 가 커지면 버튼 폭이 넓어져 `FlowRow(maxItemsInEachRow = 3)`
 * 의 실제 줄바꿈 수가 바뀌므로, 이 축은 fs 9토큰의 행 수만 채취한다(열 배치는 dp 공간에서
 * 결정되므로 밀도 축은 불요). `maxItemsInEachRow = 3` 은 라벨 6개를 폭과 무관하게 최소
 * [MIN_SHAPE_GRID_ROWS](=ceil(6/3)=2)행으로 강제 wrap 하는 구조 하한이라,
 * [measureShapeGridRowCount] 는 이 하한 미달을 즉시 fail-loud 한다.
 *
 * 6개 라벨의 `top` 은 **같은 스크롤 상태**에서 비교해야 유효하다 — 라벨마다 개별
 * `performScrollTo()` 를 호출하면 그 사이 스크롤 오프셋이 바뀌어 절대 `top` 비교가
 * 무의미해진다는 사실이 실기기 재현으로 확인됐다(3탭 균등 분할 뷰포트에서 그리드가 분할
 * 창보다 커지는 fs 부터 행 수가 1로 붕괴). [scrollShapeGridIntoView] 가 그리드를 **1회만**
 * 가시 영역에 들이고, [shapeGridLabelTop] 은 추가 스크롤 없이 그 상태에서 6개 라벨 전부를
 * 읽는다. [group1] 이 `InsertTab` 을 [Group1Tab] 배타 표시로 단독 호스팅해(뷰포트 전체를
 * 단독 사용) 그리드 전체 높이(최대 3행)가 뷰포트보다 작으므로, 한 라벨만 가시 영역에 들이면
 * 나머지도 같은 스크롤 상태에서 함께 들어온다. [shapeGridLabelTop] 은 질의를
 * `hasAnyAncestor(selectableGroup 마커)` 로 그 그리드 서브트리에 한정하고, `assertIsDisplayed()`
 * 로 노드가 실제 배치·표시된 상태임을 단언하고 `boundsInRoot` 가 `Rect.Zero` 가 아님을
 * 확인한다 — `SemanticsNode.boundsInRoot` 는 노드의 `NodeCoordinator` 가 미부착 상태면 조용히
 * `Rect.Zero` 를 반환하는 방어 동작이 있는데(`size` 는 이 방어가 없어 미부착 자체를
 * 드러내지 않지만, 뷰포트가 소진되면 잔여 높이로 압착돼 실측값이 아닐 수 있다 — 그래서 박스 높이 축은 스크롤 확보·표시 단언·곡선 단조 비감소를 별도로 요구한다), 이 단언들이 그
 * 미표시 상태를 fail-loud 로 승격한다.
 *
 * # 결과 채널 — JSON
 *
 * [writeJsonResults]([AfterClass]) 가 계측 완료 후 단일 JSON 을
 * `getExternalFilesDir(null)/chrome-font-scale-line-counts.json` 에 기록한다(`adb pull` 로 채취).
 * 스키마:
 *
 * ```
 * {
 *   "fixtureWidthDp": 240.0,
 *   "fsTokens": [80, 90, ..., 200],
 *   "rowIds": ["tabs.insert", "tabs.layout", "tabs.home", ...],
 *   "captureAssignment": {
 *     "androidTestRowIds": [...18...],
 *     "manualCaptureRowIds": [...9...],
 *     "alreadyConfirmedRowIds": ["tabs.insert", "tabs.layout"],
 *     "manualCaptureRequiredCombo": "..."
 *   },
 *   "positiveControl": { "rt1": {"80": 1, ...}, "group1": {...}, "group2": {...}, "group3": {...} },
 *   "witness": {
 *     "lineCountAxis": { "tabs.insert": [c0..c8], "tabs.layout": [c0..c8] },
 *     "continuousAxisSpValuesDp": { "11.0": [d0..d8], "14.0": [...], "16.0": [...], "22.0": [...] }
 *   },
 *   "body": { "tabs.insert": [v0..v8], ... },
 *   "boxHeightPx": {
 *     "sp11": [h0..h8], "sp12": [...], "sp14": [...], "sp16": [...], "sp24": [...],
 *     "draw.switch0.subtitle": [...], "draw.switch4.subtitle": [...]
 *   },
 *   "gridRowCount": [r0..r8]
 * }
 * ```
 *
 * 완료성 검사(측정 대상 20행 — `CONFIRMED_ROW_IDS` 2 + `ANDROID_TEST_ROW_IDS` 18 — × 9토큰 전건
 * + positive control 4곡선 × 9토큰 + 축② 9×4 + 박스 높이 7슬롯 × 9토큰(전 슬롯 양수 포함) +
 * 그리드 행 수 9토큰 + 측정 20행 전건의 곡선 단조 비감소 + `BOX_HEIGHT_SP_SLOT_IDS` 5슬롯
 * 자신의 박스 높이 단조 비감소 + 그리드 행 수 곡선 자신의 단조 비감소)를 통과하지 못하면
 * [writeJsonResults] 는 JSON 을 기록하지 않고 즉시 실패한다.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ChromeFontScaleLineCountHarnessTest {

    @get:Rule(order = 0)
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule(order = 1)
    val fontScaleShellRule = FontScaleShellMutationRule(composeTestRule)

    @Before
    fun verifyCalibrationBeforeCollection() {
        verifyContinuousAxis()
        if (HarnessResults.axis1Attempted) {
            assertWithMessage(
                "witness 축① 이 이전 RT-1 계측에서 불일치로 확정됐다 — 데이터 채취를 중단한다" +
                    "(D88 수용 조건 미충족, R2 처분 대상)"
            ).that(HarnessResults.axis1Failed).isFalse()
        }
    }

    // ===== RT-1 — ToolbarPanel 실 컴포저블(4행: tabs.home/draw/insert/layout) =====

    private fun rt1(fsToken: Int, fsValue: Double) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertGlobalFontScaleMutationApplied(context, fsToken, fsValue)
        val witness = InTreeWitness()

        composeTestRule.setContent {
            DocunoteTheme {
                // ToolbarPanel(HomeTab 기본 탭 포함) + BoxHeightAxisProbe 가 동거 stacked
                // 호스팅되므로, fs 확대 시 ToolbarPanel 쪽 콘텐츠가 길어지면 뒤이은
                // BoxHeightAxisProbe 슬롯이 뷰포트 밖으로 밀릴 수 있다 — verticalScroll 로
                // 감싸 그 슬롯이 항상 스크롤로 가시 영역에 도달 가능하도록 한다
                // (boxHeightPxOfTag 가 performScrollTo() 로 실제 가시 영역에 끌어온다).
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    ToolbarPanel(
                        formattingState = FormattingViewState(),
                        renderingState = ToolbarRenderingState(),
                        currentInputMode = InputMode.TextInput,
                        currentPenConfig = PenConfig.default(),
                        onFormatChanged = {},
                        onFontSizeChanged = {},
                        onAlignmentChanged = {},
                        onColorSelected = {},
                        onInputModeChanged = {},
                        onPenConfigChanged = {},
                        onFocusClaimChanged = {},
                        modifier = Modifier.width(FIXTURE_WIDTH_DP.dp)
                    )
                    PositiveControlNode(RT1_POSITIVE_CONTROL_TAG)
                    BoxHeightAxisProbe()
                    CaptureInTreeWitness(witness)
                }
            }
        }
        waitForInTreeWitnessMatch(witness, fsToken, fsValue)

        val home = lineCountOfText("HOME")
        val draw = lineCountOfText("DRAW")
        val insert = lineCountOfText("INSERT")
        val layout = lineCountOfText("LAYOUT")

        HarnessResults.recordBoxHeight("sp11", fsToken, boxHeightPxOfTag(BOX_HEIGHT_SP11_TAG))
        HarnessResults.recordBoxHeight("sp12", fsToken, boxHeightPxOfTag(BOX_HEIGHT_SP12_TAG))
        HarnessResults.recordBoxHeight("sp14", fsToken, boxHeightPxOfTag(BOX_HEIGHT_SP14_TAG))
        HarnessResults.recordBoxHeight("sp16", fsToken, boxHeightPxOfTag(BOX_HEIGHT_SP16_TAG))
        HarnessResults.recordBoxHeight("sp24", fsToken, boxHeightPxOfTag(BOX_HEIGHT_SP24_TAG))

        // 측정값을 단언보다 먼저 기록한다 — witness 축① 불일치로 assertWithMessage 가
        // 던져도 실측값이 HarnessResults 에 이미 남아, 중단된 실행에서도 실측 증거가
        // 소실되지 않는다.
        HarnessResults.recordLineCount("tabs.insert", fsToken, insert)
        HarnessResults.recordLineCount("tabs.layout", fsToken, layout)
        HarnessResults.recordLineCount("tabs.home", fsToken, home)
        HarnessResults.recordLineCount("tabs.draw", fsToken, draw)

        val expectedInsert = OBSERVED_INSERT_CURVE[fsToken]
        val expectedLayout = OBSERVED_LAYOUT_CURVE[fsToken]
        if (expectedInsert != null && expectedLayout != null) {
            val axisOk = insert == expectedInsert && layout == expectedLayout
            HarnessResults.recordAxis1Result(fsToken, axisOk)
            assertWithMessage(
                "witness 축① tabs.insert lineCount(fs=$fsToken) 실측($insert) 이 실기기 목시 관측값($expectedInsert) 과 다르다"
            ).that(insert).isEqualTo(expectedInsert)
            assertWithMessage(
                "witness 축① tabs.layout lineCount(fs=$fsToken) 실측($layout) 이 실기기 목시 관측값($expectedLayout) 과 다르다"
            ).that(layout).isEqualTo(expectedLayout)
        }

        val pc = lineCountOfTag(RT1_POSITIVE_CONTROL_TAG)
        HarnessResults.recordPositiveControl(GROUP_RT1, fsToken, pc)
        assertPositiveControlBoundary(GROUP_RT1, fsToken, pc)
    }

    @Test
    fun aRt1_fs080() = rt1(80, 0.8)

    @Test
    fun aRt1_fs090() = rt1(90, 0.9)

    @Test
    fun aRt1_fs100() = rt1(100, 1.0)

    @Test
    fun aRt1_fs108() = rt1(108, 1.08)

    @Test
    fun aRt1_fs115() = rt1(115, 1.15)

    @Test
    fun aRt1_fs130() = rt1(130, 1.3)

    @Test
    fun aRt1_fs150() = rt1(150, 1.5)

    @Test
    fun aRt1_fs170() = rt1(170, 1.7)

    @Test
    fun aRt1_fs200() = rt1(200, 2.0)

    // ===== 그룹 1 — DrawTab / LayoutTab / InsertTab(기본 상태) 배타 표시, androidTest 대상 13행 =====
    // (Group1Tab 배타 표시 — 세 탭을 동거 stacked 호스팅하지 않고 한 번에 하나만 렌더링해 그
    // 탭이 항상 뷰포트 전체를 단독 사용한다. D89=A — layout.orientation.*·insert.shapeFillType.*·
    // insert.shapeLineDash.dashDot 5행은
    // MANUAL_CAPTURE_ROW_IDS 로 이관, 이 fixture 는 렌더는 하되 그 5행은 기록하지 않는다)

    private fun group1(fsToken: Int, fsValue: Double) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertGlobalFontScaleMutationApplied(context, fsToken, fsValue)
        val witness = InTreeWitness()
        // 세 탭을 동거 stacked 호스팅(보강2~4)하면 항상 하나가 뷰포트를 소진해 나머지가
        // 화면 밖으로 밀리거나(보강2/3), weight 로 균등 분할해도 그리드가 분할 창보다 커지는
        // fs 부터 라벨별 개별 performScrollTo 가 서로 다른 스크롤 상태를 만들어 그룹 판정이
        // 붕괴한다(보강4, 실기기 재현 — fs≥1.08에서 gridRowCount 가 1로 붕괴). 배타 표시로
        // 구조를 바꾼다 — [activeTab] 이 세 탭 중 하나만 렌더링해 그 탭이 항상 뷰포트 전체를
        // 단독 사용하도록 한다(각 탭 자신의 폭·서식은 무변— 아래 각 상태 모두
        // `Modifier.width(FIXTURE_WIDTH_DP.dp)` 를 그대로 적용한다).
        val activeTab = mutableStateOf(Group1Tab.INSERT)

        composeTestRule.setContent {
            DocunoteTheme {
                Column {
                    when (activeTab.value) {
                        Group1Tab.INSERT -> InsertTab(
                            currentInputMode = InputMode.TextInput,
                            selectedShapeType = ShapeType.RECTANGLE,
                            currentShapeStyle = ShapeStyle.DEFAULT,
                            onShapeTypeChanged = {},
                            onShapeStyleChanged = {},
                            modifier = Modifier.width(FIXTURE_WIDTH_DP.dp)
                        )
                        Group1Tab.DRAW -> DrawTab(
                            currentInputMode = InputMode.HandwritingInput,
                            currentPenConfig = PenConfig.default(),
                            fingerAsPenEnabled = true,
                            onInputModeChanged = {},
                            onPenConfigChanged = {},
                            onFingerAsPenEnabledChanged = {},
                            // DrawTab 은 자신의 내부 스크롤이 없다(InsertTab.kt/LayoutTab.kt 와
                            // 달리) — fixture 에서만 verticalScroll 을 추가한다(DrawTab.kt 자체는
                            // 무변경, 전달되는 modifier 에 이어붙는 것뿐이다).
                            modifier = Modifier
                                .width(FIXTURE_WIDTH_DP.dp)
                                .verticalScroll(rememberScrollState())
                        )
                        Group1Tab.LAYOUT -> LayoutTab(
                            currentPageSettings = PageSettings(),
                            onPageSettingsChanged = {},
                            onFocusClaimChanged = {},
                            modifier = Modifier.width(FIXTURE_WIDTH_DP.dp)
                        )
                    }
                    PositiveControlNode(GROUP1_POSITIVE_CONTROL_TAG)
                    CaptureInTreeWitness(witness)
                }
            }
        }
        waitForInTreeWitnessMatch(witness, fsToken, fsValue)

        // ===== 상태 A: InsertTab(초기 상태) — 도형 타입 그리드 + insert.* lineCount =====
        HarnessResults.recordLineCount("insert.pageBreakButton", fsToken, lineCountOfText("페이지 나누기"))
        HarnessResults.recordLineCount("insert.imageInsertButton", fsToken, lineCountOfText("갤러리에서 선택"))
        HarnessResults.recordLineCount("insert.shapeLineDash.solid", fsToken, lineCountOfText("실선"))
        HarnessResults.recordLineCount("insert.shapeLineDash.dash", fsToken, lineCountOfText("파선"))
        HarnessResults.recordLineCount("insert.shapeLineDash.dot", fsToken, lineCountOfText("점선"))
        HarnessResults.recordGridRowCount(fsToken, measureShapeGridRowCount())

        // ===== 상태 B: DrawTab — draw.* lineCount + 다중 줄 후보 2행 박스 높이 =====
        composeTestRule.runOnUiThread { activeTab.value = Group1Tab.DRAW }
        composeTestRule.waitForIdle()
        HarnessResults.recordLineCount("draw.switch0.title", fsToken, lineCountOfText("손글씨 입력 모드"))
        HarnessResults.recordLineCount("draw.switch0.subtitle", fsToken, lineCountOfText("활성화 시 화면 터치로 손글씨 입력"))
        HarnessResults.recordLineCount("draw.switch4.title", fsToken, lineCountOfText("스타일러스 펜만 사용"))
        HarnessResults.recordLineCount("draw.switch4.subtitle", fsToken, lineCountOfText("터치 입력 무시 (향후 구현 예정)"))
        HarnessResults.recordLineCount("draw.pentype.pen", fsToken, lineCountOfText("펜"))
        HarnessResults.recordLineCount("draw.pentype.pressurePen", fsToken, lineCountOfText("압력 펜"))
        HarnessResults.recordLineCount("draw.pentype.highlighter", fsToken, lineCountOfText("형광펜"))
        HarnessResults.recordLineCount("draw.pentype.eraser", fsToken, lineCountOfText("지우개"))
        HarnessResults.recordBoxHeight(
            "draw.switch0.subtitle", fsToken, boxHeightPxOfText("활성화 시 화면 터치로 손글씨 입력")
        )
        HarnessResults.recordBoxHeight(
            "draw.switch4.subtitle", fsToken, boxHeightPxOfText("터치 입력 무시 (향후 구현 예정)")
        )

        // ===== 상태 C: LayoutTab — 이 그룹은 이 상태에서 기록하는 행이 없다(D89=A 수동 캡처
        // 대상 layout.orientation.* 행의 렌더 파리티만 유지 — 자동 하니스는 값을 읽지 않는다) =====
        composeTestRule.runOnUiThread { activeTab.value = Group1Tab.LAYOUT }
        composeTestRule.waitForIdle()

        val pc = lineCountOfTag(GROUP1_POSITIVE_CONTROL_TAG)
        HarnessResults.recordPositiveControl(GROUP_1, fsToken, pc)
        assertPositiveControlBoundary(GROUP_1, fsToken, pc)
    }

    @Test
    fun bGroup1_fs080() = group1(80, 0.8)

    @Test
    fun bGroup1_fs090() = group1(90, 0.9)

    @Test
    fun bGroup1_fs100() = group1(100, 1.0)

    @Test
    fun bGroup1_fs108() = group1(108, 1.08)

    @Test
    fun bGroup1_fs115() = group1(115, 1.15)

    @Test
    fun bGroup1_fs130() = group1(130, 1.3)

    @Test
    fun bGroup1_fs150() = group1(150, 1.5)

    @Test
    fun bGroup1_fs170() = group1(170, 1.7)

    @Test
    fun bGroup1_fs200() = group1(200, 2.0)

    // ===== 그룹 2 — InsertTab(Image 선택 · 테두리 없음), androidTest 대상 1행 =====
    // (D89=A — insert.imageBorderToggle.none/exists 2행은 MANUAL_CAPTURE_ROW_IDS 로 이관)

    private fun group2(fsToken: Int, fsValue: Double) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertGlobalFontScaleMutationApplied(context, fsToken, fsValue)
        val witness = InTreeWitness()

        composeTestRule.setContent {
            DocunoteTheme {
                Column {
                    InsertTab(
                        currentInputMode = InputMode.TextInput,
                        selectedShapeType = ShapeType.RECTANGLE,
                        currentShapeStyle = ShapeStyle.DEFAULT,
                        onShapeTypeChanged = {},
                        onShapeStyleChanged = {},
                        selectedImageStyle = ImageStyle(border = null),
                        onImageStyleChanged = {},
                        modifier = Modifier.width(FIXTURE_WIDTH_DP.dp)
                    )
                    PositiveControlNode(GROUP2_POSITIVE_CONTROL_TAG)
                    CaptureInTreeWitness(witness)
                }
            }
        }
        waitForInTreeWitnessMatch(witness, fsToken, fsValue)

        HarnessResults.recordLineCount("insert.cropToggleButton", fsToken, lineCountOfText("자르기"))

        val pc = lineCountOfTag(GROUP2_POSITIVE_CONTROL_TAG)
        HarnessResults.recordPositiveControl(GROUP_2, fsToken, pc)
        assertPositiveControlBoundary(GROUP_2, fsToken, pc)
    }

    @Test
    fun cGroup2_fs080() = group2(80, 0.8)

    @Test
    fun cGroup2_fs090() = group2(90, 0.9)

    @Test
    fun cGroup2_fs100() = group2(100, 1.0)

    @Test
    fun cGroup2_fs108() = group2(108, 1.08)

    @Test
    fun cGroup2_fs115() = group2(115, 1.15)

    @Test
    fun cGroup2_fs130() = group2(130, 1.3)

    @Test
    fun cGroup2_fs150() = group2(150, 1.5)

    @Test
    fun cGroup2_fs170() = group2(170, 1.7)

    @Test
    fun cGroup2_fs200() = group2(200, 2.0)

    // ===== 그룹 3 — InsertTab(Image 선택 · 테두리 있음), androidTest 대상 2행 =====
    // (D89=A — insert.imageBorderDash.dot/dashDot 2행은 MANUAL_CAPTURE_ROW_IDS 로 이관)

    private fun group3(fsToken: Int, fsValue: Double) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertGlobalFontScaleMutationApplied(context, fsToken, fsValue)
        val witness = InTreeWitness()

        composeTestRule.setContent {
            DocunoteTheme {
                Column {
                    InsertTab(
                        currentInputMode = InputMode.TextInput,
                        selectedShapeType = ShapeType.RECTANGLE,
                        currentShapeStyle = ShapeStyle.DEFAULT,
                        onShapeTypeChanged = {},
                        onShapeStyleChanged = {},
                        selectedImageStyle = ImageStyle(border = LineStyle()),
                        onImageStyleChanged = {},
                        modifier = Modifier.width(FIXTURE_WIDTH_DP.dp)
                    )
                    PositiveControlNode(GROUP3_POSITIVE_CONTROL_TAG)
                    CaptureInTreeWitness(witness)
                }
            }
        }
        waitForInTreeWitnessMatch(witness, fsToken, fsValue)

        HarnessResults.recordLineCount("insert.imageBorderDash.solid", fsToken, lineCountOfText("실선"))
        HarnessResults.recordLineCount("insert.imageBorderDash.dash", fsToken, lineCountOfText("파선"))

        val pc = lineCountOfTag(GROUP3_POSITIVE_CONTROL_TAG)
        HarnessResults.recordPositiveControl(GROUP_3, fsToken, pc)
        assertPositiveControlBoundary(GROUP_3, fsToken, pc)
    }

    @Test
    fun dGroup3_fs080() = group3(80, 0.8)

    @Test
    fun dGroup3_fs090() = group3(90, 0.9)

    @Test
    fun dGroup3_fs100() = group3(100, 1.0)

    @Test
    fun dGroup3_fs108() = group3(108, 1.08)

    @Test
    fun dGroup3_fs115() = group3(115, 1.15)

    @Test
    fun dGroup3_fs130() = group3(130, 1.3)

    @Test
    fun dGroup3_fs150() = group3(150, 1.5)

    @Test
    fun dGroup3_fs170() = group3(170, 1.7)

    @Test
    fun dGroup3_fs200() = group3(200, 2.0)

    // ===== 조회 헬퍼 — probe 이식 =====

    private fun lineCountOfText(text: String): Int {
        val node = composeTestRule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
        assertQueriedNodeOwnTextMatches(node, text)
        val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
            ?: error("\"$text\" 텍스트 노드에 GetTextLayoutResult 액션이 없다")
        val results = mutableListOf<TextLayoutResult>()
        action.action?.invoke(results)
        assertSingleTextLayoutResult(results, "text=\"$text\"")
        return results.single().lineCount
    }

    private fun lineCountOfTag(tag: String): Int {
        val node = composeTestRule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
        val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
            ?: error("태그 \"$tag\" 노드에 GetTextLayoutResult 액션이 없다")
        val results = mutableListOf<TextLayoutResult>()
        action.action?.invoke(results)
        assertSingleTextLayoutResult(results, "tag=\"$tag\"")
        return results.single().lineCount
    }

    /**
     * [text] 로 조회한 노드의 layout 박스 높이(px, 패딩 포함 실 배치 크기 — `TextLayoutResult`
     * ascent/descent 만 보는 것과 다르다)를 반환한다. 구조 단언은 [lineCountOfText] 와 동형이다.
     *
     * 이 헬퍼가 조회하는 두 행(`draw.switch0.subtitle`/`draw.switch4.subtitle`)은 `group1` 이
     * 호스팅하는 `DrawTab` 소속이다 — `DrawTab` 은 자신의 내부 스크롤이 없어(`DrawTab.kt` 무변경)
     * `group1` fixture 가 배타 표시 상태에서
     * `Modifier.width(...).verticalScroll(rememberScrollState())` 로 감싼다.
     * `size` 는 [SemanticsNode.boundsInRoot] 와 달리 `NodeCoordinator.isAttached` 를 확인하지
     * 않아 일반적으로 표시 여부와 무관하지만, 노드가 스크롤 가시 영역 밖이면 그 스크롤 가능
     * 컴포저블 자신의 배치 처리 경로에 따라 0으로 측정될 수 있다는 사실이 실기기 재현으로
     * 확인됐다 — `performScrollTo()` 로 가시 영역에 끌어온 뒤 `assertIsDisplayed()` 로 배치·
     * 표시 상태를 먼저 단언하고, 그 뒤 측정값이 0 이하면 fail-loud 한다.
     */
    private fun boxHeightPxOfText(text: String): Int {
        val interaction = composeTestRule.onNodeWithText(text, useUnmergedTree = true)
        interaction.performScrollTo()
        interaction.assertIsDisplayed()
        val node = interaction.fetchSemanticsNode()
        assertQueriedNodeOwnTextMatches(node, text)
        val height = node.size.height
        assertWithMessage(
            "박스 높이 계측 텍스트(\"$text\") 의 size.height 가 0 이하다($height) — 노드가 배치되지 " +
                "않았거나 스크롤 가시 영역 밖에서 읽혔다"
        ).that(height).isGreaterThan(0)
        return height
    }

    /**
     * [tag] 로 조회한 노드의 layout 박스 높이(px)를 반환한다 — 태그 조회는 질의 문자열이 없어
     * 텍스트 동등 단언은 [boxHeightPxOfText] 와 달리 적용하지 않지만, 스크롤 가시 영역 가드
     * 체인은 동형으로 적용한다: `performScrollTo()` 로 가시 영역에 끌어온 뒤
     * `assertIsDisplayed()` 로 배치·표시 상태를 단언하고, 그 뒤 측정값이 0 이하면 fail-loud
     * 한다(rt1 fixture 는 `ToolbarPanel` 과 동거 stacked 호스팅돼 fs 확대 시 이 태그가 뷰포트
     * 밖으로 밀릴 수 있다 — [boxHeightPxOfText] KDoc 의 같은 실기기 재현 근거를 공유한다).
     */
    private fun boxHeightPxOfTag(tag: String): Int {
        val interaction = composeTestRule.onNodeWithTag(tag, useUnmergedTree = true)
        interaction.performScrollTo()
        interaction.assertIsDisplayed()
        val node = interaction.fetchSemanticsNode()
        val height = node.size.height
        assertWithMessage(
            "박스 높이 계측 태그(\"$tag\") 의 size.height 가 0 이하다($height) — 노드가 배치되지 " +
                "않았거나 스크롤 가시 영역 밖에서 읽혔다"
        ).that(height).isGreaterThan(0)
        return height
    }

    /**
     * `GetTextLayoutResult` 조회 결과가 정확히 1건인지 단언한다. 병합 트리 질의로 조상 노드가
     * 반환되면 그 노드의 자식 텍스트 수만큼 [TextLayoutResult] 가 반환될 수 있어(각 자식 Text 가
     * 자신의 layout 을 보고), 2건 이상이면 개별 텍스트가 아니라 병합 조상을 짚었다는 구조적
     * 증거다.
     */
    private fun assertSingleTextLayoutResult(results: List<TextLayoutResult>, context: String) {
        assertWithMessage(
            "$context 조회에서 TextLayoutResult 가 정확히 1건이 아니다(${results.size}건) — " +
                "병합 노드가 반환돼 자식들의 레이아웃이 함께 딸려온 것일 수 있다"
        ).that(results.size).isEqualTo(1)
    }

    /**
     * 조회된 [node] 자신의 [SemanticsProperties.Text] 를 [expectedText] 와 정확히 대조한다.
     * 병합 트리 질의로 조상 노드(예: 선택 가능한 Row)가 반환되면 그 노드의 텍스트는 자식
     * 텍스트 전부가 이어붙은 값이라 질의 문자열과 달라진다 — 이 단언이 그 오검출을 잡는다.
     */
    private fun assertQueriedNodeOwnTextMatches(node: SemanticsNode, expectedText: String) {
        val ownText = node.config.getOrNull(SemanticsProperties.Text)
            ?.joinToString(separator = "") { it.text }
        assertWithMessage(
            "질의 문자열(\"$expectedText\") 로 찾은 노드 자신의 텍스트(\"$ownText\") 가 질의와 다르다 — " +
                "병합 노드가 반환돼 자식 텍스트가 합쳐졌을 가능성이 있다"
        ).that(ownText).isEqualTo(expectedText)
    }

    /**
     * 실 `InsertTab` 도형 타입 그리드([SHAPE_TYPE_LABELS] 6라벨)의 `boundsInRoot.top` 을
     * [shapeGridLabelTop] 으로 읽어 근접 그룹으로 묶어 행 수를 반환한다. 같은 행의 버튼은
     * 아이콘·라벨 구조가 동일해 높이가 같으므로 라벨 자신의 top 이 실질적으로 같다 —
     * [ROW_GROUPING_EPSILON_PX] 이내 차이는 같은 행, 초과하면 다른 행으로 판정한다.
     *
     * 6개 라벨의 `top` 을 서로 비교하려면 **전부 같은 스크롤 상태**에서 읽어야 한다 — 라벨마다
     * 개별로 `performScrollTo()` 하면 그 호출 사이 스크롤 오프셋이 바뀌어(뒤 라벨을 보이게
     * 스크롤하면 앞서 읽은 라벨이 밀려난다) 절대 `top` 비교가 무의미해진다는 사실이 실기기
     * 재현으로 확인됐다(fs≥1.08 에서 행 수가 1로 붕괴). [scrollShapeGridIntoView] 로 그리드를
     * 가시 영역에 1회만 들인 뒤(`group1` 이 `InsertTab` 을 배타 표시해 뷰포트 전체를 단독
     * 사용하므로, 그리드 전체 높이(최대 3행)가 뷰포트보다 작아 한 라벨만 들이면 나머지도
     * 같은 스크롤 상태에서 함께 들어온다), 이후 [shapeGridLabelTop] 은 추가 스크롤 없이 6개
     * 라벨 전부를 같은 스크롤 상태에서 읽는다.
     *
     * `InsertTab.kt` 의 `FlowRow(maxItemsInEachRow = 3)` 는 라벨 6개를 폭과 무관하게 최소
     * [MIN_SHAPE_GRID_ROWS](=ceil(6/3)=2)행으로 강제 wrap 하는 구조 하한이다 — 산정 행 수가
     * 이 하한 미만이면 라벨 조회가 그리드를 벗어났거나 bounds 가 유효하지 않게 읽혔다는
     * 구조적 증거이므로 즉시 fail-loud 한다.
     */
    private fun measureShapeGridRowCount(): Int {
        // 직전 lineCount 계측(semantics action 호출)이 남긴 보류 상태를 걷어내 boundsInRoot 가
        // 실제 배치된 좌표를 읽도록 재동기화한다.
        composeTestRule.waitForIdle()
        scrollShapeGridIntoView()
        val tops = SHAPE_TYPE_LABELS.map { label -> shapeGridLabelTop(label) }
        val rows = countDistinctRows(tops)
        assertWithMessage(
            "InsertTab 도형 타입 그리드 행 수($rows) 가 구조 하한($MIN_SHAPE_GRID_ROWS) 미만이다 — " +
                "FlowRow(maxItemsInEachRow = 3) 는 라벨 ${SHAPE_TYPE_LABELS.size}개를 폭과 무관하게 " +
                "최소 ceil(${SHAPE_TYPE_LABELS.size}/3)=$MIN_SHAPE_GRID_ROWS 행으로 강제 wrap 한다 — " +
                "이 하한 미달은 라벨 조회가 그리드를 벗어났거나 boundsInRoot 가 유효하지 않게 읽혔다는 " +
                "구조적 증거다"
        ).that(rows).isAtLeast(MIN_SHAPE_GRID_ROWS)
        return rows
    }

    /**
     * [SHAPE_TYPE_LABELS] 의 **마지막**(그리드 최하단 행) 라벨 하나에만 `performScrollTo()` 를
     * 호출해 도형 타입 그리드 전체를 가시 영역으로 끌어온다. 최하단 라벨을 가시 영역에 들이면
     * (스크롤을 최소로 움직여 그 라벨의 bounds 를 뷰포트 안에 넣는 방향으로 동작하므로) 그
     * 위에 있는 나머지 행들도 같은 스크롤 상태에서 함께 들어온다 — 그리드 전체 높이(최대
     * 3행)가 `InsertTab` 배타 표시 뷰포트보다 작기 때문이다. [measureShapeGridRowCount] 가
     * 라벨별 `top` 을 서로 비교하기 전에 이 함수를 **정확히 1회만** 호출해야 한다.
     */
    private fun scrollShapeGridIntoView() {
        composeTestRule.onNode(
            hasText(SHAPE_TYPE_LABELS.last()) and hasAnyAncestor(isSelectableGroupMatcher()),
            useUnmergedTree = true
        ).performScrollTo()
    }

    /**
     * [label] 라벨(InsertTab 도형 타입 그리드 버튼)의 `boundsInRoot.top` 을 반환한다. 질의를
     * `hasAnyAncestor(selectableGroup 마커)` 로 그 `FlowRow` 서브트리에 한정해(동명 라벨이 다른
     * 화면에 신설돼도 오검출을 차단) 정확히 그리드 내부 버튼만 짚는다. [scrollShapeGridIntoView]
     * 가 이미 그리드 전체를 가시 영역에 들여놓은 뒤 호출되므로 이 함수 자신은 스크롤하지
     * 않는다(추가 스크롤은 라벨마다 스크롤 상태를 바꿔 `top` 비교를 무의미하게 만든다).
     * `assertIsDisplayed()` 로 노드가 실제 배치·표시된 상태임을 단언한다 —
     * `SemanticsNode.boundsInRoot` 는 노드의 `NodeCoordinator` 가 미부착 상태면 조용히
     * `Rect.Zero` 를 반환하는 방어 동작이 있는데(`size` 는 이 방어가 없어 미부착 자체를
     * 드러내지 않지만, 뷰포트가 소진되면 잔여 높이로 압착돼 실측값이 아닐 수 있다 — 그래서 박스 높이 축은 스크롤 확보·표시 단언·곡선 단조 비감소를 별도로 요구한다), 이 단언과 그 뒤의
     * zero-rect 확인이 그 미표시 상태를 fail-loud 로 승격한다.
     */
    private fun shapeGridLabelTop(label: String): Float {
        val interaction = composeTestRule.onNode(
            hasText(label) and hasAnyAncestor(isSelectableGroupMatcher()),
            useUnmergedTree = true
        )
        interaction.assertIsDisplayed()
        val bounds = interaction.fetchSemanticsNode().boundsInRoot
        assertWithMessage(
            "gridRowCount 계측 라벨(\"$label\") 의 boundsInRoot 가 Rect.Zero 다 — 노드가 배치되지 " +
                "않았거나 부착 해제된 상태에서 읽혔다"
        ).that(bounds).isNotEqualTo(Rect.Zero)
        return bounds.top
    }

    /** `InsertTab` 도형 타입 그리드 `FlowRow` 가 호스팅하는 `Modifier.selectableGroup()` 마커를 식별하는 매처. */
    private fun isSelectableGroupMatcher(): SemanticsMatcher =
        SemanticsMatcher("isSelectableGroup") { it.config.contains(SemanticsProperties.SelectableGroup) }

    /** [tops] 를 정렬해 인접 값 차가 [epsilonPx] 를 넘는 지점마다 행을 나눠 행 수를 센다. */
    private fun countDistinctRows(tops: List<Float>, epsilonPx: Float = ROW_GROUPING_EPSILON_PX): Int {
        val sorted = tops.sorted()
        var rows = 1
        for (i in 1 until sorted.size) {
            if (sorted[i] - sorted[i - 1] > epsilonPx) rows++
        }
        return rows
    }

    /**
     * fixture 컴포지션의 in-tree ambient 밀도([witness])가 [fsToken]/[fsValue] 목표값과 일치할
     * 때까지 `composeTestRule.waitForIdle()` 을 반복 재시도한다(폴링 간격
     * [FONT_SCALE_POLL_INTERVAL_MS], 총 타임아웃 [FONT_SCALE_PROPAGATION_TIMEOUT_MS]). `Activity`
     * 재생성 직후 첫 idle 시점에 아직 최신 밀도가 완전히 반영되지 않은 컴포지션 프레임을 흡수하기
     * 위함이다 — 재시도 종료 후 [assertInTreeWitnessMatchesInjection] 이 최종 상태를 엄격 대조하고,
     * 여전히 불일치하면 fail-loud 한다.
     */
    private fun waitForInTreeWitnessMatch(witness: InTreeWitness, fsToken: Int, fsValue: Double) {
        val deadline = SystemClock.uptimeMillis() + FONT_SCALE_PROPAGATION_TIMEOUT_MS
        while (true) {
            composeTestRule.waitForIdle()
            val matches = abs(witness.fontScale.toDouble() - fsValue) < FONT_SCALE_POLL_TOLERANCE
            if (matches || SystemClock.uptimeMillis() >= deadline) break
            Thread.sleep(FONT_SCALE_POLL_INTERVAL_MS)
        }
        assertInTreeWitnessMatchesInjection(witness, fsToken, fsValue)
    }

    private fun assertPositiveControlBoundary(group: String, fsToken: Int, measuredLineCount: Int) {
        if (fsToken == FS_TOKENS.first()) {
            assertWithMessage(
                "positive control($group) fs=${FS_VALUES.first()} 에서 1줄이 아니다(${measuredLineCount}) " +
                    "— 측정 채널 생존 전제 위반(작은 fs 에서도 접히면 폭·라벨 fixture 가 깨진 것)"
            ).that(measuredLineCount).isEqualTo(1)
        }
        if (fsToken == FS_TOKENS.last()) {
            assertWithMessage(
                "positive control($group) fs=${FS_VALUES.last()} 에서 2줄 이상이 아니다(${measuredLineCount}) " +
                    "— fs 반영 증거 전제 위반(최대 fs 에서도 안 접히면 변이가 측정 대상에 도달하지 않은 것)"
            ).that(measuredLineCount).isAtLeast(2)
        }
    }

    // ===== 교정 witness 축② — 연속 수치(선형/비선형 판별), 순수 계산 =====

    /**
     * 대표 sp 4건 × fs 9토큰 = 36건을, 값 SSoT 와 동일한 2분기 사상([expectedSpToDp])과
     * tolerance 0.01dp 로 대조한다. `Density(context.createConfigurationContext(...))` 로 각 fs
     * 값의 sp→dp 변환 산식만 조회하는 순수 계산이며 `setContent` 를 호출하지 않는다(D88=A→B
     * 전환과 무관 — 클래스 KDoc "축② 연속 수치" 절 참고). `@Before` 에서 매 테스트 실행 전 전량
     * 재검증할 수 있다.
     */
    private fun verifyContinuousAxis() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for ((fsToken, fsValue) in FS_TOKENS.zip(FS_VALUES)) {
            val fontScale = fsValue.toFloat()
            val injectedConfiguration = buildLocalConfigurationForMathCheck(context, fsValue)
            val density = Density(context.createConfigurationContext(injectedConfiguration))
            val nonLinear = FontScaleConverterFactory.isNonLinearFontScalingActive(fontScale)

            for (sampleSp in WITNESS_SAMPLE_SPS) {
                val measuredDp = with(density) { TextUnit(sampleSp.toFloat(), TextUnitType.Sp).toDp().value }
                val expectedDp = expectedSpToDp(sampleSp, fontScale)
                HarnessResults.recordContinuousAxis(fsToken, sampleSp, measuredDp)

                assertWithMessage(
                    "witness 축② sp=$sampleSp fs=$fsToken(${fsValue}) 측정 dp($measuredDp) 가 SSoT 사상 " +
                        "기대값($expectedDp) 과 tolerance 0.01dp 를 벗어난다 — 비선형 사상이 SSoT 와 어긋난다"
                ).that(measuredDp.toDouble()).isWithin(0.01).of(expectedDp)

                if (!nonLinear) {
                    val linearDp = sampleSp * fontScale
                    assertWithMessage(
                        "선형 구간(fs=$fsToken) 측정값(${measuredDp}) 이 sp×fontScale 분기($linearDp) 를 " +
                            "실제로 거치지 않았다 — 전 토큰 단일 경로 처리 의심"
                    ).that(measuredDp.toDouble()).isWithin(0.01).of(linearDp)
                }
            }
        }
        HarnessResults.axis2Verified = true
    }

    /**
     * 값 SSoT 와 동일한 2분기 사상 — `DesignPreviewProfile.kt:83-96` 과 동형 산식(소스셋
     * 경계로 직접 호출 불가, `isNonLinearFontScalingActive` 판정 위임 원칙만 승계).
     */
    private fun expectedSpToDp(sp: Double, fontScale: Float): Double =
        if (FontScaleConverterFactory.isNonLinearFontScalingActive(fontScale)) {
            val converter = FontScaleConverterFactory.forScale(fontScale)
                ?: error(
                    "FontScaleConverterFactory.forScale($fontScale) 가 null 을 반환했다 — " +
                        "isNonLinearFontScalingActive 판정과 forScale 결과가 불일치한다"
                )
            converter.convertSpToDp(sp.toFloat()).toDouble()
        } else {
            sp * fontScale
        }

    companion object {

        /**
         * Toolbar 패널 폭(dp) SSoT — `DesignPreviewChromeMockupGenerator.TOOLBAR_WIDTH_DP` 와
         * 동일 리터럴을 손전사한다(소스셋 경계, R11). `ChromeFontScaleHarnessSourceDriftGateTest`
         * 가 이 값을 test 소스셋 상수와 대조한다.
         */
        private const val FIXTURE_WIDTH_DP: Double = 240.0

        /** fs 토큰(×100 정수) — `DesignPreviewProfile.FONT_SCALES` 파생값과 동형(손전사). */
        private val FS_TOKENS = listOf(80, 90, 100, 108, 115, 130, 150, 170, 200)

        /** fs 실값 — `DesignPreviewProfile.FONT_SCALES` 와 동형(손전사). */
        private val FS_VALUES = listOf(0.8, 0.9, 1.0, 1.08, 1.15, 1.3, 1.5, 1.7, 2.0)

        /** witness 축② 대표 sp 표본 — chrome typescale 실사용 범위 대표(`PX1` 게이트 표본과 동형). */
        private val WITNESS_SAMPLE_SPS = listOf(11.0, 14.0, 16.0, 22.0)

        /** 박스 높이 계측 축 슬롯 ID — JSON `boxHeightPx` 키 집합(완료성 검사가 참조). */
        private val BOX_HEIGHT_SP_SLOT_IDS = listOf("sp11", "sp12", "sp14", "sp16", "sp24")

        /**
         * 다중 줄·라틴 숫자 괄호 혼재 법칙 판정용 박스 높이 채취 대상 — 기존 lineCount 측정
         * 행([ANDROID_TEST_ROW_IDS] 부분집합)과 같은 노드에서 박스 높이를 병행 채취한다.
         */
        private val BOX_HEIGHT_MULTILINE_ROW_IDS = listOf("draw.switch0.subtitle", "draw.switch4.subtitle")

        /** 도형 타입 그리드 6라벨(`InsertTab` `ShapeType.entries` 표시 라벨, 실 UI 문자열과 동형). */
        private val SHAPE_TYPE_LABELS = listOf("직선", "사각형", "타원", "화살표", "다각형", "텍스트")

        /** 그리드 행 그룹핑 오차 허용치(px) — 같은 행 버튼 사이 잔여 오차보다 크고 행간 간격보다 작다. */
        private const val ROW_GROUPING_EPSILON_PX = 4f

        /**
         * 도형 타입 그리드 행 수 구조 하한 — `InsertTab.kt` 의 `FlowRow(maxItemsInEachRow = 3)` 는
         * [SHAPE_TYPE_LABELS] 6라벨을 폭과 무관하게 항상 최소 ceil(6/3)=2행으로 wrap 한다.
         */
        private const val MIN_SHAPE_GRID_ROWS = 2

        /**
         * D89=A — 이 하니스가 실제로 측정·기록하는 18행(rowId) — `ChromeFontScaleLineCounts.table`
         * 키 집합의 부분집합(손전사, R11). 나머지 9행은 [MANUAL_CAPTURE_ROW_IDS], 2행은
         * [CONFIRMED_ROW_IDS] 로 분담한다. `ChromeFontScaleHarnessSourceDriftGateTest` 가 세
         * 목록의 합집합이 표 키 집합 전체를 중복 없이 덮는지 대조한다.
         */
        private val ANDROID_TEST_ROW_IDS = listOf(
            "tabs.home", "tabs.draw",
            "draw.switch0.title", "draw.switch0.subtitle", "draw.switch4.title", "draw.switch4.subtitle",
            "draw.pentype.pen", "draw.pentype.pressurePen", "draw.pentype.highlighter", "draw.pentype.eraser",
            "insert.shapeLineDash.solid", "insert.shapeLineDash.dash", "insert.shapeLineDash.dot",
            "insert.pageBreakButton", "insert.imageInsertButton",
            "insert.imageBorderDash.solid", "insert.imageBorderDash.dash",
            "insert.cropToggleButton"
        )

        /**
         * D89=A — 실기기 세션에서 사용자 목시 캡처로 확정할 9행. 짧은 1~3자 라벨(단일
         * 상태 이진 토글류)만 선정해, wrap 여부를 한 화면 스크린샷으로 신속히 육안 확정할 수
         * 있게 했다 — 긴 subtitle 류(정밀 측정 가치가 큰 행)는 [ANDROID_TEST_ROW_IDS] 에 남겨
         * androidTest 가 fs 9토큰 전 구간을 정밀 계측한다. 각 그룹(1~3)에 최소 1행을
         * [ANDROID_TEST_ROW_IDS] 에 남겨 fixture 다양성 검증이 전량 소실되지 않게 했다.
         *
         * `insert.cropToggleButton` 은 사용자 이미지 선택 조작이 선행돼야 하는 행이라 목시 캡처
         * 대신 그룹 3 fixture 의 자동 계측으로 배정했다 — 캡처 9행은 조작 없이 한 화면에서
         * 판독 가능한 짧은 라벨로만 구성한다.
         */
        private val MANUAL_CAPTURE_ROW_IDS = listOf(
            "layout.orientation.portrait", "layout.orientation.landscape",
            "insert.shapeFillType.none", "insert.shapeFillType.solid",
            "insert.shapeLineDash.dashDot",
            "insert.imageBorderToggle.none", "insert.imageBorderToggle.exists",
            "insert.imageBorderDash.dot", "insert.imageBorderDash.dashDot"
        )

        /**
         * RT-1 확정 2행 — 이미 [GeometryCellProvenance.DEVICE_OBSERVED] 로 사용자 실기기 목시
         * 관측 확정된 값(`tabs.insert`/`tabs.layout`). 이 하니스는 witness 축① 대조 기준으로
         * 계속 계측·기록한다(D89 분담과 무관하게 항상 측정 — RT-1 fixture 가 이미 호스팅한다).
         */
        private val CONFIRMED_ROW_IDS = listOf(
            "tabs.insert", "tabs.layout"
        )

        /**
         * `tabs.insert` witness 축① 대조 기준 — 실기기 재관측(SM-X910, density 280)으로 확인된
         * fs 9토큰(80/90/100/108/115/130/150/170/200) 전건을 담는다(`ChromeFontScaleLineCounts`
         * 표 `tabs.insert` 셀과 동일 원천 — LAYOUT 탭 라벨 줄수 캡처 세션에서 하니스 채취와 교차
         * 일치 확인). Material3 `Tab` 은 라벨 슬롯에 좌우 16dp 패딩을 무조건 적용해 60dp 탭의
         * 실효 라벨 폭이 28dp 로 좁아지고, `INSERT` 라벨은 fs=1.0 에서 `INS`/`ERT` 2줄로 wrap
         * 되며 fs=1.15 에서는 `INS`/`ER`/`T` 3줄로 wrap 된다.
         */
        private val OBSERVED_INSERT_CURVE = mapOf(
            80 to 2, 90 to 2, 100 to 2, 108 to 2, 115 to 3, 130 to 3, 150 to 3, 170 to 4, 200 to 5
        )

        /**
         * `tabs.layout` witness 축① 대조 기준 — 실기기 재관측(SM-X910, density 280)으로 확인된
         * fs 9토큰 전건을 담는다(`ChromeFontScaleLineCounts` 표 `tabs.layout` 셀과 동일 원천).
         * `LAYOUT` 은 `INSERT` 와 같은 6자지만 글리프 advance 폭 합이 더 커(같은 28dp 실효 폭에서
         * wrap 압력이 크다) fs=1.0/1.15 모두 `LAY`/`OU`/`T` 3줄로 wrap 된다 — `tabs.insert` 와
         * 접힘 수가 서로 다르므로 별도 곡선으로 분리한다.
         */
        private val OBSERVED_LAYOUT_CURVE = mapOf(
            80 to 2, 90 to 2, 100 to 3, 108 to 3, 115 to 3, 130 to 3, 150 to 4, 170 to 5, 200 to 6
        )

        private const val GROUP_RT1 = "rt1"
        private const val GROUP_1 = "group1"
        private const val GROUP_2 = "group2"
        private const val GROUP_3 = "group3"

        private const val RT1_POSITIVE_CONTROL_TAG = "positiveControlRt1"
        private const val GROUP1_POSITIVE_CONTROL_TAG = "positiveControlGroup1"
        private const val GROUP2_POSITIVE_CONTROL_TAG = "positiveControlGroup2"
        private const val GROUP3_POSITIVE_CONTROL_TAG = "positiveControlGroup3"

        /** 세션 시작 전 원본 전역 font_scale 원문(셸 `settings get` 결과, 미설정 시 `"null"`). */
        private var originalFontScaleRaw: String? = null

        /**
         * 축① 기준 곡선([OBSERVED_INSERT_CURVE]/[OBSERVED_LAYOUT_CURVE])이 성립하는 물리 밀도.
         * lineCount 는 dp 폭과 글리프 advance 의 함수라 밀도가 다르면 wrap 경계가 달라진다.
         */
        private const val CALIBRATION_DENSITY_DPI = 280

        /**
         * D88=B 원복 보장 축① — 클래스의 모든 테스트가 실행되기 전, 원본 전역 font_scale 을
         * 셸 `settings get system font_scale` 로 읽어 저장한다. 이 시점 이후에만
         * [FontScaleShellMutationRule] 이 전역 값을 변이한다.
         *
         * 같은 시점에 실행 기기의 물리 밀도가 축① 기준 곡선의 관측 밀도와 같은지 fail-loud 로
         * 확인한다 — 다른 밀도에서 돌리면 정상 렌더인데도 축①이 RED 가 되므로, 실패 원인이
         * 밀도 차이임을 진단 문면으로 즉시 알린다.
         */
        @JvmStatic
        @BeforeClass
        fun saveOriginalFontScale() {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val densityDpi = instrumentation.targetContext.resources.configuration.densityDpi
            check(densityDpi == CALIBRATION_DENSITY_DPI) {
                "실행 기기의 물리 밀도(densityDpi=$densityDpi)가 축① 기준 곡선의 관측 밀도" +
                    "($CALIBRATION_DENSITY_DPI)와 다르다 — 축① 정확값은 그 밀도 전용 관측이라 " +
                    "다른 밀도에서는 정상 렌더도 불일치로 판정된다. 기준 곡선을 그 밀도로 " +
                    "재관측하거나 해당 밀도 기기에서 실행할 것."
            }
            originalFontScaleRaw = readSystemFontScaleRaw(instrumentation.uiAutomation)
        }

        /**
         * D88=B 원복 보장 축② — 클래스의 모든 테스트가 끝난 뒤(개별 테스트 실패·
         * [writeJsonResults] 실패 여부와 무관하게) 원본 전역 font_scale 을 복원한다. JUnit4
         * `RunAfters` 는 `@AfterClass` 메서드 전건을 개별 try/catch 로 실행하므로 다른
         * `@AfterClass`([writeJsonResults])가 던져도 이 메서드는 실행된다 — 원복이 실패 중단
         * 경로에서도 보장되는 근거다. 원본이 미설정(`"null"`) 이었으면 값을 쓰지 않고
         * `settings delete` 로 되돌린다(임의 기본값 1.0 추정을 피한다).
         */
        @JvmStatic
        @AfterClass
        fun restoreOriginalFontScale() {
            val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation
            val raw = originalFontScaleRaw
            checkNotNull(raw) {
                "원본 font_scale 이 저장되지 않았다 — saveOriginalFontScale() 이 실행되지 않았거나 실패했다"
            }
            if (raw == "null") {
                executeShellCommandForOutput(uiAutomation, "settings delete system font_scale")
            } else {
                val originalValue = raw.toDoubleOrNull()
                    ?: error("원본 font_scale 값(\"$raw\")을 Double 로 파싱할 수 없다 — 원복 불가")
                writeSystemFontScale(uiAutomation, originalValue)
            }
        }

        /**
         * 계측 완료 후 단일 JSON 을 `getExternalFilesDir(null)` 에 기록한다(`adb pull` 대상).
         * 완료성 검사(측정 대상 20행 — [CONFIRMED_ROW_IDS] 2 + [ANDROID_TEST_ROW_IDS] 18 —
         * × 9토큰 + positive control 4곡선 × 9토큰 + 축② 9×4 + 박스 높이 7슬롯([BOX_HEIGHT_SP_SLOT_IDS]
         * 5 + [BOX_HEIGHT_MULTILINE_ROW_IDS] 2) × 9토큰(전 슬롯 양수 — `boxHeightAllPositive`,
         * 미배치·미표시 상태에서 0 이 조용히 기록되는 결함 재발 방지) + 그리드 행 수 9토큰 +
         * 측정 20행 전건의 곡선 단조 비감소 + [BOX_HEIGHT_SP_SLOT_IDS] 5슬롯 자신의 박스 높이
         * 단조 비감소(`boxHeightSpSlotsNonDecreasing` — 단일 줄 고정 라벨이라 fs 증가에 박스
         * 높이가 줄어들 수 없다는 물리적 불변식, 스크롤 가시 영역 밖에서 0 이 아닌 축소값으로
         * 조용히 기록되는 결함을 잡는다) + 그리드 행 수 곡선 자신의 단조 비감소)를 통과하지
         * 못하거나 witness 축①의 관측 9토큰(tabs.insert/tabs.layout 각) 중 하나라도 실패로
         * 기록됐으면 JSON 을 기록하지 않고 즉시 실패한다(fail-loud — 부분/오염 산출물을 남기지
         * 않는다).
         */
        @JvmStatic
        @AfterClass
        fun writeJsonResults() {
            val measuredRowIds = CONFIRMED_ROW_IDS + ANDROID_TEST_ROW_IDS
            val rowsComplete = measuredRowIds.all { rowId ->
                val row = HarnessResults.lineCounts[rowId]
                row != null && FS_TOKENS.all { it in row }
            }
            val controlsComplete = listOf(GROUP_RT1, GROUP_1, GROUP_2, GROUP_3).all { group ->
                val curve = HarnessResults.positiveControlCurve[group]
                curve != null && FS_TOKENS.all { it in curve }
            }
            val axis2Complete = HarnessResults.continuousAxis.size == FS_TOKENS.size &&
                HarnessResults.continuousAxis.values.all { it.size == WITNESS_SAMPLE_SPS.size }
            // 곡선 단조 비감소는 측정 20행 전건에 적용한다 — 이 검사가 겨냥하는 Activity 재생성
            // 경합(이전 fs 렌더가 섞임)은 tabs 2행뿐 아니라 group1~3 fixture 18행에서도 동일하게
            // 발생하므로, 우주를 측정 대상 전건으로 두어야 그 fixture 에서만 일어난 경합이
            // 무음 통과하지 않는다.
            val curvesNonDecreasing = measuredRowIds.all { rowId ->
                val row = HarnessResults.lineCounts[rowId]
                row != null && isLineCountCurveNonDecreasing(row, FS_TOKENS)
            }
            val boxHeightSlotIds = BOX_HEIGHT_SP_SLOT_IDS + BOX_HEIGHT_MULTILINE_ROW_IDS
            val boxHeightComplete = boxHeightSlotIds.all { slotId ->
                val row = HarnessResults.boxHeightPx[slotId]
                row != null && FS_TOKENS.all { it in row }
            }
            // 침묵 0 기록 재발 방지 — 존재(boxHeightComplete)만으로는 그 값이 0(미배치·미표시
            // 상태에서 읽힌 값)인 경우를 잡지 못한다(실기기 재현으로 확인된 결함 형태). 전
            // 슬롯 × 전 fs 토큰이 양수인지 별도로 확인한다.
            val boxHeightAllPositive = boxHeightSlotIds.all { slotId ->
                val row = HarnessResults.boxHeightPx[slotId]
                row != null && FS_TOKENS.all { fsToken -> (row[fsToken] ?: 0) > 0 }
            }
            // sp 슬롯([BOX_HEIGHT_SP_SLOT_IDS])은 고정 짧은 2자 라벨의 단일 줄 박스라 높이가
            // 순전히 font metrics(fs 배율)의 함수다 — fs 증가에 박스 높이가 줄어드는 결과는
            // 물리적으로 불가능하다(rt1 fixture 가 ToolbarPanel 과 동거 stacked 호스팅돼 스크롤
            // 가시 영역 밖으로 밀린 슬롯을 boxHeightAllPositive 의 값 존재만으로는 못 잡는
            // 경우 — 0 이 아니라 부분 배치된 축소값으로 기록될 수 있다 — 를 이 단조성 검사가
            // 구조적으로 잡는다). 다중 줄 후보 행([BOX_HEIGHT_MULTILINE_ROW_IDS])은 lineCount
            // wrap 경계 이동이 섞여 이 불변식 대상에서 제외한다.
            val boxHeightSpSlotsNonDecreasing = BOX_HEIGHT_SP_SLOT_IDS.all { slotId ->
                val row = HarnessResults.boxHeightPx[slotId]
                row != null && isLineCountCurveNonDecreasing(row, FS_TOKENS)
            }
            val gridRowCountComplete = FS_TOKENS.all { it in HarnessResults.gridRowCount }
            // gridRowCount 자신도 lineCount 행들과 동일한 구조적 불변식(Activity 재생성 경합 등으로
            // fs 증가에도 행 수가 줄어드는 결과는 물리적으로 불가능하다)의 대상이다 — 기존
            // isLineCountCurveNonDecreasing 을 그대로 재사용한다(Map<Int, Int> 형태 동일).
            val gridRowCountNonDecreasing = isLineCountCurveNonDecreasing(HarnessResults.gridRowCount, FS_TOKENS)

            check(
                rowsComplete && controlsComplete && axis2Complete && curvesNonDecreasing &&
                    boxHeightComplete && boxHeightAllPositive && boxHeightSpSlotsNonDecreasing &&
                    gridRowCountComplete && gridRowCountNonDecreasing && !HarnessResults.axis1Failed
            ) {
                "하니스 계측이 불완전하거나 교정 축이 실패했다 — JSON 을 기록하지 않는다. " +
                    "rowsComplete=$rowsComplete controlsComplete=$controlsComplete " +
                    "axis2Complete=$axis2Complete curvesNonDecreasing=$curvesNonDecreasing " +
                    "boxHeightComplete=$boxHeightComplete boxHeightAllPositive=$boxHeightAllPositive " +
                    "boxHeightSpSlotsNonDecreasing=$boxHeightSpSlotsNonDecreasing " +
                    "gridRowCountComplete=$gridRowCountComplete " +
                    "gridRowCountNonDecreasing=$gridRowCountNonDecreasing " +
                    "axis1Failed=${HarnessResults.axis1Failed} axis2Verified=${HarnessResults.axis2Verified}"
            }

            val json = buildResultJson()
            val outFile = File(
                InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),
                "chrome-font-scale-line-counts.json"
            )
            outFile.writeText(json)
        }

        private fun buildResultJson(): String {
            val bodyRowIds = CONFIRMED_ROW_IDS + ANDROID_TEST_ROW_IDS
            val sb = StringBuilder()
            sb.append("{\n")
            sb.append("  \"fixtureWidthDp\": $FIXTURE_WIDTH_DP,\n")
            sb.append("  \"fsTokens\": [${FS_TOKENS.joinToString(", ")}],\n")
            sb.append("  \"rowIds\": [${bodyRowIds.joinToString(", ") { "\"$it\"" }}],\n")

            sb.append("  \"captureAssignment\": {\n")
            sb.append("    \"androidTestRowIds\": [${ANDROID_TEST_ROW_IDS.joinToString(", ") { "\"$it\"" }}],\n")
            sb.append("    \"manualCaptureRowIds\": [${MANUAL_CAPTURE_ROW_IDS.joinToString(", ") { "\"$it\"" }}],\n")
            sb.append("    \"alreadyConfirmedRowIds\": [${CONFIRMED_ROW_IDS.joinToString(", ") { "\"$it\"" }}],\n")
            sb.append(
                "    \"manualCaptureRequiredCombo\": " +
                    "\"fs 9 tokens(80/90/100/108/115/130/150/170/200) x baseline density(280dpi, C7 anchor)" +
                    " - adb settings put system font_scale + wm density\"\n"
            )
            sb.append("  },\n")

            sb.append("  \"positiveControl\": {\n")
            val groups = listOf(GROUP_RT1, GROUP_1, GROUP_2, GROUP_3)
            groups.forEachIndexed { index, group ->
                val curve = HarnessResults.positiveControlCurve.getValue(group)
                sb.append("    \"$group\": {${FS_TOKENS.joinToString(", ") { "\"$it\": ${curve.getValue(it)}" }}}")
                sb.append(if (index != groups.lastIndex) ",\n" else "\n")
            }
            sb.append("  },\n")

            sb.append("  \"witness\": {\n")
            sb.append("    \"lineCountAxis\": {\n")
            sb.append("      \"tabs.insert\": [${FS_TOKENS.joinToString(", ") { HarnessResults.lineCounts.getValue("tabs.insert").getValue(it).toString() }}],\n")
            sb.append("      \"tabs.layout\": [${FS_TOKENS.joinToString(", ") { HarnessResults.lineCounts.getValue("tabs.layout").getValue(it).toString() }}]\n")
            sb.append("    },\n")
            sb.append("    \"continuousAxisSpValuesDp\": {\n")
            WITNESS_SAMPLE_SPS.forEachIndexed { index, sp ->
                val values = FS_TOKENS.joinToString(", ") { fsToken ->
                    HarnessResults.continuousAxis.getValue(fsToken).getValue(sp).toString()
                }
                sb.append("      \"$sp\": [$values]")
                sb.append(if (index != WITNESS_SAMPLE_SPS.lastIndex) ",\n" else "\n")
            }
            sb.append("    }\n")
            sb.append("  },\n")

            sb.append("  \"body\": {\n")
            bodyRowIds.forEachIndexed { index, rowId ->
                val row = HarnessResults.lineCounts.getValue(rowId)
                sb.append("    \"$rowId\": [${FS_TOKENS.joinToString(", ") { row.getValue(it).toString() }}]")
                sb.append(if (index != bodyRowIds.lastIndex) ",\n" else "\n")
            }
            sb.append("  },\n")

            sb.append("  \"boxHeightPx\": {\n")
            val boxHeightSlotIds = BOX_HEIGHT_SP_SLOT_IDS + BOX_HEIGHT_MULTILINE_ROW_IDS
            boxHeightSlotIds.forEachIndexed { index, slotId ->
                val row = HarnessResults.boxHeightPx.getValue(slotId)
                sb.append("    \"$slotId\": [${FS_TOKENS.joinToString(", ") { row.getValue(it).toString() }}]")
                sb.append(if (index != boxHeightSlotIds.lastIndex) ",\n" else "\n")
            }
            sb.append("  },\n")

            sb.append("  \"gridRowCount\": [${FS_TOKENS.joinToString(", ") { HarnessResults.gridRowCount.getValue(it).toString() }}]\n")
            sb.append("}\n")
            return sb.toString()
        }
    }
}

// ===== D88=B — 셸 전역 font_scale 변이 인프라 =====

private const val FONT_SCALE_PROPAGATION_TIMEOUT_MS = 5_000L
private const val FONT_SCALE_POLL_INTERVAL_MS = 50L
private const val FONT_SCALE_POLL_TOLERANCE = 0.005

/** [uiAutomation] 으로 셸 명령을 실행하고 표준출력 전체를 읽어 반환한다(스트림 완전 소진 — 미소진 시 명령이 미완료로 남을 위험이 있다). */
private fun executeShellCommandForOutput(uiAutomation: UiAutomation, command: String): String =
    ParcelFileDescriptor.AutoCloseInputStream(uiAutomation.executeShellCommand(command)).use { stream ->
        stream.readBytes().toString(Charsets.UTF_8)
    }

/** 전역 system font_scale 셸 설정값을 원문 그대로 읽는다(미설정 시 리터럴 `"null"` 일 수 있다). */
private fun readSystemFontScaleRaw(uiAutomation: UiAutomation): String =
    executeShellCommandForOutput(uiAutomation, "settings get system font_scale").trim()

/** 셸 `settings put system font_scale` 로 전역 font_scale 을 [fontScale] 로 변이한다. */
private fun writeSystemFontScale(uiAutomation: UiAutomation, fontScale: Double) {
    executeShellCommandForOutput(uiAutomation, "settings put system font_scale $fontScale")
}

/**
 * [context] 의 `Resources.Configuration.fontScale` 이 [target] 값으로 반영될 때까지 폴링
 * 대기한다. 전역 `settings put system font_scale` 변이는 시스템이 비동기로 전파하므로 즉시
 * 반영되지 않는다 — [timeoutMs] 내 미반영 시 fail-loud(부분 반영 상태로 측정을 진행하지
 * 않는다). 이 확인은 프로세스 전역 Resources 대상이며, 이미 살아있는 특정 `Activity` 인스턴스
 * 자신의 Configuration 이 같은 시점에 최신인지는 보장하지 않는다 — 그 간극은
 * [waitForActivityFontScaleReflected] 가 별도로 닫는다.
 */
private fun waitForGlobalFontScaleReflected(
    context: Context,
    target: Double,
    timeoutMs: Long = FONT_SCALE_PROPAGATION_TIMEOUT_MS
) {
    val deadline = SystemClock.uptimeMillis() + timeoutMs
    while (true) {
        val current = context.resources.configuration.fontScale.toDouble()
        if (abs(current - target) < FONT_SCALE_POLL_TOLERANCE) return
        if (SystemClock.uptimeMillis() >= deadline) {
            error(
                "전역 font_scale 변이 반영 대기 시간 초과(${timeoutMs}ms) — target=$target, " +
                    "마지막 관측=$current. shell 'settings put system font_scale' 변이가 이 " +
                    "프로세스의 Resources.Configuration 에 반영되지 않았다(D88=B 교정 게이트 전제 위반)."
            )
        }
        Thread.sleep(FONT_SCALE_POLL_INTERVAL_MS)
    }
}

/**
 * [scenario] 가 호스팅하는 `Activity` 자신의 `resources.configuration.fontScale` 이 [target]
 * 값으로 반영될 때까지 폴링 대기한다(`ActivityScenario.onActivity` 로 메인 스레드에서 직접
 * 읽는다 — 프로세스 전역 Resources 가 아니라 그 특정 Activity 인스턴스가 실제로 들고 있는
 * Configuration 을 대조한다). [FontScaleShellMutationRule] 이 `scenario.recreate()` 직후 호출해,
 * 재생성된 Activity 가 실제로 최신 font_scale 을 반영했는지 확인한다 — [timeoutMs] 내 미반영
 * 시 fail-loud.
 */
private fun waitForActivityFontScaleReflected(
    scenario: ActivityScenario<ComponentActivity>,
    target: Double,
    timeoutMs: Long = FONT_SCALE_PROPAGATION_TIMEOUT_MS
) {
    val deadline = SystemClock.uptimeMillis() + timeoutMs
    while (true) {
        var observed = Double.NaN
        scenario.onActivity { activity -> observed = activity.resources.configuration.fontScale.toDouble() }
        if (abs(observed - target) < FONT_SCALE_POLL_TOLERANCE) return
        if (SystemClock.uptimeMillis() >= deadline) {
            error(
                "Activity 재생성 대기 시간 초과(${timeoutMs}ms) — target=$target, 마지막 관측=$observed. " +
                    "scenario.recreate() 로 재생성된 Activity 인스턴스 자신의 " +
                    "resources.configuration.fontScale 이 전역 변이를 반영하지 않았다(D88=B configuration " +
                    "동기화 게이트 전제 위반) — 전역 Resources 는 이미 반영을 확인했으므로, 이 Activity " +
                    "인스턴스에 한정된 stale 상태다."
            )
        }
        Thread.sleep(FONT_SCALE_POLL_INTERVAL_MS)
    }
}

/**
 * D88=B — 매 `@Test` 실행 전 메서드명 접미(`_fs<3자리토큰>`)에서 fs 토큰을 추출해 셸
 * `settings put system font_scale` 로 전역 font_scale 을 변이한다. [waitForGlobalFontScaleReflected]
 * 로 이 프로세스 `Resources.Configuration.fontScale` 반영을 확인한 뒤, [composeTestRule] 이
 * 호스팅하는 `Activity` 를 `scenario.recreate()` 로 강제 재생성하고, 재생성된 인스턴스 자신의
 * Configuration 이 실제로 목표값을 반영했는지 [waitForActivityFontScaleReflected] 로 재확인한다
 * — 이 세 확인이 모두 끝난 뒤에야 [base]([composeTestRule] 를 통한 `@Test` 메서드 본문, fixture
 * `setContent` 포함)를 실행한다.
 *
 * `@get:Rule(order = 1)` 로 `composeTestRule`(`order = 0`) 보다 안쪽에 둔다(JUnit rule order —
 * 낮은 값이 바깥) — `composeTestRule` 이 먼저 Activity 를 launch 해 살아있는 인스턴스를 만든
 * 뒤에야 이 규칙이 그 인스턴스를 재생성하며 변이를 강제 주입할 수 있기 때문이다. 프로세스 전역
 * Resources 확인만으로는 이미 살아있는 특정 Activity 인스턴스의 stale Configuration 을 감지하지
 * 못하므로(개별 Activity 는 attach 시점의 Configuration 스냅샷을 들고 있다), `recreate()` 로
 * 그 인스턴스를 강제로 최신 시스템 상태에서 다시 구성해 이 간극을 근본적으로 닫는다.
 */
class FontScaleShellMutationRule(
    private val composeTestRule: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>
) : TestRule {
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            val fsToken = fsTokenFromTestMethodName(description.methodName)
            val fsValue = fsToken / 100.0
            val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            writeSystemFontScale(uiAutomation, fsValue)
            waitForGlobalFontScaleReflected(context, fsValue)
            val scenario = composeTestRule.activityRule.scenario
            scenario.recreate()
            waitForActivityFontScaleReflected(scenario, fsValue)
            base.evaluate()
        }
    }
}

/** 테스트 메서드명(`aRt1_fs080` 등) 접미의 3자리 fs 토큰을 추출한다. */
private fun fsTokenFromTestMethodName(methodName: String): Int {
    val match = Regex("""_fs(\d{3})$""").find(methodName)
        ?: error("테스트 메서드명(\"$methodName\")에서 fs 토큰 접미(_fs 뒤 3자리 숫자)를 추출하지 못했다")
    return match.groupValues[1].toInt()
}

/** witness 축②(순수 sp→dp 산식 조회)용 [Configuration] 사본을 구성한다 — 컴포지션 주입에는 쓰이지 않는다. */
private fun buildLocalConfigurationForMathCheck(context: Context, fontScale: Double): Configuration =
    Configuration(context.resources.configuration).apply { this.fontScale = fontScale.toFloat() }

/** positive control 텍스트 — 2자, 저 fs 에서 1줄·고 fs 에서 wrap 되도록 [POSITIVE_CONTROL_WIDTH_DP] 와 함께 교정. */
private const val POSITIVE_CONTROL_TEXT = "가나"

/**
 * positive control 노드 폭(dp) — 기본 typography(`bodyLarge` 16sp) 기준, fs=0.8 에서 2자가
 * 여유 있게 1줄에 들어가고(추정 25.6dp < 40dp) fs=2.0 에서는 명확히 넘쳐(추정 64dp > 40dp)
 * wrap 되도록 폭을 좁혔다 — 실기기 정밀 튜닝이 아니라 두 경계에서 방향이 명확히 갈리도록
 * 여유를 둔 설계값이다.
 */
private const val POSITIVE_CONTROL_WIDTH_DP = 40.0

/** 박스 높이 계측 축 태그 — [MaterialTheme] typography 대표 롤(11/12/14/16/24sp 전 우주). */
private const val BOX_HEIGHT_SP11_TAG = "boxHeight.sp11"
private const val BOX_HEIGHT_SP12_TAG = "boxHeight.sp12"
private const val BOX_HEIGHT_SP14_TAG = "boxHeight.sp14"
private const val BOX_HEIGHT_SP16_TAG = "boxHeight.sp16"
private const val BOX_HEIGHT_SP24_TAG = "boxHeight.sp24"

/**
 * [group1] fixture 가 배타 표시하는 3탭 중 현재 활성 탭 — 한 번에 하나만 렌더링해 그 탭이
 * 항상 실기기 뷰포트 전체를 단독 사용하도록 한다(동거 stacked 호스팅 시 발생하던 화면 밖
 * 배치·크로스 스크롤 상태 그룹 판정 붕괴를 구조적으로 제거한다).
 */
private enum class Group1Tab { INSERT, DRAW, LAYOUT }

/** in-tree 주입 도달 단언용 캡처 상태 — 컴포지션 밖에서 읽기 위한 단순 가변 홀더. */
private class InTreeWitness {
    @Volatile var fontScale: Float = Float.NaN
    @Volatile var sampleSpToDp: Float = Float.NaN
}

/** [witness] 트리 내부에서 실 ambient `LocalDensity.current` 값을 캡처한다(in-tree 주입 도달 단언). */
@Composable
private fun CaptureInTreeWitness(witness: InTreeWitness) {
    val density = LocalDensity.current
    SideEffect {
        witness.fontScale = density.fontScale
        witness.sampleSpToDp = with(density) { 11.0.sp.toDp().value }
    }
}

/** positive control 노드 — fs 경계 민감형 강제 wrap 대조. */
@Composable
private fun PositiveControlNode(tag: String) {
    Text(
        text = POSITIVE_CONTROL_TEXT,
        modifier = Modifier
            .width(POSITIVE_CONTROL_WIDTH_DP.dp)
            .testTag(tag)
    )
}

/**
 * 박스 높이 계측 축 fixture — fontSize 축이 실제로 쓰는 고유 sp 값 전 우주(11/12/14/16/24sp)를
 * 각 대표 [MaterialTheme] typography 롤로 1슬롯씩 호스팅한다. 짧은 2자 라벨이라 [FIXTURE_WIDTH_DP]
 * 폭에서는 fs=2.0 에서도 줄바꿈되지 않는다(단일 줄 박스 높이 전용 fixture).
 */
@Composable
private fun BoxHeightAxisProbe() {
    Text(text = "높이11", style = MaterialTheme.typography.labelSmall, modifier = Modifier.testTag(BOX_HEIGHT_SP11_TAG))
    Text(text = "높이12", style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag(BOX_HEIGHT_SP12_TAG))
    Text(text = "높이14", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag(BOX_HEIGHT_SP14_TAG))
    Text(text = "높이16", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag(BOX_HEIGHT_SP16_TAG))
    Text(text = "높이24", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.testTag(BOX_HEIGHT_SP24_TAG))
}

/**
 * [witness] 가 실제로 [fsToken]/[fsValue] 전역 변이를 관측했는지 대조한다 — 전역 변이가 측정
 * 서브트리 컴포지션까지 도달했다는 in-tree 증거다. fontScale 은 정확 일치, 대표 sp(11.0)→dp 는
 * 값 SSoT 동일 사상 대비 tolerance 0.01dp.
 */
private fun assertInTreeWitnessMatchesInjection(witness: InTreeWitness, fsToken: Int, fsValue: Double) {
    assertWithMessage(
        "in-tree LocalDensity.current.fontScale(${witness.fontScale}) 이 목표 토큰(fs=$fsToken, " +
            "$fsValue) 에 도달하지 않았다 — 전역 font_scale 변이가 이 서브트리 컴포지션에 반영되지 않았다"
    ).that(witness.fontScale.toDouble()).isWithin(0.0001).of(fsValue)

    val fontScale = fsValue.toFloat()
    val expectedDp = if (FontScaleConverterFactory.isNonLinearFontScalingActive(fontScale)) {
        val converter = FontScaleConverterFactory.forScale(fontScale)
            ?: error("FontScaleConverterFactory.forScale($fontScale) 가 null 을 반환했다")
        converter.convertSpToDp(11.0f).toDouble()
    } else {
        11.0 * fontScale
    }
    assertWithMessage(
        "in-tree 대표 sp(11.0)→dp 측정(${witness.sampleSpToDp}) 이 SSoT 사상 기대값($expectedDp) 과 " +
            "tolerance 0.01dp 를 벗어난다 — 이 서브트리에 도달한 밀도가 목표 fs 와 다르다"
    ).that(witness.sampleSpToDp.toDouble()).isWithin(0.01).of(expectedDp)
}

/**
 * [row] 의 정수값(fs 오름차순)이 [tokens] 순서로 비감소(non-decreasing)하는지 확인한다 —
 * lineCount 행뿐 아니라 그리드 행 수([HarnessResults.gridRowCount])와 sp 슬롯 박스 높이
 * ([BOX_HEIGHT_SP_SLOT_IDS])에도 동일 구조로 재사용한다(모두 `Map<Int, Int>` 형태). 정확한
 * 경계값을 실기기로 확인하지 못한 축에서도, fs 가 커지는데 값이 줄어드는 결과는 물리적으로
 * 불가능하다 — Activity 재생성 경합이나 스크롤 가시 영역 밖 축소 측정 등으로 이전 fs 값의
 * 렌더가 섞여 측정된 결함을 이 구조적 불변식으로 잡아낸다(미관측 셀에 대한 정확값 단언을
 * 대체한다).
 *
 * [tokens] 중 [row] 에 기록되지 않은 키가 있으면 `false` 를 반환한다(예외를 던지지 않는다) —
 * 이 함수는 [writeJsonResults] 의 `check(...)` 조건식 안에서 호출되므로, 여기서 예외가
 * 새어 나가면 그 `check` 의 진단 메시지(어느 축이 실패했는지)가 통째로 소실되고 대신
 * `Map.getValue` 의 "Key is missing" 예외만 표면화된다. 실행이 중단돼 일부 fs 토큰이
 * 미기록인 상황 자체도 하나의 결함이므로, false 로 처리해 fail-loud 는 유지하되 진단
 * 메시지는 살아남게 한다.
 */
private fun isLineCountCurveNonDecreasing(row: Map<Int, Int>, tokens: List<Int>): Boolean {
    val values = tokens.map { row[it] ?: return false }
    return values.zipWithNext().all { (prev, next) -> next >= prev }
}

/**
 * 하니스 전체 실행(단일 `am instrument` 프로세스)에 걸쳐 계측 결과를 누적하는 공유 상태.
 * JUnit4 는 테스트 메서드마다 새 클래스 인스턴스를 만들지만 이 파일-스코프 `object` 는
 * 클래스로더당 단일 인스턴스라 인스턴스 경계를 넘어 누적된다. 계측은 단일 스레드 순차
 * 실행을 전제한다(표준 `am instrument` 실행 모델 — 병렬 실행 설정 없음).
 */
private object HarnessResults {
    val lineCounts: MutableMap<String, MutableMap<Int, Int>> = mutableMapOf()
    val positiveControlCurve: MutableMap<String, MutableMap<Int, Int>> = mutableMapOf()
    val continuousAxis: MutableMap<Int, MutableMap<Double, Float>> = mutableMapOf()
    val boxHeightPx: MutableMap<String, MutableMap<Int, Int>> = mutableMapOf()
    val gridRowCount: MutableMap<Int, Int> = mutableMapOf()

    @Volatile var axis1Attempted: Boolean = false
    @Volatile var axis1Failed: Boolean = false
    @Volatile var axis2Verified: Boolean = false

    fun recordLineCount(rowId: String, fsToken: Int, count: Int) {
        lineCounts.getOrPut(rowId) { mutableMapOf() }[fsToken] = count
    }

    fun recordPositiveControl(group: String, fsToken: Int, count: Int) {
        positiveControlCurve.getOrPut(group) { mutableMapOf() }[fsToken] = count
    }

    fun recordContinuousAxis(fsToken: Int, sp: Double, measuredDp: Float) {
        continuousAxis.getOrPut(fsToken) { mutableMapOf() }[sp] = measuredDp
    }

    fun recordAxis1Result(fsToken: Int, ok: Boolean) {
        axis1Attempted = true
        if (!ok) axis1Failed = true
    }

    fun recordBoxHeight(slotId: String, fsToken: Int, heightPx: Int) {
        boxHeightPx.getOrPut(slotId) { mutableMapOf() }[fsToken] = heightPx
    }

    fun recordGridRowCount(fsToken: Int, rowCount: Int) {
        gridRowCount[fsToken] = rowCount
    }
}
