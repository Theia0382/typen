# DOCUNOTE-249 실기기 검증 절차 — 결정론적 실패 주입 + M1~M21 매트릭스

Planning §4.2 (`Iter01-Planning-01-스냅샷격리보존복구설계.md`)의 실기기 검증 계획을 실행
가능한 명령으로 확정한 절차서다. 이 문서 자체는 검증 결과를 담지 않는다 — 결과는 Implementation
Finalize Worklog의 `realDeviceRequired` 항목으로 별도 기록한다.

## 0. 전제

- `applicationId = com.starpiece.docunote` (userdebug 빌드 또는 `run-as` 가 허용된 디바이스/
  에뮬레이터 — Android 는 `run-as` 로 앱 전용 디렉터리에 셸 접근을 허용한다. 선례:
  DOCUNOTE-229 M5 마커 주입)
- 앱 전용 저장소 루트: `/data/data/com.starpiece.docunote/files/library/`
  (`LocalFileManager.getDefaultDirectory()` — 기기별 `/data/user/0/...` 별칭일 수 있으므로
  `run-as` 셸 안에서는 상대 경로 `files/library/` 로 접근한다)
- 파일 명명 규약 (SSoT — `LocalFileManager.generateLibraryFileName` / `MarkerFileSaveFailureStore`
  / `SidecarRecoverySnapshotStore`):
  - 본 파일: `files/library/{itemId}.dnote`
  - 실패 마커: `files/library/{itemId}.dnote.savefail`
  - 사이드카 payload: `files/library/recovery/{itemId}.dnote.recovery`
  - 사이드카 meta: `files/library/recovery/{itemId}.dnote.recovery-meta`
- `itemId` 는 `run-as` 셸의 `ls files/library/*.dnote` 로 확인한다 — 파일명 자체가
  `{itemId}.dnote` 다. 문서가 여럿이면 대상 문서를 한 번 편집·저장한 뒤
  `ls -t files/library/*.dnote | head -1` 로 최근 수정 파일을 특정한다(검증 전용 문서 1건만
  남겨두면 특정 절차 자체가 불필요하다).
- 매 시나리오 종료 후 반드시 원복한다 — 원복하지 않으면 후속 시나리오가 오염된다.
  - 디렉터리 권한 원복은 `chmod 700` 이다 — `644` 는 traverse 비트(`x`)가 없어 디렉터리에
    적용하면 앱이 자기 데이터 디렉터리를 열지 못한다. `644` 는 1.2 의 **파일** 권한 원복 값이다.
  - 1.2 로 손상시킨 본 파일은 백업본 복원 또는 앱 데이터 초기화로 원복한다.
  - 1.5 변종 C 로 점유한 목적지는 `rmdir` 후 백업 `.dnote` 복원으로 원복한다 (1.5 참조).

## 1. 결정론적 실패 주입 수단 (Planning §4.2 후보 2안 — 확정)

### 1.1 (주안) 쓰기 차단 — 저장 실패 유발

라이브러리 디렉터리를 읽기 전용으로 만들어 `writeAtomic` 의 **목적지 원자 교체**를 실패시킨다.
DOCUNOTE-229 M5 마커 주입 선례의 확장(디렉터리 단위로 넓힌 것)이다.

**메커니즘**: tmp 스테이징 파일은 `files/library` 가 아니라 앱 cache 디렉터리
(`cacheDir/dnote-tmp/`)에 생성되므로(`LocalFileManager.kt:280-307` — `tmpDir()` / `newTmpFile()`)
tmp 작성과 `fd.sync()` 는 차단 상태에서도 정상 통과한다. 실패는 그 뒤 두 지점에서 난다 —
목적지 부모 디렉터리 생성(`LocalFileManager.kt:135-140` `parent.mkdirs()`, 부모가 없을 때만)과
tmp → 목적지 이동(`AtomicFileMove.kt:36-52` `Files.move`)이다. `chmod 555` 는 이 두 지점을
막는다.

차단 범위를 어디까지 잡느냐에 따라 `snapshotPreserved` 결과가 갈리므로 두 변종으로 분리한다.
사이드카 디렉터리(`files/library/recovery`)의 사전 존재 여부가 그 축이다.

**변종 A — 본 저장만 실패, 사이드카는 보존** (`snapshotPreserved = true`)

M1 / M2 / M3 / M5 / M6 / M9 의 전제다. 사이드카 디렉터리를 미리 만들고 그 부모만 잠근다 —
`recovery` 가 쓰기 가능하면 사이드카 payload/meta 의 이동은 성공한다(부모 `library` 에는
traverse 비트 `x` 만 있으면 되고 `555` 가 이를 유지한다).

```sh
# 사이드카 디렉터리 선행 생성 — 최초 실행 시 필수 (없으면 mkdirs 가 막혀 변종 B 가 된다)
adb shell run-as com.starpiece.docunote sh -c 'mkdir -p files/library/recovery'

# 차단 (본 파일 목적지만 잠근다)
adb shell run-as com.starpiece.docunote sh -c 'chmod 555 files/library'

# (앱에서 편집 → 자동 저장 실패 유도 → 관측)

# 원복 (필수 — 다음 시나리오 전에 반드시 실행)
adb shell run-as com.starpiece.docunote sh -c 'chmod 700 files/library'
```

**변종 B — 사이드카까지 실패** (`snapshotPreserved = false`)

M10 의 전제다. 본 저장·마커 기록·사이드카 기록이 같은 원인으로 동시에 실패한다.

```sh
# 차단 (안쪽 → 바깥쪽 순서)
adb shell run-as com.starpiece.docunote sh -c \
  'mkdir -p files/library/recovery; chmod 555 files/library/recovery; chmod 555 files/library'

# 원복 (바깥쪽 → 안쪽 순서 — 바깥이 잠긴 채로는 안쪽에 도달하지 못한다)
adb shell run-as com.starpiece.docunote sh -c \
  'chmod 700 files/library; chmod 700 files/library/recovery'
```

M10 은 이 상태에서 크래시 없이 `false` 문면이 뜨는지를 본다. D7 fsync 예산 관측(M7)은
변종 A 로 수행한다.

**변종 A 의 마커 한계** — `chmod 555 files/library` 는 사이드카 이동(`recovery` 하위)뿐 아니라
실패 마커의 목적지 이동(`files/library/{itemId}.dnote.savefail` — `MarkerFileSaveFailureStore.kt`
가 같은 `writeAtomic`/`Files.move` 경로를 공유)도 함께 막는다. 즉 변종 A 로는 **사이드카만
남고 마커는 기록되지 않는다.** 마커 정본 분기(`resolveRecoveryFailureInfo` — 마커 존재 시
마커 우선, §1.3 이 다루는 meta 폴백보다 우선)를 태우거나 폐기 후 마커 Snackbar 잔존을 보려면
아래 1.4 의 수동 주입이, 실제 실패 경로가 남긴 마커 자체가 필요하면 아래 1.5 의 변종 C 가
필요하다.

