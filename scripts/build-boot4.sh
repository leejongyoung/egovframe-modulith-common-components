#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

boot=${1:-4.2.1}
if (($#)); then shift; fi
if (($# == 0)); then set -- verify; fi
case "$boot" in
    4.1.4) modulith=2.1.3 ;;
    4.2.1) modulith=2.2.0 ;;
    *) echo 'Boot 4.1.4 또는 4.2.1을 선택하세요.' >&2; exit 2 ;;
esac

# 두 부모의 SNAPSHOT 좌표가 같으므로 Maven 저장소를 버전별로 분리합니다.
repo="${EGOV_MAVEN_CACHE:-$HOME/.m2/egovframe-modulith}/$boot"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
revision=$(<scripts/boot4-runtime.ref)
git init -q "$work/runtime"
git -C "$work/runtime" fetch -q --depth=1 https://github.com/leejongyoung/egovframe-runtime.git "$revision"
git -C "$work/runtime" checkout -q --detach "$revision"
reactor="$work/runtime/Boot"
if [[ $boot == 4.1.4 ]]; then
    # 실행환경의 비교용 부모(Boot, Cloud, AI, springdoc)를 그대로 사용합니다.
    mkdir "$work/baseline"
    (cd "$reactor" && python3 -c 'from pathlib import Path; from verify import baseline; baseline(Path("../../baseline"))')
    reactor="$work/baseline/Boot"
fi

mvn -B -ntp -Dmaven.repo.local="$repo" -f "$reactor/pom.xml" \
    -pl :egovframe-boot-starter-security,:egovframe-boot-starter-crypto -am install
mvn -B -ntp -Dmaven.repo.local="$repo" -Dspring-modulith.version="$modulith" clean "$@"
