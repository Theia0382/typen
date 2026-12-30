#!/usr/bin/env bash
# 버전 카탈로그(gradle/libs.versions.toml)의 판 값 하나를 출력한다 — 카탈로그를 읽는 규칙의 정본이다.
# tools/dev-env/run.sh(이미지에 설치할 판)와 CI 의 캐시 키가 부른다.
#
#   tools/dev-env/catalog-version.sh <키>      예: tools/dev-env/catalog-version.sh ndk
set -euo pipefail

if [ $# -ne 1 ]; then
  echo "사용법: $0 <키>" >&2
  exit 2
fi
catalog="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)/gradle/libs.versions.toml"

# `<키> = "<값>"` 꼴의 줄만 읽는다. 카탈로그는 CRLF 파일이라 줄 끝의 \r 을 지운다
value="$(sed -n "s/^$1 = \"\([^\"]*\)\".*/\1/p" "$catalog" | tr -d '\r')"
if [ -z "$value" ] || [ "$(printf '%s\n' "$value" | wc -l)" -ne 1 ]; then
  echo "버전 카탈로그에 판이 하나로 있지 않다: $1" >&2
  exit 1
fi
printf '%s\n' "$value"
