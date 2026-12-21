# Docunote 사용자 설정 Spec

## 메타데이터

| 항목 | 내용 |
|---|---|
| Date | 2026-09-27 |
| Status | Draft |
| Scope | 사용자 설정 — 문서와 무관하게 앱 재시작을 넘어 유지되는 앱 전역 설정의 영속: 최근 사용 색 목록 규칙, 앱 기본 페이지 배열 축(페이지 넘김 방향)의 저장과 읽기 규칙, 회전 스냅 켬 · 끔의 저장과 읽기 규칙, 사용자 설정 파일의 형식 · 호환 · 손상 처리 · 쓰기 직렬화, 관찰 공유 · 기록 수명 · 입출력 예외 흡수를 맡는 설정별 앱 수명 보유자 |
| Bounded Context | 사용자 설정 (`domain/preferences` · `data/preferences` · `application/preferences`) — 표시 · 기록 시점 · 공급 경로는 소비자 쪽 문서가 정본이다(§1.2) |
| Related | [Editor Spec](../editor/docunote-editor-spec.md), [Foundation Spec](../foundation/docunote-foundation-spec.md), [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md), [Storage Spec](../storage/docunote-storage-spec.md), [Library Spec](../library/docunote-library-spec.md), [Renderer Spec](../renderer/docunote-renderer-spec.md) |

---

## 0. 표기 규약

- 본 문서의 의사코드·타입 표기는 추상 표기이며, 실제 Kotlin 시그니처·문법을 전제하지 않는다. 실 시그니처의 정본은 각 절 코드 대응 앵커가 가리키는 코드다.
- 모든 절 제목(`##` · `###` · `####`)에는 등급을 표기한다. 무표기 절은 금지된다 — 예외는 문서 머리의 메타데이터 표와 본 "§0 표기 규약" 절 자신뿐이다.
  - **[계약]** — 코드와의 일치가 실측 검증된 규범. 코드 대응 앵커 필수. 문서-코드 게이트의 강제 검사 대상이며, 구현·재구현의 근거로 인용할 수 있다.
  - **[목표 설계]** — 설계 의도. 코드와 일치하지 않을 수 있으며, 구현 근거로 인용해서는 안 된다.
  - **[위임]** — 정본을 타 문서로 넘기거나 참조 목록만 담는 절. 자체 규범을 갖지 않는다.
- 절 번호는 개정 간 안정 유지한다. 재배열·번호 재사용 금지, 신설 절은 말미 추가. (코드 KDoc 의 무버전 인용 "preferences Spec §N" 이 성립하기 위한 전제)
- 규칙 ID 는 접두 `PREF-INV` 를 쓰며 본 문서의 이력 전체에서 전역 유일하다 — 폐기된 ID 도 재사용하지 않고, 의미가 바뀌면 새 ID 를 부여한다.
- 타 모듈의 책임을 서술하지 않는다. 책임 분배의 정본은 [Overview](../../Overview.md) §4.2 모듈 표이며, 본 문서는 자기 모듈의 의존 관계를 §2.2 Outbound 로만 표현한다.
- 코드 대응 앵커는 심볼 기반(`{경로.kt:심볼}`)으로 적고 라인 번호는 적지 않는다. 경로는 코드 저장소 루트 기준이다.
- Koin 정의 종류(single 등)와 "앱 수명" 의 뜻은 [Foundation Spec](../foundation/docunote-foundation-spec.md) §0 을 따른다.

---

## 1. Purpose 와 경계 [계약]

코드 대응(대표 앵커 — 목록 정책 · 앱 수명 보유자): `app/src/main/java/com/starpiece/docunote/domain/preferences/RecentColorPolicy.kt:RecentColorPolicy` · `app/src/main/java/com/starpiece/docunote/application/preferences/RecentColorController.kt:RecentColorController` · `app/src/main/java/com/starpiece/docunote/application/preferences/DefaultPageFlowAxisController.kt:DefaultPageFlowAxisController`

### 1.1 목적 [계약]

문서와 무관하게 앱 재시작을 넘어 유지되는 앱 전역 설정을 영속한다. 설정은 셋이다 — 색상 팔레트의 최근 사용 색 목록, 문서별 값이 없는 문서를 열 때 쓰는 앱 기본 페이지 배열 축(편집 화면이 페이지를 잇는 방향 — 상하 또는 좌우. 화면 문구로는 "페이지 넘김" 방향), 그리고 도형 · 이미지 회전이 0 · 90 · 180 · 270° 근처에서 그 각도에 붙는지 정하는 회전 스냅 켬 · 끔(화면 문구 "회전 90° 맞춤")이다. 세 설정은 같은 사용자 설정 파일의 서로 다른 필드다.

모듈은 세 계층으로 나뉘고, 설정마다 같은 세 계층의 짝을 둔다. domain 은 소비자가 필요한 연산만 담은 설정별 저장소 포트와, 최근 사용 색 목록의 갱신 · 정규화 규칙을 담은 순수 정책, 앱 기본 페이지 배열 축 · 회전 스냅 설정의 초기값을 정의하는 정책 상수를 둔다. data 는 사용자 설정 파일 하나를 typed DataStore 로 읽고 쓰는 구현 — 레코드 · 직렬화기 · DataStore 생성 · 설정별 포트 구현 — 을 둔다. 세 포트 구현은 같은 DataStore 인스턴스를 쓴다. application 은 관찰값을 공유하고 기록을 앱 수명 스코프에서 실행하며 입출력 예외를 흡수하는 설정별 앱 수명 보유자를 둔다. 모듈 밖의 소비자는 보유자가 내놓는 값과 기록 진입만 쓴다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/preferences/RecentColorPolicy.kt:RecentColorPolicy` · `app/src/main/java/com/starpiece/docunote/domain/preferences/DefaultPageFlowAxisPolicy.kt:INITIAL` · `app/src/main/java/com/starpiece/docunote/domain/preferences/RecentColorRepository.kt:RecentColorRepository` · `app/src/main/java/com/starpiece/docunote/domain/preferences/DefaultPageFlowAxisRepository.kt:DefaultPageFlowAxisRepository` · `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesDataStore.kt:createUserPreferencesDataStore` · `app/src/main/java/com/starpiece/docunote/application/preferences/RecentColorController.kt:RecentColorController` · `app/src/main/java/com/starpiece/docunote/application/preferences/DefaultPageFlowAxisController.kt:DefaultPageFlowAxisController` · `app/src/main/java/com/starpiece/docunote/domain/preferences/RotationSnapPolicy.kt:INITIAL` · `app/src/main/java/com/starpiece/docunote/domain/preferences/RotationSnapRepository.kt:RotationSnapRepository` · `app/src/main/java/com/starpiece/docunote/application/preferences/RotationSnapController.kt:RotationSnapController`

### 1.2 경계와 범위 밖 [계약]

**본 문서가 소유하는 것**: 모듈의 핵심 규칙(§3), 최근 사용 색 목록 규칙(§4), 사용자 설정 파일의 위치 · 형식 · 호환 · 쓰기 직렬화 · 손상 처리(§5), 앱 수명 보유자의 관찰 공유 · 기록 · 생성 시점과 수명(§6), 앱 기본 페이지 배열 축의 저장 · 읽기 규칙과 그 보유자(§3 PREF-INV7 · §5.1 · §6.4), 회전 스냅 설정의 저장 · 읽기 규칙과 그 보유자(§3 PREF-INV8 · §5.1 · §6.5).

**다음은 소유 문서로 위임한다.**

| 대상 | 정본 |
|---|---|
| 팔레트 팝업 안 최근 사용 색 행의 표시(표면별 알파 합성 · 표면 팔레트에 이미 있는 색의 제외 · 빈 행 · 탭 커밋)와 행의 기하 | [Editor Spec](../editor/docunote-editor-spec.md) §29.1 · §29.2 |
| 무엇을 언제 기록하는가 — 기록 대상과 기록 시점(커스텀 색 편집 팝업의 닫힘 · 최근 행 탭 · 스포이드 고르기) | [Editor Spec](../editor/docunote-editor-spec.md) §29.3 |
| 팔레트가 열린 동안의 IME 세션 · 선택 | [Editor Spec](../editor/docunote-editor-spec.md) §29.5 · §18.9 |
| 목록 값과 기록 콜백이 편집 진입 호스트에서 팔레트까지 오가는 공급 경로 | [Editor Spec](../editor/docunote-editor-spec.md) §29.6 · [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §9.5 |
| 앱 수명 스코프의 성질 · 이름 붙은 한정자 · 정의 종류별 수명 배치 | [Foundation Spec](../foundation/docunote-foundation-spec.md) §3 FND-INV5 · §2.3 · §4.1 |
| 파일 쓰기의 내구 보장 등급 | [Overview](../../Overview.md) §5.5 |
| 페이지 배열 축의 의미 — 축 값 타입 · 두 축의 배치 기하 · 방향을 바꾸는 순간의 화면 | [Renderer Spec](../renderer/docunote-renderer-spec.md) |
| 문서별 페이지 배열 축(이 문서만의 방향)의 영속과 그 보유자 | [Library Spec](../library/docunote-library-spec.md) §16 |
| 편집 진입 경로의 유효 축 해상(문서별 값이 있으면 그것, 없으면 앱 기본값) · 앱 바 더보기 메뉴의 방향 항목과 "지금 방향을 기본값으로" 항목 | [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §9.1 · §9.5 · §18.1 |
| 회전 스냅 설정이 회전에 미치는 효과(목표 · 허용각 · Shift 와의 관계) · 값이 편집 진입 호스트에서 입력 계층까지 내려가는 경로 · 앱 바 더보기 메뉴의 "회전 90° 맞춤" 항목 | [Editor Spec](../editor/docunote-editor-spec.md) §34 · [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §9.5 · §18.1 |

코드 대응: `app/src/main/java/com/starpiece/docunote/di/DataModule.kt:dataModule` · `app/src/main/java/com/starpiece/docunote/di/ViewModelModule.kt:viewModelModule`

### 1.3 종단 시나리오 [계약]

**관찰 시작** — 보유자는 처음 조회될 때 만들어지고, 만들어지는 즉시 목록을 읽기 시작한다(§6.1 · §6.3).

```mermaid
sequenceDiagram
    participant H as 편집 진입 호스트
    participant K as Koin 컨테이너
    participant C as 앱 수명 보유자
    participant R as 포트 구현
    participant D as DataStore
    H->>K: 보유자 조회 (처음)
    K->>K: 포트 구현 · DataStore 생성 (single — 실행 스코프는 앱 수명 스코프)
    K-->>H: 보유자 생성 — 관찰값 초기값은 빈 목록
    C->>R: 관찰 구독 (앱 수명 스코프에서 즉시)
    R->>D: 레코드 흐름 구독
    D->>D: 파일 읽기 — 파일이 없으면 기본 레코드
    D-->>R: 레코드
    R-->>C: 정책으로 정규화한 목록 (같은 값의 연속은 거른다)
    C-->>H: 상태 흐름 갱신
