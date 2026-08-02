package com.starpiece.docunote.presentation.compose.preview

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
 * 대상이 아니다** — 그 진실은 EN-4(fs=1.0 실 DOM 값 zip, addr 축소 노출분)와
 * `DesignPreviewGeometryEngineElementZipGateTest`(els 전수 fs=1.0 zip — dy·서수 포함 전 등록
 * 요소의 커밋 DOM 앵커)가 담당한다(스텁이 요소→행 사상을 엔진과 동일한 주소 모델로 유도하므로,
 * 주소 자체의 오류는 엔진·스텁 공동 결함으로 이 게이트를 통과할 수 있다 — (나)의 EN-1 parity
 * 한계와 동형 구조). 브라우저 재열람(RV-3 왕복 확인)의 1차 게이트 지위는 이 게이트 신설
 * 이후에도 불변이다.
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
 * # RED-3 witness — 왕복 재기입 실증 지점
 *
 * 두 witness 의 **fs=1.0 리터럴**은 커밋 산출물 인라인 값을 직접 읽어 손으로 옮겨 적은 값이다.
 * **fs=115 기대값**은 실행 관측 스냅샷이다 — 모델이 이동할 때마다 재유도되는 값이라, 이 pin 의
 * 성격은 "현 시점 산출을 고정해 변경을 fail-loud 로 드러내는 변경 검출"이지 모델 정당성의
 * 독립 증거가 아니다(정당성은 1급 실측 축이 쥔다). witness 3 만 독립 손계산 근거를 함께 둔다.
 *
 * - **witness 1 — divider**: INSERT_DEFAULT@240dpi light(chrome stage 서수 8, `chrome-toolbar`
 *   직속 서수 6 — 탭 4 + label + outlinedButton 다음). 커밋 리터럴(fs=1.0) `top:289.85px`(F-1
 *   구분선 +1.0dp + F-2 선행 outlinedButton 1개의 48dp 레이아웃 슬롯 +8.0dp 반영). fs=115
 *   기대값(`compute(115)`) `311.76360041427614px`(실행 관측 스냅샷).
 * - **witness 2 — iconButtonRow 첫 아이콘("B")**: HOME_DEFAULT@240dpi light(chrome stage 서수
 *   0, `chrome-toolbar` 직속 서수 7). 커밋 리터럴(fs=1.0) `top:363.92px`(F-1 구분선 +1.0dp
 *   만 반영 — HOME 탭은 선행 outlinedButton/segmented 가 없어 F-2 기여 0). fs=115 기대값
 *   (`compute(115)`) 은 실행 관측 스냅샷이다.
 *
 * 전 요소 전파 도입 이전 HEAD(이 게이트 신설 시점)에서 두 witness 모두 `apply(115)` 후에도
 * top 이 fs=1.0 커밋 리터럴 그대로 남아 기대값과 불일치했다 — 당시 `applyToolbarSection` 이
 * `row.addr` 없는 행(`row.k` 가 [DesignPreviewGeometryEngineGenerator.ADDRESSED_KINDS] 밖)을
 * 완전히 건너뛰었기 때문이다(`else if (row.addr >= 0)` 게이트). 이 클래스가 그 RED 를 봉인해
 * GREEN 으로 전환시킨다.
 *
 * # 순회 스코프 — 검증기는 light stage 만 돈다(`s += 2`)
 *
 * light/dark 쌍은 `Math.floor(s / 2)` 로 같은 GEO 섹션을 공유하고 `apply()` 는 전 stage 를
 * 같은 코드 경로로 재기입하므로, 사상·순회·산술 결함은 light 축에서 반드시 함께 드러난다 —
 * dark stage 의 fs=1.0 값 정합 자체는 EN-4/EN-6/els 전수 zip 이 120 stage 전수로 별도
 * 커버한다(이 한정은 검증기 실행 시간 절반화의 의도적 트레이드오프다).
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
     * toolbarPanel 탭 밴드·콘텐츠 행(switchRow 제외)·centeredBlock 행의 [JsRow.els] 전 요소를
     * light stage 만 순회해 `apply(fsToken)` 직후 스텁 DOM 실측 top/height 를 **그 자리에서
     * 새로 호출한** `compute(fsToken)` 산출과 대조하고, 불일치 목록 + 검사 총수를 JSON 으로
     * 반환하는 함수를 스텁 스코프에 등록한다. 탭은 `setBox(tabEl, 0, bandH)` 재기입 계약
     * (top=0, height=밴드 높이)을 그대로 대조하고, centeredBlock 은 top 과 함께 height(`Row`
     * 모드 요소)도 대조한다. switchRow 는 4요소(제목/설명/track/thumb)가 별도 산식이라
     * [switchRowVerifierJs] 가 4요소 전담한다.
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
              var t;
              for (t = 0; t < section.tabs.length; t++) {
                var tabEl = toolbar.children[section.tabs[t].els[0].o];
                checked++;
                if (!tabEl) { mismatches.push('s=' + s + ' tab=' + t + ' element missing'); continue; }
                var tabTop = parseFloat(tabEl.style.top);
                var tabHeight = parseFloat(tabEl.style.height);
                if (tabTop !== 0) { mismatches.push('s=' + s + ' tab=' + t + ' top ' + tabTop + '!=0'); }
                if (tabHeight !== comp.bandH) {
                  mismatches.push('s=' + s + ' tab=' + t + ' height ' + tabHeight + '!=' + comp.bandH);
                }
              }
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
                  if (ce.height !== null && ce.height !== undefined) {
                    var cheight = parseFloat(cel.style.height);
                    if (cheight !== ce.height) {
                      mismatches.push('centered s=' + s + ' r=' + rr + ' o=' + ce.o + ' height ' + cheight + '!=' + ce.height);
                    }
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
     *
     * 스코프는 재기입 대상 전수다 — 탭 밴드(원본에 인라인 top 선언이 없어 빈 문자열 복원까지
     * 검증), switchRow 4요소(track/thumb restoreBox 경로 포함), 나머지 행 `els[]`,
     * centeredBlock. 왕복은 산식과 무관한 문자열 동일성이라 특수 산식 행을 제외할 이유가 없다.
     * `els[k].kids`(segmented 중첩 셀)가 있으면 그 요소의 실 DOM 직속 자식
     * (`el.children[ci]`)도 같은 key 스킴에 `'k' + ci` 접미를 더해 함께 스냅샷·복원 검증한다.
     *
     * 왕복 witness 는 `{top, height}` 뿐 아니라 **`lineHeight`** 도 스냅샷·복원 검증한다 —
     * `cacheBox`/`restoreBox`(엔진 생성기)가 `__dnLh` 로 인라인 `line-height` 문자열까지
     * 캐시·복원하므로, 이 왕복 검증이 top/height 만 대조하면 line-height 왕복 결함(예:
     * switchRow title/subEl 의 다중 줄 인라인 값이 fsBase 복귀 후 원본 빈 문자열로 돌아오지
     * 않는 결함)이 이 축을 통과한 채 남을 수 있었다. 인라인 미보유 요소는 빈 문자열이
     * 그대로 캡처·비교돼 "원래도 없었다"는 사실 자체가 왕복 대상이 된다.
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
              var t;
              for (t = 0; t < section.tabs.length; t++) {
                var tabO = section.tabs[t].els[0].o;
                var tabEl = toolbar.children[tabO];
                snapshot['s' + s + 'o' + tabO] = { top: tabEl.style.top, height: tabEl.style.height, lineHeight: tabEl.style.lineHeight };
              }
              var r, k;
              for (r = 0; r < section.rows.length; r++) {
                var row = section.rows[r];
                for (k = 0; k < row.els.length; k++) {
                  var o = row.els[k].o;
                  var el = toolbar.children[o];
                  snapshot['s' + s + 'o' + o] = { top: el.style.top, height: el.style.height, lineHeight: el.style.lineHeight };
                  if (row.els[k].kids) {
                    var j;
                    for (j = 0; j < row.els[k].kids.length; j++) {
                      var ci = row.els[k].kids[j].ci;
                      var kidEl = el.children[ci];
                      snapshot['s' + s + 'o' + o + 'k' + ci] = { top: kidEl.style.top, height: kidEl.style.height, lineHeight: kidEl.style.lineHeight };
                    }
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
                  snapshot['c' + s + 'o' + co] = { top: cel.style.top, height: cel.style.height, lineHeight: cel.style.lineHeight };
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
              var t;
              for (t = 0; t < section.tabs.length; t++) {
                var tabO = section.tabs[t].els[0].o;
                var tabEl = toolbar.children[tabO];
                var tabKey = 's' + s + 'o' + tabO;
                var tabExpected = snapshot[tabKey];
                checked++;
                if (tabEl.style.top !== tabExpected.top || tabEl.style.height !== tabExpected.height || tabEl.style.lineHeight !== tabExpected.lineHeight) {
                  mismatches.push(tabKey + ' top=' + tabEl.style.top + '(exp ' + tabExpected.top + ') height=' + tabEl.style.height + '(exp ' + tabExpected.height + ') lineHeight=' + tabEl.style.lineHeight + '(exp ' + tabExpected.lineHeight + ')');
                }
              }
              var r, k;
              for (r = 0; r < section.rows.length; r++) {
                var row = section.rows[r];
                for (k = 0; k < row.els.length; k++) {
                  var o = row.els[k].o;
                  var el = toolbar.children[o];
                  var key = 's' + s + 'o' + o;
                  var expected = snapshot[key];
                  checked++;
                  if (el.style.top !== expected.top || el.style.height !== expected.height || el.style.lineHeight !== expected.lineHeight) {
                    mismatches.push(key + ' top=' + el.style.top + '(exp ' + expected.top + ') height=' + el.style.height + '(exp ' + expected.height + ') lineHeight=' + el.style.lineHeight + '(exp ' + expected.lineHeight + ')');
                  }
                  if (row.els[k].kids) {
                    var j;
                    for (j = 0; j < row.els[k].kids.length; j++) {
                      var ci = row.els[k].kids[j].ci;
                      var kidEl = el.children[ci];
                      var kidKey = key + 'k' + ci;
                      var kidExpected = snapshot[kidKey];
                      checked++;
                      if (kidEl.style.top !== kidExpected.top || kidEl.style.height !== kidExpected.height || kidEl.style.lineHeight !== kidExpected.lineHeight) {
                        mismatches.push(kidKey + ' top=' + kidEl.style.top + '(exp ' + kidExpected.top + ') height=' + kidEl.style.height + '(exp ' + kidExpected.height + ') lineHeight=' + kidEl.style.lineHeight + '(exp ' + kidExpected.lineHeight + ')');
                      }
                    }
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
                  if (cel.style.top !== cexpected.top || cel.style.height !== cexpected.height || cel.style.lineHeight !== cexpected.lineHeight) {
                    mismatches.push(ckey + ' top=' + cel.style.top + '(exp ' + cexpected.top + ') height=' + cel.style.height + '(exp ' + cexpected.height + ') lineHeight=' + cel.style.lineHeight + '(exp ' + cexpected.lineHeight + ')');
                  }
                }
              }
            }
          }
          return JSON.stringify({ checked: checked, mismatches: mismatches.slice(0, 20) });
        }
    """.trimIndent()

    /**
     * switchRow 4요소 전담 — 제목([JsRow.els] index 0)/설명(index 1)의 top+height 를
     * [JsComputedRow.titleTop]/[JsComputedRow.titleH]/[JsComputedRow.subTop]/[JsComputedRow.subH]
     * 와, track(index 2)·thumb(index 3)의 재센터링 top 을 [JsComputedRow.trackTop]/
     * [JsComputedRow.thumbTop] 과 대조한다. 제목/설명의 인라인 `line-height`(다중 줄
     * 잉크 인라인 기입)도 [JsComputedRow.titleLineHeight]/[JsComputedRow.subLineHeight] 와
     * 대조한다 — `null` 기대값은 인라인 미설정(빈 문자열, CSS class 기본값 사용)을 뜻한다.
     */
    private val switchRowVerifierJs = """
        function __verifySwitchRowElements(fsToken) {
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
              var titleEl = toolbar.children[row.els[0].o];
              var subEl = toolbar.children[row.els[1].o];
              var trackEl = toolbar.children[row.els[2].o];
              var thumbEl = toolbar.children[row.els[3].o];
              checked += 4;
              if (!titleEl || !subEl || !trackEl || !thumbEl) { mismatches.push('s=' + s + ' r=' + r + ' switchRow element missing'); continue; }
              if (parseFloat(titleEl.style.top) !== entry.titleTop) {
                mismatches.push('s=' + s + ' r=' + r + ' title top ' + titleEl.style.top + '!=' + entry.titleTop);
              }
              if (parseFloat(titleEl.style.height) !== entry.titleH) {
                mismatches.push('s=' + s + ' r=' + r + ' title height ' + titleEl.style.height + '!=' + entry.titleH);
              }
              if (parseFloat(subEl.style.top) !== entry.subTop) {
                mismatches.push('s=' + s + ' r=' + r + ' sub top ' + subEl.style.top + '!=' + entry.subTop);
              }
              if (parseFloat(subEl.style.height) !== entry.subH) {
                mismatches.push('s=' + s + ' r=' + r + ' sub height ' + subEl.style.height + '!=' + entry.subH);
              }
              var expectedTitleLh = (entry.titleLineHeight === null || entry.titleLineHeight === undefined) ? '' : (entry.titleLineHeight + 'px');
              if (titleEl.style.lineHeight !== expectedTitleLh) {
                mismatches.push('s=' + s + ' r=' + r + ' title line-height ' + titleEl.style.lineHeight + '!=' + expectedTitleLh);
              }
              var expectedSubLh = (entry.subLineHeight === null || entry.subLineHeight === undefined) ? '' : (entry.subLineHeight + 'px');
              if (subEl.style.lineHeight !== expectedSubLh) {
                mismatches.push('s=' + s + ' r=' + r + ' sub line-height ' + subEl.style.lineHeight + '!=' + expectedSubLh);
              }
              if (parseFloat(trackEl.style.top) !== entry.trackTop) {
                mismatches.push('s=' + s + ' r=' + r + ' track top ' + trackEl.style.top + '!=' + entry.trackTop);
              }
              if (parseFloat(thumbEl.style.top) !== entry.thumbTop) {
                mismatches.push('s=' + s + ' r=' + r + ' thumb top ' + thumbEl.style.top + '!=' + entry.thumbTop);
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
        // 서수 5) — 전 요소 전파 도입 이전부터 ADDRESSED_KINDS 로 이미 재기입되던 요소다. 이
        // 요소가 스텁에서 정상 동작하면 스텁 자체의 최소 실행 가능성(R27-i)이 성립한다.
        DomStubApplyHarness.withStub(stubRoot) { harness ->
            val elExpr = "document.getElementsByClassName('viewer-chrome')[0]" +
                ".getElementsByClassName('stage')[8].getElementsByClassName('chrome-toolbar')[0].children[5]"

            val originalTop = harness.evalString("$elExpr.style.top")
            val originalHeight = harness.evalString("$elExpr.style.height")
            // F-1(TabRow 하단 구분선 +1.0dp) + 선행 라벨 행(labelMedium 자연 라인박스
            // 17.376dp)의 결합 성장이 반영된 새 커밋 top — 133.233dp × 1.5(240dpi) = 199.85px.
            // 가시 높이(40dp = 60.00px)는 outlinedButton 자기 자신의 고정 치수라 무변.
            assertWithMessage("outlinedButton 커밋 리터럴 top 이 기대와 다르다").that(originalTop).isEqualTo("199.85px")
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
            // F-1(구분선 +1.0dp) + 선행 라벨·outlinedButton 행의 자연 라인박스 결합 성장이
            // 반영된 새 커밋 top — 193.233dp × 1.5(240dpi) = 289.85px.
            assertWithMessage("divider 커밋 리터럴(fs=1.0) top 이 손전사 기록과 다르다")
                .that(preFixLiteral).isEqualTo("289.85px")

            harness.apply(115)
            val observedTop = pxToDouble(harness.evalString("$elExpr.style.top"))

            assertWithMessage(
                "divider(witness1) top 이 apply(115) 후 고정 compute(115) 관측 스냅샷(311.76360041427614)과 다르다"
            ).that(observedTop).isEqualTo(311.76360041427614)
        }
    }

    @Test
    fun `EN-8 RED-3 witness2 iconButtonRow 첫 아이콘 top 이 apply(115) 후 compute(115) 기대값과 일치한다`() {
        DomStubApplyHarness.withStub(stubRoot) { harness ->
            val elExpr = "document.getElementsByClassName('viewer-chrome')[0]" +
                ".getElementsByClassName('stage')[0].getElementsByClassName('chrome-toolbar')[0].children[7]"

            val preFixLiteral = harness.evalString("$elExpr.style.top")
            // F-1(구분선 +1.0dp) + 선행 라벨 행(labelMedium 자연 라인박스)의 결합 성장이
            // 반영된 새 커밋 top — 242.613dp × 1.5(240dpi) = 363.92px.
            assertWithMessage("iconButtonRow 첫 아이콘 커밋 리터럴(fs=1.0) top 이 손전사 기록과 다르다")
                .that(preFixLiteral).isEqualTo("363.92px")

            harness.apply(115)
            val observedTop = pxToDouble(harness.evalString("$elExpr.style.top"))

            assertWithMessage(
                "iconButtonRow 첫 아이콘(witness2) top 이 apply(115) 후 손전사 고정 compute(115) 기대값(393.0503975143433)과 다르다"
            ).that(observedTop).isEqualTo(393.0503975143433)
        }
    }

    @Test
    fun `EN-8 RED-3 witness3 kids segmented 첫 셀 height 가 apply(200) 후 compute(200) 기대값과 일치하고 왕복 복원이 verbatim 이다`() {
        // DRAW_DEFAULT@240dpi light(chrome stage 서수 2), chrome-toolbar 직속 서수 10(펜 타입
        // segmented 컨테이너 — GEO 예시 리터럴의 o:10 그 인스턴스), 그 첫 중첩 셀(ci=0, "펜").
        // fs=2.0(fsToken 200) 을 쓰는 이유 — fs=1.15(115) 는 label-large 텍스트 결합 높이 +
        // vPad 가 여전히 minH(40dp) 클램프 아래라 셀 height 가 fs=1.0 과 같은 값(60px)으로
        // 남아 "재계산됐지만 수치가 같은" 애매한 witness 가 된다. fs=2.0 은 클램프를 확실히
        // 넘겨 실제 성장을 witness1/2 와 동형으로 실증한다.
        DomStubApplyHarness.withStub(stubRoot) { harness ->
            val containerExpr = "document.getElementsByClassName('viewer-chrome')[0]" +
                ".getElementsByClassName('stage')[2].getElementsByClassName('chrome-toolbar')[0].children[10]"
            val kidExpr = "$containerExpr.children[0]"

            val preFixTop = harness.evalString("$kidExpr.style.top")
            val preFixHeight = harness.evalString("$kidExpr.style.height")
            assertWithMessage("segmented 첫 셀 커밋 리터럴(fs=1.0) top 이 기대와 다르다").that(preFixTop).isEqualTo("0.00px")
            // labelLarge 자연 라인박스 2줄(20.272+16.0=36.272)+vPad16=56.272dp(40dp 클램프를
            // 넘어서 상향, `segmented()` 가 직접 산출) × s(240dpi=1.5) = 84.408px → formatPx
            // 2자리 반올림 84.41px — 커밋 인라인은 이미 px 로 스케일된 값이다.
            assertWithMessage("segmented 첫 셀 커밋 리터럴(fs=1.0) height 가 기대와 다르다").that(preFixHeight).isEqualTo("84.41px")

            harness.apply(200)
            val grownTop = harness.evalString("$kidExpr.style.top")
            val grownHeight = pxToDouble(harness.evalString("$kidExpr.style.height"))

            assertWithMessage("apply(200) 후 top 이 컨테이너-상대 0(원본) 에서 벗어났다 — 좌표공간 오적용")
                .that(grownTop).isEqualTo(preFixTop)
            assertWithMessage(
                "segmented 첫 셀(witness3) height 가 apply(200) 후 손전사 고정 compute(200) 기대값(192.47199999999998)과 다르다"
            ).that(grownHeight).isEqualTo(192.47199999999998)

            harness.apply(100)
            val restoredTop = harness.evalString("$kidExpr.style.top")
            val restoredHeight = harness.evalString("$kidExpr.style.height")
            assertWithMessage("fsBase 왕복 후 top 이 원본 인라인 문자열과 verbatim 동일하지 않다")
                .that(restoredTop).isEqualTo(preFixTop)
            assertWithMessage("fsBase 왕복 후 height 가 원본 인라인 문자열과 verbatim 동일하지 않다")
                .that(restoredHeight).isEqualTo(preFixHeight)
        }
    }

    // ===== 전 요소 커버리지 — count pin + 불일치 0건 =====

    @Test
    fun `EN-8 탭 밴드 + toolbarPanel 콘텐츠 행 + centeredBlock 행의 전 등록 요소가 apply(115) 후 compute(115) 와 불일치 0건이다`() {
        DomStubApplyHarness.withStub(stubRoot) { harness ->
            harness.evaluate(elementVerifierJs)
            harness.apply(115)
            val result = json.decodeFromString<VerifyResult>(harness.evalString("__verifyElements(115, true)"))

            assertWithMessage("불일치 목록: ${result.mismatches}").that(result.mismatches).isEmpty()
            // 1305(toolbarPanel 45섹션 rows.n 합) + 180(탭 45섹션 × 4) + 15(centeredBlock
            // 5섹션 rows.n 합) − 120(switchRow 30 인스턴스 × 4 요소 — 전용 축이 4요소 전담)
            // = 1380. switchRow 30 인스턴스 산출: DRAW 계열 3변형(기본/형광펜/지우개) × 5밀도
            // × Section0+Section4 2개 = 30(독립 손계산 총량 pin).
            assertWithMessage("검사된 요소 수가 정확 총량 pin(1380) 과 다르다 — 스코프 붕괴 또는 등록 구성 변화")
                .that(result.checked).isEqualTo(1380)
        }
    }

    @Test
    fun `EN-8 switchRow 4요소(제목 설명 track thumb) 가 apply(115) 후 compute 산출과 불일치 0건이다`() {
        DomStubApplyHarness.withStub(stubRoot) { harness ->
            harness.evaluate(switchRowVerifierJs)
            harness.apply(115)
            val result = json.decodeFromString<VerifyResult>(harness.evalString("__verifySwitchRowElements(115)"))

            assertWithMessage("불일치 목록: ${result.mismatches}").that(result.mismatches).isEmpty()
            // 정확 총량 pin — switchRow 30 인스턴스(DRAW 3변형 × 5밀도 × Section0/4) × 4요소
            // = 120. 하한 단언이 아니라 정확 pin 이어야 섹션 사상·행 필터의 스코프 붕괴가
            // 드러난다.
            assertWithMessage("검사된 switchRow 요소 수가 정확 총량 pin(120) 과 다르다 — 스코프 붕괴")
                .that(result.checked).isEqualTo(120)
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
            // 1305(toolbarPanel rows.n 합, switchRow 120 포함 — 왕복은 산식 무관 문자열 동일성
            // 이라 특수 산식 행도 제외하지 않는다) + 180(탭 45섹션 × 4 — 인라인 top 이 없던
            // 요소의 빈 문자열 복원까지 검증) + 15(centeredBlock) + 170(kids 축, D74=A — 11행/
            // 34셀 census × 5밀도, light stage 전용이라 Light/Dark 이중 계상 없음) = 1670.
            assertWithMessage("왕복 복원 후 검사된 요소 수가 정확 총량 pin(1670) 과 다르다")
                .that(result.checked).isEqualTo(1670)
        }
    }

    /** [s] 를 Rhino 재평가용 JS 문자열 리터럴로 감싼다(스냅샷 JSON 을 [DomStubApplyHarness.evalString] 인자로 되돌려 넣기 위함). */
    private fun jsonStringLiteral(s: String): String = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}
