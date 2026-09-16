# 브라우저 RV(Rendering Verification) 수치 원장 채록 절차서

- **대상 산출물**: `Docunote/docs/design-preview/index.html`
- **측정 범위**: RV-1′~10′ 축 전건(측정 축 이원화 + 채록 검증 키 포함) — 각 축의 정의는 스니펫의 `axes` 블록과 아래 "3.5 판정 규칙" 절 참고
- **스니펫**: `rv-capture-snippet.js` (같은 폴더)
- **소요 단계**: 사용자 조작 **3단계** (열기 → 붙여넣기 → 출력 복사). 그 뒤 목시 체크리스트 8항목(선택적으로 같은 세션에서 함께 확인)

---

## 0. 세션 선행 유닛 게이트 (자동 — 회수 비용 논거)

세션(② 붙여넣기)은 회수 비용이 크다 — 전수 스윕 재채록은 사람이 브라우저에서 다시 3단계를 밟아야 하는 1회성 작업이다. 스니펫 결함을 세션 당일 브라우저에서 처음 발견하면 그 회수 비용을 고스란히 치르므로, 세션에 들어가기 전 저장소 CI(`./gradlew test`)가 스니펫의 순수 로직·구조를 미리 고정한다:

1. **구문 평가** — `rv-capture-snippet.js` 전문이 (async/await·for-of 를 Rhino 파싱 표면 등가로 정규화한 뒤) 파싱 가능한지. 파싱 실패는 즉시 RED — 브레이스·따옴표·쉼표 등 오타를 세션 전에 잡는다.
2. **RV-8′ 임계 분류 함수**(`classifyRv8Over`) — 합성 입력(1.5px→violation / 0.4px→informational / 0.0px→ok)으로 직접 호출해 분류 결과를 대조한다.
3. **RV-4′ 형제 결속 함수**(`findRv4EmptySiblings`) — DOM 스텁 fixture(교란 `.chrome-value` 선행 배치 포함)에서 실행해 올바른 title/sub 를 잡는지 대조한다.
4. **static 목록 이중화**(`KNOWN_STATIC_STAGE_BADGE_PREFIXES`) — 리터럴이 존재하고 비어있지 않은 문자열 배열 형태인지 확인한다(GEO 표기와의 실제 등호 대조는 브라우저 런타임에서만 가능 — measureStage 의 몫).

**유닛화 불가 범위**: 브라우저 레이아웃 엔진(폰트 메트릭·`Range.getClientRects()`·`getBoundingClientRect()`)에 의존하는 축은 Rhino(레이아웃 엔진 부재)로 검증할 수 없다 — `selfTest()`(아래 ② 참고)가 그 실측을 담당하는 유일한 1급 확인 수단이다.

이 4항이 전건 GREEN 이 아니면 세션을 시작하지 않는다.

---

## 1. 사용자 절차 (3단계)

### ① 페이지 열기

Firefox 로 아래 파일을 연다.

```
file:///<저장소 경로>/Docunote/docs/design-preview/index.html
```

열기 직후 **한 번만** 확인:

- **브라우저 확대/축소를 100% 로 초기화** — `Ctrl + 0` (원장이 `devicePixelRatio` 를 기록하므로 어긋나면 사후에 무효 판정된다)
- 창을 가급적 크게 (측정 자체는 창 크기와 무관하지만 진행 로그를 보기 편하다)
- **F5 로 새로고침** 해서 아무 것도 조작하지 않은 초기 상태로 둔다 (Light / 배율 "맞춤" / 전체 / 글꼴 100% / 밀도 280)

### ② 스니펫 붙여넣기

`F12` → **콘솔** 탭.

- Firefox 가 붙여넣기를 막으면(경고 문구가 뜨면) 콘솔에 `allow pasting` 을 입력하고 Enter — **최초 1회만** 필요하다.
- `rv-capture-snippet.js` **전문**을 복사해 콘솔에 붙여넣고 Enter.