```

**기록 1건** — 기록 진입은 곧바로 돌아오고, 기록은 앱 수명 스코프에서 DataStore 트랜잭션으로 쓰인 뒤 관찰 흐름으로 다시 나온다(§5.2 · §6.2).

```mermaid
sequenceDiagram
    participant U as 호출자 (팔레트 경로의 기록 콜백)
    participant C as 앱 수명 보유자
    participant R as 포트 구현
    participant D as DataStore
    participant P as 목록 정책
    U->>C: 기록(RGB)
    C->>C: 앱 수명 스코프에 작업을 띄우고 반환
    C->>R: 기록(RGB)
    R->>D: 갱신 트랜잭션
    D->>P: 기록(현재 목록, RGB)
    P-->>D: 새 목록
    D->>D: 레코드를 파일에 쓴다
    D-->>R: 새 레코드 (관찰 흐름)
    R-->>C: 정규화한 목록
```

**손상 파일** — 읽은 파일이 디코드되지 않으면 기본 레코드로 교체되고, 목록 관찰값은 빈 목록, 기본 축은 상하, 회전 스냅은 켬이 된다. 다음 기록부터 다시 쌓인다(§5.3).

위 두 흐름은 최근 사용 색 보유자의 것이다. 기본 페이지 배열 축 보유자도 관찰 시작 · 기록은 같은 모양이며(기록은 레코드의 축 필드만 바꾸는 갱신 트랜잭션), 여기에 편집 진입 경로가 쓰는 첫 값 대기 조회가 하나 더 있다(§6.4). 회전 스냅 보유자는 관찰 시작 · 기록만 같은 모양으로 있다(기록은 레코드의 회전 스냅 필드만 바꾸는 갱신 트랜잭션, §6.5).

**기본 축 조회** — 편집 진입 경로가 문서별 값이 없는 문서를 열 축을 정할 때 부른다. 조회는 포트 흐름의 첫 값을 기다려 돌려주고, 읽기가 실패하면 상하를 돌려준다 — 진입은 막히지 않는다.

```mermaid
sequenceDiagram
    participant H as 편집 진입 호스트 (로드 경로)
    participant C as 기본 축 보유자
    participant R as 포트 구현
    participant D as DataStore
    H->>C: 첫 값 대기 조회
    C->>R: 축 흐름의 첫 값
    R->>D: 레코드 흐름 구독
    D->>D: 파일 읽기 — 파일이 없으면 기본 레코드
    D-->>R: 레코드
    R-->>C: 축 (모르는 값 · 없는 필드는 상하)
    C-->>H: 축 (입출력 실패면 오류 로그를 남기고 상하)
