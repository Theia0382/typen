#!/usr/bin/env bash
# 표준 개발 환경에서 명령 하나를 돌린다 — 쓰는 법과 지원 범위는 CONTRIBUTING.md §1.
#
#   tools/dev-env/run.sh <명령> [인자...]      예: tools/dev-env/run.sh ./gradlew test
#
# 실행마다 tools/dev-env/Dockerfile 로 이미지를 빌드하고(정의가 그대로면 layer 캐시로 곧 끝난다) 그 이미지 ID 로 컨테이너를 띄운다.
# 저장소는 호스트와 같은 절대 경로로 마운트한다. worktree 면 .git 파일이 가리키는 git 공통 폴더도 같은 경로로 함께 마운트한다.
#
# 컨테이너에 넣는 표지 TYPEN_DEV_ENV — 값과 뜻의 정본은 여기다(build-logic 의 DevEnv.kt 와 렌더 기준 테스트가 읽는다):
#   standard  docker 엔진이 x86_64 라 이미지가 에뮬레이션 없이 돈다. 렌더 기준 그림을 다시 쓸 수 있는 환경은 이것뿐이다
#   emulated  엔진이 다른 CPU 구조(Apple Silicon 등)라 amd64 이미지를 에뮬레이션으로 돌린다. 이 환경의 화소는 재지 않았다
#
# 환경 변수:
#   TYPEN_DEV_ENV_CACHE        Gradle 사용자 폴더 · crate registry · 홈을 둘 호스트 폴더 (기본 ${XDG_CACHE_HOME:-~/.cache}/typen-dev-env)
#   TYPEN_DEV_ENV_TARGET       이미지 단계 — full(기본, 앱 빌드에 NDK 가 든다) · test(NDK 없음 — 단위 테스트만 돌리는 CI job 이
#                              받고 적재하는 크기를 줄인다). 단계의 내용은 tools/dev-env/Dockerfile 머리 주석
#   TYPEN_DEV_ENV_BUILD_FLAGS  docker buildx build 에 덧붙일 선택지 — CI 가 layer 캐시를 넘긴다. 공백으로 나눠 읽으므로 선택지 하나의
#                              값 안에 공백 · 따옴표를 넣지 않는다
set -euo pipefail

if [ $# -eq 0 ]; then
  echo "사용법: $0 <명령> [인자...]" >&2
  exit 2
fi

# git 이 내는 경로는 심볼릭 링크를 푼 실제 경로다 — 비교 · 마운트하는 다른 경로도 실제 경로(pwd -P)로 맞춘다
root="$(git rev-parse --show-toplevel)"
common="$(git rev-parse --path-format=absolute --git-common-dir)"
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)"
workdir="$(pwd -P)"
if [ "$here" != "$root/tools/dev-env" ]; then
  echo "이 스크립트는 지금 폴더의 저장소($root) 안의 것을 부른다: $root/tools/dev-env/run.sh" >&2
  exit 2
fi

# 이미지 — 도구 판은 버전 카탈로그에서 읽는다
target="${TYPEN_DEV_ENV_TARGET:-full}"
case "$target" in
  test | full) ;;
  *)
    echo "TYPEN_DEV_ENV_TARGET 은 test · full 중 하나다: $target" >&2
    exit 2
    ;;
esac
ndk="$("$here/catalog-version.sh" ndk)"
compile_sdk="$("$here/catalog-version.sh" compileSdk)"
build_tools="$("$here/catalog-version.sh" buildTools)"
cargo_ndk="$("$here/catalog-version.sh" cargoNdk)"
read -r -a build_flags <<< "${TYPEN_DEV_ENV_BUILD_FLAGS:-}"
iidfile="$(mktemp)"
trap 'rm -f "$iidfile"' EXIT
docker buildx build --platform linux/amd64 --load --iidfile "$iidfile" \
  -f "$here/Dockerfile" --target "$target" \
  --build-arg NDK_VERSION="$ndk" \
  --build-arg COMPILE_SDK="$compile_sdk" \
  --build-arg BUILD_TOOLS="$build_tools" \
  --build-arg CARGO_NDK_VERSION="$cargo_ndk" \
  ${build_flags[@]+"${build_flags[@]}"} \
  "$root" >&2
image="$(cat "$iidfile")"
rm -f "$iidfile"

# 표지 — docker info 의 값은 변수에 먼저 받는다(실패하면 set -e 가 멈춘다)
arch="$(docker info --format '{{.Architecture}}')"
if [ "$arch" = x86_64 ]; then
  marker=standard
else
  marker=emulated
fi

# 실행 사용자 — rootless 엔진은 컨테이너의 root 가 호스트 사용자로 매핑된다. 그 밖의 엔진은 호스트 사용자의 uid · gid 로 돈다
user=()
security="$(docker info --format '{{json .SecurityOptions}}')"
case "$security" in
  *rootless*) ;;
  *) user=(--user "$(id -u):$(id -g)") ;;
esac

# 캐시 — 호스트 폴더라 어느 엔진에서도 실행 사용자가 쓸 수 있다
cache="${TYPEN_DEV_ENV_CACHE:-${XDG_CACHE_HOME:-$HOME/.cache}/typen-dev-env}"
mkdir -p "$cache/home" "$cache/gradle" "$cache/cargo"

mounts=(-v "$root:$root" -v "$cache:/cache")
case "$common/" in
  "$root"/*) ;;
  *) mounts+=(-v "$common:$common") ;;
esac
# local.properties 의 sdk.dir 은 호스트 경로라 컨테이너에 없다. AGP 는 ANDROID_HOME 보다 그 값을 먼저 쓰므로 이미지의 SDK 를 가리키는
# 파일로 가린다
if [ -f "$root/local.properties" ]; then
  printf 'sdk.dir=/opt/android-sdk\n' > "$cache/local.properties"
  mounts+=(-v "$cache/local.properties:$root/local.properties:ro")
fi

tty=()
if [ -t 0 ] && [ -t 1 ]; then
  tty=(-it)
fi

exec docker run --rm --init --platform linux/amd64 \
  -e TYPEN_DEV_ENV="$marker" \
  -w "$workdir" \
  "${mounts[@]}" \
  ${user[@]+"${user[@]}"} \
  ${tty[@]+"${tty[@]}"} \
  "$image" "$@"
