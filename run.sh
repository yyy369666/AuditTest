#!/usr/bin/env bash
set -euo pipefail
mkdir -p build
JAR=build/junit.jar
if [[ ! -f $JAR ]]; then
  curl -fsSL https://repo.maven.apache.org/maven2/org/junit/platform/junit-platform-console-standalone/1.11.4/junit-platform-console-standalone-1.11.4.jar -o "$JAR"
fi
echo "b016ef6b1c3454d6d7c2c88ce081dabf289699686af6622d6e4e2e1b54b4a2fc  $JAR" | sha256sum -c -
javac -encoding UTF-8 -cp "$JAR" -d build AuditTest.java
java -jar "$JAR" execute -cp build -c AuditTest --reports-dir build/results