```

코드 대응: `app/src/main/java/com/starpiece/docunote/application/preferences/RecentColorController.kt:recentColors` · `app/src/main/java/com/starpiece/docunote/data/preferences/DataStoreRecentColorRepository.kt:record` · `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesSerializer.kt:readFrom` · `app/src/test/java/com/starpiece/docunote/data/preferences/DataStoreRecentColorRepositoryTest.kt:corruptedFileFallsBackToEmptyListThenAcceptsNewRecord` · `app/src/main/java/com/starpiece/docunote/application/preferences/DefaultPageFlowAxisController.kt:current` · `app/src/main/java/com/starpiece/docunote/data/preferences/DataStoreDefaultPageFlowAxisRepository.kt:defaultAxis`

---

## 2. 공개 인터페이스 [계약]

코드 대응(대표 앵커 — 저장소 포트 · DataStore 생성): `app/src/main/java/com/starpiece/docunote/domain/preferences/RecentColorRepository.kt:RecentColorRepository` · `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesDataStore.kt:createUserPreferencesDataStore`

### 2.1 Inbound — 제공하는 API [계약]

| API | 계약 요약 | 코드 대응 |
|---|---|---|
| 목록 정책 `RecentColorPolicy` — `CAPACITY` · `record(current, rgb)` · `normalize(stored)` | 목록 규칙(§4)의 유일한 정의처인 순수 함수 묶음. Android · 코루틴에 의존하지 않는다 | `app/src/main/java/com/starpiece/docunote/domain/preferences/RecentColorPolicy.kt:RecentColorPolicy` · `:CAPACITY` · `:record` · `:normalize` |
| 저장소 포트 `RecentColorRepository` — `recentColors` · `record(rgb)` | 관찰값은 최신 우선 RGB 목록(최대 `CAPACITY` 개)이고, 기록은 정책 규칙에 따라 저장한다. 관찰과 기록 모두 입출력 실패로 예외를 던질 수 있으며 그 흡수는 호출자 몫이다 — 포트는 재시도 · 복구를 하지 않는다 | `app/src/main/java/com/starpiece/docunote/domain/preferences/RecentColorRepository.kt:RecentColorRepository` · `:recentColors` · `:record` |
| 앱 수명 보유자 `RecentColorController` — `recentColors` · `record(rgb)` | 목록 값은 상태 흐름(초기값 빈 목록)이고, 기록 진입은 결과를 기다리지 않는다. 어느 쪽도 호출자에게 예외를 내보내지 않는다(§6) | `app/src/main/java/com/starpiece/docunote/application/preferences/RecentColorController.kt:RecentColorController` · `:recentColors` · `:record` |
| DataStore 생성 `createUserPreferencesDataStore(filesDir, json, scope)` | 사용자 설정 파일(§5.1)을 읽고 쓰는 typed DataStore 를 만든다 — 직렬화기 · 손상 교체 핸들러 · 실행 스코프를 붙인다. Koin 없이 호출할 수 있어 테스트가 임시 디렉터리를 넘겨 쓴다 | `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesDataStore.kt:createUserPreferencesDataStore` |
| 포트 구현 `DataStoreRecentColorRepository` | typed DataStore 위의 저장소 포트 구현 — 관찰은 레코드의 목록을 정책으로 정규화하고 같은 값의 연속을 거르며, 기록은 DataStore 갱신 트랜잭션 안에서 정책을 호출한다(§5.2) | `app/src/main/java/com/starpiece/docunote/data/preferences/DataStoreRecentColorRepository.kt:DataStoreRecentColorRepository` |
| 직렬화기 `UserPreferencesSerializer` · 레코드 `UserPreferencesRecord` | 레코드와 UTF-8 JSON 사이를 변환한다. 기본값은 기본 레코드(빈 목록 · 기본 축 상하 · 회전 스냅 켬)이고, 디코드 실패만 손상으로 던진다(§5.3) | `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesSerializer.kt:UserPreferencesSerializer` · `:defaultValue` · `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesRecord.kt:UserPreferencesRecord` |
| 기본 축 저장소 포트 `DefaultPageFlowAxisRepository` — `defaultAxis` · `set(axis)` | 관찰값은 앱 기본 페이지 배열 축이고, 값이 없거나 모르는 값이면 상하다(§3 PREF-INV7). 기록은 그 축으로 바꾼다. 관찰과 기록 모두 입출력 실패로 예외를 던질 수 있으며 그 흡수는 호출자 몫이다 | `app/src/main/java/com/starpiece/docunote/domain/preferences/DefaultPageFlowAxisRepository.kt:DefaultPageFlowAxisRepository` · `:defaultAxis` · `:set` |
| 기본 축 앱 수명 보유자 `DefaultPageFlowAxisController` — `defaultAxis` · `current()` · `set(axis)` | 관찰값은 상태 흐름(초기값 상하)이고, 첫 값 대기 조회는 저장된 값을 기다려 돌려주며, 기록 진입은 결과를 기다리지 않는다. 셋 다 호출자에게 예외를 내보내지 않는다 — 조회 · 관찰이 실패하면 상하다(§6.4) | `app/src/main/java/com/starpiece/docunote/application/preferences/DefaultPageFlowAxisController.kt:DefaultPageFlowAxisController` · `:defaultAxis` · `:current` · `:set` |
| 회전 스냅 저장소 포트 `RotationSnapRepository` — `enabled` · `set(enabled)` | 관찰값은 회전 스냅이 켜져 있는가이고, 값이 없으면 켬이다(§3 PREF-INV8). 기록은 그 값으로 바꾼다. 관찰과 기록 모두 입출력 실패로 예외를 던질 수 있으며 그 흡수는 호출자 몫이다 | `app/src/main/java/com/starpiece/docunote/domain/preferences/RotationSnapRepository.kt:RotationSnapRepository` · `:enabled` · `:set` |
| 회전 스냅 앱 수명 보유자 `RotationSnapController` — `enabled` · `set(enabled)` | 관찰값은 상태 흐름(초기값 켬)이고, 기록 진입은 결과를 기다리지 않는다. 둘 다 호출자에게 예외를 내보내지 않는다 — 관찰이 실패하면 켬이다(§6.5) | `app/src/main/java/com/starpiece/docunote/application/preferences/RotationSnapController.kt:RotationSnapController` · `:enabled` · `:set` |
| 회전 스냅 포트 구현 `DataStoreRotationSnapRepository` | typed DataStore 위의 회전 스냅 포트 구현 — 관찰은 레코드의 불리언 필드를 그대로 내고 같은 값의 연속을 거르며, 기록은 DataStore 갱신 트랜잭션 안에서 그 필드만 바꾼다(§5.2) | `app/src/main/java/com/starpiece/docunote/data/preferences/DataStoreRotationSnapRepository.kt:DataStoreRotationSnapRepository` |
| 기본 축 포트 구현 `DataStoreDefaultPageFlowAxisRepository` | typed DataStore 위의 기본 축 포트 구현 — 관찰은 레코드의 축 문자열을 축 값으로 사상하고(모르는 값은 상하) 같은 값의 연속을 거르며, 기록은 DataStore 갱신 트랜잭션 안에서 축 필드만 바꾼다(§5.2) | `app/src/main/java/com/starpiece/docunote/data/preferences/DataStoreDefaultPageFlowAxisRepository.kt:DataStoreDefaultPageFlowAxisRepository` |

소비자 — 최근 사용 색 보유자: 편집 진입 호스트(목록 수집 · 기록 콜백 하향 — [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §9.5). 기본 축 보유자: 편집 진입 호스트(로드 경로의 첫 값 대기 조회 — [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §9.1, 편집 콘텐츠의 관찰 수집과 메뉴의 기본값 기록 — §9.5 · §18.1). 회전 스냅 보유자: 편집 콘텐츠(관찰 수집 — 입력 계층까지 하향과 메뉴 체크 표시, 메뉴의 켬 · 끔 기록 — [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §9.5 · §18.1). DataStore 생성 · 포트 구현 · 보유자 생성: DI 모듈(§6.3 · §6.4 · §6.5).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:resolveEntryPageFlowAxis` · `app/src/main/java/com/starpiece/docunote/di/DataModule.kt:dataModule` · `app/src/main/java/com/starpiece/docunote/di/ViewModelModule.kt:viewModelModule`

### 2.2 Outbound — 의존하는 타 모듈 API [계약]

| 의존 API | 소유 모듈 (Spec) | 코드 대응 |
|---|---|---|
| 로깅 포트 `Logger.error` — 보유자가 흡수한 예외를 남긴다 | [Foundation Spec](../foundation/docunote-foundation-spec.md) §2.1 · §5.1 | `app/src/main/java/com/starpiece/docunote/domain/common/logging/Logger.kt:Logger` · `:error` |
| 앱 수명 스코프(한정자 `applicationScope`) — 보유자의 관찰 공유 · 기록과 DataStore 의 실행 스코프. DI 가 인자로 넘긴다 | [Foundation Spec](../foundation/docunote-foundation-spec.md) §2.3 · §3 FND-INV5 | `app/src/main/java/com/starpiece/docunote/di/DataModule.kt:dataModule` · `app/src/main/java/com/starpiece/docunote/di/ViewModelModule.kt:viewModelModule` |
| 공유 Json(한정자 `saveFailureJson`) — 직렬화기가 재사용한다. DI 가 인자로 넘긴다 | [Foundation Spec](../foundation/docunote-foundation-spec.md) §2.3 | `app/src/main/java/com/starpiece/docunote/di/DataModule.kt:dataModule` |
| 페이지 배열 축 값 타입 `PageFlowAxis`(상하 · 좌우) — 기본 축 포트 · 포트 구현 · 보유자가 주고받는 값 | Layout(`domain/layout`) — 의미는 [Renderer Spec](../renderer/docunote-renderer-spec.md) | `app/src/main/java/com/starpiece/docunote/domain/layout/PageFlowAxis.kt:PageFlowAxis` |
| 축 저장 문자열 사상 `PageFlowAxisWire` — `encode` · `decode`(모르는 문자열은 값 없음). 앱 기본값과 문서별 사이드카([Library Spec](../library/docunote-library-spec.md) §16)가 함께 쓰는 단일 정의처다 | 저장 · 직렬화(`data/serializer`) — [Overview](../../Overview.md) §4.2 | `app/src/main/java/com/starpiece/docunote/data/serializer/PageFlowAxisWire.kt:PageFlowAxisWire` · `:encode` · `:decode` |

