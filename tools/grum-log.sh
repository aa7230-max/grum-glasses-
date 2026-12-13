#!/usr/bin/env bash
# 안경 문제 기록 모으기: 안경을 불러서 문제가 난 직후에 실행 → ~/grum-log.txt
adb logcat -d -v time -s DeviceNotify AiQuestionForeground SpokenSystemTurn HeyCyanGate HeyCyanAuthRaw AutoPair GrumLive GeminiLive DataDownload > "$HOME/grum-log.txt"
echo "저장: $HOME/grum-log.txt ($(wc -l < "$HOME/grum-log.txt")줄)"
