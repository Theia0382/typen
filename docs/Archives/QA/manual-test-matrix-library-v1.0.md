# DOCUNOTE-141 Manual Test Matrix: Library 통합 (v1.0)

| 항목 | 값 |
|---|---|
| Date | 2026-04-30 KST |
| Issue | [DOCUNOTE-141](https://starpiecenet.atlassian.net/browse/DOCUNOTE-141) [Library] 통합 / UI 테스트 매트릭스 보강 |
| Parent Epic | [DOCUNOTE-131](https://starpiecenet.atlassian.net/browse/DOCUNOTE-131) Library 모듈 안정화 |
| Version | 1.0 |
| Author | design-architect (Stage 10) |
| Planning | [/Worklogs/Archive/202604/30/165935-DOCUNOTE-141-design-architect-Library통합UI테스트Planning](/Worklogs/Archive/202604/30/165935-DOCUNOTE-141-design-architect-Library통합UI테스트Planning) §3.4 |
| 적용 시점 | Pre-release QA (Phase E 통합 시) — release 이전 1회 manual 검증 |
| 대상 빌드 | DOCUNOTE-141 Stage 1~9 자동화 통합 후 debug APK |
| 형식 차용 | [Manual Test Matrix ACTION_VIEW v1.0](/Docs/QA/manual-test-matrix-action-view-v1.0) (OQ-3 결정) |

---

## 1. 개요

본 매트릭스는 DOCUNOTE-141 Stage 1~9 의 **자동화 (3-tier: Robolectric / Robolectric Compose / Instrumented)** 로 회귀 가드되지 않는 영역을 **수동 검증**하기 위한 시나리오와 OEM × 파일 매니저 매트릭스이다. Library 모듈의 다음 영역은 자동화로 정밀 검증이 어렵거나 불가능하므로 본 매트릭스가 보강한다:

- 실 디바이스 SAF Picker chooser UI (OEM 의존)
- 시스템 백 키 / 외부 앱 chooser 등 시스템 UI 흐름
- AutoSaveEffect onDispose runBlocking flush 정량 검증 (debounce 2 s 시간 의존)
- 100~1000 카드 실 디바이스 스크롤 체감 성능
- 외부 파일 매니저 → Docunote 진입 (실 파일 매니저 chooser)

### 1.1 배경

- DOCUNOTE-141 Stage 7 (LIB-INT-LIFECYCLE-1, Tier 3): `ActivityScenario` 단독으로 R7 회피 → AutoSaveEffect onDispose runBlocking flush 의 정량 자동화 한계 확인 → **OQ-1 우회 + S-LIB-AUTOSAVE-2 분담 명시**
- DOCUNOTE-141 Stage 8 (LIB-E2E-NEWDOC-1, Tier 3): `createAndroidComposeRule<MainActivity>` 첫 도입 → R7 1차 (startKoin 충돌) ✅ + R7 2차 (FAB UI 클릭 → navigate lifecycle race) ⚠️ → **R7 회피 + Editor 진입 후 텍스트 mutation 자동화 비실용 확인 → Manual 분담 강화**
- DOCUNOTE-141 Stage 9 (AV-EDITOR-1, Tier 3): ACTION_VIEW Editor 진입을 `ActivityScenario` 단독 + R7 옵션 C 채택 → **외부 파일 매니저 chooser 흐름 (실 OEM) 은 본 매트릭스 분담**
- DOCUNOTE-141 Stage 10 (본 매트릭스): 자동화 누락 영역의 시맨틱 정리 + OEM × 파일 매니저 매트릭스 정의

### 1.2 자동화 vs Manual 검증 구분

| 검증 영역 | 자동화 | Manual |
|---|:-:|:-:|
| LibraryRepository CRUD (importFromUri / createDocument / rename / delete / exportToUri) | ✅ Tier 1/3 (Stage 3, 7) | — |
| Compose semantics (RenameDialog / DeleteConfirmDialog / EmptyState / FAB / scroll) | ✅ Tier 2 (Stage 4, 5, 6) | — |
| 다중 문서 라이프사이클 (process recreate + sourceUri 영속) | ✅ Tier 3 (Stage 7) | ✅ S-LIB-LIFECYCLE-1 / -2 보강 (실 디바이스) |
| ACTION_VIEW intent → AppNavHost → Editor 진입 | ✅ Tier 3 (Stage 9, AV-EDITOR-1) | ✅ S-LIB-AV-1 / -2 / -3 보강 (실 OEM chooser) |
| AutoSaveEffect onPause flush 정량 검증 | ❌ (Activity helper 부재 — Stage 7 OQ-1 우회) | ✅ S-LIB-AUTOSAVE-1 |
| AutoSaveEffect onDispose runBlocking flush 정량 검증 | ❌ (debounce 2 s 시간 의존, R7 2차 race) | ✅ S-LIB-AUTOSAVE-2 |
| 시스템 강제 종료 후 마지막 저장 상태 영속 | ❌ (ActivityScenario 한계) | ✅ S-LIB-AUTOSAVE-3 |
| SAF Picker 실 동작 (Files by Google / 외부 저장소) | ❌ (Tier 3 = `Uri.fromFile()` 직접 주입 — UDQ-2 Option B) | ✅ S-LIB-IMPORT-SAF-1 ~ 4 |
| 시스템 백 키 → Dialog dismiss | ❌ (Compose semantics → `Espresso.pressBack` 한계) | ✅ S-LIB-RENAME-1 / S-LIB-DELETE-1 |
| 외부 앱 (이메일 / 클라우드) → Docunote chooser | ❌ (실 외부 앱 chooser UI) | ✅ S-LIB-AV-1 / -2 |
| OEM 파일 매니저 chooser 표시 (vendor MIME 등록) | ❌ (OEM 의존) | ✅ S-LIB-AV-3 |
| 100~1000 카드 실 디바이스 스크롤 jank | ❌ (Tier 2 = OOM 회피만) | ✅ S-LIB-PERF-1 / -2 / -3 |

---

## 2. 테스트 환경

### 2.1 빌드

- **APK**: `app/build/outputs/apk/debug/app-debug.apk` (DOCUNOTE-141 Stage 1~9 통합 빌드)
- **버전**: `versionCode=1`, `versionName="1.0"`
- **Min SDK**: Android 12 (API 31)
- **Target SDK**: Android 16 (API 36)
- **Build flavor**: debug (기본)

### 2.2 테스트 fixture 준비

| Fixture | 설명 | 생성 방법 |
|---|---|---|
| `valid.dnote` | 정상 .dnote (Library export 결과) | (1) Docunote 앱에서 새 문서 생성 → (2) 텍스트 / 손글씨 입력 → (3) Library 카드 ⋮ → "다른 곳으로 내보내기 (.dnote)" → (4) 외부 저장소 (예: `Download/valid.dnote`) 로 이동 |
| `corrupt.dnote` | 손상 .dnote (random bytes) | `head -c 1024 /dev/urandom > corrupt.dnote && adb push corrupt.dnote /sdcard/Download/` |
| `bulk-100.dnote × 100` | 100개 카드 fixture | adb 로 Library `filesDir/library/` 디렉토리에 동일 .dnote 100 부 복사 후 앱 재시작 (자가 복구 인덱스가 100개 항목 생성) |
| `bulk-1000.dnote × 1000` | 1000개 카드 fixture | 동일 — 1000 부 복사 |

### 2.3 사전 조건

1. Docunote 앱 설치 완료 (`adb install -r app-debug.apk`)
2. 테스트 시작 시 Library 항목 수 = 0 (clean state) — `adb shell pm clear com.starpiece.docunote`
3. 디바이스 잠금 해제 + 화면 켜짐 + 가로 방향 (Landscape)
4. 외부 저장소에 `valid.dnote` 와 `corrupt.dnote` 배치 (`/sdcard/Download/`)
5. ADB 로그 백그라운드 수집:
   ```bash
   adb logcat -c
   adb logcat -s MainActivity:D AppNavHost:D LocalLibraryRepository:D AutoSaveEffect:D > /tmp/dnote-libtest.log &
   ```

### 2.4 자동화 테스트 cross-link (이미 검증된 영역)

본 매트릭스는 자동화로 검증된 영역과 **중복 검증을 피하고 (DRY)** 누락 영역만 다룬다. 다음 자동화 클래스가 본 매트릭스의 보조 회귀 가드로 작동한다:

| 자동화 클래스 | 위치 | 본 매트릭스 보조 영역 |
|---|---|---|
| `LibraryImportIntegrationTest` (Tier 1) | `/Worklogs/Archive/202604/30/174336-DOCUNOTE-141-android-developer-Stage3-LIBINT_IMPORT1_Tier1` | S-LIB-IMPORT-SAF-* (Repository 진입 흐름은 자동화) |
| `LibraryRenameIntegrationTest` / `LibraryDeleteIntegrationTest` / `LibraryImportTier2Test` (Tier 2) | `/Worklogs/Archive/202604/30/175606-DOCUNOTE-141-android-developer-Stage4-LIBINT_RENAME_DELETE_IMPORT_Tier2` | S-LIB-RENAME-1 / S-LIB-DELETE-1 (Compose semantics 자동화) |
| `LibraryEmptyStateTest` / `LibraryFabTest` (Tier 2) | `/Worklogs/Archive/202604/30/180545-DOCUNOTE-141-android-developer-Stage5-LIBCOMPOSE_EMPTYSTATE_FAB_Tier2` | (직접 매핑 없음 — Compose semantics 영역 자동화) |
| `LibraryScrollPerfTest` (Tier 2) | `/Worklogs/Archive/202604/30/181812-DOCUNOTE-141-android-developer-Stage6-LIBCOMPOSE_SCROLL_PERF_Tier2` | S-LIB-PERF-* (OOM 가드는 자동화) |
| `LibraryLifecycleTest` (Tier 3) | `/Worklogs/Archive/202604/30/183147-DOCUNOTE-141-android-developer-Stage7-LIBINT_LIFECYCLE_Tier3` | S-LIB-AUTOSAVE-2 / S-LIB-LIFECYCLE-* (OQ-1 우회 분담) |
| `LibraryNewDocumentE2ETest` (Tier 3) | `/Worklogs/Archive/202604/30/185354-DOCUNOTE-141-android-developer-Stage8-LIBE2E_NEWDOC_Tier3` | S-LIB-AUTOSAVE-2 (R7 2차 race 회피) |
| `ActionViewEditorIntegrationTest` (Tier 3) | `/Worklogs/Archive/202604/30/191025-DOCUNOTE-141-android-developer-Stage9-AVEDITOR_Tier3` | S-LIB-AV-* (외부 chooser 분담) |
| ACTION_VIEW 외부 chooser 매트릭스 | [/Docs/QA/manual-test-matrix-action-view-v1.0](/Docs/QA/manual-test-matrix-action-view-v1.0) | S-LIB-AV-1 / -2 / -3 와 직교 (vendor MIME / pathPattern 폴백 / 손상 파일 처리) |

---

## 3. 시나리오

### 3.A 자동 저장 / 라이프사이클 (Stage 7 / Stage 8 OQ-1 분담)

#### S-LIB-AUTOSAVE-1: 자동 저장 onPause flush (홈 키 / 앱 전환)

**전제**: `valid.dnote` 가 Library 에 1개 import 되어 있음. Editor 진입 가능 상태.

**디바이스**: 임의 (실 태블릿 권장)

**절차**:
1. Library 에서 `valid.dnote` 카드 탭 → Editor 진입
2. Editor 에서 텍스트 1줄 입력 (예: "AUTOSAVE-1 onPause check")
3. 입력 직후 (debounce 2 s 만료 전) **홈 키** 또는 **최근 앱 → 다른 앱 전환**
4. 1~2 분 대기 (debounce flush + onPause flush 시간 확보)
5. Docunote 앱 재진입 → Library 카드의 fileSize / modifiedAt 확인
6. Editor 재진입 → 입력한 텍스트 보존 확인

**기대 결과**:
- 카드의 `fileSize` 값 변동 (이전 < 이후) — `LocalLibraryRepository.computeFileSize` 결과 갱신
- 카드의 `modifiedAt` 값 변동 (현재 시각으로 갱신)
- Editor 재진입 시 입력 텍스트 보존 (Document 영속 + 자동 저장 onPause flush 작동)

**합격 기준**: 두 개 (fileSize + modifiedAt) 모두 갱신 + 텍스트 보존 = ✅ PASS

**실패 시 회복**:
- fileSize / modifiedAt 미변동 → AutoSaveEffect onPause 미작동 회귀 → Logcat `AutoSaveEffect: onPause flush triggered` 미출력 확인
- 텍스트 미보존 → Document 영속 회귀 → `LocalLibraryRepository.saveDocument` 호출 확인

---

#### S-LIB-AUTOSAVE-2: 자동 저장 onDispose runBlocking flush (Editor 빠른 뒤로가기 + ANR 없음)

**전제**: 동일 (S-LIB-AUTOSAVE-1)

**디바이스**: 임의

**절차**:
1. Library → `valid.dnote` 카드 탭 → Editor 진입
2. Editor 에서 텍스트 1줄 입력 (예: "AUTOSAVE-2 onDispose check")
3. 입력 직후 (debounce 2 s 만료 전) **시스템 뒤로가기** 키 ($\rightarrow$ Editor onDispose → AutoSaveEffect runBlocking flush)
4. ANR 다이얼로그 없이 Library 화면 표시 확인
5. Library 카드의 fileSize / modifiedAt 변동 확인
6. Editor 재진입 → 입력 텍스트 보존 확인

**기대 결과**:
- ANR 다이얼로그 미발생 (runBlocking 가 메인 스레드 차단 < 5 s)
- 카드 fileSize + modifiedAt 갱신
- Editor 재진입 시 텍스트 보존

**합격 기준**: ANR 0 + fileSize/modifiedAt 갱신 + 텍스트 보존 = ✅ PASS

**자동화 분담**: `LibraryLifecycleTest.LIFECYCLE-1-B` 가 `repository.rename()` 우회로 **인덱스 영속 회귀**만 자동화. 본 시나리오는 **AutoSaveEffect onDispose flush + ANR 없음 + 텍스트 보존** 의 정량 검증을 보강.

**실패 시 회복**:
- ANR 발생 → AutoSaveEffect runBlocking timeout 회귀 → Stage 7 Worklog §4.1 검토
- 텍스트 미보존 → onDispose 미작동 → Editor `DisposableEffect` block 회귀 확인

---

#### S-LIB-AUTOSAVE-3: 시스템 강제 종료 후 마지막 저장 상태 영속

**전제**: 동일

**디바이스**: 임의

**절차**:
1. Library → `valid.dnote` 카드 탭 → Editor 진입
2. Editor 에서 텍스트 1줄 입력 후 **debounce 2 s 만료 + 자동 저장 완료 대기** (3 s 이상)
3. ADB 또는 시스템에서 앱 강제 종료:
   ```bash
   adb shell am force-stop com.starpiece.docunote
   ```
4. Docunote 앱 재시작 → Library → 동일 카드 탭 → Editor 진입
5. 입력 텍스트 보존 확인 (Step 2 의 텍스트가 Step 5 에서 보임)

**기대 결과**:
- 자동 저장 완료된 텍스트 (Step 2) 가 강제 종료 후에도 보존
- 카드의 fileSize / modifiedAt 이 강제 종료 시점 직전 자동 저장 상태 반영

**합격 기준**: 텍스트 보존 + 인덱스 정합 = ✅ PASS

**실패 시 회복**:
- 텍스트 미보존 → 자동 저장이 완료되지 않은 채 강제 종료된 시나리오 → debounce 2 s 만료 대기 시간 늘려 재시도 (5 s)
- 인덱스 회귀 → `library-index.json` 자가 복구 작동 확인 (`LocalLibraryRepository.scanLibraryDirectory`)

---

### 3.B SAF Picker 실 동작 (UDQ-2 분담)

#### S-LIB-IMPORT-SAF-1: AppBar Import → SAF Picker → .dnote 선택 → 카드 추가

**전제**: Library 항목 수 = 0. `valid.dnote` 가 외부 저장소에 배치됨.

**디바이스**: Pixel Tablet / Files by Google (vendor MIME 정상 등록 환경)

**절차**:
1. Docunote 앱 실행 → Library 화면 (빈 상태 UI 표시)
2. AppBar 의 "가져오기" 아이콘 탭
3. 시스템 SAF Picker 표시 확인 (OEM Documents UI / Files by Google)
4. `Download/valid.dnote` 선택
5. Library 화면 복귀 + 신규 카드 표시 확인

**기대 결과**:
- SAF Picker 표시 (OEM 시스템 UI)
- `.dnote` 파일 필터링 적용 (vendor MIME 또는 wildcard)
- 카드 추가 후 displayName / fileSize / modifiedAt 정상 표시
- 카드 sourceUri 가 앱 내부 (`filesDir/library/<UUID>.dnote`) 로 복사됨

**합격 기준**: Picker 표시 + 카드 추가 + sourceUri 내부 = ✅ PASS

**자동화 분담**: `LibraryImportIntegrationTest` (Tier 1) 가 `repository.importFromUri()` 직접 호출로 Repository 진입 흐름 자동화. 본 시나리오는 **SAF Picker UI + ContentResolver URI 흐름** 보강.

---

#### S-LIB-IMPORT-SAF-2: SAF Picker 취소 → Library 잔존 + Toast 없음

**전제**: 동일

**디바이스**: 임의

**절차**:
1. Library 화면
2. AppBar "가져오기" 탭 → SAF Picker 표시
3. **시스템 뒤로가기** 또는 **취소** 버튼 → Picker 종료
4. Library 화면 복귀

**기대 결과**:
- Library 화면 잔존 (이전 항목 수 변동 없음)
- Toast 미표시 (사용자 의도 취소이므로 에러 메시지 없음)

**합격 기준**: Library 잔존 + 카드 수 0 변동 + Toast 0 = ✅ PASS

---

#### S-LIB-IMPORT-SAF-3: 외부 클라우드 저장소 (Drive / Dropbox / OneDrive) 에서 .dnote 선택

**전제**: Google Drive 또는 Dropbox 또는 OneDrive 앱 설치 + .dnote 파일 업로드 완료

**디바이스**: 임의 (Drive 권장 — 가장 일반적)

**절차**:
1. Library → AppBar "가져오기"
2. SAF Picker 좌측 메뉴에서 "Google Drive" (또는 Dropbox / OneDrive) 선택
3. 클라우드 저장소의 `.dnote` 파일 선택
4. (네트워크 다운로드 진행)
5. Library 화면 복귀 + 신규 카드 표시 확인

**기대 결과**:
- 클라우드 저장소에서 `content://` URI 로 import 성공
- 앱 내부 (`filesDir/library/<UUID>.dnote`) 로 복사 완료
- 카드 정상 표시 (네트워크 download 후 local copy)

**합격 기준**: 카드 추가 + 내부 복사 완료 = ✅ PASS

**실패 시 회복**:
- ContentResolver URI 흐름 실패 → Logcat `LocalLibraryRepository: importFromUri` 에러 확인
- 네트워크 timeout → 사용자에게 안내 (release notes)

---

#### S-LIB-IMPORT-SAF-4: 비 .dnote 파일 (.docx / .pdf / random) 선택 → 에러 + 카드 미추가

**전제**: 외부 저장소에 `random.txt` 또는 `corrupt.dnote` 배치

**디바이스**: 임의

**절차**:
1. Library → AppBar "가져오기"
2. SAF Picker 에서 `corrupt.dnote` 선택
3. 결과 확인

**기대 결과**:
- Toast 메시지 표시 (예: "Import 실패: 손상된 .dnote 파일")
- Library 화면 잔존 (카드 미추가)
- 항목 수 변동 없음

**합격 기준**: Toast 표시 + 카드 미추가 = ✅ PASS

**실패 시 회복**:
- Toast 미표시 → `LibraryScreen.importLauncher` catch 블록 회귀 확인
- 카드 추가됨 → `LocalLibraryRepository.importFromUri` 의 vendor MIME 검증 회귀 확인

---

### 3.C ACTION_VIEW 외부 진입 (Stage 9 보강)

#### S-LIB-AV-1: 파일 매니저 → .dnote 탭 → Docunote chooser → Library + Editor 백 스택

**전제**: Docunote 앱 종료 (또는 background). `valid.dnote` 가 외부 저장소 배치.

**디바이스**: Pixel Tablet / Files by Google

**절차**:
1. Files by Google 실행 → `Download/valid.dnote` 길게 누름
2. "다른 앱으로 열기" → "Docunote" 선택
3. 진입 후 백 스택 확인:
   - 1차 뒤로가기 → Library 화면 표시
   - 2차 뒤로가기 → 앱 종료

**기대 결과**:
- Docunote chooser 에 표시 (vendor MIME 매칭)
- Editor 화면 진입 (cold start → onCreate ACTION_VIEW → importFromUri → editor 로 navigate)
- 백 스택 = `[library, editor/{id}]` (Library 자연 구성, D8)
- import 된 카드 sourceUri = 앱 내부 (새 UUID)

**합격 기준**: Docunote chooser 표시 + Editor 진입 + Library + Editor 백 스택 = ✅ PASS

**자동화 분담**: `ActionViewEditorIntegrationTest` (Tier 3) 가 `ActivityScenario.launch<MainActivity>(intent)` 으로 ACTION_VIEW 흐름 자동화. 본 시나리오는 **외부 파일 매니저 chooser UI + 사용자 선택 흐름** 보강.

---

#### S-LIB-AV-2: 이메일 첨부 (Gmail) → .dnote 탭 → ContentResolver URI → Editor

**전제**: Gmail 에 `.dnote` 파일이 첨부된 메일 수신

**디바이스**: Pixel / Samsung (Gmail 표준 환경)

**절차**:
1. Gmail 앱에서 첨부된 `.dnote` 탭
2. "다른 앱으로 열기" → "Docunote" 선택
3. ContentResolver URI (`content://gmail.../...dnote`) 처리 확인
4. Editor 진입 + 백 스택 확인

**기대 결과**:
- Gmail 의 `content://` URI 로 ACTION_VIEW
- `LocalLibraryRepository.importFromUri` 가 ContentResolver URI 처리 → 앱 내부 복사
- Editor 진입 + 백 스택 = `[library, editor/{id}]`

**합격 기준**: Editor 진입 + 백 스택 정상 = ✅ PASS

---

#### S-LIB-AV-3: vendor MIME 매칭 + pathPattern 폴백 시각 검증

**전제**: 두 가지 OEM 환경 (vendor MIME 정상 등록 OEM + 미등록 OEM)

**디바이스**: Pixel Tablet (정상 등록) + Xiaomi Mi Pad (미등록 가능성)

**절차** (각 OEM 별):
1. 외부 파일 매니저로 `.dnote` 길게 누름 → "Open with"
2. Docunote 표시 여부 확인 (vendor MIME 매칭 = 정상, 미매칭 = pathPattern `*.dnote` 폴백)
3. Docunote 선택 → Editor 진입 → 정상 import 확인

**기대 결과**:
- Pixel: vendor MIME `application/vnd.docunote.document+zip` 매칭 → chooser 표시
- Xiaomi: vendor MIME 미매칭 → pathPattern (`<data android:pathPattern=".*\\.dnote"/>`) 폴백 → chooser 표시
- 두 환경 모두 Editor 진입 + import 성공

**합격 기준**: 두 환경 모두 Docunote chooser 표시 + Editor 진입 = ✅ PASS

**Cross-link**: ACTION_VIEW v1.0 매트릭스 §3 (S-1, S-2) 와 동일 영역 — 본 시나리오는 **Library import 결과** 까지 확장 검증.

---

### 3.D Rename / Delete 시스템 백 키 (UDQ-1 분담)

#### S-LIB-RENAME-1: RenameDialog 시스템 백 키 → dismiss + displayName 변동 없음

**전제**: Library 에 1개 이상 카드 존재

**디바이스**: 임의

**절차**:
1. Library 화면
2. 임의 카드의 ⋮ 메뉴 → "이름 변경"
3. RenameDialog 표시 → 텍스트 필드에 새 이름 입력 ("RENAMED")
4. **시스템 백 키** (Confirm 버튼 누르지 않음)
5. Dialog dismiss + Library 화면 복귀
6. 카드 displayName 확인

**기대 결과**:
- Dialog dismiss
- 카드 displayName 변동 없음 (이전 이름 유지)
- "RENAMED" 가 적용되지 않음 (사용자 취소 의도 보존)

**합격 기준**: Dialog dismiss + displayName 0 변동 = ✅ PASS

**자동화 분담**: `LibraryRenameIntegrationTest` (Tier 2) 가 Confirm 흐름 자동화. 본 시나리오는 **시스템 백 키 dismiss** 보강 (UDQ-1 Option A 분담).

**실패 시 회복**:
- displayName 변동 발생 → RenameDialog 의 onDismissRequest 회귀 확인 (Confirm 트리거 잘못 작동)

---

#### S-LIB-DELETE-1: DeleteConfirmDialog 시스템 백 키 → dismiss + 카드 유지

**전제**: 동일

**디바이스**: 임의

**절차**:
1. Library 화면
2. 임의 카드의 ⋮ 메뉴 → "삭제"
3. DeleteConfirmDialog 표시
4. **시스템 백 키** (확인 버튼 누르지 않음)
5. Dialog dismiss + Library 화면 복귀
6. 카드 존재 확인

**기대 결과**:
- Dialog dismiss
- 카드 유지 (삭제되지 않음)
- 항목 수 변동 없음

**합격 기준**: Dialog dismiss + 카드 유지 = ✅ PASS

**자동화 분담**: `LibraryDeleteIntegrationTest` (Tier 2) 가 Confirm 흐름 자동화. 본 시나리오는 **시스템 백 키 dismiss** 보강.

---

### 3.E 대량 문서 성능 (D4 — 정량 비목표, 체감 검증)

#### S-LIB-PERF-1: 100 카드 스크롤 체감 (60 Hz+ 부드러움)

**전제**: bulk-100.dnote × 100 fixture 배치 + 앱 재시작 후 자가 복구 인덱스 100 항목

**디바이스**: 실 태블릿 (Galaxy Tab S9 / Pixel Tablet 권장 — 60 Hz 이상 디스플레이)

**절차**:
1. Library 화면 진입 (LazyVerticalGrid 100 카드 표시)
2. 천천히 / 빠르게 / 플링 (fling) 스크롤 — 각 5 회씩 시도
3. 시각적 jank (frame drop) / 지연 / 검은 카드 (썸네일 미로드) 관찰

**기대 결과**:
- 스크롤 부드러움 — 60 fps 이상 체감 (60 Hz 디스플레이) / 120 fps 체감 (120 Hz 디스플레이)
- jank 없음 (스크롤 중 멈춤 없음)
- 썸네일 LRU (32) + 디스크 cache (cacheDir) 작동 — 빠른 스크롤 시에도 검은 카드 드물게만 발생

**합격 기준**: jank 없음 + 썸네일 정상 표시 = ✅ PASS

**자동화 분담**: `LibraryScrollPerfTest` (Tier 2) 가 OOM 가드만 자동화. 본 시나리오는 **실 디바이스 jank 체감** 보강.

---

#### S-LIB-PERF-2: 1000 카드 첫 화면 표시 (체감 1 s 이내)

**전제**: bulk-1000.dnote × 1000 fixture

**디바이스**: 실 태블릿

**절차**:
1. 앱 실행 (cold start)
2. Library 화면 진입 시간 측정 (앱 아이콘 탭 → 1번째 카드 표시)
3. 가시 영역 (8~12 카드) 의 썸네일 로드 시간 관찰

**기대 결과**:
- Library 첫 화면 표시 < 1 s 체감
- 가시 영역 썸네일 < 500 ms 체감 (디스크 cache hit) 또는 < 2 s 체감 (cache miss → 신규 생성)
- 1000 항목의 인덱스 로드 (`library-index.json` deserialize) 가 비동기 완료

**합격 기준**: 첫 화면 < 1 s + 썸네일 cache hit < 500 ms = ✅ PASS

---

#### S-LIB-PERF-3: 1000 카드 카드 메뉴 / 다이얼로그 동작 (체감 정상)

**전제**: 동일 (1000 카드)

**디바이스**: 실 태블릿

**절차**:
1. Library 화면 (1000 카드)
2. 임의 카드 ⋮ 메뉴 → "이름 변경" / "삭제" / "다른 곳으로 내보내기" 각각 시도
3. Dialog 표시 / dismiss 시간 관찰
4. Rename / Delete confirm 후 카드 갱신 시간 관찰

**기대 결과**:
- 메뉴 표시 / dismiss < 200 ms 체감
- Rename / Delete 후 카드 갱신 < 500 ms 체감 (1000 카드 인덱스 atomic write 시간 포함)

**합격 기준**: 모든 동작 < 500 ms 체감 + 사용자 인지 가능한 지연 없음 = ✅ PASS

---

### 3.F 다중 문서 라이프사이클 (Stage 7 분담)

#### S-LIB-LIFECYCLE-1: 문서 A 편집 → 홈 → 앱 재진입 → 문서 A 상태 유지

**전제**: Library 에 2개 카드 (A, B) 존재

**디바이스**: 실 태블릿

**절차**:
1. Library → 카드 A 탭 → Editor A 진입
2. Editor A 에서 텍스트 입력 + debounce 2 s 만료 대기
3. **홈 키** (앱 백그라운드)
4. (다른 앱 사용 — 임의)
5. 최근 앱 → Docunote 재진입
6. Editor A 화면 표시 + 텍스트 보존 확인

**기대 결과**:
- 앱 재진입 시 Editor A 화면 (Library 가 아님 — `singleTop` + Activity 보존)
- 텍스트 보존 (자동 저장 onPause flush + 메모리 보존)
- 카드 A 의 fileSize / modifiedAt 갱신

**합격 기준**: Editor A 보존 + 텍스트 보존 = ✅ PASS

**자동화 분담**: `LibraryLifecycleTest.LIFECYCLE-1-A` 가 `ActivityScenario.recreate()` 으로 자동화. 본 시나리오는 **실 디바이스 + 사용자 홈 키 흐름** 보강.

---

#### S-LIB-LIFECYCLE-2: 문서 A 편집 → process death → 앱 재진입 → 마지막 자동 저장 상태

**전제**: 동일 (카드 A, B)

**디바이스**: 실 태블릿

**절차**:
1. Library → 카드 A 탭 → Editor A 진입
2. Editor A 에서 텍스트 입력 + debounce 2 s 만료 대기 (자동 저장 완료 확인)
3. ADB 로 process death simulation:
   ```bash
   adb shell am kill com.starpiece.docunote
   ```
   (앱이 백그라운드 상태로 강제 종료, 단 ANR 발생 안 함)
4. 최근 앱 → Docunote 재진입 (또는 앱 아이콘 재실행)
5. 화면 표시 확인

**기대 결과** (D5 — "process death 후에는 Library 가 startDestination"):
- Library 화면 표시 (Editor 자동 복귀 안 함)
- 카드 A 의 fileSize / modifiedAt 가 process death 시점 직전 자동 저장 상태 반영
- 사용자가 카드 A 탭 시 마지막 자동 저장 텍스트 표시

**합격 기준**: Library 진입 + 카드 A 마지막 자동 저장 보존 = ✅ PASS

**자동화 분담**: `LibraryLifecycleTest.LIFECYCLE-1-D` 가 `ActivityScenario.close + relaunch` 으로 process death simulation. 본 시나리오는 **실 ADB `am kill` + 사용자 재진입 흐름** 보강.

---

### 3.G PDF Export (DOCUNOTE-99 후속)

본 매트릭스 범위 외 — DOCUNOTE-99 (PDF Export 시각 동등성) 후속 이슈에서 별도 매트릭스 정의. PDF Export 자동화 시각 비교 (PSNR / SSIM) 도입은 **D4 별도 이슈** 로 분리되어 본 매트릭스에서는 시나리오를 정의하지 않는다.

---

## 4. 자동화 / Manual 분담 요약

| 영역 | 자동화 (Stage) | Manual (본 매트릭스) |
|---|---|---|
| LibraryRepository CRUD | Tier 1/3 (Stage 3, 7) | (없음 — 자동화로 충분) |
| Compose semantics | Tier 2 (Stage 4, 5, 6) | S-LIB-RENAME-1 / S-LIB-DELETE-1 (시스템 백 키) |
| 다중 문서 라이프사이클 | Tier 3 (Stage 7) | S-LIB-LIFECYCLE-1 / -2 |
| ACTION_VIEW Editor 진입 | Tier 3 (Stage 9) | S-LIB-AV-1 / -2 / -3 |
| AutoSaveEffect onPause | (없음 — Stage 7 OQ-1 우회) | S-LIB-AUTOSAVE-1 |
| AutoSaveEffect onDispose | (LIFECYCLE-1-B 우회 — rename 기반) | S-LIB-AUTOSAVE-2 |
| 시스템 강제 종료 영속 | (없음) | S-LIB-AUTOSAVE-3 |
| SAF Picker 실 동작 | (UDQ-2 Option B = `Uri.fromFile()` 직접 주입) | S-LIB-IMPORT-SAF-1 ~ 4 |
| 100~1000 카드 스크롤 체감 | Tier 2 OOM 가드 (Stage 6) | S-LIB-PERF-1 / -2 / -3 |
| OEM × 파일 매니저 chooser | (불가) | §5 OEM 매트릭스 |

---

## 5. OEM × 파일 매니저 매트릭스 (Phase 1 핵심)

체크 표시: ✅ 통과 / ❌ 실패 / ⚠ 부분 통과 / — 미테스트

### 5.1 Phase 1: 핵심 OEM (출시 전 필수)

| OEM | 모델 | Android | 파일 매니저 | S-LIB-IMPORT-SAF-1 | S-LIB-AV-1 | S-LIB-AV-3 | S-LIB-LIFECYCLE-1 | S-LIB-PERF-1 | S-LIB-AUTOSAVE-1/2 | 비고 |
|---|---|---|---|:-:|:-:|:-:|:-:|:-:|:-:|---|
| Pixel | Pixel Tablet | 14 | Files by Google | — | — | — | — | — | — | (vendor MIME 정상 등록 기대) |
| Pixel | Pixel 8 | 15 | Files by Google | — | — | — | — | — | — | |
| Samsung | Galaxy Tab S9 | 14 | My Files | — | — | — | — | — | — | One UI 기본 |
| Samsung | Galaxy Tab S10 | 15 | My Files | — | — | — | — | — | — | One UI 7 |
| Xiaomi | Mi Pad 6 | 14 | Mi File Manager | — | — | — | — | — | — | MIUI 기본 (pathPattern 폴백 검증) |

### 5.2 Phase 2: 확장 OEM (출시 후 검증)

| OEM | 모델 | Android | 파일 매니저 | S-LIB-IMPORT-SAF-1 | S-LIB-AV-1 | S-LIB-AV-3 | 비고 |
|---|---|---|---|:-:|:-:|:-:|---|
| Lenovo | Tab P12 | 13 | Files by Google | — | — | — | |
| OnePlus | Pad 2 | 14 | OnePlus Files | — | — | — | OxygenOS |

### 5.3 Phase 3: 외부 진입 경로 확장 (S-LIB-AV-2 — 본 매트릭스 §3.C)

| 진입 경로 | 시나리오 | 비고 |
|---|---|---|
| Gmail 첨부 (탭 → 다운로드 → 열기) | S-LIB-AV-2 | content:// + cache provider |
| Drive / Dropbox / OneDrive | S-LIB-IMPORT-SAF-3 | 클라우드 SAF |
| Chrome 다운로드 (.dnote) | S-LIB-AV-1 | file:// 또는 content:// (provider) |
| ADB push (`/sdcard/Download/valid.dnote`) → 파일 매니저 | S-LIB-AV-1, S-LIB-AV-3 | 자동화 가능 |

---

## 6. 검증 절차 (공통)

### 6.1 사전 준비

1. ADB 연결: `adb devices`
2. 빌드 + 설치:
   ```bash
   cd /workspaces/Docunote/Docunote
   ./gradlew assembleDebug
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
3. clean state:
   ```bash
   adb shell pm clear com.starpiece.docunote
   ```
4. fixture 배치:
   ```bash
   adb push /tmp/valid.dnote /sdcard/Download/
   adb push /tmp/corrupt.dnote /sdcard/Download/
   ```
5. Logcat 백그라운드:
   ```bash
   adb logcat -c
   adb logcat -s MainActivity:D AppNavHost:D LocalLibraryRepository:D AutoSaveEffect:D > /tmp/dnote-libtest.log &
   ```

### 6.2 시나리오 실행

각 시나리오 (S-LIB-XXX) 의 절차에 따라 수동 조작 + 결과 기록.

### 6.3 결과 기록

§5 OEM 매트릭스 의 해당 셀에 ✅ / ❌ / ⚠ / — 입력 + 비고 추가. 실패 시:

1. 로그 첨부: `adb logcat -d > /tmp/dnote-libtest-result.log`
2. 스크린샷: `adb shell screencap -p /sdcard/test.png && adb pull /sdcard/test.png /tmp/`
3. 디바이스 상태 메모: 화면 회전, 백 스택 상태, Toast 메시지 정확한 텍스트, ANR 다이얼로그 유무

### 6.4 후속 조치

- 출시 가능 (Phase 1 매트릭스 100% 통과): release 진행
- 부분 실패 (Phase 1 매트릭스 일부 실패): GitLab 이슈 등록 + Phase 1 매트릭스 재검증
- 전면 실패 (Phase 1 매트릭스 다수 실패): DOCUNOTE-141 회귀 분석 + 자동화 보강 검토

---

## 7. 합격 기준 (Release Gate)

본 매트릭스는 **Phase 1 (§5.1) 의 5 조합 중 최소 4 조합 (~80%) 이 핵심 시나리오 모두 통과** 시 출시 가능으로 정의한다.

### 7.1 필수 통과 (Hard Block)

- **Pixel Tablet + Files by Google**: 모든 핵심 시나리오 ✅ — 표준 환경 검증 (실패 시 release 불가)
- **Samsung Galaxy Tab S9 + My Files**: 핵심 시나리오 ✅ — Samsung 점유율 고려 (S-LIB-AV-1 또는 S-LIB-AV-3 중 1개 이상 ✅)

### 7.2 권장 통과 (Soft Block)

- 위 외 모든 Phase 1 조합: S-LIB-IMPORT-SAF-1 + S-LIB-AV-1 + S-LIB-LIFECYCLE-1 ≥ 1 ✅
- Phase 1 조합 전체에서 S-LIB-AUTOSAVE-1 / -2 ✅ (자동 저장은 OEM 무관 동일 처리 기대)
- S-LIB-PERF-1 ≥ 1 OEM ✅ (성능은 디바이스 의존 — 권장 1개 이상 검증)

### 7.3 회귀 0건 정의

- 자동화 (Tier 1/2/3) 회귀 0건 → 본 매트릭스 시작 가능
- Manual Phase 1 매트릭스 ≥ 80% PASS = Release 가능
- 회귀 발견 시 Bug 이슈 등록 + 회귀 분석 + v1.1 매트릭스로 갱신 (v1.0 보존)

### 7.4 출시 후 모니터링

- Phase 2 매트릭스: 출시 후 90 일 내 점진 검증
- 실패 케이스 발견 시 v1.1 매트릭스로 갱신 (기존 v1.0 보존)

---

## 8. 회복 방법 (전반)

### 8.1 자동 저장 onDispose flush 미작동 (S-LIB-AUTOSAVE-2 실패)

- AutoSaveEffect `DisposableEffect` block 회귀 확인
- Stage 7 Worklog §4.1 (`LibraryLifecycleTest.LIFECYCLE-1-B`) 의 rename 기반 영속 가드 확인
- runBlocking timeout / 메인 스레드 차단 분석

### 8.2 SAF Picker 표시 안 됨 (S-LIB-IMPORT-SAF-1 실패)

- AppBar Import 콜백 회귀 확인
- `LibraryScreen.importLauncher` 의 `OpenDocument` 정의 회귀 확인
- OEM 별 SAF 권한 요구사항 검토 (release notes)

### 8.3 ACTION_VIEW chooser 표시 안 됨 (S-LIB-AV-1 / S-LIB-AV-3 실패)

- AndroidManifest intent-filter (vendor MIME + pathPattern) 회귀 확인
  - `<data android:mimeType="application/vnd.docunote.document+zip"/>`
  - `<data android:pathPattern=".*\\.dnote"/>`
- `MainActivity` `android:launchMode="singleTop"` 회귀 확인
- ACTION_VIEW v1.0 매트릭스 §7 (vendor MIME 미등록 OEM 회복 방법) 참조

### 8.4 시스템 백 키 dismiss 미작동 (S-LIB-RENAME-1 / S-LIB-DELETE-1 실패)

- RenameDialog / DeleteConfirmDialog 의 `onDismissRequest` 회귀 확인
- Compose `AlertDialog` 기본 동작 회귀 (dismiss on back press) 확인

### 8.5 1000 카드 스크롤 jank (S-LIB-PERF-1 / -2 실패)

- LazyVerticalGrid `key = { it.id }` 회귀 확인
- 썸네일 LRU (32) + 디스크 cacheDir (WEBP_LOSSY q=85) 캐시 회귀 확인
- `library-index.json` deserialize 시간 측정 (1000 항목 비동기 로드)

---

## 9. 향후 갱신 정책

본 매트릭스는 v1.0 시점 (DOCUNOTE-141 Stage 10 완료) 의 시작 매트릭스이다. 다음 시점에 v1.x 로 갱신:

- **v1.1**: 출시 후 첫 사용자 보고서 (3 개월 내) 반영
- **v2.0**: Phase 3 (수식 모듈 / 표 / PDF Export 자동 시각 비교) 도입 시
- **새 OEM 추가**: 매트릭스 확장 (기존 행 보존)

기존 버전 파일 편집 금지 (CLAUDE.md / structure.md 정책). 갱신 시 기존 파일을 복사 후 새 버전 파일 생성.

---

## 10. 참조

### 10.1 Wiki

- [DOCUNOTE-141 Investigation 통합 2차](/Worklogs/Archive/202604/30/164233-DOCUNOTE-141-design-architect-Library통합UI테스트Investigation통합2차) — D1~D8 / OQ-1~OQ-7 결정 근거
- [DOCUNOTE-141 Planning](/Worklogs/Archive/202604/30/165935-DOCUNOTE-141-design-architect-Library통합UI테스트Planning) — §3.4 Manual Test Matrix v1.0 명세
- [DOCUNOTE-141 Stage 1 (Baseline)](/Worklogs/Archive/202604/30/172158-DOCUNOTE-141-android-developer-Stage1-Baseline측정)
- [DOCUNOTE-141 Stage 7 (LIB-INT-LIFECYCLE-1 — OQ-1 우회 분담)](/Worklogs/Archive/202604/30/183147-DOCUNOTE-141-android-developer-Stage7-LIBINT_LIFECYCLE_Tier3)
- [DOCUNOTE-141 Stage 8 (LIB-E2E-NEWDOC-1 — R7 본격 검증)](/Worklogs/Archive/202604/30/185354-DOCUNOTE-141-android-developer-Stage8-LIBE2E_NEWDOC_Tier3)
- [DOCUNOTE-141 Stage 9 (AV-EDITOR-1 — R7 회피 옵션 C)](/Worklogs/Archive/202604/30/191025-DOCUNOTE-141-android-developer-Stage9-AVEDITOR_Tier3)
- [Manual Test Matrix ACTION_VIEW v1.0](/Docs/QA/manual-test-matrix-action-view-v1.0) — 본 매트릭스의 형식 차용 (OQ-3)
- [Library Module HLD v1.0](/Docs/HLD/Modules/Library/library-module-hld-v1.0) — Library 모듈 책임 / 인터페이스
- [.dnote format spec v1.1](/Docs/Specs/dnote/dnote-format-spec-v1.1) — vendor MIME 정의

### 10.2 자동화 테스트 (cross-link)

- `app/src/test/java/com/starpiece/docunote/data/library/LibraryImportIntegrationTest.kt` (Tier 1)
- `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryRenameIntegrationTest.kt` (Tier 2)
- `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryDeleteIntegrationTest.kt` (Tier 2)
- `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryImportTier2Test.kt` (Tier 2)
- `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryEmptyStateTest.kt` (Tier 2)
- `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryFabTest.kt` (Tier 2)
- `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryScrollPerfTest.kt` (Tier 2)
- `app/src/androidTest/java/com/starpiece/docunote/presentation/view/LibraryLifecycleTest.kt` (Tier 3)
- `app/src/androidTest/java/com/starpiece/docunote/presentation/view/LibraryNewDocumentE2ETest.kt` (Tier 3)
- `app/src/androidTest/java/com/starpiece/docunote/presentation/view/ActionViewEditorIntegrationTest.kt` (Tier 3)

### 10.3 코드 (절대 경로)

- AndroidManifest: `/workspaces/Docunote/Docunote/app/src/main/AndroidManifest.xml`
- MainActivity: `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt`
- AppNavHost: `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt`
- LibraryRepository: `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt`
- LocalLibraryRepository: `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt`
- LibraryScreen: `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryScreen.kt`

---

**문서 종료 (v1.0)**