실행 즉시 **guard-first 자기검증(`selfTest()`)이 먼저 돈다** — 합성 fixture 로 알려진 위반/비위반 패턴의 검출을 확인하고, 전건 PASS 라야 전수 스윕(Phase 1 이후)에 들어간다. 실패하면 `[RV] selfTest 실패 …` 로 즉시 중단된다 — 이 경우 채록을 진행하지 말고 실패 항목을 그대로 보고한다(위 "0. 세션 선행 유닛 게이트"가 이미 통과했다는 전제 하에서 selfTest 가 실패하면, 유닛 게이트가 못 잡는 실 레이아웃 축의 문제다).

실행 중에는 **페이지를 조작하지 말고**(클릭·스크롤·창 크기 변경 금지) **탭을 앞에 둔 채** 기다린다 — 배경 탭으로 보내면 프레임 대기가 지연돼 채록이 멈춘 것처럼 보인다.

진행 로그가 `[RV] 1/56 …` → `[RV] 56/56 …` 로 올라간다. **약 1~5분** 소요. 끝나면 `================ RV 원장 채록 완료 ================` 배너와 RED 합계가 찍힌다.

측정이 끝나면 뷰어는 **초기 상태(Light / 맞춤 / 전체 / 글꼴 100% / 밀도 280)로 자동 복원**된다.

### ③ 출력 복사해서 돌려주기

콘솔에서 아래 중 **하나**를 실행한다.

```js
__DN_RV__.download("full")     // ← 권장: JSON 파일로 저장 (dn-rv-ledger-full-*.json)
```

```js
copy(__DN_RV__.json)           // 대안: 전체 JSON 을 클립보드로
```

파일/텍스트를 그대로 돌려주면 된다. 전체 JSON 이 너무 커서 곤란하면 요약본만으로도 1차 판정이 가능하다.

```js
copy(__DN_RV__.summaryJson)    // 요약본 (확인 셀 verbatim 수치 포함)
```

> 배너에 `클립보드: failed…` 이 찍혀도 정상이다 — 위 명령을 직접 실행하면 된다.

---

## 2. 채록 검증 키 — 돌려받은 원장이 유효한지 판별하는 기준

**SHA 가 산출물과 불일치하면 그 원장은 무효**로 처분한다. 아래 값은 **현행 게시본에서 산출한 대조 기준**이며, 게시본을 재생성할 때마다 그 시점 산출물 실측으로 재산출한다 — 재게시 후 이 표를 아직 갱신하지 않은 중간 상태에서는 이 표를 원장 대조에 쓰지 않는다. 재산출의 근거는 **커밋본 `index.html` 자신의 직접 계산**이다(파일 전체 바이트의 `sha256sum`·`wc -c`, 블록 3종은 `#geometry-engine`·`#viewer-script`·첫 `style` 요소의 텍스트를 그대로 해싱) — 돌려받은 원장이 자기보고한 `keys` 를 그대로 옮겨 적어 갈음하지 않는다. 원장이 스스로를 검증하게 두면 이 표는 대조 기준이 아니라 원장의 사본이 된다.

| 키 | 기대값 |
|---|---|
| `keys.indexHtmlSha256` | `74f00a3546e4078c67c9af51c5c4efa7af101ff28648fb8b3c66d05b583989d8` (1,556,648 bytes) |
| `keys.geometryEngineSha256` | `5322cd1b1fe7d7367494cb584dd86e714d7c467f7daa2bb3e056a3aeca3c532c` (165,787 chars) |
| `keys.viewerScriptSha256` | `122e80b82284b992da5971944770866e232f3951674911eaa929d2001c246f9d` (6,661 chars) |
| `keys.styleSha256` | `98a682e498e38016f31cbea90910f34303fb5435df44f134e0d9bc575ebef40d` (232,606 chars) |
| `keys.stageCount` / `chromeStageCount` | `122` / `120` |

