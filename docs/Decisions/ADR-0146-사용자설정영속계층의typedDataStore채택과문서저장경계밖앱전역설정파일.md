# ADR-0146: 사용자 설정 영속 계층 — typed DataStore 채택과 문서 저장 경계 밖 앱 전역 설정 파일

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-09-25 |
| 이슈 | DOCUNOTE-241 |
| 관련 모듈 | 사용자 설정 (신설 — domain · data · application 의 `preferences` 패키지), 저장·직렬화 (원자적 쓰기 경로 추가), DI·로깅 기반 (앱 수명 스코프 결속) |
| 대체 | — |

## Context

앱의 영속은 전부 문서 중심이었다. `.dnote` 본문과 그 부속(라이브러리 인덱스 · 저장 실패 마커 · 복구 스냅샷 사이드카)은 모두 `filesDir/library` 아래에서 문서 항목 단위로 살고, 원자적 쓰기는 `writeAtomic`(임시 파일에 쓰고 파일 내용을 fsync 한 뒤 원자 이동) 하나가 담당했다. 펜 설정·도구별 색 기억 같은 도구 상태는 화면 상태 복원(`rememberSaveable`)이라 편집 화면을 다시 열거나 앱을 다시 실행하면 기본값으로 돌아간다. 곧 "문서와 무관하게, 앱 재시작을 넘어" 사는 사용자 상태를 담을 포트·구현·저장 위치·배선이 없었다.

팔레트 최근 사용 색([ADR-0147](/Docs/Decisions/ADR-0147-색상팔레트최근사용색의절닫힘기록과앱전역RGB목록))이 그 첫 소비자다. 최근 색 연산은 읽기 → 중복 제거·맨 앞 이동·상한 → 쓰기의 전형적 읽기-수정-쓰기이며, 두 호출원(인라인 피커 절 닫힘 · 최근 행 재선택)이 거의 동시에 올 수 있다. 이 결정은 이 계층의 영속 수단, 파일 위치, 레이어 배치를 정한다 — 이후 사용자 설정이 같은 계층에 얹힌다.

## Decision Drivers

- 읽기-수정-쓰기의 직렬화 · 변경 관찰 · 손상 파일 처리를 손으로 짜지 않고 계약으로 받을 수 있는가 (KISS)
- 새 의존성 비용 — 전이 의존의 코루틴 · Kotlin 표준 라이브러리 버전이 본 앱과 충돌하지 않아야 한다
- 쓰기 내구성이 기존 `writeAtomic` 보장 등급(파일 내용 fsync 후 원자 이동, 디렉터리 엔트리 비보장)보다 약하지 않아야 한다
- DataStore 는 한 프로세스에서 한 파일에 활성 인스턴스가 둘이면 읽기·쓰기에서 `IllegalStateException` 을 던진다(활성 경로 집합이 JVM 정적이며, 인스턴스는 생성 시 받은 스코프가 끝날 때만 풀린다) — 테스트는 같은 테스트 안에서 DI 컨테이너를 재시작한다
- 앱 수명 스코프(`applicationScope` — `SupervisorJob + Dispatchers.IO`)에는 예외 처리기가 없다 — 거기서 새는 예외는 앱을 죽인다
- 첫 사용자 설정 계층이자 첫 신규 영속 라이브러리라는 기준점 이동 — 후속 설정이 같은 형식으로 얹혀야 한다

## Considered Options

**영속 수단**

- A: Jetpack DataStore (typed + kotlinx JSON serializer) — 트랜잭션(`updateData`) · Flow 관찰 · 손상 교체 핸들러를 라이브러리 계약으로 받는다. 원자 쓰기 경로가 둘이 된다
- B: 기존 `writeAtomic` + JSON 파일 (저장 실패 마커 선례) — 의존성 0, 내구성 SSoT 공유. 트랜잭션(Mutex) · 관찰(StateFlow 캐시) · 손상 폴백을 직접 구현한다
- C: SharedPreferences — 의존성 0, 코드 최소. 원자적 읽기-수정-쓰기가 없고 첫 접근 동기 로드, 플랫폼이 DataStore 이전을 권하는 대상

**하위 선택**: 아티팩트(`datastore` 전체 — okio 전이 + `Context` 위임 / `datastore-core` 단독) · 형식(Preferences DataStore — 순서 있는 목록 타입 없음, 내장 protobuf 전이 / typed + JSON) · DataStore 스코프(라이브러리 기본 스코프 / 앱 수명 스코프)

## Decision Outcome

채택: **A** — typed DataStore, 아티팩트 `datastore-core` 단독, kotlinx JSON serializer.

