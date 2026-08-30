# DOCUNOTE-249 실기기 검증 절차 — 결정론적 실패 주입 + M1~M10 매트릭스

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
- `itemId` 는 Library 화면에서 대상 문서를 연 뒤 로그(`EditorViewModel` 초기화 로그 또는
  Library 카드 long-press 정보)로 확인하거나, `run-as` 셸에서
  `ls files/library/*.dnote` 로 유일 파일을 특정한다.
- 매 시나리오 종료 후 반드시 원복(`chmod 644`/`700` 복귀, 손상 바이트 원복 또는 앱 데이터
  초기화)한다 — 원복하지 않으면 후속 시나리오가 오염된다.

## 1. 결정론적 실패 주입 수단 (Planning §4.2 후보 2안 — 확정)

### 1.1 (주안) 쓰기 차단 — 저장 실패 유발

라이브러리 디렉터리를 읽기 전용으로 만들어 `writeAtomic` 의 tmp 파일 생성/rename 을 실패시킨다.
DOCUNOTE-229 M5 마커 주입 선례의 확장(디렉터리 단위로 넓힌 것)이다.

```sh
# 차단
adb shell run-as com.starpiece.docunote sh -c 'chmod 555 files/library'

# (앱에서 편집 → 자동 저장 실패 유도 → M1/M7 관측)

# 원복 (필수 — 다음 시나리오 전에 반드시 실행)
adb shell run-as com.starpiece.docunote sh -c 'chmod 700 files/library'
```

이 상태에서 `writeAtomic` 의 tmp 파일 생성이 `IOException` 을 던지므로 본 저장·마커 기록·
사이드카 기록이 모두 같은 원인으로 동시에 실패 가능하다 — `snapshotPreserved = false`
(D7 예산 M7과 fsync 예외 M10 검증에도 이 차단이 재사용된다: M10 은 이 상태에서 크래시 없이
`false` 문면이 뜨는지를 본다).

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
# 정상 실패 1건을 먼저 만들어 payload+meta 쌍을 남긴 뒤(1.1 절차),
# meta 의 baselineMainMtime 을 인위적으로 과거 값으로 되돌려 stale 을 재현한다.
adb shell run-as com.starpiece.docunote sh -c \
  'cat files/library/recovery/{itemId}.dnote.recovery-meta'
# baselineMainMtime 필드를 확인 후, 본 파일을 touch 로 mtime 전진시켜 세대를 끊는다.
adb shell run-as com.starpiece.docunote sh -c 'touch files/library/{itemId}.dnote'
```

## 2. M1~M10 매트릭스 — 절차

| ID | 시나리오 | 주입 수단 | 절차 요지 | 관측 지점 |
|---|---|---|---|---|
| M1 | 세션 중 실패 → "보존됨" 문면 + action | 1.1 | 편집 중 차단 → debounce 대기 → Snackbar 관측 → 원복 | Snackbar 문면(snapshotPreserved=true) + action "지금 저장" |
| M2 | "지금 저장" → 차단 해제 후 성공 + 사이드카 소거 | M1 이어서 | Snackbar action 탭 → 원복 후 재탭(또는 원복 먼저 후 탭) → 저장 성공 확인 | `run-as ls files/library/recovery/` 로 payload/meta 소거 확인 |
| M3 | 재진입(Success) modal → 복구 → dirty → 저장 성공 → 소거 | 1.1 (실패 유발) → 앱 강제 종료 → 재실행 | Library → 문서 열기 → RecoveryProposalDialog 확인 → [복구] → 편집 → 자동 저장 대기 | dirty 표시 → 저장 성공 후 사이드카 파일 소거(`ls`) |
| M4 | 재진입(Error) 통합 modal → 복구 → 편집 → 저장 성공 → 본 파일 재생 | 1.2 (본 파일 손상) + 1.1 선행 실패 기록 | 문서 열기 → Error+복구 통합 modal 확인 → [복구] → 편집 → 저장 | 본 파일 바이트가 유효 컨테이너로 재생성됨(`file` 명령/재오픈) |
| M5 | 폐기 → 소거 + Error 분기 Library 복귀 + ③마커 Snackbar 유지 | 1.1 또는 1.2 | modal 에서 [폐기] 선택 | 사이드카 소거(`ls`) + (Error 분기) Library 복귀 + 별도 재진입 시 마커 Snackbar 재표시 확인 |
| M6 | stale 사이드카 → 제시 없이 소거 | 1.3 | 실패 기록 후 본 파일 touch → 재진입 | modal 미표시 + `ls` 로 payload/meta 소거 확인 |
| M7 | 저장 체감·frame skip 0 (fsync 4회 합산 포함) | 1.1 | 차단 상태에서 dispose(홈 키) → flush 시간 측정 | 229 M7 기준선(64ms) 대비 체감 지연/frame skip 로그 |
| M8 | 복구 직후 Activity 재생성 — modal 재표시 없음 + 편집분 보존 | M3 이어서 | 복구 채택 후 화면 회전 또는 최근 앱 전환 재생성 유도 | modal 재표시 없음 + 편집 내용 보존 |
| M9 | 미선택 상태 이탈(modal 표시 중 홈 이탈) → 재진입 시 modal 재제시 + 사이드카 잔존 | 1.1 선행 실패 기록 | modal 뜬 상태에서 홈 키 → 재진입 | modal 재표시 + `ls` 로 사이드카 잔존 확인(I-6 1차 근거) |
| M10 | 저장 파티션 쓰기 차단 상태에서 실패 문면 + 크래시 부재 (fsync 예외 거동) | 1.1 | 차단 상태에서 장시간 편집·저장 시도 반복 | 크래시/ANR 로그 0건 + Error Snackbar 정상 표출 |

## 3. 결과 기록처

이 절차로 얻은 PASS/미검증 결과는 이 문서가 아니라 **Implementation Finalize Worklog** 의
`realDeviceRequired` 항목에 기록한다(workflow.md "Iteration completed" — 실기기 검증은
Implementation 완료 후 오케스트레이터 주도로 수행). 이 문서는 그 실행을 위한 재사용 가능한
절차서로 존속한다.
