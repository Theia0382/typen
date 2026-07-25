package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * EN-8(apply DOM 스텁 게이트, UDQ-10=A) — 커밋본에서 byte 추출한 `geometry-engine` 블록을
 * [DomStubTreeParser] 가 만든 리터럴 DOM 스텁(문서 전체, static LIBRARY/OVERLAYS·갤러리 포함)
 * 위에서 실제로 **실행**해 `apply(fsToken)` 의 순회·산술·복원 경로를 봉인한다.
 *
 * # 왜 문서 전체를 재현하는가
 *
 * `apply()` 는 `document.getElementsByClassName('viewer-chrome')[0]` 로 루트를 먼저 찾고,
 * `sectionIndex = Math.floor(s / 2)` 로 stage 서수를 GEO 섹션에 사상한다 — 스텁이 chrome
 * 스테이지만 담으면(gallery 2섹션 + `viewer-chrome` 래퍼를 생략하면) 이 사상·스코핑 코드
 * 자체가 실행되지 않아 사상 결함을 가린 채 산술만 GREEN 이 될 수 있다. 그래서 [DomStubTreeParser]
 * 는 커밋 `<body>` 마크업을 태그 하나 빠짐없이 재현한다.
 *
 * # 스텁의 지위 — 브라우저 대리가 아니다
 *
 * 이 스텁은 `getElementsByClassName`(node 메서드 + `document` 위임)·`children`(배열)·
 * `style.top`/`style.height`(문자열 read/write)·`hasOwnProperty`/expando 만 흉내 낸다 — CSSOM·
 * 레이아웃·이벤트 없는 순수 자료구조다. 이 게이트가 봉인하는 것은 `apply()` 의 **순회·산술·
 * 복원 경로**뿐이다. **주소 서수가 가리키는 실 요소가 올바른지(주소 해석 정합)는 이 게이트의
 * 대상이 아니다** — 그 진실은 EN-4(fs=1.0 실 DOM 값 zip)가 담당한다(스텁이 요소→행 사상을
 * 엔진과 동일한 주소 모델로 유도하므로, 주소 자체의 오류는 엔진·스텁 공동 결함으로 이 게이트를
 * 통과할 수 있다 — (나)의 EN-1 parity 한계와 동형 구조). 브라우저 재열람(RV-3 왕복 확인)의
 * 1차 게이트 지위는 이 게이트 신설 이후에도 불변이다.
 *
 * # 오라클
 *
 * `apply(fsToken)` 실행 후 스텁 DOM 에서 읽은 `style.top`/`style.height` 를, **같은 실행에서
 * 별도로 호출한** `DocunoteGeometryEngine.compute(fsToken)` 산출과 대조한다 — 두 값 모두
 * `compute()` 라는 같은 순수 함수에서 나오지만, 전자는 `apply()` 의 DOM 순회·주소 해석·문자열
 * 기입을 거친 값이고 후자는 그 경로를 거치지 않은 값이라, `apply()` 자체의 결함(잘못된 서수·
 * 행 순회 누락·모드 오분기)이 있으면 둘이 갈린다 — 동어반복이 아니다(`DesignPreviewGeometryEngineManifestGateTest`/
 * `DesignPreviewGeometryEngineBaseEquivalenceGateTest` 가 파싱 트리 대 `compute()` 로 이미
 * 쓰는 것과 동형 논거).
 *
 * # RED-3 witness (guard-first, Stage 41 완료 HEAD 대상 손전사 선고정)
 *
 * 두 witness 는 **관측 전에** 커밋 산출물 인라인 리터럴을 직접 읽고(fs=1.0 pre-fix 값) 손으로
 * 옮겨 적었다 — 계산 도구(Rhino 로 `compute(115)` 1회 호출)는 fs=115 기대값 산출에만 썼고, 그
 * 결과도 관측 이전에 옮겨 적어 고정했다(§5 RED-3 절차 그대로).
 *
 * - **witness 1 — divider**: INSERT_DEFAULT@240dpi light(chrome stage 서수 8, `chrome-toolbar`
 *   직속 서수 6 — 탭 4 + label + outlinedButton 다음). 커밋 리터럴(fs=1.0) `top:228.00px`
 *   (`docs/design-preview/index.html:2813`). fs=115 기대값(`compute(115)` 섹션 4 행 2)
 *   `267.14999771118164px`.
 * - **witness 2 — iconButtonRow 첫 아이콘("B")**: HOME_DEFAULT@240dpi light(chrome stage 서수
 *   0, `chrome-toolbar` 직속 서수 7). 커밋 리터럴(fs=1.0) `top:312.00px`
 *   (`docs/design-preview/index.html:2422`). fs=115 기대값(`compute(115)` 섹션 0 행 4 top
 *   `350.09999656677246` + dyDp(4.0)×s(1.5)=6.0) = `356.09999656677246px`.
 *
 * Stage 41 완료 HEAD(이 게이트 신설 시점) 에서 두 witness 모두 `apply(115)` 후에도 top 이
 * fs=1.0 커밋 리터럴 그대로 남아 기대값과 불일치했다 — `applyToolbarSection` 이 `row.addr`
 * 없는 행(`row.k` 가 [DesignPreviewGeometryEngineGenerator.ADDRESSED_KINDS] 밖)을 완전히
 * 건너뛰었기 때문이다(`else if (row.addr >= 0)` 게이트, `DesignPreviewGeometryEngineGenerator.kt`
 * 舊 `applyToolbarSection`). 이 클래스가 그 RED 를 봉인해 GREEN 으로 전환시킨다.
 */
