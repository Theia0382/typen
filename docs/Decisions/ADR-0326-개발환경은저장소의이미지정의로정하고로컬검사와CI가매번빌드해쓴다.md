# ADR-0326: 개발 환경은 저장소의 이미지 정의로 정하고 로컬 검사와 CI 가 매번 빌드해 쓴다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-12-30 |
| 이슈 | #58 |
| 관련 모듈 | 저장소 구성 · 테스트 체계 (`tools/dev-env/` · `.github/workflows/ci.yml` · `gradle/libs.versions.toml` · `build-logic` · 렌더 기준 비교) |
| 대체 | — |

## Context

빌드와 단위 테스트에 필요한 도구(JDK · Android SDK · NDK · Rust · cargo-ndk)는 개발자가 각자 설치했다. 판은 버전 카탈로그 · `rust-toolchain.toml` · CI 설정 · 기여 가이드에 흩어져 두 곳 이상에 적힌 것(JDK · cargo-ndk)과 아무 데도 적히지 않은 것(OS · build-tools · Android SDK 자체)이 있었다. CI 는 GitHub 의 Ubuntu runner 에서 바로 돌았고, JDK 는 메이저 판만, SDK 는 runner 이미지에 있는 것을 썼다.

렌더 기준 비교([ADR-0314](ADR-0314-렌더회귀의호스트화소비교와무허용오차.md))는 화소 하나만 달라도 실패한다. Robolectric 의 그래픽 라이브러리는 OS · CPU 구조마다 다른 바이너리이고(Linux 는 x86_64 만 있고 aarch64 는 없다), Linux 에서도 초월 함수(`sinf` · `powf` · `atan2f` 등)를 실행할 때 호스트 glibc 에서 찾는다. glibc 판마다 이 함수의 마지막 자리가 같다는 보장이 없어, 같은 Linux x86_64 라도 배포판에 따라 화소가 갈릴 수 있다. JDK 는 메이저 판만 고정되어 판매처 · patch 판이 환경마다 달랐다(개발 기기 Red Hat 25.0.5.1, CI Temurin 최신). 기준은 "다른 환경에서 갱신하지 말라"는 문서 한 줄로만 지켜졌다.

Android Studio 는 Dev Container 를 열지 못한다. 그래서 컨테이너가 생겨도 Studio 로 앱을 실행하는 개발자는 호스트에도 도구가 있어야 한다.

## Decision Drivers

- 판정에 쓰는 결과(PR 전 검사 · CI · 렌더 기준 그림)가 실행한 기기에 따라 달라지면 안 된다
- 도구 판마다 정본이 하나다(SSoT). 기존 도구가 판을 읽는 규약(AGP 의 `ndkVersion` · rustup 의 `rust-toolchain.toml`)을 깨지 않는다
- 위험을 문서의 부탁이 아니라 막는 장치로 다룬다
- 재지 못한 환경을 보장하지 않는다
- 개발자가 고른 IDE 를 막지 않는다

## Considered Options

판의 정본

- A: 도구마다 정본 하나 — 기존 정본(버전 카탈로그 · `rust-toolchain.toml`)을 그대로 두고, 판이 없던 도구는 버전 카탈로그나 이미지 정의에 한 번만 적는다. 이미지는 그 정본을 읽어 만든다
- B: 이미지 정의 한 파일에 모든 판 — 컨테이너 밖의 Gradle · cargo 가 판을 모르게 된다
- C: 이미지는 도구 판을 고정하지 않고 빌드 때 받는다 — 받는 때에 따라 내용이 달라진다

이미지의 보관 · 갱신

- A: 공개 레지스트리 + 정의 내용의 해시 태그 — 손으로 적는 참조가 없지만 레지스트리 쓰기 권한 · 공개 범위가 필요하고, 정의를 고친 PR 은 올리지 않은 이미지를 따로 돌려야 한다
- B: 레지스트리 없이 실행마다 정의에서 빌드 — 다시 빌드해도 같은 내용이 되도록 입력을 모두 고정해야 하고, 캐시가 빗나간 빌드가 오래 걸린다
- C: 사람이 빌드해 올리고 digest 를 파일에 적는다 — 정의와 digest 가 어긋날 수 있다

컨테이너 밖 결과의 인정 범위

- A: 밖의 빌드 · 테스트는 막지 않고 렌더 기준 갱신만 막는다
- B: 밖의 Gradle 실행을 모두 막는다 — Android Studio 의 sync 도 막힌다
- C: 밖에서도 조건(OS · glibc · JDK)이 맞으면 갱신을 허용한다 — 조건 목록이 이미지 정의의 사본이 되고 목록 밖의 변수가 남는다

Apple Silicon

- A: amd64 이미지를 에뮬레이션으로 빌드 · 테스트에 쓰게 하고 렌더 기준 갱신은 막는다
- B: 에뮬레이션도 표준 환경으로 본다 — 그 화소를 재지 않았다
- C: 지원 범위 밖으로 둔다

