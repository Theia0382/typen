# DOCUNOTE-141 Manual Test Matrix: Library 통합 (v1.1 — 1인 개발 환경 축소)

| 항목 | 값 |
|---|---|
| Date | 2026-04-30 KST |
| Issue | [DOCUNOTE-141](https://starpiecenet.atlassian.net/browse/DOCUNOTE-141) [Library] 통합 / UI 테스트 매트릭스 보강 |
| Parent Epic | [DOCUNOTE-131](https://starpiecenet.atlassian.net/browse/DOCUNOTE-131) Library 모듈 안정화 |
| Version | 1.1 |
| Author | design-architect (Verification 2차 후 — 사용자 결정 반영) |
| Predecessor | [Manual Test Matrix Library v1.0](/Docs/Archives/QA/manual-test-matrix-library-v1.0) — 17 시나리오 풀세트 (동결 사료 — 현행 규범 아님) |
| Verification 1차 | [/Worklogs/Archive/202604/30/193245-DOCUNOTE-141-design-architect-Verification통합1차](/Worklogs/Archive/202604/30/193245-DOCUNOTE-141-design-architect-Verification통합1차) |
| 적용 시점 | Pre-release 1인 자기 검증 (출시 직전 1회) |
| 대상 빌드 | DOCUNOTE-141 Stage 1~9 자동화 통합 후 debug APK |
| 형식 차용 | [Manual Test Matrix ACTION_VIEW v1.0](/Docs/QA/manual-test-matrix-action-view-v1.0) |

---

## 1. 개요

### 1.1 v1.0 → v1.1 변경 사유

본 매트릭스의 **v1.0** 은 17 시나리오 / 5 OEM × 다중 파일 매니저 매트릭스로 구성되어 있어 **전문 QA 팀** 을 전제한 풀세트였다. 그러나 본 프로젝트는 **1인 개발 환경 (QA 팀 부재)** 으로 운영되므로:

- **OEM 매트릭스 검증 비현실**: 5 OEM × 6 시나리오 = 30 조합은 1인이 합리적으로 검증할 수 없음
- **외부 클라우드 / 이메일 chooser 다양성 비현실**: Drive / Dropbox / OneDrive / Gmail 각각 검증 환경 구축 비현실
- **시스템 백 키 dismiss 자동화 등가물 존재**: Tier 2 자동화의 cancel 버튼 흐름이 동등 회귀 가드 역할
- **process death 1인 검증 비현실**: ADB `am kill` 시뮬레이션은 1차 자동화 (LIFECYCLE-1-D) 로 충분
- **1000 카드 OOM/충돌 가드 자동화 충분**: Tier 2 SCROLL-PERF-1-B/C/D 가 OOM 회귀 0건 보장 — 1인 체감 검증은 100 카드면 충분

따라서 v1.1 에서는 **자동화로 커버되지 않으면서 1인 개발자가 합리적으로 자기 검증할 수 있는 핵심 회귀 가드만** 보존한다.

### 1.2 v1.0 풀세트 위치

v1.0 (17 시나리오 풀세트) 는 향후 **QA 팀 확보 또는 외부 베타 테스터** 시 활용 가능한 **역사적 참조용** 으로 보존된다. 본 v1.1 의 축소 결정이 **언제든 v1.x 또는 v2.0 에서 재확장 가능** 하도록 설계 보장.

### 1.3 자동화 vs Manual 검증 구분 (1인 개발 기준 갱신)

| 검증 영역 | 자동화 | Manual (v1.1) |
|---|:-:|:-:|
| LibraryRepository CRUD | ✅ Tier 1/3 | — |
| Compose semantics (Rename/Delete/Empty/FAB/Scroll) | ✅ Tier 2 | — |
| 다중 문서 라이프사이클 (process recreate + sourceUri 영속) | ✅ Tier 3 | ✅ S-LIB-LIFECYCLE-1 (사용자 홈 키 흐름만) |
| ACTION_VIEW intent → AppNavHost → Editor | ✅ Tier 3 | ✅ S-LIB-AV-1 (실 파일 매니저 통합 1건) |
| AutoSaveEffect onPause flush 정량 | ❌ | ✅ S-LIB-AUTOSAVE-1 |
| AutoSaveEffect onDispose runBlocking flush 정량 | ❌ | ✅ S-LIB-AUTOSAVE-2 |
| 시스템 강제 종료 영속 | ❌ | ⚪ S-LIB-AUTOSAVE-3 (Optional) |
| SAF Picker 실 동작 | ❌ (Tier 3 = 직접 URI 주입) | ✅ S-LIB-IMPORT-SAF-1 (1건 통합) |
| 시스템 백 키 → Dialog dismiss | ❌ | (자동화 cancel 버튼 흐름으로 등가 가드 — Manual 제거) |
| 100 카드 스크롤 체감 | ❌ (Tier 2 = OOM/충돌 가드만) | ⚪ S-LIB-PERF-1 (Optional) |
| 1000 카드 / OEM 매트릭스 / 외부 클라우드 다양성 | ✅ Tier 2 (OOM/충돌만) | (1인 검증 비현실 — v1.0 풀세트 보존, v1.1 제거) |

---

## 2. 테스트 환경

### 2.1 빌드

- **APK**: `app/build/outputs/apk/debug/app-debug.apk` (DOCUNOTE-141 Stage 1~9 통합 빌드)
- **Min SDK**: Android 12 (API 31)
- **Target SDK**: Android 16 (API 36)
- **Build flavor**: debug

### 2.2 테스트 fixture 준비

| Fixture | 설명 | 생성 방법 |
|---|---|---|
| `valid.dnote` | 정상 .dnote (Library export 결과) | (1) Docunote 앱에서 새 문서 생성 → (2) 텍스트 / 손글씨 입력 → (3) Library 카드 ⋮ → "다른 곳으로 내보내기 (.dnote)" → (4) 외부 저장소 (예: `Download/valid.dnote`) 로 이동 |
| `bulk-100.dnote × 100` (Optional) | 100 카드 fixture (Optional 시나리오 S-LIB-PERF-1 용) | adb 로 `filesDir/library/` 에 동일 .dnote 100 부 복사 후 앱 재시작 (자가 복구 인덱스가 100 항목 생성) |

### 2.3 사전 조건

1. Docunote 앱 설치 완료 (`adb install -r app-debug.apk`)
2. 테스트 시작 시 Library 항목 수 = 0 (clean state) — `adb shell pm clear com.starpiece.docunote`
3. 디바이스 잠금 해제 + 화면 켜짐 + 가로 방향 (Landscape)
4. 외부 저장소에 `valid.dnote` 배치 (`/sdcard/Download/`)
5. ADB 로그 백그라운드 수집:
   ```bash
   adb logcat -c
   adb logcat -s MainActivity:D AppNavHost:D LocalLibraryRepository:D AutoSaveEffect:D > /tmp/dnote-libtest.log &
   ```

### 2.4 자동화 테스트 cross-link (이미 검증된 영역)

본 v1.1 매트릭스는 자동화로 검증된 영역과 **중복 검증을 피하고 (DRY)** 핵심 누락 영역만 다룬다:

| 자동화 클래스 | 위치 | v1.1 보조 영역 |
|---|---|---|
| `LibraryImportIntegrationTest` (Tier 1) | `/Worklogs/Archive/202604/30/174336-DOCUNOTE-141-android-developer-Stage3-LIBINT_IMPORT1_Tier1` | S-LIB-IMPORT-SAF-1 (Repository 진입 자동화) |
| `LibraryRenameIntegrationTest` / `LibraryDeleteIntegrationTest` / `LibraryImportTier2Test` (Tier 2) | `/Worklogs/Archive/202604/30/175606-DOCUNOTE-141-android-developer-Stage4-LIBINT_RENAME_DELETE_IMPORT_Tier2` | (백 키 dismiss = cancel 버튼 등가 → Manual 제거) |
| `LibraryEmptyStateTest` / `LibraryFabTest` (Tier 2) | `/Worklogs/Archive/202604/30/180545-DOCUNOTE-141-android-developer-Stage5-LIBCOMPOSE_EMPTYSTATE_FAB_Tier2` | (Compose semantics 영역 자동화) |
| `LibraryScrollPerfTest` (Tier 2) | `/Worklogs/Archive/202604/30/181812-DOCUNOTE-141-android-developer-Stage6-LIBCOMPOSE_SCROLL_PERF_Tier2` | S-LIB-PERF-1 (1000 카드 OOM/충돌은 자동화 충분, 100 카드 체감만 Optional) |
| `LibraryLifecycleTest` (Tier 3) | `/Worklogs/Archive/202604/30/183147-DOCUNOTE-141-android-developer-Stage7-LIBINT_LIFECYCLE_Tier3` | S-LIB-AUTOSAVE-2 / S-LIB-LIFECYCLE-1 (OQ-1 우회 분담) |
| `LibraryNewDocumentE2ETest` (Tier 3) | `/Worklogs/Archive/202604/30/185354-DOCUNOTE-141-android-developer-Stage8-LIBE2E_NEWDOC_Tier3` | S-LIB-AUTOSAVE-2 (R7 2차 race 회피) |
| `ActionViewEditorIntegrationTest` (Tier 3) | `/Worklogs/Archive/202604/30/191025-DOCUNOTE-141-android-developer-Stage9-AVEDITOR_Tier3` | S-LIB-AV-1 (외부 chooser UX 1건 통합) |

---

## 3. 시나리오 (v1.1 축소판)

본 절은 **Tier A: 필수 (Release Gate)** 5 건 + **Tier B: Optional (필요 시 / 회귀 발견 시)** 2 건으로 구성된다.

### 3.A Tier A: 필수 (Release Gate, 1인 자기 검증 가능)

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

**합격 기준**: fileSize + modifiedAt 모두 갱신 + 텍스트 보존 = ✅ PASS

**자동화 한계 사유**: AutoSaveEffect onPause flush 는 Activity helper 부재 + debounce 2 s 시간 의존으로 Tier 3 자동화 불가 (Stage 7 OQ-1 우회 결정).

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
3. 입력 직후 (debounce 2 s 만료 전) **시스템 뒤로가기** 키 (→ Editor onDispose → AutoSaveEffect runBlocking flush)
4. ANR 다이얼로그 없이 Library 화면 표시 확인
5. Library 카드의 fileSize / modifiedAt 변동 확인
6. Editor 재진입 → 입력 텍스트 보존 확인

**기대 결과**:
- ANR 다이얼로그 미발생 (runBlocking 가 메인 스레드 차단 < 5 s)
- 카드 fileSize + modifiedAt 갱신
- Editor 재진입 시 텍스트 보존

**합격 기준**: ANR 0 + fileSize/modifiedAt 갱신 + 텍스트 보존 = ✅ PASS

**자동화 한계 사유**: `LibraryLifecycleTest.LIFECYCLE-1-B` 가 `repository.rename()` 우회로 **인덱스 영속 회귀**만 자동화. AutoSaveEffect onDispose runBlocking flush + ANR 없음 + 텍스트 보존 의 정량 검증은 R7 2차 race 회피 결정으로 자동화 불가 (Stage 8 결정).

**실패 시 회복**:
- ANR 발생 → AutoSaveEffect runBlocking timeout 회귀 → Stage 7 Worklog §4.1 검토
- 텍스트 미보존 → onDispose 미작동 → Editor `DisposableEffect` block 회귀 확인

---

#### S-LIB-IMPORT-SAF-1: AppBar Import → 실 SAF Picker → .dnote 선택 → 카드 추가 (통합 1건)

**전제**: Library 항목 수 = 0. `valid.dnote` 가 외부 저장소 (`/sdcard/Download/`) 에 배치됨.

**디바이스**: 사용자 보유 디바이스 1대 (1인 검증 환경)

**절차**:
1. Docunote 앱 실행 → Library 화면 (빈 상태 UI 표시)
2. AppBar 의 "가져오기" 아이콘 탭
3. 시스템 SAF Picker 표시 확인 (디바이스 OEM 의 Documents UI / Files by Google / 등)
4. `Download/valid.dnote` 선택
5. Library 화면 복귀 + 신규 카드 표시 확인

**기대 결과**:
- SAF Picker 표시 (시스템 UI)
- `.dnote` 파일 필터링 적용 (vendor MIME 또는 wildcard)
- 카드 추가 후 displayName / fileSize / modifiedAt 정상 표시
- 카드 sourceUri 가 앱 내부 (`filesDir/library/<UUID>.dnote`) 로 복사됨

**합격 기준**: Picker 표시 + 카드 추가 + sourceUri 내부 = ✅ PASS

**자동화 한계 사유**: `LibraryImportIntegrationTest` (Tier 1) 가 `repository.importFromUri()` 직접 호출로 Repository 진입 흐름 자동화. **SAF Picker 실 시스템 UI + ContentResolver URI 흐름** 은 1인 검증 1건으로 보강 (UDQ-2 Option B = `Uri.fromFile()` 직접 주입 우회).

**v1.0 → v1.1 통합 메모**: v1.0 의 S-LIB-IMPORT-SAF-1/2/3/4 (Picker 정상 / 취소 / 클라우드 / 비 .dnote) 4 건은 **1인 검증으로 1 건만 진행** (취소는 시스템 dialog 표준 동작 / 클라우드는 환경 구축 비현실 / 손상 파일은 자동화 가드).

**실패 시 회복**:
- Picker 미표시 → AndroidManifest intent-filter (vendor MIME) 회귀 확인
- 카드 미추가 → `LocalLibraryRepository.importFromUri` 의 ContentResolver 처리 회귀 확인

---

#### S-LIB-AV-1: 외부 파일 매니저 → .dnote 탭 → Docunote chooser → Library + Editor 백 스택 (통합 1건)

**전제**: Docunote 앱 종료 (또는 background). `valid.dnote` 가 외부 저장소 (`/sdcard/Download/`) 에 배치.

**디바이스**: 사용자 보유 디바이스 1대 (1인 검증 환경)

**절차**:
1. 시스템 파일 매니저 실행 → `Download/valid.dnote` 탭 (또는 길게 누름 → "다른 앱으로 열기")
2. chooser 에서 "Docunote" 선택
3. Editor 화면 진입 확인
4. 진입 후 백 스택 확인:
   - 1차 뒤로가기 → Library 화면 표시
   - 2차 뒤로가기 → 앱 종료

**기대 결과**:
- chooser 에 Docunote 표시 (vendor MIME `application/vnd.docunote.document+zip` 매칭 또는 pathPattern `*.dnote` 폴백)
- Editor 화면 진입 (cold start → onCreate ACTION_VIEW → importFromUri → editor 로 navigate)
- 백 스택 = `[library, editor/{id}]` (Library 자연 구성, D8)
- import 된 카드 sourceUri = 앱 내부 (새 UUID)

**합격 기준**: chooser 표시 + Editor 진입 + Library + Editor 백 스택 = ✅ PASS

**자동화 한계 사유**: `ActionViewEditorIntegrationTest` (Tier 3) 가 `ActivityScenario.launch<MainActivity>(intent)` 으로 ACTION_VIEW 흐름 자동화. **외부 파일 매니저 chooser UI + 사용자 선택 흐름** 은 1인 검증 1건으로 보강.

**v1.0 → v1.1 통합 메모**: v1.0 의 S-LIB-AV-1 (파일 매니저) / S-LIB-AV-2 (Gmail) / S-LIB-AV-3 (vendor MIME × pathPattern × 2 OEM) 3 건은 **1인 검증으로 1 건만 진행** (Gmail / 추가 OEM 은 환경 구축 비현실).

**Cross-link**: ACTION_VIEW v1.0 매트릭스 §3 (S-1, S-2) 와 동일 영역 — 본 시나리오는 **Library import 결과** 까지 확장 검증.

**실패 시 회복**:
- chooser 미표시 → AndroidManifest intent-filter (vendor MIME + pathPattern) 회귀 확인
- 백 스택 비정상 → AppNavHost 회귀 확인 (D8 결정)

---

#### S-LIB-LIFECYCLE-1: 문서 A 편집 → 홈 키 → 앱 재진입 → Editor A 상태 유지

**전제**: Library 에 2개 카드 (A, B) 존재 (또는 1개 + Editor 진입)

**디바이스**: 임의 (실 태블릿 권장)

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

**자동화 한계 사유**: `LibraryLifecycleTest.LIFECYCLE-1-A` 가 `ActivityScenario.recreate()` 으로 자동화. **실 디바이스 + 사용자 홈 키 흐름** 은 1인 검증 1건으로 보강.

**v1.0 → v1.1 통합 메모**: v1.0 의 S-LIB-LIFECYCLE-2 (process death) 는 **1인 검증 비현실 + 자동화 LIFECYCLE-1-D 가 동등 검증** 으로 v1.1 제거 (필요 시 v1.0 풀세트 참조).

---

### 3.B Tier B: Optional (필요 시 / 회귀 발견 시 / 출시 전 1회 권장)

#### S-LIB-AUTOSAVE-3 (Optional): 시스템 강제 종료 후 마지막 자동 저장 영속

**Optional 사유**: AutoSaveEffect onPause + onDispose flush 가 Tier A (S-LIB-AUTOSAVE-1/2) 로 검증되면 강제 종료 시나리오는 **자동 저장 완료 후 OS 영속** 의 표준 동작이며, .dnote ZIP 컨테이너 atomic write (tmp → 최종 위치) 가 충돌 시 데이터 무결성을 보장한다. 회귀 발견 시 또는 출시 전 1회 자기 검증 권장.

**전제**: 동일

**디바이스**: 임의

**절차**:
1. Library → `valid.dnote` 카드 탭 → Editor 진입
2. Editor 에서 텍스트 1줄 입력 후 **debounce 2 s 만료 + 자동 저장 완료 대기** (3 s 이상)
3. ADB 로 강제 종료:
   ```bash
   adb shell am force-stop com.starpiece.docunote
   ```
4. Docunote 앱 재시작 → Library → 동일 카드 탭 → Editor 진입
5. 입력 텍스트 보존 확인

**기대 결과**:
- 자동 저장 완료된 텍스트 (Step 2) 가 강제 종료 후에도 보존
- 카드의 fileSize / modifiedAt 이 강제 종료 시점 직전 자동 저장 상태 반영

**합격 기준**: 텍스트 보존 + 인덱스 정합 = ⚪ Optional PASS

---

#### S-LIB-PERF-1 (Optional): 100 카드 스크롤 체감 (60 Hz+ 부드러움)

**Optional 사유**: Tier 2 자동화 `LibraryScrollPerfTest` (SCROLL-PERF-1-B/C/D) 가 100~1000 카드 OOM/충돌 가드 확보. **실 디바이스 jank 체감** 은 1인 검증 환경에서 Optional 로 보강 (회귀 발견 시 또는 출시 전 1회).

**전제**: bulk-100.dnote × 100 fixture 배치 + 앱 재시작 후 자가 복구 인덱스 100 항목

**디바이스**: 실 태블릿 (60 Hz 이상 디스플레이 권장)

**절차**:
1. Library 화면 진입 (LazyVerticalGrid 100 카드 표시)
2. 천천히 / 빠르게 / 플링 (fling) 스크롤 — 각 5 회씩 시도
3. 시각적 jank (frame drop) / 지연 / 검은 카드 (썸네일 미로드) 관찰

**기대 결과**:
- 스크롤 부드러움 — 60 fps 이상 체감 (60 Hz 디스플레이) / 120 fps 체감 (120 Hz 디스플레이)
- jank 없음 (스크롤 중 멈춤 없음)
- 썸네일 LRU (32) + 디스크 cache (cacheDir) 작동 — 빠른 스크롤 시에도 검은 카드 드물게만 발생

**합격 기준**: jank 없음 + 썸네일 정상 표시 = ⚪ Optional PASS

**v1.0 → v1.1 통합 메모**: v1.0 의 S-LIB-PERF-2 / -3 (1000 카드) 는 **자동화 SCROLL-PERF-1-B/C/D 가 OOM/충돌 가드 충분** 으로 v1.1 제거 (1인 체감 검증은 100 카드면 충분).

---

## 4. v1.0 → v1.1 변경 매트릭스

| v1.0 시나리오 | v1.1 처리 | 사유 |
|---|---|---|
| S-LIB-AUTOSAVE-1 (onPause flush) | ✅ Tier A 유지 | 자동화 불가 + 1인 검증 가능 핵심 회귀 가드 |
| S-LIB-AUTOSAVE-2 (onDispose flush) | ✅ Tier A 유지 | 자동화 불가 + 1인 검증 가능 핵심 회귀 가드 |
| S-LIB-AUTOSAVE-3 (강제 종료 영속) | ⚪ Tier B Optional | atomic write 가 무결성 보장 — 출시 전 1회 권장 |
| S-LIB-IMPORT-SAF-1 (Picker 정상) | ✅ Tier A 유지 (1건 통합) | 자동화 불가 + 1인 검증 가능 |
| S-LIB-IMPORT-SAF-2 (Picker 취소) | ❌ 제거 | 시스템 dialog 표준 동작 — 검증 불요 |
| S-LIB-IMPORT-SAF-3 (외부 클라우드) | ❌ 제거 | Drive/Dropbox/OneDrive 환경 구축 1인 비현실 |
| S-LIB-IMPORT-SAF-4 (비 .dnote) | ❌ 제거 | 자동화 vendor MIME 검증으로 충분 |
| S-LIB-AV-1 (파일 매니저 chooser) | ✅ Tier A 유지 (1건 통합) | 자동화 불가 + 1인 검증 가능 |
| S-LIB-AV-2 (Gmail 첨부) | ❌ 제거 | Gmail 환경 구축 1인 비현실 |
| S-LIB-AV-3 (vendor MIME × 2 OEM) | ❌ 제거 | 2 OEM 디바이스 1인 비현실 — pathPattern 폴백은 release 사용자 보고 의존 |
| S-LIB-RENAME-1 (시스템 백 키 dismiss) | ❌ 제거 | Tier 2 자동화 cancel 버튼 흐름 등가 + Compose AlertDialog 표준 동작 |
| S-LIB-DELETE-1 (시스템 백 키 dismiss) | ❌ 제거 | 동일 |
| S-LIB-PERF-1 (100 카드 jank) | ⚪ Tier B Optional | Tier 2 OOM 가드 + 출시 전 1회 자기 검증 권장 |
| S-LIB-PERF-2 (1000 카드 첫 화면) | ❌ 제거 | Tier 2 SCROLL-PERF-1-B/C/D 가 OOM/충돌 가드 충분 |
| S-LIB-PERF-3 (1000 카드 메뉴) | ❌ 제거 | 동일 |
| S-LIB-LIFECYCLE-1 (홈 키 → 재진입) | ✅ Tier A 유지 | 자동화 불가 (실 사용자 홈 키 흐름) + 1인 검증 가능 |
| S-LIB-LIFECYCLE-2 (process death) | ❌ 제거 | 자동화 LIFECYCLE-1-D 등가 + 1인 ADB `am kill` 시뮬레이션 비현실 |

**요약**: v1.0 17 시나리오 → v1.1 5 필수 + 2 Optional = **7 시나리오** (~58.8% 축소)

---

## 5. cross-link / 자동화 매핑 (1인 개발 갱신)

| v1.1 시나리오 | 자동화 cross-link | 분담 명시 |
|---|---|---|
| S-LIB-AUTOSAVE-1 | (없음 — Stage 7 OQ-1 우회) | onPause flush 정량 검증 분담 |
| S-LIB-AUTOSAVE-2 | `LibraryLifecycleTest.LIFECYCLE-1-B` (rename 우회) | onDispose runBlocking flush + ANR 없음 + 텍스트 보존 분담 |
| S-LIB-IMPORT-SAF-1 | `LibraryImportIntegrationTest` (Tier 1) | SAF Picker UI + ContentResolver URI 분담 |
| S-LIB-AV-1 | `ActionViewEditorIntegrationTest` (Tier 3) | 외부 파일 매니저 chooser UI + 사용자 선택 흐름 분담 |
| S-LIB-LIFECYCLE-1 | `LibraryLifecycleTest.LIFECYCLE-1-A` (recreate) | 실 사용자 홈 키 흐름 분담 |
| S-LIB-AUTOSAVE-3 (Optional) | (없음) | atomic write 무결성 자기 검증 |
| S-LIB-PERF-1 (Optional) | `LibraryScrollPerfTest.SCROLL-PERF-1-B/C/D` (OOM 가드) | 100 카드 실 디바이스 jank 체감 |

---

## 6. 검증 절차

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
   ```
5. Logcat 백그라운드:
   ```bash
   adb logcat -c
   adb logcat -s MainActivity:D AppNavHost:D LocalLibraryRepository:D AutoSaveEffect:D > /tmp/dnote-libtest.log &
   ```

### 6.2 시나리오 실행

**Tier A (5건)** 순서대로 진행 후 결과 기록. **Tier B (2건)** 는 회귀 발견 시 또는 출시 전 1회 권장.

### 6.3 결과 기록

각 시나리오 결과를 ✅ / ❌ / ⚠ 로 기록 + 비고 추가. 실패 시:

1. 로그 첨부: `adb logcat -d > /tmp/dnote-libtest-result.log`
2. 스크린샷: `adb shell screencap -p /sdcard/test.png && adb pull /sdcard/test.png /tmp/`
3. 디바이스 상태 메모: 화면 회전, 백 스택 상태, Toast 메시지 정확한 텍스트, ANR 다이얼로그 유무

---

## 7. Release Gate (1인 개발 환경 갱신)

### 7.1 필수 통과 (Hard Block)

**Tier A 5건 모두 ✅ PASS** = Release 가능

- S-LIB-AUTOSAVE-1 ✅ (onPause flush)
- S-LIB-AUTOSAVE-2 ✅ (onDispose flush + ANR 0)
- S-LIB-IMPORT-SAF-1 ✅ (SAF Picker)
- S-LIB-AV-1 ✅ (외부 파일 매니저 chooser + 백 스택)
- S-LIB-LIFECYCLE-1 ✅ (홈 키 → 재진입)

### 7.2 권장 통과 (Soft Block)

**Tier B 2건 — 회귀 발견 시 또는 출시 전 1회 자기 검증** 권장.

- S-LIB-AUTOSAVE-3 (Optional)
- S-LIB-PERF-1 (Optional)

### 7.3 회귀 0건 정의

- 자동화 (Tier 1/2/3) 회귀 0건 → 본 매트릭스 시작 가능
- Manual Tier A 5건 100% PASS = Release 가능
- 회귀 발견 시 Bug 이슈 등록 + v1.2 매트릭스로 갱신 (v1.1 보존)

### 7.4 출시 후 모니터링 (1인 개발 환경)

- 사용자 보고 → Bug 이슈 등록
- v1.0 풀세트 (17 시나리오 / 5 OEM 매트릭스) 재활용 가능 — QA 팀 확보 또는 외부 베타 테스터 시점에 적용

---

## 8. 회복 방법 (전반)

### 8.1 자동 저장 onDispose flush 미작동 (S-LIB-AUTOSAVE-2 실패)

- AutoSaveEffect `DisposableEffect` block 회귀 확인
- Stage 7 Worklog §4.1 (`LibraryLifecycleTest.LIFECYCLE-1-B`) 의 rename 기반 영속 가드 확인
- runBlocking timeout / 메인 스레드 차단 분석

### 8.2 SAF Picker 표시 안 됨 (S-LIB-IMPORT-SAF-1 실패)

- AppBar Import 콜백 회귀 확인
- `LibraryScreen.importLauncher` 의 `OpenDocument` 정의 회귀 확인
- AndroidManifest intent-filter (vendor MIME) 회귀 확인

### 8.3 ACTION_VIEW chooser 표시 안 됨 (S-LIB-AV-1 실패)

- AndroidManifest intent-filter (vendor MIME + pathPattern) 회귀 확인
  - `<data android:mimeType="application/vnd.docunote.document+zip"/>`
  - `<data android:pathPattern=".*\\.dnote"/>`
- `MainActivity` `android:launchMode="singleTop"` 회귀 확인
- ACTION_VIEW v1.0 매트릭스 §7 (vendor MIME 미등록 OEM 회복 방법) 참조

### 8.4 100 카드 스크롤 jank (S-LIB-PERF-1 실패)

- LazyVerticalGrid `key = { it.id }` 회귀 확인
- 썸네일 LRU (32) + 디스크 cacheDir (WEBP_LOSSY q=85) 캐시 회귀 확인

---

## 9. 향후 갱신 정책

본 매트릭스는 v1.1 시점 (DOCUNOTE-141 Verification 2차 후 — 사용자 결정 반영) 의 1인 개발 축소판이다. 다음 시점에 v1.x / v2.0 으로 갱신:

- **v1.2**: 출시 후 사용자 보고서 (3 개월 내) 반영
- **v2.0**: QA 팀 확보 또는 외부 베타 테스터 시점 — v1.0 풀세트 (17 시나리오 / 5 OEM 매트릭스) 재활용 가능
- **새 OEM 추가**: v2.0 시 매트릭스 확장

기존 버전 파일 편집 금지 (CLAUDE.md / structure.md 정책). 갱신 시 기존 파일을 복사 후 새 버전 파일 생성.

---

## 10. 참조

### 10.1 Wiki

- [Manual Test Matrix Library v1.0 (17 시나리오 풀세트 — 동결 사료)](/Docs/Archives/QA/manual-test-matrix-library-v1.0)
- [DOCUNOTE-141 Investigation 통합 2차](/Worklogs/Archive/202604/30/164233-DOCUNOTE-141-design-architect-Library통합UI테스트Investigation통합2차) — D1~D8 / OQ-1~OQ-7 결정 근거
- [DOCUNOTE-141 Planning](/Worklogs/Archive/202604/30/165935-DOCUNOTE-141-design-architect-Library통합UI테스트Planning) — §3.4 Manual Test Matrix v1.0 명세
- [DOCUNOTE-141 Stage 1 (Baseline)](/Worklogs/Archive/202604/30/172158-DOCUNOTE-141-android-developer-Stage1-Baseline측정)
- [DOCUNOTE-141 Stage 7 (LIB-INT-LIFECYCLE-1 — OQ-1 우회 분담)](/Worklogs/Archive/202604/30/183147-DOCUNOTE-141-android-developer-Stage7-LIBINT_LIFECYCLE_Tier3)
- [DOCUNOTE-141 Stage 8 (LIB-E2E-NEWDOC-1 — R7 본격 검증)](/Worklogs/Archive/202604/30/185354-DOCUNOTE-141-android-developer-Stage8-LIBE2E_NEWDOC_Tier3)
- [DOCUNOTE-141 Stage 9 (AV-EDITOR-1 — R7 회피 옵션 C)](/Worklogs/Archive/202604/30/191025-DOCUNOTE-141-android-developer-Stage9-AVEDITOR_Tier3)
- [DOCUNOTE-141 Stage 10 (Manual Test Matrix v1.0 작성)](/Worklogs/Archive/202604/30/191723-DOCUNOTE-141-design-architect-Stage10-ManualTestMatrix)
- [DOCUNOTE-141 Verification 통합 1차](/Worklogs/Archive/202604/30/193245-DOCUNOTE-141-design-architect-Verification통합1차)
- [Manual Test Matrix ACTION_VIEW v1.0](/Docs/QA/manual-test-matrix-action-view-v1.0) — 본 매트릭스의 형식 차용
- [Library Module HLD v1.0](/Docs/Archives/HLD/Modules/Library/library-module-hld-v1.0) — Library 모듈 책임 / 인터페이스 (동결 사료 — 현행 규범 아님)
- [.dnote format spec v1.1](/Docs/Archives/Specs/dnote/dnote-format-spec-v1.1) — vendor MIME 정의 (동결 사료 — 현행 규범 아님)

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

**문서 종료 (v1.1 — 1인 개발 환경 축소판)**