**마커 의존 행 등재** — 이 한계에 걸리는 행은 M2 (c) / M3 ③ / M5 ③ / M12b / M13 / M18 이다. 각 행이
요구하는 전제는 아래와 같다. 전제 없이 행을 그대로 수행하면 마커가 애초에 없어 관측이 항상
음성으로 끝나므로, 그 음성을 결함으로 오기록하지 않도록 반드시 대조한다.

| 행 | 마커 확보 수단 |
|---|---|
| M3 ③ / M5 ③ | §1.4 수동 주입 — 마커 정본 분기·잔존 UX 만 관측하므로 주입분으로 충분 |
| M2 (c) | §1.4 수동 주입(원복 직후 주입 → 재탭). 실제 실패 경로가 남긴 마커의 소거까지 보려면 §1.5 변종 C 로 M2 를 1회 더 수행 |
| M18 | §1.4 수동 주입 — 마커 표출 국면(`savingState = Idle`)만 관측하므로 주입분으로 충분 |
| M12b / M13 | §1.5 변종 C **필수** — "취소 내성이 마커를 남겼다"(M12b) / "저장 성공이 마커를 지웠다"(M13) 는 판별이라, 수동 주입분으로는 주입분과 실제 기록분을 구분할 수 없어 관측이 오염된다 |

### 1.2 (보조) 본 파일 손상 — Error 분기 재현

```sh
adb shell run-as com.starpiece.docunote sh -c \
  'dd if=/dev/zero of=files/library/{itemId}.dnote bs=1 count=16 conv=notrunc'
```

첫 16바이트를 0으로 덮어 ZIP 컨테이너를 손상시킨다 — 다음 Editor 진입이 `loadDocument` 실패
(`LoadResult.Error`) 로 귀결되어 M4(재진입 Error 분기 통합 modal) 를 재현한다. 손상 전 원본을
`cp` 로 백업해두고 시나리오 종료 후 복원한다.

### 1.3 (부속) 사이드카 수동 주입 — stale 세대 대조 재현 (M6)

```sh
# 정상 실패 1건을 먼저 만들어 payload+meta 쌍을 남긴 뒤(1.1 변종 A 절차),
# meta 의 baselineMainMtime 을 인위적으로 과거 값으로 되돌려 stale 을 재현한다.
adb shell run-as com.starpiece.docunote sh -c \
  'cat files/library/recovery/{itemId}.dnote.recovery-meta'
# baselineMainMtime 필드를 확인 후, 본 파일을 touch 로 mtime 전진시켜 세대를 끊는다.
adb shell run-as com.starpiece.docunote sh -c 'touch files/library/{itemId}.dnote'
```

### 1.4 (부속) 마커 수동 주입 — 정본 분기 · 폐기 후 마커 잔존 · 재진입 마커 국면 조성 (M3 ③ / M5 ③ / M2 (c) / M18)

DOCUNOTE-229 M5 가 실제 저장 실패를 거치지 않고 `run-as` 로 마커를 직접 배치해 재진입 Snackbar
분기를 재현한 선례를 그대로 확장한다 — 1.1 변종 A 는 이 파일 목적지 자체를 잠그므로(위
"변종 A 의 마커 한계") 변종 A 구간에서는 실제 실패 경로로 마커를 만들 수 없다. 마커 **값**을
통제해 정본 분기를 대조하려면 직접 배치가 필요하고, 실제 실패 경로가 남긴 마커 자체가 필요하면
1.5 변종 C 를 쓴다.

마커 페이로드는 `MarkerFileSaveFailureStore`(`SaveFailureMarkerPayload`)의 wire 형식과 동일한
2 필드 JSON `{"failedAt": <Long, epoch millis>, "reason": "<String>"}` 이다. `reason` 값은
`AutoSaveController.normalizeReason` 이 만드는 한 줄 요약을 사람이 읽기 좋게 흉내 낸 임의
문자열이면 충분하다 — M3/M5 가 검증하는 대상은 표출·잔존·소거 UX 이지 `normalizeReason` 자체의
정확도가 아니며, 그 축은 `AutoSaveControllerTest` 가 이미 커버한다.

```sh
# library 디렉터리가 쓰기 가능한 상태(chmod 700, 원복 후)에서 실행한다 — 555 상태에서는
# 이 주입 자체도 막힌다.
adb shell run-as com.starpiece.docunote sh -c \
  'printf "%s" "{\"failedAt\":$(date +%s000),\"reason\":\"저장 실패 (수동 주입, 실기기 검증용)\"}" \
   > files/library/{itemId}.dnote.savefail'

# 확인
adb shell run-as com.starpiece.docunote sh -c 'cat files/library/{itemId}.dnote.savefail'

# 정리 (필요 시 — 해당 시나리오의 정상 소거 경로로 자연 삭제되지 않는 경우에만)
adb shell run-as com.starpiece.docunote sh -c 'rm -f files/library/{itemId}.dnote.savefail'
```

**M3 ③(마커 정본 분기) 적용**: 1.1 변종 A 로 사이드카(payload+meta)를 먼저 만든 뒤, 위 명령으로
같은 `itemId` 에 마커를 추가 배치하고 재진입한다. `resolveRecoveryFailureInfo` 가 마커를
우선하므로 modal 문면이 마커의 `failedAt`/`reason` 을 반영하는지 확인한다(meta 값과 다른
`reason` 문자열을 주입해 대조하면 우선순위를 명확히 구분할 수 있다).

**M5 ③(폐기 후 마커 Snackbar 잔존) 적용**: 1.1 변종 A 로 사이드카를 만든 뒤 위 명령으로 마커를
추가 배치 → modal 에서 [폐기] 선택(사이드카만 소거, 마커는 폐기 대상이 아님 — `EditorScreenHost`
의 `onDiscard` 는 `recoverySnapshotStore.clear` 만 호출) → Library 복귀 → 별도 문서 재진입 시
마커 기반 Snackbar 가 여전히 뜨는지 확인한다.

**M2 (c)(연타 후 마커 소거) 적용**: M2 의 원복(`chmod 700 files/library`) **직후**, 재탭 **전에**
위 명령으로 마커를 주입한다 — 변종 A 구간에서는 마커가 생성되지 않아 주입 없이는 소거를 확인할
대상 자체가 없다. 단 주입분의 소거는 "소거 코드가 도는가" 까지만 보증한다 — 실패 경로가 남긴
마커의 소거까지 보려면 1.5 변종 C 로 M2 를 1회 더 수행한다.

**M18(재진입 마커 국면 조성) 적용**: 사이드카 없이 위 명령으로 마커만 배치한 뒤 문서를
재진입한다 — 로드가 정상 완료되므로 `savingState` 는 `Idle` 인 채 재진입 마커 Snackbar 만 뜨는
국면이 만들어진다. 관측 대상은 그 상태의 AppBar 이며(M18 행 참조), 시나리오 종료 후 위 정리
명령으로 마커를 삭제한다.

### 1.5 (주안 확장) 목적지 점유 — 본 저장만 실패, 마커·사이드카는 기록 성공 (변종 C)

