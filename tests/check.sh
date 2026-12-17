#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
TMP=$(mktemp -d); trap 'rm -rf "$TMP"' EXIT
javac -encoding UTF-8 -d "$TMP" app/src/main/java/ru/voiceflow/{Command,SessionRules,SessionFlow,SessionAudio,DirectRules,NativeCapturePlan,NativeUiRules}.java tests/{CommandTest,SessionRulesTest,SessionFlowTest,SessionAudioTest,DirectRulesTest,NativeCapturePlanTest,NativeUiRulesTest,ParseJava}.java
java -cp "$TMP" CommandTest
java -cp "$TMP" ru.voiceflow.SessionRulesTest
java -cp "$TMP" ru.voiceflow.SessionFlowTest
java -cp "$TMP" ru.voiceflow.SessionAudioTest
java -cp "$TMP" ru.voiceflow.DirectRulesTest
java -cp "$TMP" ru.voiceflow.NativeCapturePlanTest
java -cp "$TMP" ru.voiceflow.NativeUiRulesTest
java -cp "$TMP" ParseJava app/src/main/java/ru/voiceflow/*.java
