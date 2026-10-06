# DOCUNOTE-139 Manual Test Matrix: ACTION_VIEW + Vendor MIME (v1.0)

| 항목 | 값 |
|---|---|
| Date | 2026-04-29 KST |
| Issue | [DOCUNOTE-139](https://starpiecenet.atlassian.net/browse/DOCUNOTE-139) [Library] ACTION_VIEW 외부 진입 처리 + vendor MIME 실기 검증 |
| Version | 1.0 |
| Author | android-developer (Stage 3) |
| Planning | [/Worklogs/Archive/202604/29/083746-DOCUNOTE-139-design-architect-ActionViewPlanning](/Worklogs/Archive/202604/29/083746-DOCUNOTE-139-design-architect-ActionViewPlanning) §7.3, §8 |
| 적용 시점 | Pre-release QA (Phase D 통합 시) |
| 대상 빌드 | DOCUNOTE-139 Stage 1+2+3 통합 후 debug APK |

---

## 1. 개요

본 매트릭스는 ACTION_VIEW + vendor MIME (`application/vnd.docunote.document+zip`) 의 OEM × 파일 매니저 조합을 **수동 검증**하기 위한 시나리오와 매트릭스이다. Stage 3 의 Instrumented Test (`ActionViewIntentMatchingTest`, `ActionViewE2ETest`, `ActionViewLifecycleTest`) 는 자동화 가능한 부분 (manifest 매칭, importFromUri 결과, 라이프사이클) 을 커버하지만, **OEM 별 파일 매니저의 chooser 동작**, **vendor MIME 등록 여부**, **사용자 시각적 흐름** 은 자동화로 검증 불가능하므로 본 Manual Matrix 가 보강한다.

### 1.1 배경

- DOCUNOTE-127: AndroidManifest 에 `<data android:mimeType="application/vnd.docunote.document+zip"/>` + pathPattern 폴백 추가
- DOCUNOTE-139: ACTION_VIEW intent 를 MainActivity 가 받아 AppNavHost LaunchedEffect 가 `LibraryRepository.importFromUri(uri)` 를 호출하고 editor 로 navigate
- 본 매트릭스: 실제 OEM 디바이스 풀에서 위 흐름이 올바르게 작동하는지 확인

### 1.2 자동화 vs Manual 검증 구분

| 검증 항목 | 자동화 | Manual |
|---|:-:|:-:|
| Manifest intent-filter 매칭 (queryIntentActivities) | ✅ AV-1, AV-2, AV-3, AV-10 | — |
| importFromUri 호출 + Library count 변화 | ✅ AV-4, AV-5 | — |
| onNewIntent (singleTop warm start) 흐름 | ✅ AV-7 | S-3 보강 |
| recreate 재처리 방지 (R6) | ✅ AV-9 | — |
| OEM 파일 매니저 chooser UI 표시 여부 | ❌ | ✅ S-1, S-2 |
| vendor MIME 등록 여부 (OEM 차이) | ❌ | ✅ S-1 |
| 시각적 사용자 흐름 (Toast 표시, Library 화면 잔존) | ❌ | ✅ S-4 |

---

## 2. 테스트 환경

### 2.1 빌드

- **APK**: `app/build/outputs/apk/debug/app-debug.apk` (DOCUNOTE-139 Stage 1+2+3 통합 빌드)
- **버전**: `versionCode=1`, `versionName="1.0"`
- **Min SDK**: Android 12 (API 31)
- **Target SDK**: Android 16 (API 36)

### 2.2 테스트 .dnote 파일 준비

| Fixture | 설명 | 생성 방법 |
|---|---|---|
| `valid.dnote` | 정상 .dnote (Library 에서 export 가능) | (1) Docunote 앱에서 새 문서 생성 → (2) Library 에서 export → (3) 외부 저장소 (예: `Download/valid.dnote`) 로 이동 |
| `corrupt.dnote` | 손상 .dnote (random bytes) | `head -c 1024 /dev/urandom > corrupt.dnote && cp corrupt.dnote /sdcard/Download/` (adb shell) |

### 2.3 사전 조건

1. Docunote 앱 설치 완료 (`adb install -r app-debug.apk`)
2. Library 에 0개 또는 1개 항목 (검증 시 count delta 계산 단순화)
3. 디바이스 잠금 해제 + 화면 켜짐
4. 외부 저장소에 `valid.dnote` 와 `corrupt.dnote` 배치

---

## 3. 시나리오

### S-1: Vendor MIME 정상 인식 (Files by Google 등 표준 OEM)

**전제**: OEM 환경이 vendor MIME (`application/vnd.docunote.document+zip`) 을 정상 등록

**디바이스/파일 매니저**: AOSP / Pixel / Files by Google

**절차**:
1. Docunote 앱 종료 (또는 background)
2. Files by Google 실행 → `Download/valid.dnote` 길게 누름
3. "다른 앱으로 열기" 선택
4. App chooser 가 표시되는지 확인 → "Docunote" 선택

**기대 결과**:
- Docunote 가 chooser 에 표시됨 (vendor MIME 매칭)
- Docunote 선택 시 Editor 화면 진입 (cold start → onCreate ACTION_VIEW → importFromUri → editor 로 navigate)
- "뒤로" 키 → Library 화면 표시 (D8)
- Library 에 import 된 항목이 보임 (sourceUri = 내부 baseDir, 새 UUID)

**실패 시 회복**:
- chooser 에 Docunote 가 안 보임 → vendor MIME 미등록 → S-2 (pathPattern 폴백) 검증으로 자연 회복 확인
- chooser 표시되지만 진입 후 즉시 Library 로 돌아감 → AppNavHost LaunchedEffect 미작동 → 코드 회귀 (Logcat `AppNavHost` 태그 확인)

---

### S-2: pathPattern 폴백 (Vendor MIME 미등록 OEM)

**전제**: OEM 환경이 vendor MIME 을 미등록 → MIME 이 wildcard 또는 `application/zip` 으로 전달되는 케이스

**디바이스/파일 매니저**:
- Solid Explorer (구버전)
- MIXplorer
- 일부 Xiaomi MIUI 기본 파일 매니저

**절차**:
1. Docunote 앱 종료
2. 위 파일 매니저로 `valid.dnote` 길게 누름 → "Open with"
3. App chooser 가 표시되는지 확인 → "Docunote" 선택

**기대 결과**:
- pathPattern 매칭 (확장자 `.dnote`) → Docunote 가 chooser 에 표시됨
- 이후 흐름은 S-1 과 동일

**실패 시 회복**:
- chooser 에 안 보임 → AndroidManifest 의 두 번째 intent-filter `<data android:pathPattern=".*\\.dnote"/>` 등록 확인 (line 51~53)
- 일부 OEM 은 pathPattern 자체를 지원 안 함 → 문서화 (release notes) 필요

---

### S-3: 동일 .dnote 두 번째 열기 (singleTop onNewIntent)

**전제**: Docunote 앱이 이미 실행 중 (Editor 화면 활성)

**디바이스/파일 매니저**: 임의 (S-1 환경 권장)

**절차**:
1. Docunote 앱 실행 → Library → 임의 항목 선택 → Editor 화면 진입
2. **Docunote 앱 백그라운드** (홈 키)
3. Files by Google 등에서 `valid.dnote` 더블탭 → Docunote 선택
4. (다른 .dnote 라면) 새 문서가 import 되어 새 Editor 가 열림

**기대 결과**:
- 새 Activity 인스턴스가 만들어지지 않고 (singleTop, D5), 기존 인스턴스의 onNewIntent 가 호출됨
- AppNavHost LaunchedEffect 가 새 ACTION_VIEW 를 처리 → importFromUri → 새 itemId 로 navigate
- 백스택: `[library, editor/A, editor/B]` (사용자가 의도적으로 외부에서 다른 .dnote 를 열었으므로 이전 편집 보존)
- 1차 뒤로가기 → editor/A 로 복귀
- 2차 뒤로가기 → library 표시
- 3차 뒤로가기 → 앱 종료

**실패 시 회복**:
- 새 .dnote 가 import 되지 않음 → onNewIntent 처리 실패 (Logcat `MainActivity: Warm start ACTION_VIEW captured` 미출력)
- launchMode=singleTop 미설정 회귀 → 새 Activity 인스턴스 생성 (Logcat `MainActivity.onCreate` 두 번 실행)

---

### S-4: 손상된 .dnote 열기 (Toast + Library 잔존)

**전제**: 손상 fixture 준비 완료

**디바이스/파일 매니저**: 임의

**절차**:
1. Docunote 앱 종료
2. Files by Google 등에서 `corrupt.dnote` 더블탭 → Docunote 선택
3. 사용자 시각 확인:
   - Toast 메시지 "Import 실패: 손상된 .dnote 파일" 표시
   - Library 화면이 표시 (Editor 진입 안 함)
4. Library 의 항목 수가 변화하지 않았는지 확인

**기대 결과**:
- Toast 메시지 표시 (LibraryScreen.importLauncher 와 동일 메시지, A3)
- Library 화면 잔존 (startDestination=library 자동, D4)
- 백스택: `[library]` (1차 뒤로가기 → 앱 종료)

**실패 시 회복**:
- Toast 미표시 → AppNavHost catch 블록 미실행 (Logcat `AppNavHost: ACTION_VIEW import failed` 확인)
- Toast 표시되지만 Library 가 아닌 빈 화면 → startDestination 회귀 또는 navigate 호출 실수

---

## 4. OEM × 파일 매니저 매트릭스

체크 표시 의미: ✅ 통과 / ❌ 실패 / ⚠ 부분 통과 / — 미테스트

### 4.1 Phase 1: 핵심 OEM (출시 전 필수)

| OEM | 모델 | Android 버전 | 파일 매니저 | S-1 | S-2 | S-3 | S-4 | 비고 |
|-----|------|-----|-----|:-:|:-:|:-:|:-:|---|
| Pixel | Pixel Tablet | 14 | Files by Google | — | — | — | — | (vendor MIME 정상 등록 기대) |
| Pixel | Pixel 8 | 15 | Files by Google | — | — | — | — | |
| Samsung | Galaxy Tab S9 | 14 | My Files | — | — | — | — | One UI 기본 |
| Samsung | Galaxy Tab S10 | 15 | My Files | — | — | — | — | One UI 7 |
| Samsung | Galaxy Tab S9 | 14 | Solid Explorer | — | — | — | — | (3rd-party) |
| Xiaomi | Mi Pad 6 | 14 | Mi File Manager | — | — | — | — | MIUI 기본 |
| Xiaomi | Mi Pad 6 | 14 | MIXplorer | — | — | — | — | (pathPattern 폴백 검증) |

### 4.2 Phase 2: 확장 OEM (출시 후 검증)

| OEM | 모델 | Android 버전 | 파일 매니저 | S-1 | S-2 | S-3 | S-4 | 비고 |
|-----|------|-----|-----|:-:|:-:|:-:|:-:|---|
| Lenovo | Tab P12 | 13 | Files by Google | — | — | — | — | |
| OnePlus | Pad 2 | 14 | OnePlus Files | — | — | — | — | OxygenOS |
| Huawei | (해당 시) | (해당 시) | (해당 시) | — | — | — | — | GMS 부재 — 별도 검증 |

### 4.3 Phase 3: 외부 진입 경로 확장

위 매트릭스 외, 다음 진입 경로도 검증해야 한다 (S-1 ~ S-4 시나리오 동일 적용):

| 진입 경로 | 시나리오 | 비고 |
|---|---|---|
| Gmail 첨부 (탭 → 다운로드 → 열기) | S-1, S-4 | content:// + cache provider |
| KakaoTalk 첨부 | S-1 | content:// |
| Slack DM 파일 | S-1 | content:// |
| Chrome 다운로드 (.dnote) | S-1 | file:// 또는 content:// (provider) |
| ADB push (`/sdcard/Download/valid.dnote`) → 파일 매니저 | S-1, S-2 | 자동화 가능 |

---

## 5. 검증 절차 (공통)

### 5.1 사전 준비 단계

1. ADB 연결: `adb devices` 로 디바이스 확인
2. 빌드 + 설치:
   ```bash
   cd /workspaces/Docunote/Docunote
   ./gradlew assembleDebug
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
3. Logcat 백그라운드 시작:
   ```bash
   adb logcat -c
   adb logcat -s MainActivity:D AppNavHost:D LocalLibraryRepository:D > /tmp/dnote-test.log &
   ```
4. 테스트 fixture 배치:
   ```bash
   adb push /tmp/valid.dnote /sdcard/Download/
   adb push /tmp/corrupt.dnote /sdcard/Download/
   ```

### 5.2 시나리오 실행

각 시나리오 (S-1 ~ S-4) 의 절차에 따라 수동 조작 + 결과 기록.

### 5.3 결과 기록 단계

매트릭스 표 (§4) 의 해당 셀에 ✅/❌/⚠/— 입력 + 비고 추가. 실패 시:

1. 로그 첨부: `adb logcat -d > /tmp/dnote-test-result.log`
2. 스크린샷: `adb shell screencap -p /sdcard/test.png && adb pull /sdcard/test.png /tmp/`
3. 디바이스 상태 메모: 화면 회전, 백스택 상태, Toast 메시지 정확한 텍스트

### 5.4 후속 조치

- 출시 가능 (Phase 1 매트릭스 100% 통과): release 진행
- 부분 실패 (Phase 1 매트릭스 일부 실패): GitLab 이슈 등록 + Phase 1 매트릭스 재검증
- 전면 실패 (Phase 1 매트릭스 다수 실패): DOCUNOTE-139 회귀 분석 + 재구현

---

## 6. 출시 기준 (Release Gate)

본 매트릭스는 **Phase 1 (§4.1) 의 7 조합 중 최소 5 조합 (~71%) 이 S-1, S-3, S-4 모두 통과** 시 출시 가능으로 정의한다.

### 6.1 필수 통과 (Hard Block)

- **AOSP / Files by Google (Pixel)**: S-1, S-3, S-4 모두 ✅ — 표준 환경 검증 (실패 시 release 불가)
- **Samsung Galaxy Tab S9 + My Files**: S-1 또는 S-2 중 1개 이상 ✅ — Samsung 점유율 고려

### 6.2 권장 통과 (Soft Block)

- 위 외 모든 Phase 1 조합: S-1 또는 S-2 중 1개 이상 ✅
- Phase 1 조합 전체에서 S-4 ✅ — 손상 파일은 OEM 무관 동일 처리 기대

### 6.3 출시 후 모니터링

- Phase 2 매트릭스: 출시 후 90일 내 점진 검증
- 실패 케이스 발견 시 v1.1 매트릭스로 갱신 (기존 v1.0 보존)

---

## 7. 회복 방법 (전반)

### 7.1 vendor MIME 미등록 OEM 발견 시

- pathPattern 폴백 (S-2) 자동 작동 확인 → 정상이면 release 진행 가능
- 둘 다 실패 시: 사용자에게 "다른 앱으로 열기 → Docunote 명시 선택" 안내 (release notes)

### 7.2 onNewIntent 미작동 (S-3 실패)

- AndroidManifest `android:launchMode="singleTop"` (line 21) 회귀 확인
- MainActivity `setIntent(intent)` 호출 (Stage 1 코드) 회귀 확인

### 7.3 Toast 미표시 (S-4 실패)

- AppNavHost LaunchedEffect catch 블록 (Stage 2 코드) 회귀 확인
- LibraryRepository.importFromUri 의 예외 throw 동작 확인 (DOCUNOTE-137 정합)

### 7.4 Library 미잔존 (S-4 실패 — Editor 로 잘못 진입)

- LaunchedEffect 의 try 블록에서 navigate 호출이 잘못 실행됨 → 코드 분석 필요
- startDestination=library 회귀 확인 (AppNavHost.kt)

---

## 8. 향후 갱신 정책

본 매트릭스는 v1.0 시점 (DOCUNOTE-139 Stage 3 완료) 의 시작 매트릭스이다. 다음 시점에 v1.x 로 갱신:

- **v1.1**: 출시 후 첫 사용자 보고서 (3 개월 내) 반영
- **v2.0**: Phase 3 (.docx 포맷 지원, 추가 MIME) 도입 시
- **새 OEM 추가**: 매트릭스 확장 (기존 행 보존)

기존 버전 파일 편집 금지 (CLAUDE.md / structure.md 정책). 갱신 시 기존 파일을 복사 후 새 버전 파일 생성.

---

## 9. 참조

### 9.1 Wiki

- [DOCUNOTE-139 Investigation](/Worklogs/Archive/202604/29/075927-DOCUNOTE-139-design-architect-ActionViewInvestigation) — D6 결정 근거
- [DOCUNOTE-139 Planning](/Worklogs/Archive/202604/29/083746-DOCUNOTE-139-design-architect-ActionViewPlanning) — §7.3 Manual Test Matrix 권장 구조
- [DOCUNOTE-139 Stage 1](/Worklogs/Archive/202604/29/085605-DOCUNOTE-139-android-developer-Stage1-ManifestMainActivity) — Manifest + MainActivity 인프라
- [DOCUNOTE-139 Stage 2](/Worklogs/Archive/202604/29/090308-DOCUNOTE-139-android-developer-Stage2-AppNavHost결선) — AppNavHost LaunchedEffect 결선
- [Library Module HLD v1.0](/Docs/Archives/HLD/Modules/Library/library-module-hld-v1.0) — §6.3 .dnote VIEW Intent 처리 (동결 사료 — 현행 규범 아님)
- [.dnote format spec v1.1](/Docs/Archives/Specs/dnote/dnote-format-spec-v1.1) — vendor MIME 정의 (동결 사료 — 현행 규범 아님)

### 9.2 코드 (절대 경로)

- AndroidManifest: `/workspaces/Docunote/Docunote/app/src/main/AndroidManifest.xml`
- MainActivity: `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt`
- AppNavHost: `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt`
- LibraryRepository: `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt`

### 9.3 자동화 테스트 (참조)

- `app/src/androidTest/java/com/starpiece/docunote/presentation/view/ActionViewIntentMatchingTest.kt` — Manifest 매칭 (AV-1, AV-2, AV-3, AV-10)
- `app/src/androidTest/java/com/starpiece/docunote/presentation/view/ActionViewE2ETest.kt` — End-to-end (AV-4, AV-5, AV-6)
- `app/src/androidTest/java/com/starpiece/docunote/presentation/view/ActionViewLifecycleTest.kt` — Lifecycle (AV-7, AV-8, AV-9)

---

**문서 종료 (v1.0)**