Gradle 이 받는 라이브러리

- A: 이미지에 넣지 않고 Gradle 캐시로 받는다
- B: 이미지 빌드 때 받아 layer 로 굳힌다 — 빌드 파일을 고칠 때마다 그 layer 가 무효가 되어 모든 jar 를 다시 받는다

CI 단위 테스트 job 의 이미지

- A: 같은 정의의 NDK 없는 단계 — 단위 테스트가 쓰는 층은 앱 빌드 단계와 같고, job 이 빌드 · 적재하는 크기가 NDK(약 2.3 GB)만큼 준다. 이미지 ID 는 로컬 기본 실행과 다르다
- B: 모든 job 이 같은 이미지 — 단위 테스트 job 도 NDK 까지 빌드 · 적재한다

CI 의 이미지 layer 캐시

- A: 두지 않는다 — 실행마다 처음부터 빌드한다
- B: Actions 캐시에 둔다 — 캐시가 맞으면 받기 · 설치를 건너뛰지만, 저장소의 Actions 캐시 한도를 Gradle · Rust 캐시와 나눠 써 그 캐시가 밀려나면 Gradle 이 캐시 없이 돈다(job 마다 약 5분 더, Maven Central 의 요청 과다 거부 위험)

arm64 이미지는 Robolectric 에 linux aarch64 그래픽 라이브러리가 없어 대안이 되지 않는다.

## Decision Outcome