앱 코드 가운데 이 모듈이 모듈 밖에서 import 하는 것은 로깅 포트 · 페이지 배열 축 값 타입 · 축 저장 문자열 사상 셋이다. 외부 라이브러리로는 AndroidX DataStore 의 core 아티팩트(typed DataStore · 직렬화기 인터페이스 · 손상 교체 핸들러)와 kotlinx 직렬화 JSON 을 쓴다.

---

## 3. 핵심 규칙 [계약]

| ID | 규칙 | 코드 대응 |
|---|---|---|
| PREF-INV1 | **사용자 설정은 문서 상태가 아니다.** `.dnote` 에 실리지 않고 문서 저장 영역(`filesDir/library/`) 밖에 있으며, 편집 명령(`EditorCommand`) dispatch 를 거치지 않아 실행 취소 · 자동 저장 dirty 판정과 무관하다. 앱 기본 페이지 배열 축이나 회전 스냅 설정을 바꿔도 문서는 바뀌지 않는다. 세 보유자는 편집 ViewModel(`EditorViewModel`) · 편집 명령을 참조하지 않는다 | `app/src/main/java/com/starpiece/docunote/application/preferences/RecentColorController.kt:RecentColorController` · `app/src/main/java/com/starpiece/docunote/application/preferences/DefaultPageFlowAxisController.kt:DefaultPageFlowAxisController` · `app/src/main/java/com/starpiece/docunote/application/preferences/RotationSnapController.kt:RotationSnapController` · `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesDataStore.kt:USER_PREFERENCES_RELATIVE_PATH` · `app/src/test/java/com/starpiece/docunote/data/preferences/DataStoreRecentColorRepositoryTest.kt:recordingCreatesUserPreferencesFileWithoutTouchingLibraryDirectory` |
| PREF-INV2 | **목록 규칙의 정의처는 정책 객체 하나다.** 정규화 · 중복 제거 · 최신 우선 · 상한은 정책만 정의한다. 저장소 구현은 DataStore 갱신 트랜잭션 안에서 정책의 기록을 호출하고, 관찰값도 정책의 정규화로 만든다 — 규칙을 다시 정의하지 않는다 | `app/src/main/java/com/starpiece/docunote/domain/preferences/RecentColorPolicy.kt:RecentColorPolicy` · `app/src/main/java/com/starpiece/docunote/data/preferences/DataStoreRecentColorRepository.kt:DataStoreRecentColorRepository` |
| PREF-INV3 | **사용자 설정 파일 경로의 정의처는 상대 경로 상수 하나이고, 같은 파일에 동시에 활성인 DataStore 인스턴스는 하나다.** 앱에서는 DI single 하나가 그 인스턴스이며(세 설정의 포트 구현이 이 인스턴스를 함께 쓴다), 실행 스코프가 앱 수명 스코프라 그 수명([Foundation Spec](../foundation/docunote-foundation-spec.md) §3 FND-INV5)을 따라 프로세스 동안 그대로다. 같은 파일로 새 인스턴스를 만들 때의 조건은 §5.2 | `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesDataStore.kt:USER_PREFERENCES_RELATIVE_PATH` · `:createUserPreferencesDataStore` · `app/src/main/java/com/starpiece/docunote/di/DataModule.kt:dataModule` |
| PREF-INV4 | **디코드 실패만 손상이다.** 빈 파일 · JSON 이 아닌 내용 · 스키마 불일치는 손상으로 보고 기본 레코드(빈 설정)로 교체한다. 그 밖의 입출력 실패는 손상이 아니라 파일 시스템 실패이므로 감싸지 않고 전파한다(§5.3) | `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesSerializer.kt:readFrom` · `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesDataStore.kt:createUserPreferencesDataStore` |
| PREF-INV5 | **입출력 예외 흡수의 단일 소유자는 설정마다 그 앱 수명 보유자다.** 포트와 그 구현은 예외를 흡수하지 않고, 보유자가 관찰 · 기록 · 조회의 예외를 전부 흡수해 오류 로그만 남긴다 — 취소는 흡수하지 않는다. 보유자 밖의 소비자는 예외를 보지 않는다. 흡수는 앱 수명 스코프에 작업을 띄우는 보유자 안에서 끝난다 — 그 스코프에 새는 예외의 귀결은 [Foundation Spec](../foundation/docunote-foundation-spec.md) §3 FND-INV5 가 규정한다(§6.1 · §6.2 · §6.4 · §6.5) | `app/src/main/java/com/starpiece/docunote/application/preferences/RecentColorController.kt:recentColors` · `:record` · `app/src/main/java/com/starpiece/docunote/domain/preferences/RecentColorRepository.kt:RecentColorRepository` · `app/src/main/java/com/starpiece/docunote/application/preferences/DefaultPageFlowAxisController.kt:defaultAxis` · `:current` · `:set` · `app/src/main/java/com/starpiece/docunote/domain/preferences/DefaultPageFlowAxisRepository.kt:DefaultPageFlowAxisRepository` · `app/src/main/java/com/starpiece/docunote/application/preferences/RotationSnapController.kt:enabled` · `:set` · `app/src/main/java/com/starpiece/docunote/domain/preferences/RotationSnapRepository.kt:RotationSnapRepository` |
| PREF-INV6 | **관찰 · 기록 · DataStore 실행은 앱 수명 스코프에서 돈다.** 보유자의 관찰 공유와 기록, DataStore 의 읽기 · 쓰기가 모두 DI 가 넘긴 앱 수명 스코프를 쓰므로 호출자(편집 화면 컴포지션)의 수명보다 오래 산다 — 편집 화면을 여러 번 드나들어도 관찰이 끊기지 않고, 편집 화면이 사라진 뒤에도 진행 중인 기록은 끝까지 간다(§6.3). 예외는 기본 축 보유자의 첫 값 대기 조회 하나다 — 결과를 쓰는 쪽이 호출자(편집 진입 로드 경로)이므로 호출자의 코루틴에서 포트 흐름의 첫 값을 기다리고, 호출자가 취소되면 조회도 취소된다(§6.4) | `app/src/main/java/com/starpiece/docunote/application/preferences/RecentColorController.kt:recentColors` · `:record` · `app/src/main/java/com/starpiece/docunote/application/preferences/DefaultPageFlowAxisController.kt:current` · `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesDataStore.kt:createUserPreferencesDataStore` · `app/src/main/java/com/starpiece/docunote/di/ViewModelModule.kt:viewModelModule` |
| PREF-INV7 | **앱 기본 페이지 배열 축은 레코드의 문자열 필드로 저장하고, 없는 필드 · 모르는 문자열은 상하로 읽는다.** 문자열 값(`"vertical"` · `"horizontal"`)과 축 값 사이의 사상은 저장 문자열 사상 하나가 정의한다. 열거형 직렬화를 쓰지 않는 것은 모르는 값이 디코드 실패가 되면 손상 교체(§5.3)가 파일 전체를 기본 레코드로 바꿔 같은 파일의 최근 사용 색까지 잃기 때문이다 — 문자열로 두어 더 새로운 앱이 축 값을 더해 쓴 파일도 손상이 아니라 "값 없음"(상하)으로 읽힌다. 기록은 축 필드만 바꾸고 최근 사용 색 목록은 그대로 둔다 | `app/src/main/java/com/starpiece/docunote/domain/preferences/DefaultPageFlowAxisPolicy.kt:INITIAL` · `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesRecord.kt:defaultPageFlowAxis` · `app/src/main/java/com/starpiece/docunote/data/serializer/PageFlowAxisWire.kt:decode` · `app/src/main/java/com/starpiece/docunote/data/preferences/DataStoreDefaultPageFlowAxisRepository.kt:defaultAxis` · `:set` · `app/src/test/java/com/starpiece/docunote/data/preferences/DataStoreDefaultPageFlowAxisRepositoryTest.kt:unknownAxisValue_readsVerticalAndKeepsRecentColors` · `:missingField_readsVerticalAndKeepsRecentColors` · `:setAxis_keepsRecentColors` |
| PREF-INV8 | **회전 스냅 설정은 레코드의 불리언 필드로 저장하고, 없는 필드는 켬으로 읽는다.** 초기값 · 대체값(켬)의 정의처는 domain 의 회전 스냅 정책 상수 하나다 — 레코드 필드 기본값 · 보유자의 관찰 초기값과 관찰 실패 대체가 그 상수를 참조한다. 기록은 그 필드만 바꾸고 다른 설정 필드는 그대로 둔다 | `app/src/main/java/com/starpiece/docunote/domain/preferences/RotationSnapPolicy.kt:INITIAL` · `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesRecord.kt:rotationSnapEnabled` · `app/src/main/java/com/starpiece/docunote/data/preferences/DataStoreRotationSnapRepository.kt:enabled` · `:set` · `app/src/test/java/com/starpiece/docunote/data/preferences/DataStoreRotationSnapRepositoryTest.kt:missingField_readsEnabledAndKeepsOtherFields` · `:setDisabled_keepsOtherFields` |