M2 (c) / M12b / M13 처럼 **실제 실패 경로가 남긴 마커**가 필요한 행의 주입 수단이다. 1.1 변종 A
는 `files/library` 를 통째로 잠가 마커 이동까지 막으므로(위 "변종 A 의 마커 한계") 이 축을 만들
수 없다.

**메커니즘**: `files/library` 권한은 `700` 그대로 두고 **본 파일의 목적지 경로만 같은 이름의
디렉터리로 점유**한다. `writeAtomic` 의 tmp → 목적지 이동(`AtomicFileMove.kt:36-52` —
`Files.move(..., REPLACE_EXISTING, ATOMIC_MOVE)`)은 목적지가 디렉터리면 실패한다(POSIX
`rename(2)` 는 비디렉터리 → 디렉터리 교체를 거부하며, `REPLACE_EXISTING` 도 디렉터리 목적지를
파일로 대체하지 않는다). 반면 마커(`{itemId}.dnote.savefail` —
`MarkerFileSaveFailureStore.kt:54-65`)와 사이드카(`files/library/recovery/` 하위)는 **다른
경로명**이라 같은 `writeAtomic` 을 타고도 정상 기록된다.

```sh
# 주입 — 본 파일 백업 후 같은 이름의 디렉터리로 목적지 점유
adb shell run-as com.starpiece.docunote sh -c \
  'cp files/library/{itemId}.dnote files/{itemId}.dnote.bak \
   && rm files/library/{itemId}.dnote \
   && mkdir files/library/{itemId}.dnote'

# (앱에서 편집 → 자동 저장 실패 유도) 기록 성공 확인
adb shell run-as com.starpiece.docunote sh -c \
  'ls files/library/*.savefail files/library/recovery/'

# 원복 (필수 — 문서 재진입 전에 반드시 실행)
adb shell run-as com.starpiece.docunote sh -c \
  'rmdir files/library/{itemId}.dnote \
   && cp files/{itemId}.dnote.bak files/library/{itemId}.dnote \
   && rm files/{itemId}.dnote.bak'
```

**주의**:

- 백업은 `files/library` **밖**(`files/`)에 둔다 — 라이브러리 디렉터리 안에 사본을 두면 관측
  명령(`ls files/library/*`)의 판독을 흐린다.
- 점유 디렉터리는 인덱스 자가 복구 스캔의 `isFile` 필터(`LibraryIndexStore.kt:283-284` —
  `it.isFile && it.name.endsWith(...)`)를 벗어나므로 스캔이 이를 문서로 집어가지 않는다. 기존
  인덱스 엔트리는 유지되어 Library 목록에서 문서는 그대로 보인다.
- 주입 중에는 본 파일이 없으므로 **그 문서를 새로 열지 않는다** — `loadDocument` 가 실패해
  Error 분기(M4)로 오염된다. 이미 열려 있는 세션에서만 주입하고, 재진입이 필요한 행(M12b)은
  재진입 **전에** 원복한다.
- **주입 상태에서 앱 프로세스를 재시작하지 않는다** — 콜드 로드의 `reconcileWithFileSystem`
  (`LocalLibraryRepository.kt:920-936`)도 같은 `isFile` 필터를 쓰므로 점유 디렉터리를 인식하지
  못해 항목을 **Missing 으로 제거**하고 `clearFailureArtifacts` 로 **마커·사이드카를 함께
  지운다**(이 변종이 만들려던 관측면이 소멸한다). 원복 후에 재시작한다. 같은 프로세스 안에서
  Library ↔ Editor 를 오가는 것은 안전하다 — reconcile 은 저장소 싱글턴당 1회
  (`ensureLoadedInternal` 의 `initialized` latch)만 돈다.
- 원복은 백업본을 복원하므로 주입 구간의 편집분은 본 파일에 남지 않는다 — 그 편집분은
  사이드카(복구 스냅샷)가 보유한다. 다만 원복이 본 `.dnote` 를 새로 만들어 mtime 이 사이드카
  기록 시점 기준선(점유 디렉터리의 mtime)과 어긋나므로, 재진입 시 그 사이드카는 **stale 로
  판정돼 제시 없이 자동 소거**된다(`SidecarRecoverySnapshotStore.kt:162-172`). 마커는 그
  판정과 무관하게 남는다 — 마커 축(M12b)이 이 변종의 관측면인 이유다. 복구 제안 modal 자체를
  보려면 §1.1 변종 A 를 쓴다.

### 1.6 좌표 채록 — M20 주입 좌표 산출

M20(§2-3)의 `input tap` 주입은 결정론적 좌표가 전제다. 두 가지 채록 수단 중 하나를 쓴다.

- **`uiautomator dump`** — 정착한 Snackbar action 버튼의 노드 `bounds`(`uiautomator dump
  /sdcard/window_dump.xml` → action 텍스트 노드의 `bounds="[x1,y1][x2,y2]"`)를 읽어 중심 좌표
  `((x1+x2)/2, (y1+y2)/2)` 를 계산한다.
- **`input tap` 좌표 자체 기록** — dump 를 생략하고 육안으로 좌표를 잡은 경우, 그 좌표값을 결과
  기록에 그대로 남긴다(재현성 확보 — 사후에 같은 좌표로 재현 가능해야 한다).

**세로 좌표는 Snackbar 중앙으로 고정한다.** 등장 애니메이션의 중심 pivot 축소(scale 0.8,
`graphicsLayer`)는 세로축에도 걸린다 — Box 높이 `H`, 중심 `cy = H/2` 에서
`l_y = cy + (y − cy)/s` 이므로 화면 `y ∈ [cy(1−s), cy(1+s)]` = (s=0.8) `[0.1H, 0.9H]` 만 축소된
Box 안으로 사상되고, Snackbar 높이 + 상하 padding(24dp) 기준 상·하 각 약 7~9dp 대의 탭은 Box
밖으로 밀려 무히트(캔버스 관통)가 된다. 세로 중앙을 겨냥한 탭만 스윕 전 구간에서 결정론적으로
Box 안에 들어간다 — 가장자리를 겨냥하면 창 안에서 관통이 섞여 판정이 오염된다.

## 2. M1~M21 매트릭스 — 절차

M11~M13 은 착지(L1-b/L2)·이탈 축(AC-R1)의 실기기 관측 수단이다. M14~M19 는 Iteration 3(dismiss
재무장 + AppBar Error 팝업)의 실기기 관측 수단이며 §2-2 에 별도 매트릭스로 싣는다. M20~M21 은
Iteration 4(상주 표출 + 억제 기준선 전진)의 실기기 관측 수단이며 §2-3 에 별도 매트릭스로 싣는다.

### 2-1. M1~M13 — Iteration 1/2 매트릭스 + Iteration 3/4 재수행/면제 판정

