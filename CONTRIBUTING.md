# 기여 가이드

Typen 의 개발 규약이다. 아래 규약의 정본은 이 문서다.

- 개발 환경
- 이슈
- 브랜치
- 커밋
- PR

설계 문서는 [docs/README.md](docs/README.md)부터 읽는다.

## 1. 개발 환경

### 표준 개발 환경

빌드와 단위 테스트를 돌리는 환경은 저장소가 정의한다 — 이미지 정의 [`tools/dev-env/Dockerfile`](tools/dev-env/Dockerfile)과 실행 스크립트 [`tools/dev-env/run.sh`](tools/dev-env/run.sh)다. 아래 [검사](#검사), 렌더 기준 갱신, CI 가 이 환경에서 돈다. 이렇게 정한 이유는 [ADR-0326](docs/Decisions/ADR-0326-개발환경은저장소의이미지정의로정하고로컬검사와CI가매번빌드해쓴다.md).

**필요한 것** — docker 엔진(x86_64 — 다른 CPU 구조는 아래 지원 범위)과 buildx(Docker 23 이상의 기본), git, bash. Windows 는 WSL2 안에 저장소를 clone 하고 거기서 돌린다 — Windows 쪽 git 이 줄 끝을 CRLF 로 바꾸면 스크립트가 돌지 않는다.

**쓰는 법** — 저장소 안에서 명령 앞에 `tools/dev-env/run.sh` 를 붙인다.

```sh
tools/dev-env/run.sh ./gradlew test
```

- 스크립트는 실행마다 정의에서 이미지를 빌드하고(정의가 그대로면 docker 의 layer 캐시로 곧 끝난다) 그 컨테이너에서 명령을 돌린다. 첫 실행은 이미지를 처음부터 빌드한다 — base 이미지를 받은 뒤 개발 기기에서 `test` 단계 56초 · `full` 단계 130초 걸렸다. SDK · 툴체인을 받는 시간이 들어 있어 네트워크에 따라 달라지고, 처음이면 base 이미지를 받는 시간이 더해진다. 이미지 크기(층 합계)는 `test` 약 2.2 GB · `full` 약 4.6 GB 다
- 이미지는 두 단계다 — `full`(기본, 앱 빌드에 드는 NDK · cargo-ndk 까지) · `test`(NDK · cargo-ndk 없음 — 단위 테스트에 필요한 전부). 환경 변수 `TYPEN_DEV_ENV_TARGET=test` 로 고른다. CI 의 단위 테스트 job 이 `test` 로 돈다 — 단위 테스트가 쓰는 층은 두 단계가 같다
- 저장소는 호스트와 같은 경로로 마운트되어, 빌드 산출물이 작업 트리의 `build/` 에 남는다. Gradle 사용자 폴더와 crate registry 는 호스트의 `~/.cache/typen-dev-env` 에 둔다(환경 변수 `TYPEN_DEV_ENV_CACHE` 로 바꾼다) — 빈 폴더에서 전체 검사를 한 번 돌리면 약 2.8 GB 가 된다
- 명령마다 컨테이너와 Gradle 이 새로 뜬다(Gradle daemon 을 다시 쓰지 않는다)

**도구 판** — 판은 정본 파일에만 적는다.

| 도구 | 정본 |
|---|---|
| compileSdk · NDK · build-tools · cargo-ndk | [`gradle/libs.versions.toml`](gradle/libs.versions.toml) |
| Rust 툴체인 · 대상 | [`app/src/main/rust/typen-formula/rust-toolchain.toml`](app/src/main/rust/typen-formula/rust-toolchain.toml) |
| OS · JDK(판매처 · patch) · OS 패키지 | [`tools/dev-env/Dockerfile`](tools/dev-env/Dockerfile) |
| 단위 테스트 JVM 의 JDK 메이저 | [`build-logic/src/main/kotlin/typen.unit-test.gradle.kts`](build-logic/src/main/kotlin/typen.unit-test.gradle.kts) — 맞는 JDK 가 없으면 테스트 전에 빌드가 멈춘다 |
| Gradle | 저장소의 wrapper(`./gradlew`) — 따로 설치하지 않는다 |

**지원 범위**

| 환경 | 상태 |
|---|---|
| Linux x86_64 의 docker | 표준 환경이다. 렌더 기준 그림을 다시 쓸 수 있다 — rootless 엔진에서 쟀고, rootful 엔진은 CI 가 쓴다 |
| Windows(WSL2) · Intel Mac 의 Docker Desktop | 엔진이 x86_64 라 스크립트는 표준 환경으로 본다(렌더 기준 갱신이 막히지 않는다). 이 환경에서 돌려 보지는 않았다 — 마운트한 파일의 소유자 표시가 다를 수 있다 |
| Apple Silicon 등 x86_64 가 아닌 docker 엔진 | amd64 이미지를 에뮬레이션으로 돌린다. 빌드 · 테스트는 할 수 있지만 그 환경의 화소를 재지 않아 렌더 기준을 다시 쓰지 못한다(갱신 실행이 실패한다). 렌더를 바꾼 PR 이면 CI 의 산출물 `unit-test-results` 에 달라진 그림마다 남는 `{이름}-actual.png` 를 확인해 `{이름}.png` 로 기준 폴더에 넣는다 — CI 가 표준 환경이다. 기준에 없던 그림이 새로 생긴 변경과 기준 문서를 고치는 변경은 이 길이 없다 |
| 컨테이너 밖(호스트에 도구를 직접 설치) | 빌드 · 테스트를 막지 않지만 판정의 근거가 아니다. 렌더 기준 비교는 같은 코드도 실패할 수 있고, 렌더 기준 갱신은 실패한다. Windows · macOS 호스트에서 바로 돌리는 빌드는 재지 않았다 |

- IDE 와 실기기 실행은 표준 환경이 다루지 않는다. Android Studio 로 앱을 실행하려면 호스트에 위 판의 도구를 설치한다
- 실기기 확인 · 계측 테스트에는 Android 12(API 31) 이상의 가로 방향 태블릿(10인치 이상)

### 검사

PR 을 올리기 전에 돌리는 검사다. 저장소 루트에서 표준 개발 환경으로 실행한다. `main` 대상 PR 과 `main` push 때 CI([`.github/workflows/ci.yml`](.github/workflows/ci.yml))도 같은 검사를 같은 환경에서 돌린다([§5](#5-pr)).

```sh
tools/dev-env/run.sh ./gradlew --continue assembleDebug compileDebugAndroidTestKotlin test   # 앱 빌드 · 계측 테스트 컴파일 · 모든 모듈의 JVM 단위 테스트
tools/dev-env/run.sh python3 tools/unit_test_report.py                                      # 단위 테스트 결과 집계 — 종료 코드 0 이 통과
tools/dev-env/run.sh python3 tools/docs_gate.py                                             # 문서 게이트 — 종료 코드 0 이 통과
tools/dev-env/run.sh python3 tools/adr_ledger.py --check                                    # ADR 원장 생성 영역이 최신인지
```

- 단위 테스트는 `tools/unit_test_report.py` 가 내는 결과 XML 의 합계와 결손 대조로 확인한다 — 빌드 도구의 성공 줄만으로는 실행 0건이나 결과가 없는 클래스 · 모듈을 알 수 없다. 모듈 하나만 돌릴 때는 `tools/dev-env/run.sh ./gradlew :app:testDebugUnitTest` · `tools/dev-env/run.sh ./gradlew :source-gate:test` 처럼 그 모듈의 태스크를 부른다. 실행 규칙(격리 · 정상 완주 기준선)은 [테스트 실행 정책](docs/QA/테스트실행정책.md)
- 단위 테스트에는 문서를 PDF · 썸네일 · 화면으로 그려 저장소의 기준 그림과 비교하는 검사(`RenderBaselineTest`)가 들어 있다. 실패하면 달라진 그림이 `app/build/reports/render-baseline/` 에 남는다. 보는 법과 갱신 방법(표준 개발 환경에서만 된다)은 [테스트 전략](docs/QA/테스트전략.md) §13
- 문서 게이트의 종료 코드 2 는 판정 불가(코드 저장소 루트가 아님)이지 통과가 아니다. 검사 항목은 `tools/docs_gate.py` 머리 주석
- 계측 테스트(`connectedDebugAndroidTest`)는 기기가 필요해 위 검사에 들지 않는다. 좌표 · 렌더 · 제스처 · 화면 동작을 바꾼 PR 은 실기기에서 확인하고 PR 의 확인 사항에 적는다

## 2. 이슈

작업은 GitHub Issues 로 관리한다. 진행 상황은 이슈 상태(열림 · 닫힘), 담당자, 연결된 PR 로 보고, 로드맵 단계는 Milestone 으로 묶는다.

- **제목**은 한국어. 모듈 작업이면 앞에 모듈 이름 — `[editor] 문단 정렬 단축키`
- **본문**에 목적, 수용 기준(AC), 관련 문서(`docs/` · ADR 링크)를 적는다
- **라벨은 하나** — 작업 유형([§4 유형](#4-커밋-메시지)에서 `revert` 를 뺀 값). 작업 브랜치 접두사와 같다
- 큰 작업은 상위 이슈 + 하위 이슈(sub-issue)로 나눈다
- **담당자** — 작업을 시작할 때 자기를 담당자로 지정한다. 담당자가 있는 열린 이슈가 진행 중인 작업이고, 담당자가 없는 열린 이슈가 백로그다
- 작업을 시작하기 전에 이슈가 있어야 한다. 버그는 원인과 범위를 파악한 뒤에 정확히 만든다

## 3. 브랜치

```
main ── 통합 브랜치 (작업 브랜치의 PR merge 대상)
 ├── feat/12-lasso-filter
 └── fix/15-ime-composing-cursor
```

- 작업 브랜치는 `main` 에서 분기하고, PR 로 `main` 에 merge 한다
- `main` 에 직접 커밋 · push 하지 않는다
- 작업 브랜치의 이력은 선형으로 유지한다 — `main` 을 들이는 동기화 merge([§5](#5-pr) 충돌 · 동기화)만 예외다
- **이름**: `{접두사}/{이슈 번호}-{설명}` — 접두사는 이슈 라벨(작업 유형)과 같고, 설명은 영문 소문자 kebab-case

GitHub 이전 전의 이력은 `dev` 통합 브랜치와 Jira 이슈 키(`DOCUNOTE-N`)를 쓴다. `dev` 는 보존만 하고 더 쓰지 않는다.

## 4. 커밋 메시지

```
{유형}({영역}): {요지}

- 변경 항목 1
- 변경 항목 2

Issue: #12
```

- **유형**: [Conventional Commits](https://www.conventionalcommits.org/) 의 type 을 따른다

  | 유형 | 대상 |
  |---|---|
  | `feat` | 새 기능 |
  | `fix` | 버그 수정 |
  | `refactor` | 동작 변경 없는 구조 개선 |
  | `perf` | 성능 개선 |
  | `test` | 테스트 추가 · 개선 |
  | `docs` | 문서만 |
  | `build` | 빌드 시스템 · 의존성 (Gradle · Cargo) |
  | `ci` | CI 설정 |
  | `chore` | 그 밖의 잡무 (설정 · 저장소 관리) |
  | `revert` | 이전 커밋 되돌리기 — 커밋에만 쓰고 이슈 라벨 · 브랜치 접두사로는 쓰지 않는다 |

- **영역**: 아래 표의 낱말 하나 — 주된 영역. 해당하는 영역이 없거나 셋 이상을 고르게 걸치면 `({영역})` 을 생략한다
- **요지**: 한 가지 변경의 요지, 한국어 50자 이내, 명사형 종결(`~ 추가` · `~ 정정` · `~ 통합`)
- **본문**: 제목만으로 무엇이 바뀌었는지 다 드러나지 않으면 변경 항목 bullet 을 쓴다. 여러 변경을 담은 커밋은 항상 쓴다
- **trailer**: 마지막 문단에 `Issue: #{이슈 번호}`
- 메시지에는 저장소에서 바뀐 것만 적는다 — 작업 절차의 용어나 개인 작업 기록의 번호를 넣지 않는다
- ADR 등재 커밋: `docs(adr): ADR-NNNN {결정 요지}`

| 영역 | 대상 |
|---|---|
| `document` · `editor` · `handwriting` · `shape` · `image` · `layout` · `rendering` · `library` · `export` · `navigation` · `ui` · `gesture` · `element` · `foundation` · `preferences` · `formula` · `viewport` · `files` | 모듈 ([Overview §4 모듈 지도](docs/Overview.md)) |
| `adr` · `overview` · `qa` · `guide` | ADR 원장 · Overview · 문서 진입점 · 인덱스 · QA · Guidelines 문서 |
| `build` · `tools` · `benchmark` | Gradle 설정 · 저장소 도구(`tools/`) · 측정 모듈 |

## 5. PR

- **대상**은 `main`. 하나의 이슈에 PR 하나
- **제목**은 커밋 메시지 제목과 같은 형식: `{유형}({영역}): {요지}`
- **본문**은 [PR 템플릿](.github/pull_request_template.md)을 따른다 — 변경 요약, `Closes #{이슈 번호}`, 확인 사항. PR 에 남는 변경 기록이므로 저장소의 변경을 간추려 쓴다
- **CI**: 체크 세 개가 모두 통과해야 merge 한다. `build` · `unit-test` 는 [§1](#1-개발-환경)의 표준 개발 환경 스크립트로 돈다 — 이미지는 layer 캐시 없이 실행마다 처음부터 빌드한다(저장소의 Actions 캐시를 Gradle · Rust 캐시에 남긴다). `unit-test` 는 NDK · cargo-ndk 없는 `test` 단계를 쓴다
  - `build` — 앱 빌드 · 계측 테스트 컴파일
  - `unit-test` — 모든 모듈의 단위 테스트. 집계는 실행 화면의 요약에, 결과 XML 과 HTML 보고서, 렌더 기준과 달라진 그림은 산출물 `unit-test-results` 에 남는다
  - `docs` — 문서 게이트 · ADR 원장
  - PR 의 체크는 작업 브랜치를 `main` 에 합친 상태를 검사한다. 작업 브랜치가 `main` 과 충돌하면 체크가 돌지 않는다
- **기준 그림**: 렌더 결과를 일부러 바꾼 PR 은 기준 그림(`app/src/test/render-baseline/images/`)을 표준 개발 환경에서 함께 갱신하고, 바뀐 그림과 이유를 확인 사항에 적는다. 코드를 옮기기만 하는 PR 은 갱신하지 않는다
- **merge** 는 메인테이너가 한다
  - 방식은 **merge commit** 만 쓰고 squash · rebase merge 를 쓰지 않는다. 작업 브랜치의 커밋을 그대로 남긴다
  - merge 커밋 메시지는 저장소 설정이 만든다 — 제목 `Merge pull request #{번호} from {소유자}/{작업 브랜치}`, 본문은 PR 제목. merge 커밋은 [§4](#4-커밋-메시지) 형식을 따르지 않는다
- **충돌 · 동기화**: 작업 브랜치에 `main` 을 merge 해서 해소하고 다시 push 한다. 이 merge 커밋의 메시지는 `Merge origin/main into {작업 브랜치}` 이고, 마지막 문단에 `Issue: #{이슈 번호}` 를 둔다. force push 하지 않는다

## 6. 문서

- 문서는 위계 · 종류별로 나뉜다([docs/README.md §1](docs/README.md#1-문서-위계))
- 변경이 어떤 문서 갱신을 요구하는지는 [docs/README.md §2 문서 갱신 트리거](docs/README.md#2-문서-갱신-트리거)가 정한다. 해당하는 문서 갱신은 그 PR 에 포함한다
- Spec 의 구조와 쓰는 규칙은 [Spec 템플릿](docs/Specs/spec-template.md)에 있다. 문서 링크는 문서 기준 상대 경로에 확장자까지 적는다(규율 8)
- ADR 은 [Decisions](docs/Decisions.md)의 등재 기준과 [ADR 템플릿](docs/Decisions/adr-template.md)으로 쓴다. 번호는 `python3 tools/adr_ledger.py --next` 로 정한 뒤 바로 커밋하고, 원장 표 행을 쓴 뒤 `python3 tools/adr_ledger.py --write`
- 문서 게이트(`python3 tools/docs_gate.py`)가 통과해야 한다

## 7. 코드

- 모듈 경계와 의존 방향은 [Overview](docs/Overview.md) §4, 모듈 · 층 · 루트 · 의존을 받는 방법의 규칙은 [ADR-0321](docs/Decisions/ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md), 그 검사와 예외 목록은 [ADR-0322](docs/Decisions/ADR-0322-구조규칙은컴파일된클래스와import로검사하고위반은예외목록으로줄여간다.md), 모듈의 계약은 각 모듈 Spec, 결정의 근거는 ADR 을 따른다
- 구조 검사(`ArchitectureRulesTest`)가 실패하면 규칙을 어긴 코드를 고친다. 고친 위반의 줄은 예외 목록에서 지우고, 파일을 옮겼으면 줄의 경로를 고치고, 고칠 수 없는 위반을 목록에 더하면 Overview §4.4 의 수도 올린다 — 방법은 Overview §4.4 "목록을 고치는 법"
- 모든 public API 에 KDoc 을 쓴다. 복잡한 로직 · 알고리즘 · 최적화에는 이유를 줄 주석으로 남긴다
- KDoc · 주석은 현재 상태만 쓴다 — 이슈 번호 · 변경 이력을 쓰지 않고, 알려진 결함 · 제약은 발생 조건과 귀결을 그 자리에서 쓴다
- `PageElement` 에 새 종류를 더할 때는 [element 종류 추가 가이드](docs/Guidelines/element종류추가가이드.md)의 결정 지점을 모두 본다
- 변경 안에서 발견한 작은 손질(낡은 주석 · dead code · 중복)은 같은 PR 에서 끝낸다
- 저장소의 일부 Kotlin 파일은 CRLF 줄 끝이다 — 편집기 · 스크립트가 줄 끝을 바꾸지 않게 한다