1. **아티팩트** — `androidx.datastore:datastore-core`. typed DataStore 의 생성 팩토리와 `Serializer` 가 이 안에 있고 okio 를 끌어오지 않는다. 전이 의존의 코루틴 버전이 본 앱과 같다. DI 가 생성하므로 `Context` 위임 프로퍼티(`datastore` 아티팩트)는 필요 없다.
2. **형식** — 사용자 설정 파일 하나 = typed 레코드 하나 = DataStore 인스턴스 하나. 직렬화는 kotlinx JSON(알 수 없는 키 무시 — 후속 설정은 레코드에 필드를 더한다). 디코드 실패는 손상으로 보고 기본값(빈 설정)으로 교체한다 — 설정은 잃어도 되는 데이터이고, 손상 파일이 앱 사용을 막아서는 안 된다.
3. **위치** — `filesDir/datastore/user_preferences.json`. 문서 영역(`filesDir/library`) 밖에 두어 라이브러리 인덱스 스캔·문서 수명과 섞이지 않게 한다. 백업·기기 전송에는 **포함**한다 — 복구 사이드카를 제외한 사유(오래된 스냅샷의 부활)가 사용자 설정에는 없다. 백업 규칙 파일은 바꾸지 않는다.
4. **인스턴스와 스코프** — DI 싱글턴 하나이며, DataStore 스코프는 앱 수명 스코프(`applicationScope`)에 결속한다. 앱에서는 두 스코프의 수명이 같고, DI 를 재시작하는 테스트는 이전 앱 스코프를 취소하는 것만으로 파일이 풀린다. 라이브러리 기본 스코프는 DI 수명과 무관해 같은 테스트 안의 재시작에서 두 번째 인스턴스가 예외를 낸다.
5. **레이어** — domain 은 소비자별 포트(범용 "설정 저장소" 가 아니다 — 소비자가 필요한 연산만)와 순수 정책, data 는 레코드 · serializer · DataStore 생성 · 포트 구현, application 은 앱 수명 보유자(관찰값을 상태 흐름으로 공유하고 기록을 앱 수명 스코프에서 수행하며 **읽기·쓰기 예외 흡수의 단일 소유자**), presentation 은 값과 콜백만 받는다. 포트 계약은 "I/O 실패로 던질 수 있고 호출자가 흡수한다" 이다.

B 는 의존성 0 이 실질 장점이지만 트랜잭션·관찰·손상 처리를 손으로 짜 테스트로 봉인해야 하고, 본 앱 코드 기준으로 A 가 가장 짧다. C 는 원자적 읽기-수정-쓰기가 없어 두 호출원이 겹칠 때 마지막 쓰기가 이긴다.

## Consequences

- (+) 직렬화된 읽기-수정-쓰기 · 변경 관찰 · 손상 교체가 라이브러리 계약이 되어 본 앱의 동시성 코드가 없다
- (+) 쓰기 내구성은 `writeAtomic` 과 같은 등급이다 — DataStore 도 scratch 파일에 쓰고 파일 내용을 fsync 한 뒤 원자 이동하며, 디렉터리 엔트리 fsync 는 하지 않는다. 더해지는 것은 경로이지 보장의 약화가 아니다
- (+) 수단 교체 비용은 data 구현 한 곳과 DI 한 줄로 국한된다 — 포트 뒤에 있다
- (−) 앱의 원자적 쓰기 경로가 둘이 된다(`writeAtomic` 과 DataStore 자체 경로). 시스템 개요의 원자적 쓰기 서술이 두 경로를 함께 적어야 한다
- (−) 신규 의존성 1개(전이: annotation · 표준 라이브러리 2.0.21 · 코루틴 1.9.0)
- (−) 실제 DI 모듈을 싣고 한 테스트 안에서 DI 를 재시작하는 테스트는 **재시작 전에 이전 앱 스코프를 취소해야 한다** — 취소하지 않으면 "multiple DataStores active" 예외가 난다. 테스트 사이는 Robolectric 이 테스트 메서드마다 새 `filesDir` 를 주어 겹치지 않는다
- (−) 관찰 흐름이 읽기 I/O 실패로 한 번 끝나면 그 프로세스 동안 관찰값은 빈 값으로 남는다(재구독하지 않는다 — 손상은 교체 핸들러가 흡수하므로 남는 것은 I/O 실패뿐)
- (−) 사용자 설정은 문서가 아니다 — `.dnote` 에 실리지 않아 문서와 함께 다른 기기로 가지 않고, 명령 dispatch · 실행 취소 · 자동 저장과 무관하다
- 펜 설정·도구별 색 기억·손가락 필기 토글의 앱 영속은 이 결정의 범위 밖이다 — 도구별 색 기억을 세션 한정으로 둔 [ADR-0021](/Docs/Decisions/ADR-0021-색상선택표면하이브리드형식) 의 도구 전환 항은 그대로 유효하며, 그것을 바꾸려면 별도 결정이 필요하다

## 근거 기록

- Worklog: [DOCUNOTE-241 Investigation](/Worklogs/2xx/24x/DOCUNOTE-241/Iter01-Investigation-01-최근사용색영속조사) — 영속 인프라 현황 · 수단 비교 · DataStore 1.2.1 소스의 다중 인스턴스 기제 · 쓰기 내구성 판독
- Worklog: [DOCUNOTE-241 Planning](/Worklogs/2xx/24x/DOCUNOTE-241/Iter01-Planning-01-최근사용색영속설계) — 아티팩트 · 스코프 결속 · 예외 흡수 소유자 · 레이어 배치
- 관련 결정: [ADR-0003](/Docs/Decisions/ADR-0003-KotlinxSerialization채택) (직렬화 라이브러리), [ADR-0049](/Docs/Decisions/ADR-0049-복구사이드카전용디렉토리와백업제외) (백업 제외 기준 — 부활 위험), [ADR-0012](/Docs/Decisions/ADR-0012-명령dispatchSSoT) (문서 상태만 명령으로 — 사용자 설정은 그 밖), [ADR-0144](/Docs/Decisions/ADR-0144-단위테스트클래스당JVM격리와외부워치독hang상한) (테스트 클래스 간 격리 — 클래스 안 재시작은 이 결정의 스코프 결속이 담당)
