# Folia QA

Use separate local test worlds and official expanded Folia/Paper server runtimes, never production saves. Set `SERVER_CACHE` to a directory of `{folia,paper}-<version>` subdirectories containing the official `server.jar`, `libraries`, `versions`, and `cache`. Set `JAVA_TOOLS` to a directory containing Temurin `jdk-25.0.5.1+2` and `jdk-17.0.17+10-jre`; the runner uses Java 21 from the system JVM path for other versions. Override the paths in the runner for your own machine.

```sh
export SERVER_CACHE=/path/to/official-expanded-servers
export JAVA_TOOLS=/path/to/java-runtimes
export JAVA_HOME="$JAVA_TOOLS/jdk-25.0.5.1+2"
./folia/build.sh "$SERVER_CACHE/folia-1.20.1"
./folia/qa/build.sh "$SERVER_CACHE/folia-1.20.1"
(cd folia/qa && npm ci)
python -u folia/qa/test.py folia 1.20.1 26201
```

The Python TCP client handles modern protocol framing and uses packet IDs extracted from the tested server JAR. The Node minecraft-protocol client handles 1.20.1, 1.20.2 and 1.20.4. Both issue real chat commands and custom payloads, with no synthetic plugin-message events. The test-only InteractionQA helper places players in synthetic test locations and controls walls, visibility, game mode, mounts and region ownership. The production plugin JAR never contains that helper. Five isolated offline-mode clients exercise two independently ticking regions, then reconnect and restart. The QA changes the Love cooldown to 10 seconds for test duration, leaving production defaults unchanged.

See the individual assertion transcripts in `test-results/` and [release verification](../../docs/qa/folia-1.2.1.md).

Run the existing rules regression and the concurrent player storage test separately:

```sh
"$JAVA_HOME/bin/javac" --release 17 -d folia/qa/classes shared/src/main/java/rolano/interaction/rules/ServerIncoming.java shared/src/test/java/rolano/interaction/rules/ServerIncomingTest.java folia/qa/ConcurrentRulesTest.java
"$JAVA_TOOLS/jdk-17.0.17+10-jre/bin/java" -cp folia/qa/classes rolano.interaction.rules.ServerIncomingTest
"$JAVA_TOOLS/jdk-17.0.17+10-jre/bin/java" -cp folia/qa/classes qa.ConcurrentRulesTest
```
