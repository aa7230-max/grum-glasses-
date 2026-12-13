#!/usr/bin/env bash
# 구름 안경 한 번에 업데이트 (Termux / 폰 클로드용)
# 미리: 무선 디버깅 켜기. 페어링은 처음 한 번만 (adb pair localhost:포트 코드).
# 쓰는 법: bash grum-update.sh          (연결 포트를 자동으로 찾아요)
#          bash grum-update.sh 41234    (찾지 못하면 무선 디버깅 첫 화면의 포트를 넣어요)
# 시험 브랜치 빌드: BRANCH=dev/muse-home-ui bash grum-update.sh  (기본은 main)
set -euo pipefail
REPO="aa7230-max/grum-glasses-"
ART="grum-eyes-apk"
PKG="com.seacat.grumeyes"
DIR="$HOME/grum-eyes-latest"

if ! adb devices | grep -qw device; then
  PORT="${1:-}"
  if [ -z "$PORT" ]; then
    PORT=$(adb mdns services 2>/dev/null | awk '/_adb-tls-connect/ {print $NF}' | sed 's/.*://' | head -1 || true)
  fi
  [ -n "$PORT" ] || { echo "연결 포트를 못 찾았어요. 무선 디버깅 첫 화면의 포트로: bash grum-update.sh 포트"; exit 1; }
  adb connect "localhost:$PORT"
fi

BRANCH="${BRANCH:-main}"
RUN=$(gh run list -R "$REPO" -w "Build Grum Glasses APK" -b "$BRANCH" -s success -L 1 --json databaseId --jq '.[0].databaseId')
echo "$BRANCH 최신 성공 빌드: $RUN"
rm -rf "$DIR"
gh run download "$RUN" -R "$REPO" -n "$ART" -D "$DIR"
adb install -r "$DIR"/*.apk
adb shell dumpsys package "$PKG" | grep -m1 versionName
echo "끝났어요. 무선 디버깅은 꺼 두세요."