class DesignPreviewGeometryEngineApplyStubGateTest {

    @Serializable
    private data class VerifyResult(val checked: Int, val mismatches: List<String>)

    private val json = Json { ignoreUnknownKeys = true }

    private val stubRoot: DomStubTreeParser.DomStubNode by lazy {
        DomStubTreeParser.parseBody(GeometryEngineBlockExtractor.committedHtml())
    }

    private fun pxToDouble(style: String): Double {
        assertWithMessage("style 값이 'px' 접미가 아니다: '$style'").that(style).endsWith("px")
        return style.removeSuffix("px").toDouble()
    }

    /**
     * toolbarPanel 콘텐츠 행(switchRow 제외)·centeredBlock 행의 [JsRow.els] 전 요소를 light
     * stage 만 순회해 `apply(fsToken)` 직후 스텁 DOM 실측 top/height 를 **그 자리에서 새로
     * 호출한** `compute(fsToken)` 산출과 대조하고, 불일치 목록 + 검사 총수를 JSON 으로 반환하는
     * 함수([VERIFIER_JS])를 스텁 스코프에 등록한다. switchRow 는 4요소(제목/설명/track/thumb)가
     * 서로 다른 산식(텍스트 wrap-aware 센터링 vs track/thumb 재센터링)이라 별도
     * [switchRowVerifierJs] 가 전담한다.
     */
    private val elementVerifierJs = """
        function __verifyElements(fsToken, includeCentered) {
          var mismatches = [];
          var checked = 0;
          var chromeRoot = document.getElementsByClassName('viewer-chrome')[0];
          var stages = chromeRoot.getElementsByClassName('stage');
          var computed = DocunoteGeometryEngine.compute(fsToken);
          var s;
          for (s = 0; s < stages.length; s += 2) {
            var sectionIndex = Math.floor(s / 2);
            var section = GEO.sections[sectionIndex];
            var comp = computed[sectionIndex];
            if (!section || comp === null) { continue; }
            var stageEl = stages[s];
            if (section.mode === 'toolbarPanel') {
              var toolbar = stageEl.getElementsByClassName('chrome-toolbar')[0];
              var r;
              for (r = 0; r < section.rows.length; r++) {
                var row = section.rows[r];
                if (row.k === 'switchRow') { continue; }
                var entry = comp.rows[r];
                var k;
                for (k = 0; k < entry.els.length; k++) {
                  var e = entry.els[k];
                  var el = toolbar.children[e.o];
                  checked++;
                  if (!el) { mismatches.push('s=' + s + ' r=' + r + ' o=' + e.o + ' element missing'); continue; }
                  var top = parseFloat(el.style.top);
                  if (top !== e.top) {
                    mismatches.push('s=' + s + ' r=' + r + ' o=' + e.o + ' top ' + top + '!=' + e.top);
                  }
                  if (e.height !== null && e.height !== undefined) {
                    var height = parseFloat(el.style.height);
                    if (height !== e.height) {
                      mismatches.push('s=' + s + ' r=' + r + ' o=' + e.o + ' height ' + height + '!=' + e.height);
                    }
                  }
                }
              }
            } else if (includeCentered && section.mode === 'centeredBlock') {
              var rr;
              for (rr = 0; rr < section.rows.length; rr++) {
                var centry = comp.rows[rr];
                var kk;
                for (kk = 0; kk < centry.els.length; kk++) {
                  var ce = centry.els[kk];
                  var cel = stageEl.children[ce.o];
                  checked++;
                  if (!cel) { mismatches.push('centered s=' + s + ' r=' + rr + ' o=' + ce.o + ' element missing'); continue; }
                  var ctop = parseFloat(cel.style.top);
                  if (ctop !== ce.top) {
                    mismatches.push('centered s=' + s + ' r=' + rr + ' o=' + ce.o + ' top ' + ctop + '!=' + ce.top);
                  }
                }
              }
            }
          }
          return JSON.stringify({ checked: checked, mismatches: mismatches.slice(0, 20) });
        }
    """.trimIndent()