각 행의 **Iter4 판정** 열은 그 시점까지의 최신 처분을 담는다(무버전 단일 파일 — 과거 Iteration
값은 git 이력이 보존한다). M1 / M2 / M10 / M11 / M12a / M13 은 Planning §2.12-(6) 의 행별 처분
(Iteration 4 — 상주 표출 계약·억제 기준선 전진의 반경)에 따라 갱신됐고, 나머지 행은 Iteration 3
Finalize 시점(Planning §2.9-(5), Investigation §4.8 위임 이행)의 처분을 그대로 승계한다. **재수행**
행만 이번 Iteration Finalize 의 `realDeviceRequired` 목록에 오르고, **면제** 행은 선행 결과를
승계해 그 목록에서 제외된다. 절차 자체(주입 수단·절차 요지·관측 지점)는 처분과 함께 재서술이
지시된 행(M2·M10·M12a)을 빼면 종전 그대로이며, 재수행 판정이 절차를 바꾸지 않는다 — 같은 절차를
다시 밟아 회귀가 없는지 재확인하는 것이 재수행의 의미다.

| ID | 시나리오 | 주입 수단 | 절차 요지 | 관측 지점 | Iter4 판정 |
|---|---|---|---|---|---|
| M1 | 세션 중 실패 → "보존됨" 문면 + action | 1.1 변종 A | 편집 중 차단 → debounce 대기 → Snackbar 관측 → 원복 | Snackbar 문면(snapshotPreserved=true) + action "지금 저장" | **재수행** — 문면 + action 표출 자체가 앱 소유 content(`SaveFailureSnackbarHost`) 가 됨(R36 시각 동등성 육안, Planning §2.12-(6)) |
| M2 | "지금 저장" **반복 탭**(간격 ≥300ms) → 차단 해제 후 성공 + 표면 생존 + 사이드카·마커 소거 | M1 이어서. **(c) 는 §1.4 마커 수동 주입 선행 필수** (변종 A 로는 마커가 기록되지 않는다 — §1.1 "변종 A 의 마커 한계"). 실패 경로가 남긴 마커의 소거까지 보려면 §1.5 변종 C 로 1회 더 수행 | Snackbar action 을 **간격 ≥300ms** 로 반복 탭(직전 action 탭 기준 정착 여유 45ms 산식 — Investigation §6.4 방침 7 — 을 모든 탭 간격이 ≥300ms 면 자동 충족) → 원복(`chmod 700 files/library`) → 원복 직후 §1.4 로 마커 주입 → 재탭 → 저장 성공 확인 | 목적은 "회귀 부재 확인" 으로 고정한다. 4축 — **(a) 표면 생존**: **차단이 유지되는 전반부 전 구간**에서 Snackbar 인스턴스가 잔존한다(상주 표출 계약 — D20 — 재시도 실패는 소거·재생성을 일으키지 않으며, 그 구간의 소거가 곧 결함이다) + 같은 구간에서 AppBar 팝업(Error 아이콘)도 생존을 확인한다. 원복 후 재탭으로 저장이 성공하면 소거되는 것이 정상이며(**성공 시에만 소거** — M10 과 같은 축), 그 소거는 (b) 의 성공 표시와 함께 관측한다. **(b)** 저장 성공 표시(AppBar Idle) + `run-as ls files/library/recovery/` 로 사이드카(payload/meta) 소거 확인. **(c)** `run-as ls files/library/*.savefail` 로 마커(`.dnote.savefail`) 소거 확인(F-A 관측면) — 마커가 실재하는 상태(§1.4 주입 또는 §1.5 변종 C)에서만 유효하다. **경계 인접 탭 분리 기록**: action–X 경계 부근을 눌러 dismiss 로 간 경우는 결함이 아니라 **수용 잔여**(D21=A′)로 별도 기록한다 | **재설계 + 재수행** — 상주 표출 계약(D20) 이후 판정축이 "겹쳐 뜨지 않음" 에서 "소거되지 않고 잔존" 으로 뒤집힌다. D17=A′ 로 개시 표면이 Snackbar action + AppBar 팝업 2곳인 것도 재확인 필요(Planning §2.12-(6)) |
| M3 | 재진입(Success) modal → 복구 → dirty → 저장 성공 → 소거 (+③ 마커 정본 분기) | 1.1 변종 A (실패 유발) → 앱 강제 종료 → 재실행. 마커 정본 분기는 1.4 를 추가 적용 | Library → 문서 열기 → RecoveryProposalDialog 확인(마커 주입 시 문면이 마커 값 우선인지 대조) → [복구] → 편집 → 자동 저장 대기 | dirty 표시 → 저장 성공 후 사이드카 파일 소거(`ls`). 마커 미주입 시 meta 폴백 분기만 검증됨(§1.1 "변종 A 의 마커 한계") | **면제** — 재진입 modal·복구 축, Iter02 결과 승계 |
| M4 | 재진입(Error) 통합 modal → 복구 → 편집 → 저장 성공 → 본 파일 재생 | 1.2 (본 파일 손상) + 1.1 변종 A 선행 실패 기록 | 문서 열기 → Error+복구 통합 modal 확인 → [복구] → 편집 → 저장 | 본 파일 바이트가 유효 컨테이너로 재생성됨(`file` 명령/재오픈) | **면제** — 복구 modal 축, Iter02 결과 승계 |
| M5 | 폐기 → 소거 + Error 분기 Library 복귀 + ③마커 Snackbar 유지 | 1.1 변종 A 또는 1.2, ③ 축은 1.4 마커 수동 주입 필수 | modal 에서 [폐기] 선택 | 사이드카 소거(`ls`) + (Error 분기) Library 복귀 + (1.4 로 마커를 주입했다면) 별도 재진입 시 마커 Snackbar 재표시 확인 | **면제** — 마커 정본 분기·잔존 UX 축, Iter02 결과 승계 |
| M6 | stale 사이드카 → 제시 없이 소거 | 1.3 | 실패 기록 후 본 파일 touch → 재진입 | modal 미표시 + `ls` 로 payload/meta 소거 확인 | **면제** — stale cull 축, Iter02 결과 승계 |
| M7 | 저장 체감·frame skip 0 (fsync 4회 합산 포함) **+ 실패 경로 스냅샷 직렬화 중 이탈(R22)** | 1.1 변종 A | 차단 상태에서 **홈 키 → `ON_PAUSE` flush**(`AutoSaveEffect.kt:50-57` — `applicationScope.launch(NonCancellable)`. 홈 키는 composition 을 폐기하지 않으므로 `onDispose` 경로가 **아니다**) → flush 시간 측정. **추가 시나리오(R22)**: 차단 상태에서 저장 실패를 유발해 `recordSnapshot`(완전 `.dnote` 사본 + meta 직렬화)이 진행 중인 타이밍에 **뒤로 가기로 Library 복귀**(`onDispose` 의 `runBlocking(NonCancellable)` — `AutoSaveEffect.kt:65-74` — 는 composition 폐기에서만 진입한다) → 메인 스레드 블로킹 시간을 측정한다. 대형 문서(media 다수 첨부)에서도 동일 측정 | 229 **M8** 기준선(ON_PAUSE flush→저장 64ms) 대비 체감 지연 + frame skip 0(229 **M7** 의 "120Hz 목표 대비 끊김 없음" 축) 로그. **+ R22**: 스냅샷 직렬화 중 이탈 시 메인 스레드 블로킹 시간(같은 64ms 기준선 대비) + ANR(5s) 로그 0건 | **면제** — 성능·이탈 축, Iter02 결과 승계 |
| M8 | 복구 직후 Activity 재생성 — modal 재표시 없음 + 편집분 보존 | M3 이어서 | 복구 채택 후 화면 회전 또는 최근 앱 전환 재생성 유도 | modal 재표시 없음 + 편집 내용 보존 | **면제** — 재생성 축, Iter02 결과 승계 |
| M9 | 미선택 상태 이탈(modal 표시 중 이탈) → 재진입 시 modal 재제시 + 사이드카 잔존 | 1.1 변종 A 선행 실패 기록 | modal 뜬 상태에서 **홈 키 → 최근 앱에서 앱 스와이프 제거(프로세스 종료) → 재실행 → 문서 재진입**. 홈 키만으로는 composition 이 유지돼 modal 이 그대로 남으므로 "재제시" 관측이 되지 않는다. 뒤로 가기는 이 행에 쓸 수 없다 — `RecoveryProposalDialog` 가 `dismissOnBackPress = false`(`RecoveryProposalDialog.kt:40-44`) 로 back 을 삼킨다. 화면 회전(Activity 재생성)도 대체 수단이다 | modal 재표시 + `ls` 로 사이드카 잔존 확인(I-6 1차 근거) | **면제** — 재진입 modal 축, Iter02 결과 승계 |
| M10 | 저장 파티션 쓰기 차단 상태에서 실패 문면 + 크래시 부재 (fsync 예외 거동) **+ 지속 실패 중 안정 상주** | 1.1 변종 B | 차단 상태에서 장시간 편집·저장 시도 반복 → **변종 B 원복(바깥 → 안쪽) 후 Snackbar action "지금 저장" 탭** | 크래시/ANR 로그 0건 + Error Snackbar 정상 표출(snapshotPreserved=false) **+ 지속 실패 중 장시간 편집에서 Snackbar 인스턴스 유지(소거·재등장 0, 안정 상주 — D20) + 첫 실패 시 Snackbar 표출까지의 유예 체감(R21 창 길이 실측) + Saving 중 action 비활성 구간 육안 인지 여부 기록(R37)**. "지금 저장" 탭 → 저장 성공 직후 Snackbar 가 소거되고 재등장하지 않을 것(상주 표출 계약 — 성공 시에만 소거). **보존 판정 전이로 문면이 바뀌는 교체가 관측되면 별도 기록**(R48 — 그 교체의 등장 창은 결함이 아니라 계약상 잔여) | **재서술 + 재수행** — 지속 실패 중 안정 상주 축(D20), Stage 25 가 직접 고친 seam 의 관측 행(Planning §2.12-(6)) |
| **M11** | **L1-b 판별** — action 탭 완주 후에도 UI 는 Error 로 고착돼 있는데 디스크는 이미 갱신된 착지 검출 | 1.1 변종 A (M1 이어서) | **원복(`chmod 700 files/library`) 선행 필수** → 원복 후 `.dnote` 의 mtime/SHA 를 `run-as` 로 기록 → action 탭 → 탭 **직후** 같은 파일의 mtime/SHA 를 재확인해 탭 전 값과 대조. 차단이 유지된 채 탭하면 목적지 이동이 항상 실패해 mtime/SHA 가 원리상 불변이므로 L1-b 판별이 구조적 음성으로 고정된다 (M2 가 원복 후 재탭으로 처리하는 것과 같은 이유) | "UI 는 Error 인데 디스크는 갱신됨"(mtime/SHA 변경)이 관측되면 L1-b 착지. P10 로그 #1(`AutoSaveController.kt` 의 `"landing=saveDocument"` 로그 행 — `saveOnce`) 채록 유무와 조합해 착지를 귀속한다(Investigation §9.2-1 폐쇄) | **재수행** — action 탭 경로가 `performAction()` 이 아니게 되어 착지 귀속 축의 전제 이동(Planning §2.12-(6)) |
| **M12a** | **L2 회귀 관측 — 탭 변종** | 1.1 변종 A (지속 실패 상태 조성 후 편집) | 실패가 지속 중인 상태에서 편집을 계속해 새 version 을 발생시킨다(자동 저장이 재시도 → 재실패를 반복하는 상태) → 그 도중 Snackbar action 을 탭해 기록 구간(실패 기록 write) 취소를 유도한다 | **표출이 유지되고 action 이 계속 가용함(재표출 없음)**을 관측한다 — 탭한 확정값의 재시도가 다시 실패해도 Snackbar 인스턴스는 소거·재생성되지 않는다(상주 표출 계약, D20). 수정 전 결함이던 "action 없는 Snackbar 고착"(1차 전이 `null` 표출의 잔존)이 나타나지 않아야 하는 것은 그대로 유지되는 관측 대상이다 | **재서술 + 재수행** — "지속 실패 중 편집 → action 탭 → 상주 유지 관측" 은 상주 표출 계약(D20) 도입의 반경 정중앙 — 침묵 배제 위험이 가장 크다(Planning §2.12-(6)) |
| **M12b** | **L2 회귀 관측 — 이탈 변종 (R23 1차 관측 수단 겸)** | **§1.5 변종 C** (마커·사이드카가 실제 실패 경로로 기록되는 유일한 수단 — 변종 A 로는 마커가 생성되지 않아 이 행 전체가 음성으로 끝난다) | 실패가 지속 중인 상태에서 편집 → **debounce 2초 안에 뒤로 가기**(Library 복귀 — composition 폐기 + `EditorScope` VM `onCleared` → `viewModelScope` 취소)로 기록 구간 취소를 유도한다. 홈 키는 취소원이 아니다 — composition·Activity 가 유지되고 `ON_PAUSE` flush 는 `NonCancellable`(`AutoSaveEffect.kt:50-57`)이다 → **§1.5 원복**(`rmdir` + 백업 복원 — 원복 없이 재진입하면 `loadDocument` 실패로 Error 분기에 오염된다. 프로세스는 재시작하지 않는다 — §1.5 "주의") → 문서 재진입. 원복이 본 파일을 새로 만들어 사이드카는 stale 로 자동 소거되므로(§1.5 "주의") 복구 modal 없이 곧장 EditorContent 로 진입하는 것이 기대 동선이다. 예외적으로 modal 이 뜨면 **[폐기]** 를 선택한다 — 폐기는 사이드카만 소거하고 마커는 남긴다(`EditorScreenHost.kt:218-221`) | 9-3 재진입 마커 Snackbar(action **없음**, `EditorScreenHost` 의 9-3 세션 밖 표출 블록 — `saveFailureStore.get` 이 non-null 일 때만 표출)가 표출되고 `run-as ls files/library/*.savefail` 로 `.dnote.savefail` 마커가 존재함을 확인한다(세션 내 실패 Snackbar 는 composition 폐기로 사라지므로 이 변종의 관측면은 마커 자체다 — 그 마커가 남았다는 것이 기록 구간 취소 내성의 실기기 증거다). 재진입 직후 실패가 지속되는 상태에서 마커 Snackbar 가 실제로 뜨는지가 R23(공유 host state 연속 점유로 마커 표출이 유예되는 잔여 위험)의 1차 관측 수단이다. M12a 와 공통으로 "action 없는 Snackbar 고착"의 부재를 L2 판별 축으로 확인한다 | **면제 유지** — 마커 소거·R23 이탈 축은 표출 렌더 소유(D20)와 disjoint 라 실행은 면제, Iter02 결과 승계(관측 지점 문면만 재서술 — L26) |
| **M13** | **composition 폐기 면역 — AC-R1 이탈 축(④-b)** | **§1.5 변종 C** (마커 소거 축을 관측하려면 실제 실패 경로가 남긴 마커가 있어야 한다) | 편집 → 저장 실패 → 실패 Snackbar 표출 → **편집 중단**(대기 중이던 debounce 자동 저장이 원복 직후 먼저 성공해 Snackbar 가 사라지는 오염 방지) → Snackbar 잔존 확인 → **§1.5 원복(차단 해제) 먼저** → action **탭** → **즉시 뒤로 가기(또는 화면 회전)** 로 seam 을 composition 에서 detach. 홈 키는 composition 을 폐기하지 않아 detach 가 일어나지 않는다. 원복을 탭 뒤로 미루면 안 된다 — 탭 시점의 위임 저장이 즉시 실패하고, 그 실패로 `lastFailedVersion = version` 대입(`AutoSaveController.kt` 의 `handleSaveFailure`)이 서서 start 루프의 dirty 조건 `v > maxOf(s, f)`(같은 파일의 `combine(documentVersion, savedVersion, lastFailedVersion)`)가 거짓으로 고정돼 이후 차단을 풀어도 자동 재시도가 걸리지 않는다 | `run-as` 로 본 `.dnote` 의 mtime/SHA 갱신 + `.dnote.savefail` 마커 소거 + `files/library/recovery/` 소거를 확인한다. mtime/SHA 기준값은 **§1.5 원복 직후·탭 전**에 기록한다 — 원복 자체가 본 파일을 새로 만들므로 주입 전 값과 비교하면 무의미하다. **한계 명시**: 뒤로 가기·회전 경로는 `onDispose`/`ON_PAUSE` 의 `NonCancellable` flush(`AutoSaveEffect.kt:50-74`)도 같은 저장을 수행할 수 있어, 이 3축만으로 "위임 완주" 와 "flush 완주" 를 구분하지는 못한다 — 구분이 필요하면 P10 취소 경고(`AutoSaveController.kt` 의 `"landing=saveDocument"` 로그 행, `saveOnce`) 부재 채록과 단위 하네스 T-R1b 를 병용한다. 그럼에도 이 행이 없으면 AC-R1 의 이탈 축이 T-R1b 단독 근거로만 종결된다 | **재수행** — seam 의 `join` 소멸로 "탭 직후 composition detach 완주" 의 성립 근거가 hoist 위임(ADR-0050)으로 단일화(Planning §2.12-(6)) |

