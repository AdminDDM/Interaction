#!/usr/bin/env bash
set -euo pipefail
server=$(realpath "${1:?Expanded Folia 1.20.1 server directory required}")
javac=${JAVA_HOME:+$JAVA_HOME/bin/}javac; jar=${JAVA_HOME:+$JAVA_HOME/bin/}jar
cd "$(dirname "$0")"
rm -rf build/classes; mkdir -p build/classes dist
classpath=$(find "$server/versions" "$server/libraries" -name '*.jar' | paste -sd:)
"$javac" --release 17 -proc:none -cp "$classpath" -d build/classes $(find src/main/java ../shared/src/main/java -name '*.java')
cp -r src/main/resources/* build/classes/
mkdir -p build/classes/assets/interaction/lang
cp ../src/main/resources/assets/interaction/lang/*.json build/classes/assets/interaction/lang/
"$jar" cf dist/interaction-folia-1.2.1-universal.jar -C build/classes . -C .. LICENSE