    /**
     * fsBase(100) 왕복 복원의 verbatim 검증 — [elementVerifierJs] 처럼 매번 새 `compute(100)`
     * 값과 대조하면 커밋 인라인 리터럴 자체가 `formatPx` 2자리 반올림값이라(EN-4/EN-6 과 동일
     * 근거) full-precision `compute(100)` 과 어긋나는 반올림 artifact false-RED 가 난다.
     * `apply()` 의 계약은 애초에 재계산이 아니라 "최초 재기입 직전 캐시한 원본 문자열을 그대로
     * 되쓰기"이므로, 이 검증도 **재기입 전 스냅샷 문자열과의 정확한 문자열 동일성**으로
     * 대조해야 계약을 정직하게 검사한다.
     */
    private val snapshotVerifierJs = """
        function __captureOriginal(includeCentered) {
          var snapshot = {};
          var chromeRoot = document.getElementsByClassName('viewer-chrome')[0];
          var stages = chromeRoot.getElementsByClassName('stage');
          var s;
          for (s = 0; s < stages.length; s += 2) {
            var sectionIndex = Math.floor(s / 2);
            var section = GEO.sections[sectionIndex];
            if (!section) { continue; }
            var stageEl = stages[s];
            if (section.mode === 'toolbarPanel') {
              var toolbar = stageEl.getElementsByClassName('chrome-toolbar')[0];
              var r, k;
              for (r = 0; r < section.rows.length; r++) {
                var row = section.rows[r];
                if (row.k === 'switchRow') { continue; }
                for (k = 0; k < row.els.length; k++) {
                  var o = row.els[k].o;
                  var el = toolbar.children[o];
                  snapshot['s' + s + 'o' + o] = { top: el.style.top, height: el.style.height };
                }
              }
            } else if (includeCentered && section.mode === 'centeredBlock') {
              var rr, kk;
              for (rr = 0; rr < section.rows.length; rr++) {
                var crow = section.rows[rr];
                for (kk = 0; kk < crow.els.length; kk++) {
                  var co = crow.els[kk].o;
                  var cel = stageEl.children[co];
                  snapshot['c' + s + 'o' + co] = { top: cel.style.top, height: cel.style.height };
                }
              }
            }
          }
          return JSON.stringify(snapshot);
        }

        function __verifyRestored(snapshotJson, includeCentered) {
          var snapshot = JSON.parse(snapshotJson);
          var mismatches = [];
          var checked = 0;
          var chromeRoot = document.getElementsByClassName('viewer-chrome')[0];
          var stages = chromeRoot.getElementsByClassName('stage');
          var s;
          for (s = 0; s < stages.length; s += 2) {
            var sectionIndex = Math.floor(s / 2);
            var section = GEO.sections[sectionIndex];
            if (!section) { continue; }
            var stageEl = stages[s];
            if (section.mode === 'toolbarPanel') {
              var toolbar = stageEl.getElementsByClassName('chrome-toolbar')[0];
              var r, k;
              for (r = 0; r < section.rows.length; r++) {
                var row = section.rows[r];
                if (row.k === 'switchRow') { continue; }
                for (k = 0; k < row.els.length; k++) {
                  var o = row.els[k].o;
                  var el = toolbar.children[o];
                  var key = 's' + s + 'o' + o;
                  var expected = snapshot[key];
                  checked++;
                  if (el.style.top !== expected.top || el.style.height !== expected.height) {
                    mismatches.push(key + ' top=' + el.style.top + '(exp ' + expected.top + ') height=' + el.style.height + '(exp ' + expected.height + ')');
                  }
                }
              }
            } else if (includeCentered && section.mode === 'centeredBlock') {
              var rr, kk;
              for (rr = 0; rr < section.rows.length; rr++) {
                var crow = section.rows[rr];
                for (kk = 0; kk < crow.els.length; kk++) {
                  var co = crow.els[kk].o;
                  var cel = stageEl.children[co];
                  var ckey = 'c' + s + 'o' + co;
                  var cexpected = snapshot[ckey];
                  checked++;
                  if (cel.style.top !== cexpected.top || cel.style.height !== cexpected.height) {
                    mismatches.push(ckey + ' top=' + cel.style.top + '(exp ' + cexpected.top + ') height=' + cel.style.height + '(exp ' + cexpected.height + ')');
                  }
                }
              }
            }
          }
          return JSON.stringify({ checked: checked, mismatches: mismatches.slice(0, 20) });
        }
    """.trimIndent()

