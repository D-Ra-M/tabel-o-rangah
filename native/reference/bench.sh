#!/bin/bash
set -eu
stdlib=$(find "${GRADLE_USER_HOME:-$HOME/.gradle}"/caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-stdlib/2.1.10 -name '*.jar' | head -1)
"$JAVA_HOME/bin/java" -Xmx256m -cp "${RANK_CLASSES:-app/build/tmp/kotlin-classes/debug}:$stdlib" reference/RankBench.java
