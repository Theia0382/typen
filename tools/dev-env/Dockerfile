# syntax=docker/dockerfile:1
# 표준 개발 환경 — 빌드 · 단위 테스트를 돌리는 이미지. tools/dev-env/run.sh 가 실행마다 이 정의로 빌드해 쓴다(CONTRIBUTING.md §1).
# 레지스트리에 올리지 않으므로 다시 빌드해도 같은 내용이 되도록 입력을 모두 고정한다.
#
# 단계 — run.sh 가 TYPEN_DEV_ENV_TARGET 으로 고른다
# - test: OS · JDK · Rust · Android SDK(platform · build-tools · platform-tools). 단위 테스트에 필요한 전부다
# - full: test 위에 NDK · cargo-ndk — 앱 빌드(수식 엔진의 Android 대상 Rust 빌드)에 든다. test 의 층은 full 의 아래층과 같다
#
# 도구 판의 정본
# - compileSdk · NDK · build-tools · cargo-ndk: gradle/libs.versions.toml — run.sh 가 build arg 로 넘긴다
# - Rust 채널 · 대상: app/src/main/rust/typen-formula/rust-toolchain.toml — 복사해 rustup 이 읽는다
# - OS(glibc)와 OS 패키지(git · gcc · python3 · curl · unzip): 아래 buildpack-deps 의 digest
# - JDK 판매처 · patch: 아래 eclipse-temurin 의 digest
# JDK 메이저의 정본은 build-logic 의 typen.unit-test(단위 테스트 JVM 의 toolchain)다. eclipse-temurin 의 판은 그 사본이라 바꿀 때 함께
# 맞춘다 — 어긋나면 toolchain 이 맞는 JDK 를 찾지 못해 테스트 전에 빌드가 멈춘다(자동 내려받기가 없다).
#
# 판 ARG 는 그 판을 쓰는 층 바로 앞에 둔다 — 판 하나를 바꿔도 그 앞의 층은 다시 빌드하지 않는다.

FROM eclipse-temurin:25.0.5.1_2-jdk-noble@sha256:4b8048a40721206a8880e8cd3a6a699fb3d94be4afb5c8ff587bbd8b303149a1 AS jdk

# OS — 아래 sdkmanager · test 단계가 함께 쓰는 base
FROM buildpack-deps:noble@sha256:42e7fbab75ab3c113e5073aea57167119b3721103eeb803d6313f98fd1d58425 AS os

# Android SDK 를 설치하는 도구 — 이미지에 남기지 않는다. 아래 단계가 bind mount 로 빌려 쓴다
FROM os AS sdkmanager
RUN curl -fsSL -o /tmp/cmdline-tools.zip https://dl.google.com/android/repository/commandlinetools-linux-17093898_latest.zip \
 && echo "c71a5ad028f8cd0ed744b0876beb0007f93d082a7ba3e215685bb2b6420da9d3  /tmp/cmdline-tools.zip" | sha256sum -c - \
 && unzip -q /tmp/cmdline-tools.zip -d /opt/cmdline \
 && rm /tmp/cmdline-tools.zip
# SDK 설치 절차 — 두 단계가 이 스크립트 하나로 설치한다.   install-sdk.sh <권한을 열 폴더> <구성 요소...>
# - sdkmanager 의 사용자 폴더(내려받기 자리)를 임시 폴더로 정하고 설치 뒤 지운다. 정하지 않으면 그 자리가 단계의 HOME 을 따라
#   바뀌어 지우지 못한 채 층에 남는다
# - 설치 뒤 라이선스 수락 기록을 지운다 — 빌드가 이미지에 없는 구성 요소를 찾으면 AGP 가 몰래 받지 않고(수락 기록 없이는 받지
#   않는다) 실패한다
# - sdkmanager 는 실행 파일을 소유자(root)만 실행하게 푼다. 모두가 읽고 실행하게 연다 — CI 처럼 root 가 아닌 사용자로 도는 엔진이 있다
# 구성 요소의 무결성은 sdkmanager 가 Google 저장소 목록의 checksum 으로 본다. platform-tools 는 최신 판만 받을 수 있어 판은 이
# 층을 빌드한 때의 것이다
COPY --chmod=755 <<'EOF' /opt/cmdline/install-sdk.sh
#!/bin/bash
set -euo pipefail
open_dir="$1"
shift
user_home="$(mktemp -d)"
sdkmanager() { ANDROID_USER_HOME="$user_home" HOME="$user_home" /opt/cmdline/cmdline-tools/bin/sdkmanager --sdk_root=/opt/android-sdk "$@"; }
{ yes || true; } | sdkmanager --licenses > /dev/null
sdkmanager "$@"
rm -rf /opt/android-sdk/licenses "$user_home"
chmod -R a+rX "$open_dir"
EOF

FROM os AS test
ENV LANG=C.UTF-8 TZ=UTC JAVA_HOME=/opt/java/openjdk
ENV PATH=/opt/java/openjdk/bin:$PATH
SHELL ["/bin/bash", "-o", "pipefail", "-c"]
COPY --from=jdk /opt/java/openjdk /opt/java/openjdk

# 마운트한 저장소의 소유자 표시는 docker 엔진마다 다르다(rootless · rootful · Docker Desktop) — 컨테이너 안에서만 소유자 검사를 끈다
RUN git config --system --add safe.directory '*'