    /** switchRow 4요소 중 track([JsRow.els] index 2)·thumb(index 3)의 재센터링 top 을 [JsComputedRow.trackTop]/[JsComputedRow.thumbTop] 과 대조한다. */
    private val switchRowVerifierJs = """
        function __verifySwitchRowTrackThumb(fsToken) {
          var mismatches = [];
          var checked = 0;
          var chromeRoot = document.getElementsByClassName('viewer-chrome')[0];
          var stages = chromeRoot.getElementsByClassName('stage');
          var computed = DocunoteGeometryEngine.compute(fsToken);
          var s;
          for (s = 0; s < stages.length; s += 2) {
            var sectionIndex = Math.floor(s / 2);
            var section = GEO.sections[sectionIndex];
            var comp = computed[sectionIndex];
            if (!section || section.mode !== 'toolbarPanel' || comp === null) { continue; }
            var toolbar = stages[s].getElementsByClassName('chrome-toolbar')[0];
            var r;
            for (r = 0; r < section.rows.length; r++) {
              var row = section.rows[r];
              if (row.k !== 'switchRow') { continue; }
              var entry = comp.rows[r];
              var trackEl = toolbar.children[row.els[2].o];
              var thumbEl = toolbar.children[row.els[3].o];
              checked += 2;
              if (!trackEl || !thumbEl) { mismatches.push('s=' + s + ' r=' + r + ' track/thumb element missing'); continue; }
              var trackTop = parseFloat(trackEl.style.top);
              var thumbTop = parseFloat(thumbEl.style.top);
              if (trackTop !== entry.trackTop) {
                mismatches.push('s=' + s + ' r=' + r + ' track top ' + trackTop + '!=' + entry.trackTop);
              }
              if (thumbTop !== entry.thumbTop) {
                mismatches.push('s=' + s + ' r=' + r + ' thumb top ' + thumbTop + '!=' + entry.thumbTop);
              }
            }
          }
          return JSON.stringify({ checked: checked, mismatches: mismatches.slice(0, 20) });
        }
    """.trimIndent()