`file://` 로 열면 브라우저가 자기 문서 재요청(fetch)을 막으므로 **`indexHtmlSha256` 이 `null` 로 나오는 것이 정상**이다. 이 경우 나머지 세 블록 해시(기하 엔진 · 뷰어 스크립트 · 스타일)가 산출물 동일성의 판별 수단이며, 세 값 모두 위 표와 일치하면 원장은 현행 게시본 기준으로 유효하다. 세 블록의 텍스트는 파일 원문과 바이트 동일하다.

그 밖에 원장이 강제 포함하는 검증 키: `keys.devicePixelRatio` · `keys.userAgent` · `keys.capturedAt` · 조합별 `bodyClassName`(`viewer-fs-*` / `viewer-ds-*` / `viewer-theme-*` 표시 상태) · 조합별 `dsMarkersVisible`(가시 스테이지의 `stage--ds-*` 마커).

---

## 3. 산출 JSON 스키마 (후속 판정 자동화용)

최상위는 `window.__DN_RV__` = `{ full, summary, json, summaryJson, download, selfTest }`. `selfTest` 는
`selfTest()` 함수 자신(수동 재호출용, `__DN_RV__.selfTest()`) — 채록 시작 시 자동 1회 실행 결과는
`full.selfTest`/`summary.selfTest` 에 담긴다.
`json` = `JSON.stringify(full)`, `summaryJson` = `JSON.stringify(summary, null, 1)`.

### 3.1 `full` (전체 원장)

```
full
├─ schema            "dn-rv-ledger/1"
├─ ledgerGeneration  채록 세대 식별자 (채록마다 사람이 순번을 올린다)
├─ axesVersion       측정 축 정의(axes 블록) 버전 (임계·측정 원천이 바뀌면 사람이 올린다)
├─ keys              검증 키 (위 "2. 채록 검증 키" 절)
│   ├─ indexHtmlSha256 | indexHtmlBytes | indexHtmlShaSource
│   ├─ geometryEngineSha256 | geometryEngineLen
│   ├─ viewerScriptSha256 | viewerScriptLen | styleSha256 | styleLen
│   ├─ stageCount | chromeStageCount
│   ├─ devicePixelRatio | userAgent | innerWidth | innerHeight
│   └─ fontsReady | capturedAt (ISO) | capturedAtLocal
├─ axes              측정 축별 오라클 정의·한계 문면 (RV-1′~10′ + nowrap-overflow + 배율 규약)
├─ scopeNotes[]      채록 범위 축소 사실과 미채록 잔여 (Dark 축소분)
├─ selfTest          guard-first 자기검증 { pass, results[{name,pass,detail}] }
├─ staticListCrossCheck  자기참조 차단(독립 목록 vs GEO 표기 대조) { mismatches[], mismatchCount }
├─ rv3               fs 왕복 1.0→2.0→1.0 verbatim
│   ├─ roundTrip { equal, lenA, lenB, mismatchCount, mismatches[≤10] }
│   ├─ changedUnderFs200   (fs=2.0 에서 재기입된 서명 엔트리 수; 0 이면 엔진 미동작 신호)
│   └─ signatureEntries
├─ rv5               fail-loud { windowOnErrorCount, unhandledRejectionCount,
│                                consoleErrorCount, samples[], note }
├─ combos[]          조합별 측정 (Light 45 + Dark 11 = 56)
├─ restore           복원 상태 + 스윕 종단 왕복 대조
│   └─ { bodyClassName, activeButtons[], matchesInitialBodyClass,
│        initialBodyClass, initialActiveButtons[], sweepEndRoundTrip{...} }
├─ errors            원시 오류 로그
├─ runtimeMs
└─ fatal?            (채록이 중단된 경우에만 존재) { message, stack }
```

### 3.2 `full.combos[i]`

