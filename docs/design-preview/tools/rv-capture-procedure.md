# DOCUNOTE-203 Iteration 9 — AC-4 브라우저 RV 수치 원장 채록 절차서

- **대상 산출물**: `Docunote/docs/design-preview/index.html` (커밋 `7ded8eb8`, working tree clean)
- **근거**: Planning §2.7.2 (D111=A — 측정 축 이원화 + 채록 검증 키 + 범위 RV-1′~10′ 전건) / Finalize §8.1 MC-1·MC-2·MC-3, §8.2 MC-5
- **스니펫**: `rv-capture-snippet.js` (같은 폴더)
- **소요 단계**: 사용자 조작 **3단계** (열기 → 붙여넣기 → 출력 복사). 그 뒤 목시 체크리스트 8항목(선택적으로 같은 세션에서 함께 확인)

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

실행 중에는 **페이지를 조작하지 말고**(클릭·스크롤·창 크기 변경 금지) **탭을 앞에 둔 채** 기다린다 — 배경 탭으로 보내면 프레임 대기가 지연돼 채록이 멈춘 것처럼 보인다.

진행 로그가 `[RV] 1/56 …` → `[RV] 56/56 …` 로 올라간다. **약 1~5분** 소요. 끝나면 `================ DOCUNOTE-203 RV 원장 채록 완료 ================` 배너와 RED 합계가 찍힌다.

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

Planning §2.7.2 는 **SHA 가 산출물과 불일치하면 그 원장을 무효**로 처분한다. 아래 값이 대조 기준이다 (커밋 `7ded8eb8` 의 `docs/design-preview/index.html` 에서 산출).

| 키 | 기대값 |
|---|---|
| `keys.indexHtmlSha256` | `be4ab4ef4851a0793f8b3cf7eac70b98d4467f3ef278e3786f49ff87a1ac03e9` (1,383,887 bytes) |
| `keys.geometryEngineSha256` | `8fe9a8484cb5fe7a6d7868ec4aee42fe34e94148c21d9955b60a2e87dd62fc26` |
| `keys.viewerScriptSha256` | `122e80b82284b992da5971944770866e232f3951674911eaa929d2001c246f9d` |
| `keys.styleSha256` | `d11a2bc4d78ac987202ba13bf21aaeece2c086ceef9c7de8db1236aed0135a42` |
| `keys.stageCount` / `chromeStageCount` | `122` / `120` |

`file://` 로 열면 브라우저가 자기 문서 재요청(fetch)을 막으므로 **`indexHtmlSha256` 이 `null` 로 나오는 것이 정상**이다. 이 경우 나머지 세 블록 해시(기하 엔진 · 뷰어 스크립트 · 스타일)가 산출물 동일성의 판별 수단이며, 세 값 모두 위 표와 일치하면 원장은 `7ded8eb8` 산출물 기준으로 유효하다. 세 블록의 텍스트는 파일 원문과 바이트 동일하다.

그 밖에 원장이 강제 포함하는 검증 키: `keys.devicePixelRatio` · `keys.userAgent` · `keys.capturedAt` · 조합별 `bodyClassName`(`viewer-fs-*` / `viewer-ds-*` / `viewer-theme-*` 표시 상태) · 조합별 `dsMarkersVisible`(가시 스테이지의 `stage--ds-*` 마커).

---

## 3. 산출 JSON 스키마 (후속 판정 자동화용)

최상위는 `window.__DN_RV__` = `{ full, summary, json, summaryJson, download }`.
`json` = `JSON.stringify(full)`, `summaryJson` = `JSON.stringify(summary, null, 1)`.

### 3.1 `full` (전체 원장)

```
full
├─ schema            "dn-rv-ledger/1"
├─ issue "DOCUNOTE-203" / iteration 9 / ac "AC-4" / decision "D111=A"
├─ keys              검증 키 (§2)
│   ├─ indexHtmlSha256 | indexHtmlBytes | indexHtmlShaSource
│   ├─ geometryEngineSha256 | geometryEngineLen
│   ├─ viewerScriptSha256 | viewerScriptLen | styleSha256 | styleLen
│   ├─ stageCount | chromeStageCount
│   ├─ devicePixelRatio | userAgent | innerWidth | innerHeight
│   └─ fontsReady | capturedAt (ISO) | capturedAtLocal
├─ axes              측정 축별 오라클 정의·한계 문면 (RV-1′~10′ + 배율 규약)
├─ scopeNotes[]      채록 범위 축소 사실과 미채록 잔여 (Dark 축소분)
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
│   ├─ rv8Checked | rv8Violations | rv8Worst | rv8ByClass{}
│   ├─ rv9Icons | rv9AllAxesPass
│   └─ badgeSpanCount
├─ rv10 { provisionalBadgeDomCount, provisionalBadgeVisibleCount, densityButtonText{} }
└─ stages[]               가시 스테이지 12개
```