    // ===== R27-(i) 타임박스 선실증 — 스텁 최소 실행(단일 스타일 쓰기 + 왕복)이 성립하는가 =====

    @Test
    fun `EN-8 R27-i 스텁이 이미 addr 로 재기입되던 outlinedButton 의 단일 스타일 쓰기와 fsBase 왕복 복원을 재현한다`() {
        // INSERT_DEFAULT@240dpi light(chrome stage 8) 의 outlinedButton(chrome-toolbar 직속
        // 서수 5) — Stage 41 HEAD 에서도 ADDRESSED_KINDS 안이라 이미 재기입 대상이다. 이 요소가
        // 스텁에서 정상 동작하면 스텁 자체의 최소 실행 가능성(R27-i)이 성립한다.
        DomStubApplyHarness.withStub(stubRoot) { harness ->
            val elExpr = "document.getElementsByClassName('viewer-chrome')[0]" +
                ".getElementsByClassName('stage')[8].getElementsByClassName('chrome-toolbar')[0].children[5]"

            val originalTop = harness.evalString("$elExpr.style.top")
            val originalHeight = harness.evalString("$elExpr.style.height")
            assertWithMessage("outlinedButton 커밋 리터럴 top 이 기대와 다르다").that(originalTop).isEqualTo("144.00px")
            assertWithMessage("outlinedButton 커밋 리터럴 height 가 기대와 다르다").that(originalHeight).isEqualTo("60.00px")

            harness.apply(115)
            val grownTop = harness.evalString("$elExpr.style.top")
            assertWithMessage("fs=115 재기입 후 top 이 기준점과 그대로다 — 스텁이 쓰기를 반영하지 못했다")
                .that(grownTop).isNotEqualTo(originalTop)

            harness.apply(100)
            val restoredTop = harness.evalString("$elExpr.style.top")
            val restoredHeight = harness.evalString("$elExpr.style.height")
            assertWithMessage("fsBase 왕복 후 top 이 원본 인라인 문자열과 verbatim 동일하지 않다")
                .that(restoredTop).isEqualTo(originalTop)
            assertWithMessage("fsBase 왕복 후 height 가 원본 인라인 문자열과 verbatim 동일하지 않다")
                .that(restoredHeight).isEqualTo(originalHeight)
        }
    }

    // ===== RED-3 witness — 손전사 선고정 값 대조 =====

    @Test
    fun `EN-8 RED-3 witness1 divider top 이 apply(115) 후 compute(115) 기대값과 일치한다`() {
        DomStubApplyHarness.withStub(stubRoot) { harness ->
            val elExpr = "document.getElementsByClassName('viewer-chrome')[0]" +
                ".getElementsByClassName('stage')[8].getElementsByClassName('chrome-toolbar')[0].children[6]"

            val preFixLiteral = harness.evalString("$elExpr.style.top")
            assertWithMessage("divider 커밋 리터럴(fs=1.0) top 이 손전사 기록과 다르다")
                .that(preFixLiteral).isEqualTo("228.00px")

            harness.apply(115)
            val observedTop = pxToDouble(harness.evalString("$elExpr.style.top"))

            assertWithMessage(
                "divider(witness1) top 이 apply(115) 후 손전사 고정 compute(115) 기대값(267.14999771118164)과 다르다"
            ).that(observedTop).isEqualTo(267.14999771118164)
        }
    }