---

## 4. 목록 규칙 [계약]

- **원소** — 목록의 원소는 RGB 24 비트 정수다. 알파가 든 값이 들어와도 하위 24 비트만 남긴다(정규화).
- **기록** — 기록값을 정규화해 맨 앞에 두고, 기존 목록에서 같은 RGB 를 뺀 뒤 앞에서 6 개까지 남긴다. 기존 목록은 먼저 읽기 규칙(아래)을 거친다. 이미 있는 색을 다시 기록하면 중복 없이 맨 앞으로 옮겨지고, 6 개가 찬 목록에 새 색을 기록하면 가장 오래된 것이 빠진다.
- **읽기** — 저장된 목록을 관찰값으로 낼 때 각 원소를 정규화하고, 첫 등장을 우선해 중복을 지운 뒤, 앞에서 6 개까지 남긴다. 파일이 규칙 밖의 값(알파 포함 · 중복 · 7 개 이상)을 담아도 관찰값은 규칙을 만족한다.
- **상한** — 6 이다. 관찰값이 6 개를 넘지 않으므로 이 상한이 곧 표시 상한이다.
- **범위** — 앱 전역 목록 하나다. 문서 · 표면 · 편집 화면 진입과 무관하며, 표면의 알파는 저장하지 않는다 — 표면별 합성은 표시 쪽이 한다([Editor Spec](../editor/docunote-editor-spec.md) §29.1).

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/preferences/RecentColorPolicy.kt:record` · `:normalize` · `:CAPACITY` · `app/src/test/java/com/starpiece/docunote/domain/preferences/RecentColorPolicyTest.kt:RecentColorPolicyTest`

---

## 5. 영속 [계약]

사용자 설정은 파일 하나에 레코드 하나로 담기며, 그 파일을 읽고 쓰는 DataStore 인스턴스도 하나다(§3 PREF-INV3).

코드 대응: `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesDataStore.kt:createUserPreferencesDataStore`

### 5.1 파일 · 형식 · 호환 [계약]

- **위치** — `filesDir/datastore/user_preferences.json`. 경로의 정의처는 `filesDir` 기준 상대 경로 상수 하나다. 문서 저장 영역(`filesDir/library/`) 밖이다.
- **구성** — 설정 항목은 레코드의 필드다. 현재 필드는 최근 사용 색 목록 · 앱 기본 페이지 배열 축 · 회전 스냅 켬 · 끔 셋이다.
- **형식** — UTF-8 JSON 객체 하나이며 들여쓰기가 없다. 최근 사용 색 목록은 `recentColors` 키의 정수 RGB 배열(최신 우선)이다. 앱 기본 페이지 배열 축은 `defaultPageFlowAxis` 키의 문자열이며 상하는 `"vertical"`, 좌우는 `"horizontal"` 이다(§3 PREF-INV7). 회전 스냅은 `rotationSnapEnabled` 키의 불리언이다(§3 PREF-INV8). 기본값도 인코딩하므로 빈 목록은 빈 배열로, 기본 축은 `"vertical"` 로, 회전 스냅은 `true` 로 기록된다.
- **호환** — 모르는 키는 무시하고 읽는다(더 새로운 앱이 필드를 더해 쓴 파일). 파일에 없는 필드는 레코드의 기본값으로 채운다(더 오래된 앱이 쓴 파일 — 축 필드가 없으면 상하, 회전 스냅 필드가 없으면 켬). 축 필드의 모르는 문자열은 손상이 아니라 상하로 읽는다(더 새로운 앱이 축 값을 더해 쓴 파일). 파일이 아직 없으면 기본 레코드(빈 목록 · 상하 · 켬)를 읽는다.
- **문서와의 관계** — `.dnote` 에 실리지 않으므로 문서와 함께 다른 기기로 옮겨지지 않는다(§3 PREF-INV1).
- **백업** — 앱의 백업 · 기기 전송 규칙이 제외하는 것은 복구 스냅샷 디렉터리뿐이다. 사용자 설정 파일은 클라우드 백업과 기기 전송에 포함된다.
- **쓰기 보장** — 파일 쓰기는 문서 쪽 원자 쓰기 함수를 거치지 않고 DataStore 자체 쓰기 경로를 쓴다. 그 내구 보장 등급은 [Overview](../../Overview.md) §5.5 가 규정한다.

코드 대응: `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesDataStore.kt:USER_PREFERENCES_RELATIVE_PATH` · `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesRecord.kt:UserPreferencesRecord` · `:recentColors` · `:defaultPageFlowAxis` · `:rotationSnapEnabled` · `app/src/main/java/com/starpiece/docunote/data/serializer/PageFlowAxisWire.kt:VERTICAL` · `:HORIZONTAL` · `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesSerializer.kt:writeTo` · `:defaultValue` · `app/src/main/java/com/starpiece/docunote/di/DataModule.kt:dataModule` · `app/src/main/res/xml/data_extraction_rules.xml` · `app/src/test/java/com/starpiece/docunote/data/preferences/UserPreferencesSerializerTest.kt:writesCompactJsonAndReadsTheSameRecordBack` · `:readsRecordAndIgnoresUnknownFields` · `app/src/test/java/com/starpiece/docunote/data/preferences/DataStoreDefaultPageFlowAxisRepositoryTest.kt:noFile_readsVertical` · `:setHorizontal_persistsAcrossRestart` · `app/src/test/java/com/starpiece/docunote/data/preferences/UserPreferencesSerializerTest.kt:missingRotationSnapField_readsEnabled` · `app/src/test/java/com/starpiece/docunote/data/preferences/DataStoreRotationSnapRepositoryTest.kt:noFile_readsEnabled` · `:setDisabled_persistsAcrossRestart`

### 5.2 쓰기와 동시 기록 [계약]

- **트랜잭션** — 기록은 DataStore 갱신 트랜잭션(읽기-수정-쓰기)이다. 최근 사용 색 기록은 트랜잭션 안에서 현재 레코드를 받아 정책으로 새 목록을 만들고, 그 목록으로 바꾼 레코드를 쓴다. 기본 축 기록은 현재 레코드에서 축 필드만, 회전 스냅 기록은 회전 스냅 필드만 바꾼 레코드를 쓴다. 세 설정의 기록이 같은 인스턴스의 트랜잭션이고 한 인스턴스의 트랜잭션은 직렬화되므로, 기록이 겹쳐도 — 같은 설정끼리든 서로 다른 설정끼리든 — 모두 남고 한쪽이 다른 쪽 필드를 되돌리지 않는다. 쓴 레코드는 관찰 흐름으로 다시 나온다(§6.1 · §6.4 · §6.5).
- **인스턴스 교체** — 인스턴스는 생성 때 받은 실행 스코프가 취소되어야 파일 연결을 놓는다. 같은 파일로 새 인스턴스를 만들면 앞 인스턴스의 스코프가 취소된 뒤에만 읽고 쓸 수 있고, 그 전의 읽기 · 쓰기는 DataStore 가 상태 예외로 거부한다. 앱에서는 이 교체가 일어나지 않는다(§3 PREF-INV3). DI 컨테이너를 한 프로세스 안에서 다시 시작하는 테스트는 앞 컨테이너의 앱 수명 스코프를 먼저 취소한다.

코드 대응: `app/src/main/java/com/starpiece/docunote/data/preferences/DataStoreRecentColorRepository.kt:record` · `app/src/main/java/com/starpiece/docunote/data/preferences/DataStoreDefaultPageFlowAxisRepository.kt:set` · `app/src/main/java/com/starpiece/docunote/data/preferences/DataStoreRotationSnapRepository.kt:set` · `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesDataStore.kt:createUserPreferencesDataStore` · `app/src/test/java/com/starpiece/docunote/data/preferences/DataStoreRecentColorRepositoryTest.kt:concurrentRecordsBothLandWithoutLoss` · `:libraryThrowsWhenSecondInstanceOpensSameFileWithoutCancellingFirst` · `app/src/test/java/com/starpiece/docunote/di/RecentColorDataModuleWiringTest.kt:secondGenerationReadsDataStoreAfterFirstGenerationScopeCancellation`

### 5.3 손상과 입출력 실패 [계약]

- **손상** — 읽은 바이트가 비었거나, JSON 으로 해석되지 않거나, 레코드 스키마와 맞지 않으면(예: 목록 자리에 배열이 아닌 값) 직렬화기가 손상 예외로 감싸 던진다. DataStore 는 그것을 손상 교체 핸들러로 넘기고, 핸들러는 파일을 기본 레코드(빈 설정)로 교체한다. 목록 관찰값은 빈 목록, 기본 축은 상하, 회전 스냅은 켬이 되고 다음 기록부터 다시 쌓인다. 손상은 호출자에게 예외로 가지 않는다. 축 필드의 모르는 문자열은 디코드가 성공하므로 손상이 아니다(§3 PREF-INV7).
- **입출력 실패** — 디스크 읽기 · 쓰기 실패처럼 디코드 밖의 예외는 손상으로 감싸지 않고 그대로 전파한다 — 관찰 흐름은 그 예외로 끝나고, 기록은 그 예외를 던진다. 흡수는 보유자가 한다(§6).

코드 대응: `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesSerializer.kt:readFrom` · `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesDataStore.kt:createUserPreferencesDataStore` · `app/src/test/java/com/starpiece/docunote/data/preferences/UserPreferencesSerializerTest.kt:throwsCorruptionExceptionOnUnparseableBytes` · `app/src/test/java/com/starpiece/docunote/data/preferences/DataStoreRecentColorRepositoryTest.kt:corruptedFileFallsBackToEmptyListThenAcceptsNewRecord`

---

## 6. 앱 수명 보유자 [계약]

앱 수명 보유자는 설정마다 하나다 — 최근 사용 색 보유자(§6.1~§6.3), 기본 페이지 배열 축 보유자(§6.4), 회전 스냅 보유자(§6.5). 셋 다 자기 설정의 저장소 포트 · 앱 수명 스코프 · 로깅 포트를 생성자로 받는다. 최근 사용 색 보유자는 목록 값(상태 흐름)과 기록 진입 두 가지만 내놓는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/application/preferences/RecentColorController.kt:RecentColorController` · `app/src/main/java/com/starpiece/docunote/application/preferences/DefaultPageFlowAxisController.kt:DefaultPageFlowAxisController` · `app/src/main/java/com/starpiece/docunote/application/preferences/RotationSnapController.kt:RotationSnapController`