```
combo
├─ theme "light"|"dark" / ds "240".."420" / fs "80".."200"
├─ bodyClassName          검증 키 ② (표시 상태)
├─ dsMarkersVisible[]     검증 키 ③ (가시 스테이지 ds 마커)
├─ rowLedgerCaptured      이 조합이 행 원장 전량 채록 대상인가 (light/ds280/fs∈{100,130,150,170,200})
├─ engineProbeInlineTop   기하 엔진 재기입 실증 (인라인 top 문자열)
├─ engineApplied          "baseline" | true | false
├─ agg                    조합 집계
│   ├─ visibleStages
│   ├─ rv1Constrained | rv1Auto | rv1Violations | rv1Structural | rv1Worst | rv1ByClass{}
│   ├─ rv2Pairs | rv2BoxOverlaps | rv2InkOverlaps | rv2Designed | rv2WorstArea
│   ├─ rv8Checked | rv8Violations | rv8SubPx | rv8Worst | rv8ByClass{}
│   ├─ rv9Icons | rv9AllAxesPass
│   ├─ badgeSpanCount
│   └─ staticGrowthSkipped | nowrapHClipCount   (둘 다 informational — 판정 불참)
├─ rv10 { provisionalBadgeDomCount, provisionalBadgeVisibleCount, densityButtonText{} }
└─ stages[]               가시 스테이지 12개(각 stage 에 isStaticStage · staticGrowthSkipped ·
                           nowrapHClipCount 필드 추가 — 아래 "3.3 full.combos[i].stages[j]" 절 참고)
```

### 3.3 `full.combos[i].stages[j]`

```
stage
├─ stageId "Toolbar + DRAW 탭 — 280dpi | light"   (배지 문면 + 테마 — 조합 내 유일)
├─ badgeText | theme | dsMark | stageClass | stageRect{w,h}
├─ isStaticStage          GEO mode:"static" 조회 결과 — LIBRARY·OVERLAYS 만 true
├─ staticGrowthSkipped    static 스테이지 fs≠1.0 스킵 계수(informational, RV-1′/8′ 공유)
├─ nowrapHClipCount       nowrap 요소 scrollWidth>clientWidth 계수(informational)
├─ rv1  { constrainedChecked, autoSkipped, violations, structural, worst,
│          list[≤60], structuralList[≤12], byClass{} }
│        list 원소: { cls, ord, text, clientH, scrollH, overflowPx, rect{},
│                     borderTopPx, borderBottomPx, paddingTopPx, paddingBottomPx,
│                     contentBoxHpx, inkUnionH, inkTopInBox, inkBottomInBox,
│                     hasElementChildren, classifiedAs }
├─ rv2  { pairsChecked, boxOverlaps, inkOverlaps, stackedByDesign,
│          worstBoxAreaPx2, list[≤60], designList[≤12] }
│        list 원소: { a{cls,ord,text}, b{...}, aRect{}, bRect{},
│                     overlapW, overlapH, overlapAreaPx2, inkOverlapH, inkHit? }
├─ rv8  { checked, violations, subPxCount, worst, list[≤60], byClass{} }
│        list 원소: { cls, ord, text, borderBoxHpx, contentBoxHpx,
│                     inkSumH, inkUnionH, rectCount, overflowUnionPx }
│        (overSum 항은 판정에서 제외됐다 — list 원소에 overflowSumPx 없음)
├─ rv9[] (빈 상태 아이콘마다)
│        { boxRect, svgRect, svgVsBoxDelta{left,top,right,bottom}, svgMatchesBox,
│          pathInkRect, pathInkWithinBox,
│          tokenOnSurfaceVariant, computedColor, computedSvgFill,
│          colorMatchesToken, fillMatchesToken,
│          parentClientH, parentScrollH, parentFits }
├─ rv4  Library 빈 상태 3행 (해당 스테이지에만; 그 외 null)
│        { icon, title, subtitle, gapIconTitle, gapTitleSub, ordered,
│          titleFits, subFits, centersAligned }
├─ rv6[] switchRow
│        { trackRect, thumbRect, thumbCenterDy, thumbInsetTop, thumbInsetBottom,
│          thumbWithinTrack, rowTitle, rowTop, rowBottom, trackCenterVsRowCenter }
├─ badgeSpans[] { cls, text }        RV-7′
├─ cells
│   ├─ thumbPages[]  { text, rect, clientH, scrollH, fits, inkSumH, inkUnionH, inkFits }
│   ├─ segmenteds[]  { containerRect, cellCount, uniformHeight, maxCellH, minCellH,
│   │                  cellsFillContainer, cells[{text, rect, clientH, scrollH, fits,
│   │                  inkSumH, inkUnionH, inkFits}] }
│   ├─ tabs[]        { text, rect, clientH, scrollH, fits }
│   └─ shapeGrid     { domRowCount, cellCount, contentBand, panelRect,
│                      rows[{top, cellCount, cells[], gaps[], rowRight, minGap}],
│                      overflowRightPx, anyRowOverflowsBand, anyNegativeGap }
└─ rowLedger  (확인 셀 조합에서만; 그 외 null)
             { host, rows[{ ord, cls, text, inlineTop, inlineHeight, inlineLineHeight,
                            x, y, w, h, bottom, clientH, scrollH }] }
```