### 2-2. M14~M19 — Iteration 3 매트릭스 (dismiss 재무장 + AppBar Error 팝업)

기존 ID 공간(M1~M13, M12a/M12b 는 하위 ID)에 이어 M14 부터 연속 부여한다(결번 없음). Iteration 3
시점에는 신설 행이라 전건 재수행 대상이었다(승계할 선행 결과가 없었다). **Iter4 판정** 열은
Planning §2.12-(6) 의 행별 처분을 반영한다 — seam 변경 반경(dismiss 경로·억제 기준선)에 걸리는
M14·M16·M19 는 재수행이고, AppBar 축(무접촉)인 M15·M17·M18 은 승계다. **provenance 한정**: 승계되는
M15·M17·M18 의 Iteration 3 PASS 는 "전제 미기록 PASS" 로만 승계되며(Investigation §2.1), 그 공백은
재수행 행(M14·M16)이 메운다.

| ID | 시나리오 | 주입 수단 | 절차 요지 | 관측 지점 | Iter4 판정 |
|---|---|---|---|---|---|
| M14 | dismiss(X) 후 새 편집분 실패 재표출 — 본 결함(영구 소실) 해소 확인 | 1.1 변종 A | 편집 중 차단 → debounce 대기 → Snackbar 표출 → **X 로 dismiss** → 추가 편집(문서 내용 변경, 새 `failedVersion` 유발) → debounce 재실패 착지 → 원복. 마커 비관여(§1.1 변종 A 로 충분 — 사이드카·마커 축과 무관, `failedVersion` 판별자만 관여) | dismiss 직후에는 Snackbar 가 사라져 있다가, **새 편집분의 확정 실패 착지 시 Snackbar 가 재표출**된다(action "지금 저장" 동반). 재표출되지 않으면 AC-R6 위반(D16=A 회귀) | **재수행** — seam 변경 반경(dismiss 경로·억제 기준선), D22 기준선 전진이 dismiss 이후 재무장 조건을 바꾼다(Planning §2.12-(6)) |
| M15 | AppBar 육안 — Error 아이콘 → 팝업 → 전문 다이얼로그 → "지금 저장" 동작 + Idle↔Saving↔Error 전이 시 actions 행 폭 안정성(방침 21) | 1.1 변종 A | 차단 상태에서 실패 유발 → **Error 아이콘(48dp IconButton) 클릭** → `DropdownMenu`(에러 전문 보기 / 지금 저장) 노출 확인 → "에러 전문 보기" 클릭 → `AlertDialog` 전문 문면 확인 후 닫기 → 원복(`chmod 700 files/library`) → Error 아이콘 재클릭 → "지금 저장" 클릭 → 저장 성공(Idle 복귀) 확인. 별도로 지속 실패 중 편집을 반복해 Saving↔Error 전이를 여러 번 유도하고 actions 행(⋮ 포함) 의 좌우 이동 여부를 육안 관측. 마커 비관여 | 팝업 정상 노출 + 전문 다이얼로그 문면 확인 + "지금 저장" 클릭 시 저장 개시(팝업 자동 닫힘, Saving 표시로 전이) + Saving(24dp, 48dp 슬롯 정렬)↔Error(48dp) 배타 교체마다 actions 행 폭이 튀지 않음(방침 21 효과의 1차 근거) | **승계** — AppBar 축 무접촉(Planning §2.12-(6)) |
| M16 | dismiss 후 **같은 version** 재실패에서 무재표출 — D18=A 사용자 가시 계약의 절반(음성 판정) | 1.1 변종 A | 차단 상태에서 편집 → 실패 착지 → Snackbar dismiss(X) → **문서 내용은 추가 편집하지 않고**(같은 `documentVersion`, 즉 같은 `failedVersion`) **배경 전환으로 `ON_PAUSE` flush 재구동**(홈 키) → 같은 값으로 재실패 → 원복. 마커 비관여 | 홈 키 복귀 후에도 **Snackbar 가 뜨지 않음**(무재표출)을 확인한다. 뜬다면 D18=A(같은 `failedVersion` 무재표출) 위반 — 자동 테스트(T-R1i/T-R1g)만으로는 렌더/UX 정합을 보장하지 못하므로 이 행이 1차 판정 근거다(Investigation §4.8 음성 1) | **재수행** — D22 후에도 "같은 version 재실패 무재표출" 그대로 성립하는지 확인 필요(dismiss 기준선 전진이 판별자 축을 건드린다, Planning §2.12-(6)) |
| M17 | 저장 개시 중 **팝업(DropdownMenu)** 이 spinner 로 자기 제거되는 전이 체감(EAB-17 실기기 대응, 음성 판정 — "잔존하지 않음"을 본다) | 1.1 변종 A | **(주 관측 — 메뉴 항목을 클릭하지 않는 변종)** 차단 상태에서 실패 유발(Error 아이콘 출현) → **추가 편집**으로 새 `documentVersion` 을 만들어 debounce(2초, `AutoSaveController.DEBOUNCE_MS`) 자동 저장을 대기 상태로 둔다 — 실패 직후에는 dirty 조건 `v > maxOf(savedVersion, lastFailedVersion)`(`AutoSaveController.kt:248`)이 거짓으로 고정돼 편집 없이는 재발화가 없다 → 그 2초 창 안에 Error 아이콘을 눌러 팝업을 연다 → **팝업을 연 채로** 대기 중이던 자동 저장이 발화(Error→Saving)할 때 메뉴가 **스스로** 닫히는지 본다 → 원복(`chmod 700 files/library`). **(보조 체감)** 팝업이 열린 상태에서 원복 후 "지금 저장" 클릭 → 팝업이 spinner 위에 겹쳐 남지 않는지. 마커 비관여 | **주 관측** — 메뉴 항목을 클릭하지 않았는데도 저장 개시 프레임에서 팝업이 사라지고 48dp 슬롯이 spinner 로 교체됨(Error 분기 소멸에 DropdownMenu 가 동반 소멸). 겹쳐 남으면 결함. **AC-R7 보조 체감 — 자동 축은 EAB-17(단위 가드)**. **보조 체감 변종의 한계**: `EditorAppBar.kt:190-197` 의 onClick 이 `onManualSave()` 호출 **전에** `errorMenuExpanded = false` 를 직접 세우므로 메뉴는 Error 분기 소멸과 무관하게 닫힌다 — 계약이 깨져 있어도 통과하는 축이라 판정 근거가 아니며, 원복 후 저장이 수십 ms 로 끝나 전이 자체의 육안 포착도 어렵다. **대상 구분**: 이 행이 보는 것은 팝업(DropdownMenu) 뿐이다 — "에러 전문 보기" 로 연 **AlertDialog** 가 Saving 전이 후에도 남는 것은 capture-at-open(EAB-17 ②)·R28 의 수용된 잔여이므로 결함이 아니다 | **승계** — AppBar 축 무접촉(Planning §2.12-(6)) |
| M18 | ③ 재진입 마커 국면(`savingState = Idle`)에서 Error 아이콘·팝업 부재 확인(§2.10-(e) 조건부 문면 근거, 음성 판정) | §1.4 마커 수동 주입 **필수**(변종 A 로는 마커가 목적지 이동까지 막혀 기록되지 않는다 — §1.1 "변종 A 의 마커 한계") | library 쓰기 가능 상태(chmod 700)에서 §1.4 로 대상 문서에 마커를 직접 배치 → 문서 재진입 → `EditorScreenHost` 가 `saveFailureStore.get` 으로 마커를 읽어 **재진입 마커 Snackbar**(action 없음)를 표출하는지 확인 → 이때 로드는 정상 완료된 상태이므로 `savingState` 는 `Idle` 이다 → AppBar 를 확인. 정리 시 마커 삭제 | AppBar 에는 **Error 아이콘/팝업이 없다**(Saving spinner 도 없음 — Idle 무표시) — 재진입 마커 Snackbar 는 `savingState` 축과 별개의 표면(마커 파일 존재 여부)이므로 `Error` 아이콘은 세션 내 실제 저장 실패(`SavingState.Error`)에서만 뜬다는 §2.10-(e) 조건부 서술의 실기기 근거 | **승계** — AppBar 축 무접촉(Planning §2.12-(6)) |
| M19 | **미확정 구간(1차 전이) 팝업 관측** — 확정 재전이 이전 타이밍에 아이콘 클릭 시 팝업 열림·"지금 저장" 비활성(양성 판정) | 1.1 변종 A | 차단 상태에서 편집 → 저장 시도 직후(`SavingState.Error(settled = false)` 1차 전이 — `handleSaveFailure` 진입 직후, `withContext(NonCancellable)` 블록 **앞**의 첫 `_savingState.value = SavingState.Error(...)` 대입) **확정 재전이(같은 함수의 `withContext(NonCancellable)` 블록 **안**, 마커·스냅샷 기록 직후에 놓인 두 번째 `_savingState.value = SavingState.Error(...)` 대입 — 즉시 선다) 착지 이전의 매우 좁은 창**에서 Error 아이콘을 클릭한다. 창이 좁아 1회 시도로 포착하지 못하므로, **차단을 유지한 채 편집을 계속해 자동 저장이 재시도 → 재실패를 반복하는 국면을 만든 뒤**(M12a 와 같은 전제 — 실패 후에는 dirty 조건 `v > maxOf(savedVersion, lastFailedVersion)`(`AutoSaveController.kt:248`)이 거짓으로 고정돼 추가 편집으로 `documentVersion` 을 전진시키지 않으면 재시도가 1회도 더 일어나지 않는다) 반복 클릭으로 1차 전이 프레임을 포착한다. 창은 **새 version 의 첫 실패**에서 가장 길다 — 같은 version 재실패는 `handleSaveFailure` 의 C-1 재직렬화 생략 분기(`recordedSnapshotVersion.value != version` 가 거짓인 else 절)를 거쳐 건너뛴다. 포착 후 "지금 저장" 항목 상태를 먼저 확인하고, 여유가 있으면 "에러 전문 보기" 클릭 → 다이얼로그 문면 확인. 마커 비관여 | **1차 판정 축(아이콘 클릭 1회로 관측 가능)** — 팝업이 정상적으로 열림(미확정이라고 아이콘이 숨거나 비활성화되지 않음) + "지금 저장" 항목은 **비활성**(회색, 클릭해도 무발화) — `isManualSaveEnabled` 가 미확정을 `false` 로 산출하는 것의 실기기 근거. **보조 축(포착되면 기록, 미포착은 결함 아님)** — "에러 전문 보기" 가 가용해 클릭 가능하고 전문 다이얼로그 문면이 `snapshotPreserved` 접미사 없는 실패 문면일 것(미확정 구간은 `preserved` 가 아직 없다). 이 축은 아이콘 클릭(1회)과 메뉴 항목 클릭(2회)이 **모두** 확정 재전이 이전이어야 해 안정 포착이 어렵다(문서 규모 전제는 판정 열 참조). 이 행은 D17=A′ 로 미확정 `Error` 가 AppBar 표면(팝업·전문 다이얼로그)까지 도달하게 된 축을 검증하며, §21.6 ②-(h) "확정값만 표출" 한정이 Snackbar 채널 전용이고 AppBar 표면은 `settled` 축과 무관함을 실기기로 뒷받침한다. **in-place 전환 경고**: `manualSaveEnabled` 는 재구성마다 재산출되는 파라미터이고 `DropdownMenu` 는 Error 분기가 유지되는 한 열린 채 남으므로, 포착 중 확정 재전이가 착지하면 **팝업을 닫지 않고도** "지금 저장" 항목이 그 자리에서 비활성 → 활성으로 뒤집힌다. 관측자는 클릭 시도 직전에 항목 색상(회색/일반)을 먼저 확인하고, 그 확인 시점을 기록에 남긴다 — 뒤집힌 후의 활성 상태를 "처음부터 활성이었다"로 오기록하지 않는다 | **재수행** — Iteration 3 시점 1차 축 미포착으로 면제 근거가 없다(Investigation §2.1, Planning §2.12-(6)). **media 다수 대형 문서 전제** — 소형 문서(1KB대)에서는 미확정 구간(1차 전이 → 사이드카 직렬화+fsync+마커 기록 → 확정 재전이)이 십수 ms(실측 14~34ms)라 사람 판독이 원리상 불가하며, 그 경우 1차 축은 자동 가드(EAB-16 미확정 비활성 · T-P2 극성 가드 · `isManualSaveEnabled` 게이트 pin)로 대체 인정한다. 소형 문서 회차의 미포착을 "면제 근거 없음" 으로 되돌리지 않는다 |