### 3.3 `full.combos[i].stages[j]`

```
stage
├─ stageId "Toolbar + DRAW 탭 — 280dpi | light"   (배지 문면 + 테마 — 조합 내 유일)
├─ badgeText | theme | dsMark | stageClass | stageRect{w,h}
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
├─ rv8  { checked, violations, worst, list[≤60], byClass{} }
│        list 원소: { cls, ord, text, borderBoxHpx, contentBoxHpx,
│                     inkSumH, inkUnionH, rectCount, overflowSumPx, overflowUnionPx }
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
├─ badgeSpans[] { cls, text }        RV-7′ / U-16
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

`schema` · `keys`(축약) · `axes` · `scopeNotes` · `rv3`(축약) · `rv5` · `rv10` · `restore`(축약) ·
`totals { rv1Violations, rv1Structural, rv2BoxOverlaps, rv2InkOverlaps, rv2StackedByDesign, rv8Violations, rv9FailCombos, combos }` ·
`perCombo[]`(조합별 집계 한 줄) · `firstViolations[≤40]` · `confirmCells[]`(확인 셀 verbatim 수치).

### 3.5 판정 규칙 (자동화가 그대로 적용할 수 있는 형태)

| 축 | GREEN 조건 |
|---|---|
| RV-1′ | 전 조합 `agg.rv1Violations == 0` (※ `rv1Structural` 은 텍스트 클리핑이 아닌 자식 박스 기인 초과로 분리 계상 — 0 이 아니어도 RV-1′ RED 가 아니며 `structuralList` 로 성격을 확인한다) |
| RV-2′ | 전 조합 `agg.rv2BoxOverlaps == 0` **그리고** `agg.rv2InkOverlaps == 0` (※ `rv2Designed` = card-meta 좌/우 정렬 쌍은 설계상 스택으로 분리) |
| RV-3′ | `rv3.roundTrip.equal == true` **그리고** `restore.sweepEndRoundTrip.equal == true` **그리고** `rv3.changedUnderFs200 > 0` |
| RV-4′ | 빈 상태 스테이지의 `rv4.ordered && rv4.titleFits && rv4.subFits && rv4.centersAligned` 가 전 fs 에서 참 |
| RV-5′ | `rv5.windowOnErrorCount + rv5.consoleErrorCount + rv5.unhandledRejectionCount == 0` **그리고** 전 조합 `engineApplied != false` |
| RV-6′ | 전 조합 `rv6[*].thumbWithinTrack == true` 이고 `|thumbCenterDy| <= 0.05` |
| RV-7′ | `badgeSpans` 가 fs=2.0/ds=420 조합에서 4건 (U-16 고유 튜플 대조) |
| RV-8′ | 전 조합 `agg.rv8Violations == 0`, 확인 셀의 `segmenteds[*].uniformHeight == true` 이고 `cells[*].fits == true` |
| RV-9′ | 전 조합 `agg.rv9AllAxesPass == true` (3축: `svgMatchesBox` · `colorMatchesToken` · `parentFits`) |
| RV-10′ | `rv10.provisionalBadgeDomCount == 0` 이고 `provisionalBadgeVisibleCount == 0` |
| 확인 셀 | `confirmCells` 의 DRAW fs=1.7/2.0 항목과 `.chrome-thumb-page` 항목이 존재하고 `fits == true` |

**검증 키 불일치 시 원장 전체 무효** (Planning §2.7.2). `keys.geometryEngineSha256` / `viewerScriptSha256` / `styleSha256` 세 값이 §2 표와 다르면 재게시 후 재채록한다.

### 3.6 채록 범위와 미충족 잔여 (명시)

- **Light**: `fs 9 × ds 5 = 45` 조합 **전수**.
- **Dark**: 11 셀(`ds=280` 전 fs 9 + `ds=420` 의 fs=1.7/2.0)로 **축소**. Dark 스테이지는 Light 와 동일 마크업·동일 기하이므로 기하 축은 Light 채록이 대표하고, 테마 의존인 **색 축(RV-9′ tint)** 만 이 축소분이 담당한다.
- **미채록 잔여**: Dark 의 `ds∈{240,320,360}` 전 fs + `ds=420` 의 `fs∈{80,90,100,108,115,130,150}` = 34 셀의 **색 축**. 기하 축 미채록 잔여는 없다. (이 문면은 산출 JSON `scopeNotes` 에도 동일하게 실린다.)
- **행 원장(verbatim 전 행 수치)**: `light/ds=280/fs∈{1.0, 1.3, 1.5, 1.7, 2.0}` 5셀에 한정(JSON 크기 관리). 그 외 조합은 집계 + 위반 상세로 판정한다.

---

## 4. 목시 확인 체크리스트 (수치로 못 잡는 항목)

스니펫이 끝난 뒤 같은 창에서 확인한다. **각 항목은 "예/아니오 + 이상하면 한 줄 설명"** 만 돌려주면 된다. 스크린샷을 붙일 수 있으면 그 항목은 D110=B 규약으로 Wiki 보존 대상이 된다.

| # | 무엇을 | 어떻게 보는가 | 왜 자동 축이 못 잡는가 |
|---|---|---|---|
| **V-1** | 페이지 **로드 시점** 콘솔 오류 | F5 직후 콘솔 상단에 빨간 오류 줄이 있는지 (개수) | 스니펫의 오류 계수는 실행 구간만 덮는다 (RV-5′ 로드 구간 사각) |
| **V-2** | **M-9 / F-4 도형 격자 가로 배열** | 배율 `100%` · 화면 `Toolbar` · 탭 `INSERT` · 밀도 `280` 에서 글꼴을 `130% → 150% → 170% → 200%` 로 올리며 도형 버튼 줄의 가로 배열이 깨지는지(겹침·잘림·간격 붕괴) | D103=B 로 가로 배열은 동결(무개정)이라 자동 축이 존재하지 않는다 — 이 목시가 유일 판정 수단 |
| **V-3** | **MC-6 격자 하단 빈 예약 폭** | 같은 화면 `fs≥130%` 에서 도형 격자 아래에 아무 것도 없는 빈 띠가 보이는지 | census 는 3행을 예약하나 DOM 은 2행만 emit — 수치는 "빈 공간"을 위반으로 판정할 근거가 없다 |
| **V-4** | **U-16 초과 badge 문면** | 글꼴 `200%` · 밀도 `420` 에서 각 스테이지 좌상단 배지 뒤에 붙는 "세로 예산 초과 …" 부기 문면이 실제로 읽히는지 (4건) | 존재·계수는 자동이나 "읽히는가"는 목시 |
| **V-5** | **U-17 provisional badge** | 밀도 버튼(240/280/320/360/420) 옆에 노란 잠정 표식이 붙어 있는지 (**없어야 정상**) | 0건 소멸 확인은 부재 증명이라 목시 동반이 필요 |
| **V-6** | **RV-2′ / F-3 겹침 재유입 소멸** | 탭 `DRAW` · 밀도 `280` · 글꼴 `170%` 와 `200%` 에서 도구 패널의 행들이 서로 겹쳐 보이는지 | 자동 무겹침 게이트가 현행 모델에서 구조적 항진(Audit T-2) — 실 무겹침의 1차 증거는 브라우저 목시 |
| **V-7** | **RV-9′ 아이콘 잘림·tint** | 화면 `Library` · 밀도 `280` 에서 "문서가 없습니다" 위 문서 아이콘이 잘리지 않고 회색(on-surface-variant)으로 보이는지. `Dark` 로 전환해도 동일한지 | 박스 높이 대조는 잘림이 있어도 GREEN 이던 축(AC-4 무판별) — 잉크 목시가 보조 근거 |
| **V-8** | **MC-7 잉크 pitch 이탈** | 글꼴 `200%` 에서 DRAW 펜 타입 선택기 셀 문구와 상단 탭 문구(HOME/DRAW/INSERT/LAYOUT)가 위아래로 치우쳐 보이는지 | 박스 여유가 커서 자동 클립 검출이 안 된다 |

> V-2 · V-3 · V-6 · V-7 은 스크린샷이 있으면 판정 근거로 인용된다 (D110=B — 인용된 캡처는 Wiki 보존).

---

## 5. 스니펫이 하지 않는 것 (안전 경계)

- 코드 저장소 파일을 **일절 수정하지 않는다**. 측정만 한다.
- DOM 변형은 **뷰어 툴바 버튼 클릭**(테마·배율·화면 그룹·글꼴·밀도)뿐이다. 노드 추가·제거·재배열, class 직접 조작, style 기입을 하지 않는다.
- 측정 종료(또는 중단) 후 뷰어를 **초기 상태(Light / 맞춤 / 전체 / 글꼴 100% / 밀도 280)로 복원**한다.
- 외부 네트워크에 접근하지 않는다. 유일한 `fetch` 는 지금 열려 있는 문서 자신(`location.href`)이며 `file://` 에서는 실패가 정상이다.
- `console.error` 를 채록 구간 동안만 감싸 오류를 계수하고(출력은 그대로 통과), 종료 시 원복한다.
- `__DN_RV__.download(...)` 는 **사용자가 직접 호출할 때만** 동작하며, 문서에 삽입되지 않는 detached anchor 만 쓴다.