### 3.4 `summary` (요약본)

`schema` · `keys`(축약) · `axes` · `scopeNotes` · `selfTest { pass, results[] }` ·
`staticListCrossCheck { mismatches[], mismatchCount }` · `rv3`(축약) · `rv5` · `rv10` · `restore`(축약) ·
`totals { rv1Violations, rv1Structural, rv2BoxOverlaps, rv2InkOverlaps, rv2StackedByDesign, rv8Violations,
rv8SubPx, rv9FailCombos, combos, staticGrowthSkipped, nowrapHClipCount }` ·
`perCombo[]`(조합별 집계 한 줄, `staticGrowthSkipped`·`nowrapHClipCount` 포함) ·
`firstViolations[≤40]` · `confirmCells[]`(확인 셀 verbatim 수치).

### 3.5 판정 규칙 (자동화가 그대로 적용할 수 있는 형태)

| 축 | GREEN 조건 |
|---|---|
| RV-1′ | 전 조합 **판정 축 위반**(정수 `over ≥ 1`) `agg.rv1Violations == 0` (※ `rv1Structural` 은 텍스트 클리핑이 아닌 자식 박스 기인 초과로 분리 계상 — 0 이 아니어도 RV-1′ RED 가 아니며 `structuralList` 로 성격을 확인한다. `rv1Auto`(autoSkipped)·`staticGrowthSkipped` 는 판정 불참 — 아래 "임계·informational 규약" 참고) |
| RV-2′ | 전 조합 `agg.rv2BoxOverlaps == 0` **그리고** `agg.rv2InkOverlaps == 0` (※ `rv2Designed` = card-meta 좌/우 정렬 쌍은 설계상 스택으로 분리) |
| RV-3′ | `rv3.roundTrip.equal == true` **그리고** `restore.sweepEndRoundTrip.equal == true` **그리고** `rv3.changedUnderFs200 > 0` |
| RV-4′ | 빈 상태 스테이지의 `rv4.ordered && rv4.titleFits && rv4.subFits && rv4.centersAligned` 가 전 fs 에서 참(`.chrome-empty-icon` 기준 형제 순서 결속으로 산출) |
| RV-5′ | `rv5.windowOnErrorCount + rv5.consoleErrorCount + rv5.unhandledRejectionCount == 0` **그리고** 전 조합 `engineApplied != false` |
| RV-6′ | 전 조합 `rv6[*].thumbWithinTrack == true` 이고 `|thumbCenterDy| <= 0.05` |
| RV-7′ | `badgeSpans` 가 전 조합에서 0건(착지로 판정 대상 탭 집합이 공집합 — 무스크롤 탭 재도입 전까지 이 값은 구조적으로 0 을 벗어날 수 없다. 이 축은 양성 emit 사례가 없어 emit 로직 자체의 회귀는 검출하지 못한다) |
| RV-8′ | 전 조합 **판정 축 위반**(union 초과 `overUnion ≥ 1.0px`) `agg.rv8Violations == 0`, 확인 셀의 `segmenteds[*].uniformHeight == true` 이고 `cells[*].fits == true` (※ `overSum` 항은 판정에서 제외됐다 — union 단독) |
| RV-9′ | 전 조합 `agg.rv9AllAxesPass == true` (3축: `svgMatchesBox` · `colorMatchesToken` · `parentFits`) |
| RV-10′ | `rv10.provisionalBadgeDomCount == 0` 이고 `provisionalBadgeVisibleCount == 0` |
| 확인 셀 | `confirmCells` 의 DRAW fs=1.7/2.0 항목과 `.chrome-thumb-page` 항목이 존재하고 `fits == true` |
| **selfTest / static 목록** | `selfTest.pass == true`(guard-first 자기검증 — 실패 시 채록 자체가 이미 중단돼 있다) **그리고** `staticListCrossCheck.mismatchCount == 0`(자기참조 차단 — 독립 목록과 GEO 표기 불일치가 없어야 한다) |