### 2-3. M20~M21 — Iteration 4 매트릭스 (상주 표출 + 억제 기준선 전진)

기존 ID 공간(M1~M19)에 이어 M20 부터 연속 부여한다(결번 없음). 좌표 채록 절차는 §1.6 을 따른다.
전건 **재수행 대상**이다 — 상주 표출 계약(D20)·억제 기준선 전진(D22)의 신설 행이므로 승계할 선행
결과가 없다.

| ID | 유형 | 시나리오 | 판정 |
|---|---|---|---|
| **M20** | 양성 + **pre-fix 기준선 필수** | **주입 수단 지정** — `adb shell input tap` 을 호출마다 새로 띄우면 셸 기동 오버헤드가 커 간격 ≤120ms 가 성립하지 않는 경우가 흔하다. **단일 셸 루프**로 주입한다: `adb shell 'i=0; while [ $i -lt 20 ]; do input tap X Y; i=$((i+1)); done'`. 좌표 = 정착 Snackbar action 중심 px, **세로 = Snackbar 중앙**(§1.6). **달성 간격을 실측 채록**한다(logcat 타임스탬프 또는 주입 루프 계측) — 기록 항목 필수. (i) **pre-fix 기준선 커밋 `76376d0e` 빌드**(Iteration 4 착수 시점 — 상주 표출 도입 직전)에서 같은 좌표·간격으로 Snackbar 소실 + AppBar 팝업 생존을 1회 이상 재현·기록(대조군), (ii) fix 빌드에서 같은 주입 → Snackbar 잔존 + 재시도 착지 계수(logcat `landing=` 부재·저장 실패 착지 행 계수) + 팝업 생존. 좌표 채록은 §1.6 을 따른다. 손가락 연타는 UX 체감 보조(별도 기록). **보존 판정 전이로 문면이 바뀌는 교체**(R48)를 관측하면 별도 기록 | AC-R3 1차 근거. **대조군에서 소실이 재현되지 않으면 간격 미달로 보고 절차를 재시도**한다 — 재현 실패 상태의 fix 빌드 PASS 는 기록하지 않는다(대조군 없는 PASS 는 무효). 재현 실패와 "탭이 애초에 창에 안 들어감" 을 구별하는 근거가 실측 간격이다 |
| **M21** | 음성 + 양성 | 지속 실패 중 Snackbar 표출 → **추가 편집 → debounce 재실패 착지(상주 중, 무재표출 확인)** → 편집 정지 → X dismiss → **즉시 재표출 없음**(≥5초 관측) → 추가 편집 → 재실패 착지 → **재표출** | AC-R10 1차 근거(D22). 즉시 재표출되면 tracker 회귀(또는 R34 경합 — 편집 정지 후 dismiss 로 배제됐는지 절차 준수 여부를 먼저 확인) |