### 6.1 관찰 공유 [계약]

- **구독** — 보유자는 만들어지는 즉시 포트의 관찰 흐름을 앱 수명 스코프에서 구독해 상태 흐름으로 공유한다. 수집하는 쪽이 없어도 구독은 이어진다. 초기값은 빈 목록이라 첫 값이 도착하기 전에는 빈 목록이 보인다.
- **중복 억제** — 같은 목록이 연속되면 한 번만 흐른다. 포트 구현이 같은 값의 연속을 거르고, 상태 흐름도 같은 값을 다시 내지 않는다.
- **실패** — 관찰 흐름이 예외로 끝나면 오류 로그를 남기고 빈 목록을 낸다. 그 프로세스 동안 다시 구독하지 않으므로 목록 값은 빈 목록에 머문다 — 기록은 계속 파일에 반영되지만 목록 값에는 나타나지 않는다. 손상은 교체되어 여기까지 오지 않으므로(§5.3) 이 경로를 타는 것은 입출력 실패다.

코드 대응: `app/src/main/java/com/starpiece/docunote/application/preferences/RecentColorController.kt:recentColors` · `app/src/main/java/com/starpiece/docunote/data/preferences/DataStoreRecentColorRepository.kt:recentColors` · `app/src/test/java/com/starpiece/docunote/application/preferences/RecentColorControllerTest.kt:recentColorsReflectsFlowEmissionBeforeAndAfter` · `:observationFailureFallsBackToEmptyListWithoutEscapingAndScopeStaysActive`

### 6.2 기록 [계약]

- 기록 진입은 앱 수명 스코프에 작업 하나를 띄우고 곧바로 돌아온다. 호출자는 결과를 기다리지 않고, 기록 진입은 호출자에게 예외를 던지지 않는다.
- 띄운 작업은 포트의 기록을 호출한다. 취소는 다시 던지고, 그 밖의 예외는 흡수해 오류 로그를 남긴다 — 실패한 기록 1 건만 잃고 뒤따르는 기록은 영향을 받지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/application/preferences/RecentColorController.kt:record` · `app/src/test/java/com/starpiece/docunote/application/preferences/RecentColorControllerTest.kt:recordDelegatesRgbToRepository` · `:recordFailureIsAbsorbedAndLoggedThenSubsequentRecordReaches`

### 6.3 생성 시점과 수명 [계약]

- 보유자는 `viewModelModule` 에 single 로 등록된다 — 문서 단위 편집 스코프에 속하지 않는다. 처음 조회될 때, 곧 편집 진입 호스트가 편집 콘텐츠를 합성할 때 만들어져 곧바로 목록을 읽기 시작하고, 프로세스가 끝날 때까지 산다. 편집 화면을 떠나도 관찰은 이어지고, 다음 편집 진입은 같은 보유자를 얻는다.
- 포트 구현과 DataStore 는 `dataModule` 의 single 이며, 보유자가 처음 만들어질 때 그 생성자 의존으로 함께 만들어진다.
- 보유자는 편집 ViewModel · 편집 명령을 참조하지 않는다(§3 PREF-INV1).

코드 대응: `app/src/main/java/com/starpiece/docunote/di/ViewModelModule.kt:viewModelModule` · `app/src/main/java/com/starpiece/docunote/di/DataModule.kt:dataModule` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent` · `app/src/main/java/com/starpiece/docunote/application/preferences/RecentColorController.kt:RecentColorController`

### 6.4 기본 페이지 배열 축 보유자 [계약]

기본 축 보유자는 기본 축 저장소 포트 · 앱 수명 스코프 · 로깅 포트를 생성자로 받아, 관찰값(상태 흐름) · 첫 값 대기 조회 · 기록 진입 세 가지를 내놓는다. 축 값의 읽기 규칙(문자열 저장 · 없는 필드와 모르는 값은 상하)은 포트 구현이 지키고(§3 PREF-INV7), 보유자는 예외 흡수와 실행 위치를 맡는다.

앱 기본 축의 초기값 · 대체값(상하)의 정의처는 domain 의 기본 축 정책 상수 하나다. 레코드 필드의 기본값(그 상수의 저장 문자열) · 포트 구현의 모르는 값 대체 · 보유자의 관찰 초기값과 관찰 · 조회 실패 대체 · 편집 캔버스 축 파라미터의 기본값이 모두 그 상수를 참조하며, 값을 다시 적지 않는다.