**GREEN 총괄 정의**: "판정 축 위반(RV-8′ `overUnion ≥ 1.0px`, RV-1′ 정수 `over ≥ 1`) == 0 **그리고** informational 계수(`rv8SubPx`·`staticGrowthSkipped`·`autoSkipped`·`nowrapHClipCount`)는 판정에 불참하고 원장에 그대로 공시" — informational 계수를 0 으로 강제하지 않는다(공시 대상일 뿐 위반이 아니다).

**임계 단위와 밀도별 환산**: RV-1′/RV-8′ 의 판정 임계는 **px 단위**로 정의한다(브라우저가 px 도메인에서 정수로 반올림하는 축을 자르는 값이라 px 가 1차 단위 — `preview-contract.md` 의 dp 1차 단위 관례의 예외). `1.0px` 를 밀도별 dp 로 환산하면(`dp = px / (densityDpi/160)`):

| densityDpi | scalePxPerDp | 1.0px 환산 dp |
|---|---|---|
| 240 | 1.5 | 0.667dp |
| 280 | 1.75 | 0.571dp |
| 320 | 2.0 | 0.500dp |
| 360 | 2.25 | 0.444dp |
| 420 | 2.625 | 0.381dp |

**자기참조 차단 절대값 pin**: `autoSkipped` 의 조합별 절대 계수는 현행 원장 실측 **34**(OVERLAYS 다이얼로그 `height:auto` 12요소 + 비-static 스테이지 11개 각 `height:auto` 2요소 — 잉크를 수용하는 설계이므로 위반이 원리적으로 발생하지 않는다)다. `staticGrowthSkipped` 의 조합별 절대값은 기준 조합(폰트 스케일 1.0)이 **0**, 그 외 전 폰트 스케일 조합이 **18**(Library 화면 14 + 다이얼로그·Snackbar·선택 메뉴 4)이다. 재채록에서 두 값 중 하나라도 이동하면 판정 우주 자체가 옮겨간 신호(예: static/auto 스테이지·요소 구성 변경)이므로 원인을 먼저 규명한다.

> **판정 규약의 SSoT**: 위 GREEN 총괄 정의·임계 단위·밀도별 환산표·자기참조 차단 pin 은 `preview-contract.md` 의 RV 판정 공시 절을 단일 원천으로 하고, 여기서는 채록 세션 수행에 필요한 만큼만 재기술한다 — 두 문서가 갈리면 계약 쪽이 참이다.