**M2 재설계 요지**(2-1 표 참조): 목적을 "회귀 부재 확인" 으로 고정하고 탭 간격을 **≥300ms** 로
규정한다(직전 action 탭 기준 정착 여유 45ms 산식 — Investigation §6.4 방침 7 — 을 모든 탭 간격이
≥300ms 면 자동 충족). 판정축에 **표면 생존**(**차단이 유지되는 전반부 전 구간**에서 Snackbar 잔존
— 그 구간의 소거가 곧 결함이다 — + 같은 구간의 AppBar 팝업 생존)을 추가하고, "겹쳐 뜨지 않음 …
소거 → 재표출이 정상" 문면은 **폐지**한다. 원복 후 재탭으로 저장이 성공하면 소거되는 것이
정상이며(**성공 시에만 소거** — M10 과 같은 축), 그 소거는 (b) 의 성공 표시와 함께 관측한다.
사이드카·마커 소거 축은 유지한다.

**경계 인접 탭 분리 기록(D21=A′ 수용 잔여)**: M20 주입 좌표는 action 중심·세로 중앙(경계가
아니다)이므로 기전 B(정착 상태에서 action–X 경계 인접 탭이 dismiss 로 가는 오탭)와 섞이지 않는다.
주입 도중 우연히 경계 부근을 스친 탭이 dismiss 로 간 경우는 **결함이 아니라 수용 잔여**로 별도
기록한다 — 그 국면의 재시도 수단은 AppBar Error 팝업(AC-R7)이며, **D22 결합 비용**(오탭 dismiss
직후 표출 중 착지분까지 함께 억제되므로 회수 경로가 AppBar 팝업 단일이 된다)도 관측되면 함께
기록한다(AC-R11).

## 3. 결과 기록처

이 절차로 얻은 PASS/미검증 결과는 이 문서가 아니라 **Implementation Finalize Worklog** 의
`realDeviceRequired` 항목에 기록한다(workflow.md "Iteration completed" — 실기기 검증은
Implementation 완료 후 오케스트레이터 주도로 수행). 이 문서는 그 실행을 위한 재사용 가능한
절차서로 존속한다.