- **관찰** — 만들어지는 즉시 포트의 관찰 흐름을 앱 수명 스코프에서 구독해 상태 흐름으로 공유한다. 초기값은 상하이고 같은 값은 다시 흐르지 않는다. 관찰 흐름이 예외로 끝나면 오류 로그를 남기고 상하를 낸 뒤 그 프로세스 동안 다시 구독하지 않는다. 이 값은 편집 화면 더보기 메뉴의 "지금 방향을 기본값으로" 항목의 활성 판정(지금 방향 ≠ 기본값)이 읽는다.
- **첫 값 대기 조회** `current()` — 포트 흐름의 첫 값을 기다려 돌려준다. 편집 진입 경로가 문서별 값이 없는 문서를 열 축을 정할 때 부른다 — 관찰값의 초기값(상하)이 아니라 저장된 값을 읽기 위해서다. 취소 외 예외로 실패하면 오류 로그를 남기고 상하를 돌려준다 — 기본값 하나를 못 읽어 문서 진입이 막히지 않는다. 취소는 다시 던진다.
- **기록** `set(axis)` — 앱 수명 스코프에 작업 하나를 띄우고 곧바로 돌아온다. 띄운 작업은 포트의 기록을 호출하고, 취소는 다시 던지며 그 밖의 예외는 흡수해 오류 로그를 남긴다 — 그 기록 1 건만 잃는다.
- **생성 시점과 수명** — `viewModelModule` 의 single 이며 문서 단위 편집 스코프에 속하지 않는다. 처음 조회될 때, 곧 편집 진입 호스트가 처음 합성되어 로드 경로에 쓸 보유자를 조회할 때 만들어지고 프로세스가 끝날 때까지 산다. 포트 구현은 `dataModule` 의 single 이며 최근 사용 색 포트 구현과 같은 DataStore 인스턴스 위에 있다.
- 보유자는 편집 ViewModel · 편집 명령을 참조하지 않는다(§3 PREF-INV1). 앱 기본값을 바꿔도 이미 열린 문서의 방향과 문서별 값은 바뀌지 않는다 — 유효 축의 해상은 편집 진입 때 한 번이다([UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §9.1).

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/preferences/DefaultPageFlowAxisPolicy.kt:INITIAL` · `app/src/main/java/com/starpiece/docunote/application/preferences/DefaultPageFlowAxisController.kt:defaultAxis` · `:current` · `:set` · `app/src/main/java/com/starpiece/docunote/data/preferences/DataStoreDefaultPageFlowAxisRepository.kt:DataStoreDefaultPageFlowAxisRepository` · `app/src/main/java/com/starpiece/docunote/di/ViewModelModule.kt:viewModelModule` · `app/src/main/java/com/starpiece/docunote/di/DataModule.kt:dataModule` · `app/src/test/java/com/starpiece/docunote/application/preferences/DefaultPageFlowAxisControllerTest.kt:current_returnsStoredFirstValue` · `:current_readFailureFallsBackToVerticalWithLog` · `:defaultAxis_startsVerticalThenFollowsRepository` · `:set_writesAndAbsorbsFailure`

### 6.5 회전 스냅 보유자 [계약]

회전 스냅 보유자는 회전 스냅 저장소 포트 · 앱 수명 스코프 · 로깅 포트를 생성자로 받아, 관찰값(상태 흐름)과 기록 진입 두 가지를 내놓는다. 첫 값 대기 조회는 없다 — 소비자(편집 콘텐츠)가 상태 흐름만 본다. 값의 읽기 규칙(불리언 저장 · 없는 필드는 켬)은 포트 구현이 지키고(§3 PREF-INV8), 보유자는 예외 흡수와 실행 위치를 맡는다.

- **관찰** — 만들어지는 즉시 포트의 관찰 흐름을 앱 수명 스코프에서 구독해 상태 흐름으로 공유한다. 초기값은 켬이고 같은 값은 다시 흐르지 않는다. 관찰 흐름이 예외로 끝나면 오류 로그를 남기고 켬을 낸 뒤 그 프로세스 동안 다시 구독하지 않는다. 이 값은 편집 화면의 회전 입력과 더보기 메뉴 "회전 90° 맞춤" 항목의 체크 표시가 읽는다.
- **기록** `set(enabled)` — 앱 수명 스코프에 작업 하나를 띄우고 곧바로 돌아온다. 띄운 작업은 포트의 기록을 호출하고, 취소는 다시 던지며 그 밖의 예외는 흡수해 오류 로그를 남긴다 — 그 기록 1 건만 잃는다.
- **생성 시점과 수명** — `viewModelModule` 의 single 이며 문서 단위 편집 스코프에 속하지 않는다. 처음 조회될 때, 곧 편집 진입 호스트가 편집 콘텐츠를 합성할 때 만들어지고 프로세스가 끝날 때까지 산다. 포트 구현은 `dataModule` 의 single 이며 다른 두 설정의 포트 구현과 같은 DataStore 인스턴스 위에 있다.
- 보유자는 편집 ViewModel · 편집 명령을 참조하지 않는다(§3 PREF-INV1). 설정을 바꾸면 이미 열린 문서에도 다음 회전 프레임부터 적용된다 — 문서별 값이 없다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/preferences/RotationSnapPolicy.kt:INITIAL` · `app/src/main/java/com/starpiece/docunote/application/preferences/RotationSnapController.kt:enabled` · `:set` · `app/src/main/java/com/starpiece/docunote/data/preferences/DataStoreRotationSnapRepository.kt:DataStoreRotationSnapRepository` · `app/src/main/java/com/starpiece/docunote/di/ViewModelModule.kt:viewModelModule` · `app/src/main/java/com/starpiece/docunote/di/DataModule.kt:dataModule` · `app/src/test/java/com/starpiece/docunote/application/preferences/RotationSnapControllerTest.kt:enabled_startsTrueThenFollowsRepository` · `:enabled_observeFailureFallsBackToTrueWithLog` · `:set_writesAndAbsorbsFailure` · `app/src/test/java/com/starpiece/docunote/di/RotationSnapModuleWiringTest.kt:realGraphResolvesRepositoryAndControllerOverTheSameStore`

---

## 7. 모듈 용어 [계약]

| 용어 | 정의 | 코드 대응 |
|---|---|---|
| 사용자 설정 파일 | `filesDir/datastore/user_preferences.json` — 앱 전역 사용자 설정을 담는 UTF-8 JSON 파일 하나. 문서 저장 영역 밖에 있다 | `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesDataStore.kt:USER_PREFERENCES_RELATIVE_PATH` |
| 사용자 설정 레코드 | 사용자 설정 파일 하나에 대응하는 typed 레코드 — 설정 항목이 그 필드다 | `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesRecord.kt:UserPreferencesRecord` |
| 최근 사용 색 목록 | 사용자 설정 레코드에 담긴 정수 RGB 배열과 그 관찰값 — 목록 규칙(§4)이 정규화 · 중복 제거 · 최신 우선 · 상한 6 을 보증한다. 무엇이 언제 기록되고 표면마다 어떻게 보이는지는 [Editor Spec](../editor/docunote-editor-spec.md) 모듈 용어 표의 "최근 사용 색" 이 정의한다 | `app/src/main/java/com/starpiece/docunote/domain/preferences/RecentColorPolicy.kt:RecentColorPolicy` |
| 앱 수명 보유자 | 설정 값을 상태 흐름으로 공유하고 기록을 앱 수명 스코프에서 실행하며 관찰 · 기록 · 조회 예외를 흡수하는 객체 — 설정마다 앱 프로세스당 하나다(최근 사용 색 보유자 · 기본 축 보유자 · 회전 스냅 보유자, §6) | `app/src/main/java/com/starpiece/docunote/application/preferences/RecentColorController.kt:RecentColorController` · `app/src/main/java/com/starpiece/docunote/application/preferences/DefaultPageFlowAxisController.kt:DefaultPageFlowAxisController` · `app/src/main/java/com/starpiece/docunote/application/preferences/RotationSnapController.kt:RotationSnapController` |
| 앱 기본 페이지 배열 축 | 문서별 값이 없는 문서를 편집 화면이 여는 페이지 배열 축(상하 또는 좌우 — 화면 문구 "페이지 넘김")의 앱 전역 값. 초기값 · 없는 필드 · 모르는 값은 상하다(§3 PREF-INV7). 축의 의미는 [Renderer Spec](../renderer/docunote-renderer-spec.md), 문서별 값은 [Library Spec](../library/docunote-library-spec.md) §16 이 정의한다 | `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesRecord.kt:defaultPageFlowAxis` |
| 회전 스냅 설정 | 도형 · 이미지 회전이 0 · 90 · 180 · 270° 근처에서 그 각도에 붙는지 정하는 앱 전역 켬 · 끔(화면 문구 "회전 90° 맞춤"). 초기값 · 없는 필드는 켬이다(§3 PREF-INV8). 회전에 미치는 효과는 [Editor Spec](../editor/docunote-editor-spec.md) §34 가 정의한다 | `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesRecord.kt:rotationSnapEnabled` |
| 축 저장 문자열 | 페이지 배열 축의 저장 표현 — 상하 `"vertical"` · 좌우 `"horizontal"`. 모르는 문자열은 값 없음으로 읽는다. 앱 기본값과 문서별 사이드카가 같은 사상을 쓴다 | `app/src/main/java/com/starpiece/docunote/data/serializer/PageFlowAxisWire.kt:PageFlowAxisWire` |
| 첫 값 대기 조회 | 기본 축 보유자가 관찰 상태 흐름의 초기값이 아니라 저장된 값을 돌려주기 위해 포트 흐름의 첫 값을 기다려 읽는 조회 — 실패하면 상하(§6.4) | `app/src/main/java/com/starpiece/docunote/application/preferences/DefaultPageFlowAxisController.kt:current` |
| 손상 교체 | 디코드되지 않는 사용자 설정 파일을 기본 레코드(빈 설정)로 바꾸는 처리(§5.3) | `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesDataStore.kt:createUserPreferencesDataStore` |

---

## 8. 관련 ADR [위임]

| ADR | 제목 | 본 문서와의 관계 |
|---|---|---|
| [ADR-0146](../../Decisions/ADR-0146-사용자설정영속계층의typedDataStore채택과문서저장경계밖앱전역설정파일.md) | 사용자 설정 영속 계층 — typed DataStore 채택과 문서 저장 경계 밖 앱 전역 설정 파일 | 영속 수단 · 파일 위치 · 백업 포함 · 손상 교체 · 앱 수명 스코프 결속 · 예외 흡수의 단일 소유자와 세 계층 배치의 결정 근거(§3 · §5 · §6) |
| [ADR-0147](../../Decisions/ADR-0147-색상팔레트최근사용색의절닫힘기록과앱전역RGB목록.md) | 색상 팔레트 최근 사용 색 — 커스텀 피커 절이 닫힐 때 최종 색 1건 기록 · 앱 전역 RGB 목록 6개 | 앱 전역 RGB 목록 · 최신 우선 6 개 · 기록이 편집 명령이 아니라는 경계의 결정 근거(§3 PREF-INV1 · §4). 그 결정의 기록 시점과 기록 사건의 정의는 [ADR-0152](../../Decisions/ADR-0152-커스텀색편집팝업과팝업닫힘시기록.md) 가, 기록 대상에 스포이드로 고른 색을 더하는 부분은 [ADR-0173](../../Decisions/ADR-0173-색상팔레트스포이드의효과없는문서색과팔레트창안카드.md) 이 부분 대체하며, 그 계약은 [Editor Spec](../editor/docunote-editor-spec.md) §29.3 이 소유한다 |
| [ADR-0012](../../Decisions/ADR-0012-명령dispatchSSoT.md) | 명령 dispatch SSoT (keystone ②) | 명령 dispatch 는 문서 상태만 다룬다 — 문서 상태가 아닌 사용자 설정 쓰기가 그 밖에 있는 근거(§3 PREF-INV1) |
| [ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md) | 페이지 배열 축(상하 · 좌우)의 선택 · 영속 · 전환 | 앱 기본값 + 문서별 값의 저장 범위, 앱 기본값이 사용자 설정 레코드의 필드이고 모르는 값은 상하로 읽는다는 결정, 초기값 상하, "지금 방향을 기본값으로" 가 편집 명령이 아니라는 경계의 근거(§3 PREF-INV1 · PREF-INV7 · §5.1 · §6.4) |
| [ADR-0274](../../Decisions/ADR-0274-도형이미지회전은화면상각도를90도배수에자석형으로붙이고Shift와설정으로끈다.md) | 도형 · 이미지 회전은 화면상 각도를 90° 배수에 자석형으로 붙이고 Shift 와 설정으로 끈다 | 회전 스냅의 설정 끔이 해제 수단의 하나라는 결정의 근거 — 그 설정의 저장 · 보유가 이 모듈의 세 번째 설정이다(§3 PREF-INV8 · §5.1 · §6.5) |

---

## 9. 관련 코드 위치 [계약]

| 목적 | 경로 |
|---|---|
| 목록 정책 · 기본 축 초기값 정책 · 회전 스냅 초기값 정책 | `app/src/main/java/com/starpiece/docunote/domain/preferences/RecentColorPolicy.kt` · `app/src/main/java/com/starpiece/docunote/domain/preferences/DefaultPageFlowAxisPolicy.kt` · `app/src/main/java/com/starpiece/docunote/domain/preferences/RotationSnapPolicy.kt` |
| 저장소 포트 (최근 사용 색 · 기본 축 · 회전 스냅) | `app/src/main/java/com/starpiece/docunote/domain/preferences/RecentColorRepository.kt` · `app/src/main/java/com/starpiece/docunote/domain/preferences/DefaultPageFlowAxisRepository.kt` · `app/src/main/java/com/starpiece/docunote/domain/preferences/RotationSnapRepository.kt` |
| 사용자 설정 레코드 | `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesRecord.kt` |
| 축 저장 문자열 사상 | `app/src/main/java/com/starpiece/docunote/data/serializer/PageFlowAxisWire.kt` |
| 직렬화기 | `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesSerializer.kt` |
| DataStore 생성 · 파일 경로 상수 | `app/src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesDataStore.kt` |
| 포트 구현 (최근 사용 색 · 기본 축 · 회전 스냅) | `app/src/main/java/com/starpiece/docunote/data/preferences/DataStoreRecentColorRepository.kt` · `app/src/main/java/com/starpiece/docunote/data/preferences/DataStoreDefaultPageFlowAxisRepository.kt` · `app/src/main/java/com/starpiece/docunote/data/preferences/DataStoreRotationSnapRepository.kt` |
| 앱 수명 보유자 (최근 사용 색 · 기본 축 · 회전 스냅) | `app/src/main/java/com/starpiece/docunote/application/preferences/RecentColorController.kt` · `app/src/main/java/com/starpiece/docunote/application/preferences/DefaultPageFlowAxisController.kt` · `app/src/main/java/com/starpiece/docunote/application/preferences/RotationSnapController.kt` |
| DI — DataStore · 포트 구현 결선 | `app/src/main/java/com/starpiece/docunote/di/DataModule.kt` |
| DI — 보유자 결선 | `app/src/main/java/com/starpiece/docunote/di/ViewModelModule.kt` |
| 백업 · 기기 전송 규칙 | `app/src/main/res/xml/data_extraction_rules.xml` |
| 단위 테스트 — 정책 · 직렬화기 · 포트 구현 · 보유자 | `app/src/test/java/com/starpiece/docunote/domain/preferences/RecentColorPolicyTest.kt` · `app/src/test/java/com/starpiece/docunote/data/preferences/UserPreferencesSerializerTest.kt` · `app/src/test/java/com/starpiece/docunote/data/preferences/DataStoreRecentColorRepositoryTest.kt` · `app/src/test/java/com/starpiece/docunote/application/preferences/RecentColorControllerTest.kt` · `app/src/test/java/com/starpiece/docunote/data/preferences/DataStoreDefaultPageFlowAxisRepositoryTest.kt` · `app/src/test/java/com/starpiece/docunote/application/preferences/DefaultPageFlowAxisControllerTest.kt` · `app/src/test/java/com/starpiece/docunote/data/preferences/DataStoreRotationSnapRepositoryTest.kt` · `app/src/test/java/com/starpiece/docunote/application/preferences/RotationSnapControllerTest.kt` |
| 실제 DI 결선 가드 | `app/src/test/java/com/starpiece/docunote/di/RecentColorDataModuleWiringTest.kt` · `app/src/test/java/com/starpiece/docunote/di/RotationSnapModuleWiringTest.kt` |