# Rust — 툴체인은 rust-toolchain.toml 이 정하는 것 하나만 둔다(기본 툴체인 없음). Gradle 은 크레이트 폴더에서 cargo 를 부르므로
# 그 파일의 툴체인이 고른다
ENV RUSTUP_HOME=/opt/rustup CARGO_HOME=/opt/cargo
RUN curl -fsSL -o /tmp/rustup-init https://static.rust-lang.org/rustup/archive/1.29.4/x86_64-unknown-linux-gnu/rustup-init \
 && echo "dd881cd289f588cae10e098b675fe77e2dc66cba7246a2ef2381f33a0f363c13  /tmp/rustup-init" | sha256sum -c - \
 && chmod +x /tmp/rustup-init \
 && /tmp/rustup-init -y --no-modify-path --profile minimal --default-toolchain none \
 && rm /tmp/rustup-init
COPY app/src/main/rust/typen-formula/rust-toolchain.toml /opt/rust-toolchain/
RUN cd /opt/rust-toolchain \
 && /opt/cargo/bin/rustup toolchain install

# Android SDK — 단위 테스트에 드는 것까지. NDK 는 full 단계
ARG COMPILE_SDK
ARG BUILD_TOOLS
RUN --mount=type=bind,from=sdkmanager,source=/opt/cmdline,target=/opt/cmdline \
    test -n "$COMPILE_SDK" && test -n "$BUILD_TOOLS" \
 && /opt/cmdline/install-sdk.sh /opt/android-sdk "platforms;android-${COMPILE_SDK}" "build-tools;${BUILD_TOOLS}" platform-tools

# 실행 환경 — 쓰기는 run.sh 가 마운트하는 /cache(호스트 폴더)에만 한다
# - CARGO_HOME: crate registry 를 캐시에. rustup proxy 는 /opt/cargo/bin 에 있다(full 단계는 cargo-ndk 도 그 자리에 둔다)
# - ANDROID_USER_HOME: debug 서명 키를 캐시에 둔다. 없으면 JVM 의 user.home 을 쓰는데 rootless 엔진에서는 /root(컨테이너 층)라
#   실행마다 새 키가 생기고 APK 서명이 바뀐다
# - GRADLE_OPTS: 컨테이너는 명령 하나가 끝나면 사라져 daemon 을 다시 쓸 수 없고, 켜 두면 컨테이너와 함께 신호 없이 죽어 캐시를
#   닫지 못한다. 끄면 빌드 하나만 쓰는 daemon 이 빌드 끝에 캐시를 닫고 끝난다
ENV ANDROID_HOME=/opt/android-sdk \
    PATH=/opt/cargo/bin:$PATH \
    CARGO_HOME=/cache/cargo \
    GRADLE_USER_HOME=/cache/gradle \
    HOME=/cache/home \
    ANDROID_USER_HOME=/cache/home/.android \
    GRADLE_OPTS=-Dorg.gradle.daemon=false

# 자기 검사 — root 가 아닌 사용자(nobody)로 주요 도구를 실행해 본다. 권한 · 경로 결함이 root 가 아닌 사용자로 도는 엔진(CI)에서
# 처음 드러나지 않게 이미지 빌드에서 멈춘다. cargo · rustc 는 기본 툴체인이 없어 rust-toolchain.toml 이 있는 폴더에서 부른다.
# 출력을 파이프로 줄이지 않는다 — sh 에는 pipefail 이 없어 파이프 앞 명령의 실패가 가려진다
RUN cd /opt/rust-toolchain \
 && setpriv --reuid=65534 --regid=65534 --clear-groups env HOME=/tmp CARGO_HOME=/tmp/cargo sh -ec \
    'java -version; cargo --version; rustc --version; git --version; python3 --version; \
     /opt/android-sdk/build-tools/*/aapt2 version; /opt/android-sdk/platform-tools/adb version'

FROM test AS full
# NDK — 권한은 NDK 폴더에만 연다(test 층의 파일을 다시 chmod 하면 그 파일이 이 층에 다시 담긴다)
ARG NDK_VERSION
RUN --mount=type=bind,from=sdkmanager,source=/opt/cmdline,target=/opt/cmdline \
    test -n "$NDK_VERSION" \
 && /opt/cmdline/install-sdk.sh /opt/android-sdk/ndk "ndk;${NDK_VERSION}"

# cargo-ndk — Android 대상 Rust 빌드에만 든다(단위 테스트의 호스트 빌드는 쓰지 않는다). 위 실행 환경의 CARGO_HOME 은 실행 때
# 가려지는 /cache 라, 설치는 rustup 과 같은 /opt/cargo 에 한다. 기본 툴체인이 없어 rust-toolchain.toml 이 있는 폴더에서 부른다
ARG CARGO_NDK_VERSION
RUN test -n "$CARGO_NDK_VERSION" \
 && cd /opt/rust-toolchain \
 && CARGO_HOME=/opt/cargo cargo install cargo-ndk --version "${CARGO_NDK_VERSION}" --locked \
 && rm -rf /opt/cargo/registry /opt/cargo/git

RUN cd /opt/rust-toolchain \
 && setpriv --reuid=65534 --regid=65534 --clear-groups env HOME=/tmp CARGO_HOME=/tmp/cargo sh -ec \
    '/opt/android-sdk/ndk/*/toolchains/llvm/prebuilt/linux-x86_64/bin/clang --version; cargo ndk --version'