    @Test
    fun `EN-8 RED-3 witness2 iconButtonRow 첫 아이콘 top 이 apply(115) 후 compute(115) 기대값과 일치한다`() {
        DomStubApplyHarness.withStub(stubRoot) { harness ->
            val elExpr = "document.getElementsByClassName('viewer-chrome')[0]" +
                ".getElementsByClassName('stage')[0].getElementsByClassName('chrome-toolbar')[0].children[7]"

            val preFixLiteral = harness.evalString("$elExpr.style.top")
            assertWithMessage("iconButtonRow 첫 아이콘 커밋 리터럴(fs=1.0) top 이 손전사 기록과 다르다")
                .that(preFixLiteral).isEqualTo("312.00px")

            harness.apply(115)
            val observedTop = pxToDouble(harness.evalString("$elExpr.style.top"))

            assertWithMessage(
                "iconButtonRow 첫 아이콘(witness2) top 이 apply(115) 후 손전사 고정 compute(115) 기대값(356.09999656677246)과 다르다"
            ).that(observedTop).isEqualTo(356.09999656677246)
        }
    }

    // ===== 전 요소 커버리지 — count pin + 불일치 0건 =====

    @Test
    fun `EN-8 toolbarPanel 콘텐츠 행 + centeredBlock 행의 전 등록 요소가 apply(115) 후 compute(115) 와 불일치 0건이다`() {
        DomStubApplyHarness.withStub(stubRoot) { harness ->
            harness.evaluate(elementVerifierJs)
            harness.apply(115)
            val result = json.decodeFromString<VerifyResult>(harness.evalString("__verifyElements(115, true)"))

            assertWithMessage("불일치 목록: ${result.mismatches}").that(result.mismatches).isEmpty()
            // 1305(toolbarPanel 45섹션 rows.n 합) + 15(centeredBlock 5섹션 rows.n 합) − 120
            // (switchRow 30 인스턴스 × 4 요소 — 이 검증에서 제외, 전용 축이 별도 담당) = 1200.
            // switchRow 30 인스턴스 산출: DRAW 계열 3변형(기본/형광펜/지우개) × 5밀도 ×
            // Section0+Section4 2개 = 30(독립 손계산 총량 pin, §2.7 요구).
            assertWithMessage("검사된 요소 수가 정확 총량 pin(1200) 과 다르다 — 스코프 붕괴 또는 등록 구성 변화")
                .that(result.checked).isEqualTo(1200)
        }
    }

    @Test
    fun `EN-8 switchRow track thumb top 이 apply(115) 후 재센터링 산식(compute trackTop thumbTop) 과 불일치 0건이다`() {
        DomStubApplyHarness.withStub(stubRoot) { harness ->
            harness.evaluate(switchRowVerifierJs)
            harness.apply(115)
            val result = json.decodeFromString<VerifyResult>(harness.evalString("__verifySwitchRowTrackThumb(115)"))

            assertWithMessage("불일치 목록: ${result.mismatches}").that(result.mismatches).isEmpty()
            assertThat(result.checked).isGreaterThan(0)
        }
    }

    // ===== fsBase 왕복 — 전 요소 verbatim 복원 =====

    @Test
    fun `EN-8 apply(115) 다음 apply(100) 후 전 등록 요소가 재기입 전 원본 인라인 문자열과 verbatim 동일하다(왕복 복원)`() {
        DomStubApplyHarness.withStub(stubRoot) { harness ->
            harness.evaluate(snapshotVerifierJs)
            val snapshot = harness.evalString("__captureOriginal(true)")

            harness.apply(115)
            harness.apply(100)
            val result = json.decodeFromString<VerifyResult>(
                harness.evalString("__verifyRestored(${jsonStringLiteral(snapshot)}, true)")
            )

            assertWithMessage("왕복 복원 후 불일치 목록: ${result.mismatches}").that(result.mismatches).isEmpty()
            assertWithMessage("왕복 복원 후 검사된 요소 수가 정확 총량 pin(1200) 과 다르다")
                .that(result.checked).isEqualTo(1200)
        }
    }

    /** [s] 를 Rhino 재평가용 JS 문자열 리터럴로 감싼다(스냅샷 JSON 을 [DomStubApplyHarness.evalString] 인자로 되돌려 넣기 위함). */
    private fun jsonStringLiteral(s: String): String = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}