채택: 판의 정본 A · 보관 B · 인정 범위 A · Apple Silicon A · 라이브러리 A · CI 단위 테스트 이미지 A · CI layer 캐시 A (사용자 확정 — #58 Investigation 게이트. 뒤 두 축과 보관 B 의 유지는 첫 PR CI 의 실측(표준 환경이 job 마다 더한 시간, 이미 한도에 찬 Actions 캐시)을 보고 다시 정했다 — 보관 B 유지 · CI 단위 테스트 이미지는 다시 연 Investigation 게이트, CI layer 캐시는 Planning 게이트).

1. **정의**: 표준 개발 환경은 `tools/dev-env/Dockerfile`(이미지)과 `tools/dev-env/run.sh`(실행 진입점)다. 로컬의 검사와 CI 가 같은 스크립트로 명령을 돌린다
2. **판의 정본**: compileSdk · NDK · build-tools · cargo-ndk 는 버전 카탈로그(`gradle/libs.versions.toml`)에 두고 스크립트가 이미지 빌드에 넘긴다 — 카탈로그를 읽는 규칙은 `tools/dev-env/catalog-version.sh` 하나다. Rust 채널 · 대상은 `rust-toolchain.toml`, OS(glibc)와 OS 패키지(git · gcc · python3 등)는 base 이미지(`buildpack-deps`) digest, JDK 판매처 · patch 는 JDK 이미지(`eclipse-temurin`) digest 가 정한다. OS 패키지를 apt 로 받지 않는다 — 날짜를 고정한 Ubuntu snapshot 서버에서 받으면 그 서버의 속도가 들쭉날쭉하고(첫 PR CI 에서 1분 24초 ~ 5분 12초) 503 을 냈다. JDK 메이저의 정본은 단위 테스트 toolchain 의 빌드 설정([ADR-0205](ADR-0205-단위테스트JVM의빌드설정toolchain고정과property교차실행.md) 1항)이고, JDK 이미지 참조에 드러나는 메이저는 그 사본이다 — 어긋나면 toolchain 이 맞는 JDK 를 찾지 못해 테스트 전에 빌드가 멈춘다
3. **보관 · 갱신**: 레지스트리에 올리지 않는다. 스크립트가 실행마다 정의에서 이미지를 빌드하고(layer 캐시) 그 이미지 ID 로 컨테이너를 띄운다 — 옛 이미지로 도는 경로가 없고, 여러 작업 트리가 동시에 빌드해도 이름이 부딪히지 않는다. CI 는 이미지 layer 캐시를 두지 않고 실행마다 처음부터 빌드한다 — 저장소의 Actions 캐시 한도를 Gradle · Rust 캐시에 남긴다. 이미지는 두 단계다 — `test`(OS · JDK · Rust · Android SDK, 단위 테스트에 필요한 전부) · `full`(`test` 위에 NDK, 앱 빌드). CI 의 단위 테스트 job 은 `test` 로 돈다 — 단위 테스트는 NDK 를 쓰지 않고, 쓰는 층은 두 단계가 같다. Android SDK 는 설치 뒤 라이선스 수락 기록을 지워, 빌드가 이미지에 없는 구성 요소를 찾으면 AGP 가 몰래 받지 않고 실패한다(빌드가 늘 찾는 platform-tools 는 이미지에 넣는다). SDK 의 실행 파일은 모든 사용자가 실행하게 열고, 각 단계 끝에서 root 가 아닌 사용자로 주요 도구를 실행해 본다 — root 가 아닌 사용자로 도는 엔진(CI)에서 권한 결함이 처음 드러나지 않게 이미지 빌드에서 멈춘다
4. **인정 범위**: 판정의 근거는 표준 환경(로컬 컨테이너 · CI)이다. 밖의 빌드 · 테스트는 막지 않는다. 렌더 기준(그림 · 문서)을 다시 쓰는 실행은 스크립트가 넣는 표지가 `standard` 일 때만 받고, 그 밖에서는 기준 파일을 쓰기 전에 실패한다. 밖에서 비교가 실패하면 표준 환경에서 다시 돌리라고 안내한다 — 건너뛰지 않는다
5. **에뮬레이션**: 이미지는 linux/amd64 하나다. docker 엔진이 x86_64 가 아니면 표지가 `emulated` 이고 렌더 기준 갱신을 막는다
6. **라이브러리**: Gradle 이 받는 라이브러리는 이미지에 넣지 않고 Gradle 캐시로 받는다([ADR-0325](ADR-0325-Robolectric런타임은Gradle의존성으로받아테스트JVM이내려받지않게한다.md) 그대로)
7. **범위**: IDE 와 앱의 실기기 실행은 표준 환경이 다루지 않는다. 표준 환경 안에서는 호스트용 Rust 산출물을 호스트 빌드와 다른 폴더에 만들어, 같은 작업 트리를 호스트와 번갈아 써도 다른 쪽의 glibc 에 묶인 산출물을 쓰지 않는다

쓰는 법과 지원 범위의 정본은 기여 가이드(`CONTRIBUTING.md` §1), 렌더 기준 갱신 절차의 정본은 [테스트 전략](../QA/테스트전략.md) §13.3 이다.

## Consequences

- (+) PR 전 검사 · CI · 렌더 기준 갱신이 같은 OS · glibc · JDK · SDK · Rust 에서 돈다. 개발 기기의 컨테이너 화소가 기존 기준 그림과 같았다
- (+) 도구 판이 정본 파일 한 곳씩에만 있다. 새로 clone 한 저장소에서 docker 만으로 빌드와 전체 단위 테스트가 돈다
- (+) 표준 환경 밖의 렌더 기준 갱신이 문서의 부탁이 아니라 실패로 막힌다
- (−) 이미지를 처음부터 빌드하는 시간이 든다 — CI 는 실행마다, 로컬은 정의가 바뀔 때. 개발 기기에서 base 이미지를 받은 뒤 `test` 단계 57초 · `full` 단계 125초였다. Docker Hub(base · JDK 이미지) · dl.google.com(Android SDK) · static.rust-lang.org(Rust 툴체인)에서 받으므로 그 서버들의 가용성에 기댄다. 이미지는 층 합계 `test` 약 2.2 GB · `full` 약 4.6 GB 다
- (−) CI 는 job 마다 이미지 빌드 · 적재 시간만큼 표준 환경 전보다 오래 걸린다
- (−) 명령마다 컨테이너와 Gradle 이 새로 뜬다(daemon 을 다시 쓰지 않는다)
- (−) platform-tools 와 Android platform 의 revision 은 sdkmanager 가 받는 최신 판이라, 이미지를 다시 빌드한 때에 따라 달라질 수 있다
- (−) Apple Silicon · Docker Desktop · Windows · macOS 호스트는 재지 않았다. Apple Silicon 개발자는 렌더 기준을 직접 갱신하지 못한다
- (−) Android Studio 로 앱을 실행하려면 호스트에도 도구가 필요하다. 호스트에서 만든 결과는 판정의 근거가 아니다
- (−) CPU 기능(AVX-512 등)은 컨테이너로도 고정되지 않는다 — 갈리면 ADR-0314 2항에 따른다

## 근거 기록

- 이슈: [#58](https://github.com/Theia0382/typen/issues/58) / commit: 28d36bc71 (빌드 설정의 OS 전제 제거) · e7670c468 (표준 환경 정의와 실행 스크립트) · 54898a09e (표준 환경 밖의 렌더 기준 갱신 차단) · 584de81db (CI 전환) · 11f84c70b (apt 없는 이미지 · 단계 나누기 · SDK 권한 · 자기 검사) · 24ab27bfd (CI 의 단위 테스트 단계 · layer 캐시 없음)
- 후속 기록 (2026-12-31): cargo-ndk 의 설치가 `test` 단계에서 `full` 단계(NDK 층 뒤)로 옮겨졌다 — 단위 테스트의 호스트용 Rust 빌드는 cargo-ndk 를 쓰지 않는다. 그래서 `full` 은 `test` 위에 NDK · cargo-ndk 다. 두 단계 구성과 CI 의 단위 테스트 job 이 `test` 로 도는 결정은 그대로다([#74](https://github.com/Theia0382/typen/issues/74) / commit: cbdba48b4)