**검증 키 불일치 시 원장 전체 무효**. `keys.geometryEngineSha256` / `viewerScriptSha256` / `styleSha256` 세 값이 위 "2. 채록 검증 키" 절의 표와 다르면 재게시 후 재채록한다.

**재채록 뒤 문면 현행성 대조 우주**: 새 원장이 유효 판정을 받으면, 그 원장에서 재현되지 않는 수치가 남아 있는지 대조한다. 대조 우주는 `preview-contract.md` 문면 **단독이 아니라**, 그 문면 + 문면이 판정 근거로 인용하는 **채널 게이트 테스트의 KDoc·리터럴**까지다 — 규약 쪽만 훑으면 같은 사실을 다르게 적은 코드 층 서술이 우주 밖으로 새고, 다음 회차의 판정이 그 서술을 근거로 삼는다. 대조 대상은 원장 파생 계수·초과량·분포와, 그 값을 낳는 체인·우주의 구성 서술(행 수·클래스·조합 범위)이다.

**세대 스코프**: 위 무효 판정은 **동일 산출물 세대 안에서만** 적용한다. 이전 세대에 채록된 원장의 검증 키는 그 세대의 산출물 SHA(당시 표 값)를 기준으로 유효하며, 산출물이 정정을 거쳐 새 세대로 넘어가는 것은 이전 원장의 무효화가 아니라 baseline 지위로의 이관이다 — 새로 채록하는 원장만 위 표(현행 게시본 기준)와 대조한다.

### 3.6 채록 범위와 미충족 잔여 (명시)

- **Light**: `fs 9 × ds 5 = 45` 조합 **전수**.
- **Dark**: 11 셀(`ds=280` 전 fs 9 + `ds=420` 의 fs=1.7/2.0)로 **축소**. Dark 스테이지는 Light 와 동일 마크업·동일 기하이므로 기하 축은 Light 채록이 대표하고, 테마 의존인 **색 축(RV-9′ tint)** 만 이 축소분이 담당한다.
- **미채록 잔여**: Dark 의 `ds∈{240,320,360}` 전 fs + `ds=420` 의 `fs∈{80,90,100,108,115,130,150}` = 34 셀의 **색 축**. 기하 축 미채록 잔여는 없다. (이 문면은 산출 JSON `scopeNotes` 에도 동일하게 실린다.)
- **행 원장(verbatim 전 행 수치)**: `light/ds=280/fs∈{1.0, 1.3, 1.5, 1.7, 2.0}` 5셀에 한정(JSON 크기 관리). 그 외 조합은 집계 + 위반 상세로 판정한다.

---

## 4. 목시 확인 체크리스트 (수치로 못 잡는 항목)

스니펫이 끝난 뒤 같은 창에서 확인한다. **각 항목은 "예/아니오 + 이상하면 한 줄 설명"** 만 돌려주면 된다. 스크린샷을 붙일 수 있으면 그 항목은 Wiki 보존 대상이 된다.

