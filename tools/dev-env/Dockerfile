# syntax=docker/dockerfile:1
# 표준 개발 환경 — 빌드 · 단위 테스트를 돌리는 이미지. tools/dev-env/run.sh 가 실행마다 이 정의로 빌드해 쓴다(CONTRIBUTING.md §1).
# 레지스트리에 올리지 않으므로 다시 빌드해도 같은 내용이 되도록 입력을 모두 고정한다.
#
# 도구 판의 정본
# - compileSdk · NDK · build-tools · cargo-ndk: gradle/libs.versions.toml — run.sh 가 build arg 로 넘긴다
# - Rust 채널 · 대상: app/src/main/rust/typen-formula/rust-toolchain.toml — 복사해 rustup 이 읽는다
# - OS(glibc) · JDK 판매처 · patch: 아래 FROM 의 digest
# - OS 패키지: 아래 Snapshot 날짜
# JDK 메이저의 정본은 build-logic 의 typen.unit-test(단위 테스트 JVM 의 toolchain)다. FROM 의 판은 그 사본이라 바꿀 때 함께
# 맞춘다 — 어긋나면 toolchain 이 맞는 JDK 를 찾지 못해 테스트 전에 빌드가 멈춘다(자동 내려받기가 없다).
FROM eclipse-temurin:25.0.5.1_2-jdk-noble@sha256:4b8048a40721206a8880e8cd3a6a699fb3d94be4afb5c8ff587bbd8b303149a1

ARG NDK_VERSION
ARG COMPILE_SDK
ARG BUILD_TOOLS
ARG CARGO_NDK_VERSION
RUN test -n "$NDK_VERSION" && test -n "$COMPILE_SDK" && test -n "$BUILD_TOOLS" && test -n "$CARGO_NDK_VERSION"

ENV LANG=C.UTF-8 TZ=UTC
SHELL ["/bin/bash", "-o", "pipefail", "-c"]

# OS 패키지 — 날짜를 고정한 Ubuntu snapshot 에서 받는다(apt 는 snapshot 의 판만 후보로 쓴다). snapshot 서버는 이따금 503 을 돌려주므로
# 받기를 다시 시도한다. gcc · libc6-dev 는 Rust 호스트 빌드의 링커, git 은 저장소를 읽는 검사(문서 게이트 · ADR 원장 · 단위 테스트
# 하나)가 쓴다
RUN sed -i '/^Types:/a Snapshot: 20261229T000000Z' /etc/apt/sources.list.d/ubuntu.sources \
 && apt-get -o Acquire::Retries=10 update \
 && apt-get -o Acquire::Retries=10 install -y --no-install-recommends ca-certificates curl gcc git libc6-dev python3 unzip \
 && rm -rf /var/lib/apt/lists/*

# 마운트한 저장소의 소유자 표시는 docker 엔진마다 다르다(rootless · rootful · Docker Desktop) — 컨테이너 안에서만 소유자 검사를 끈다
RUN git config --system --add safe.directory '*'

# Android SDK — cmdline-tools 는 설치에만 쓰고 지운다. 구성 요소의 무결성은 sdkmanager 가 Google 저장소 목록의 checksum 으로 본다.
# platform-tools 는 빌드가 늘 찾는 구성 요소다(없으면 AGP 가 빌드마다 받는다). sdkmanager 는 그 최신 판만 받으므로 판은 이 층을 빌드한
# 때의 것이다. 설치를 마치면 라이선스 수락 기록을 지운다 — 빌드가 이미지에 없는 구성 요소를 찾으면 AGP 가 몰래 받지 않고(수락 기록
# 없이는 받지 않는다) 실패한다
RUN curl -fsSL -o /tmp/cmdline-tools.zip https://dl.google.com/android/repository/commandlinetools-linux-17093898_latest.zip \
 && echo "c71a5ad028f8cd0ed744b0876beb0007f93d082a7ba3e215685bb2b6420da9d3  /tmp/cmdline-tools.zip" | sha256sum -c - \
 && unzip -q /tmp/cmdline-tools.zip -d /tmp/android \
 && { yes || true; } | /tmp/android/cmdline-tools/bin/sdkmanager --sdk_root=/opt/android-sdk --licenses > /dev/null \
 && /tmp/android/cmdline-tools/bin/sdkmanager --sdk_root=/opt/android-sdk \
      "platforms;android-${COMPILE_SDK}" "build-tools;${BUILD_TOOLS}" "ndk;${NDK_VERSION}" platform-tools \
 && rm -rf /tmp/cmdline-tools.zip /tmp/android /root/.android /opt/android-sdk/licenses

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
 && /opt/cargo/bin/rustup toolchain install \
 && /opt/cargo/bin/cargo install cargo-ndk --version "${CARGO_NDK_VERSION}" --locked \
 && rm -rf /opt/cargo/registry /opt/cargo/git

# 실행 환경 — 쓰기는 run.sh 가 마운트하는 /cache(호스트 폴더)에만 한다
# - CARGO_HOME: crate registry 를 캐시에. rustup proxy 와 cargo-ndk 는 /opt/cargo/bin 에 있다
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
