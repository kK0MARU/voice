#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
TMP=$(mktemp -d); trap 'rm -rf "$TMP"' EXIT
javac -encoding UTF-8 -d "$TMP" app/src/main/java/ru/voiceflow/Command.java app/src/main/java/ru/voiceflow/SessionRules.java tests/CommandTest.java tests/SessionRulesTest.java tests/ParseJava.java
java -cp "$TMP" CommandTest
java -cp "$TMP" SessionRulesTest
java -cp "$TMP" ParseJava app/src/main/java/ru/voiceflow/*.java

