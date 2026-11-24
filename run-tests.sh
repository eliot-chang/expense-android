#!/bin/bash
set -euo pipefail

project="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
studio_java="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
if [[ -z "${JAVA_HOME:-}" && -x "$studio_java/bin/javac" ]]; then
    export JAVA_HOME="$studio_java"
fi
java_bin="${JAVA_HOME:+$JAVA_HOME/bin/}"

tmp="$(mktemp -d "${TMPDIR:-/tmp}/accountbook-tests.XXXXXX")"
trap 'rm -rf "$tmp"' EXIT

"${java_bin}javac" --release 8 -encoding UTF-8 -d "$tmp" \
    "$project"/tests/shim/org/json/*.java \
    "$project/app/src/main/java/com/eliot/accountbook/AmountCalculation.java" \
    "$project/app/src/main/java/com/eliot/accountbook/BackupArchive.java" \
    "$project/app/src/main/java/com/eliot/accountbook/Category.java" \
    "$project/app/src/main/java/com/eliot/accountbook/Currencies.java" \
    "$project/app/src/main/java/com/eliot/accountbook/Entry.java" \
    "$project/app/src/main/java/com/eliot/accountbook/Frankfurter.java" \
    "$project/app/src/main/java/com/eliot/accountbook/FxQuote.java" \
    "$project/app/src/main/java/com/eliot/accountbook/MonthlySummary.java" \
    "$project/app/src/main/java/com/eliot/accountbook/PiggyCsv.java" \
    "$project/tests/AccountBookTests.java"

"${java_bin}java" -cp "$tmp" com.eliot.accountbook.AccountBookTests