| # | 무엇을 | 어떻게 보는가 | 왜 자동 축이 못 잡는가 |
|---|---|---|---|
| **V-1** | 페이지 **로드 시점** 콘솔 오류 | F5 직후 콘솔 상단에 빨간 오류 줄이 있는지 (개수) | 스니펫의 오류 계수는 실행 구간만 덮는다 (RV-5′ 로드 구간 사각) |
| **V-2** | **도형 격자 가로 배열** | 배율 `100%` · 화면 `Toolbar` · 탭 `INSERT` · 밀도 `280` 에서 글꼴을 `130% → 150% → 170% → 200%` 로 올리며 도형 버튼 줄의 가로 배열이 깨지는지(겹침·잘림·간격 붕괴) | 가로 배열은 동결(무개정) 대상이라 자동 축이 존재하지 않는다 — 이 목시가 유일 판정 수단 |
| **V-3** | **도형 격자 하단 빈 예약 폭** | 같은 화면 `fs≥130%` 에서 도형 격자 아래에 아무 것도 없는 빈 띠가 보이는지 | 예약 행 수가 실제 DOM emit 행 수보다 많다 — 수치는 "빈 공간"을 위반으로 판정할 근거가 없다 |
| **V-4** | **초과 badge 문면 소멸** | 글꼴 `200%` · 밀도 `420` 에서 각 스테이지 좌상단에 "세로 예산 초과 …" 부기 문면이 보이지 **않는지** (착지로 판정 대상 탭 집합이 공집합 — 보이면 회귀) | 0건 소멸(판정 대상 집합 공집합) 확인은 부재 증명이라 목시 동반이 필요 |
| **V-5** | **provisional badge** | 밀도 버튼(240/280/320/360/420) 옆에 노란 잠정 표식이 붙어 있는지 (**없어야 정상**) | 0건 소멸 확인은 부재 증명이라 목시 동반이 필요 |
| **V-6** | **RV-2′ 겹침 재유입 소멸** | 탭 `DRAW` · 밀도 `280` · 글꼴 `170%` 와 `200%` 에서 도구 패널의 행들이 서로 겹쳐 보이는지 | 자동 무겹침 게이트가 현행 모델에서 구조적 항진 — 실 무겹침의 1차 증거는 브라우저 목시 |
| **V-7** | **RV-9′ 아이콘 잘림·tint** | 화면 `Library` · 밀도 `280` 에서 "문서가 없습니다" 위 문서 아이콘이 잘리지 않고 회색(on-surface-variant)으로 보이는지. `Dark` 로 전환해도 동일한지 | 박스 높이 대조는 잘림이 있어도 GREEN 이던 축(수치 축 무판별) — 잉크 목시가 보조 근거 |
| **V-8** | **잉크 pitch 이탈** | 글꼴 `200%` 에서 DRAW 펜 타입 선택기 셀 문구와 상단 탭 문구(HOME/DRAW/INSERT/LAYOUT)가 위아래로 치우쳐 보이는지 | 박스 여유가 커서 자동 클립 검출이 안 된다 |

> V-2 · V-3 · V-6 · V-7 은 스크린샷이 있으면 판정 근거로 인용된다 (인용된 캡처는 Wiki 보존).

---

## 5. 스니펫이 하지 않는 것 (안전 경계)

- 코드 저장소 파일을 **일절 수정하지 않는다**. 측정만 한다.
- DOM 변형은 **뷰어 툴바 버튼 클릭**(테마·배율·화면 그룹·글꼴·밀도)뿐이다. 노드 추가·제거·재배열, class 직접 조작, style 기입을 하지 않는다. **예외**: `selfTest()`(guard-first 자기검증)는 화면 밖 전용 컨테이너(`position:fixed; left:-99999px; visibility:hidden`)를 `document.body` 에 일시 부착해 합성 fixture 를 측정하고 검사 직후 제거한다 — 뷰어 chrome·사용자 화면에 영향이 없고, 전수 스윕이 스캔하는 `.viewer-chrome section.stage` 트리 밖이라 측정 결과도 오염시키지 않는다.
- 측정 종료(또는 중단) 후 뷰어를 **초기 상태(Light / 맞춤 / 전체 / 글꼴 100% / 밀도 280)로 복원**한다.
- 외부 네트워크에 접근하지 않는다. 유일한 `fetch` 는 지금 열려 있는 문서 자신(`location.href`)이며 `file://` 에서는 실패가 정상이다.
- `console.error` 를 채록 구간 동안만 감싸 오류를 계수하고(출력은 그대로 통과), 종료 시 원복한다.
- `__DN_RV__.download(...)` 는 **사용자가 직접 호출할 때만** 동작하며, 문서에 삽입되지 않는 detached anchor 만 쓴다.
