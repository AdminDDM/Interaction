#!/usr/bin/env bash
set -euo pipefail
server=$(realpath "${1:?Expanded Folia 1.20.1 server directory required}")
javac=${JAVA_HOME:+$JAVA_HOME/bin/}javac; jar=${JAVA_HOME:+$JAVA_HOME/bin/}jar
cd "$(dirname "$0")"
mkdir -p classes
cp=$(find "$server/versions" "$server/libraries" -name '*.jar' | paste -sd:)
"$javac" --release 17 -proc:none -cp "$cp" -d classes InteractionQA.java
printf 'name: InteractionQA\nversion: 1\nmain: qa.InteractionQA\napi-version: "1.20"\nfolia-supported: true\ncommands:\n  interactionqa: {}\n' > classes/plugin.yml
"$jar" cf InteractionQA.jar -C classes .
