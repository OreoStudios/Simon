#!/usr/bin/env bash
# Builds data/knowledge.jsonl.gz and data/code.jsonl.gz from a SmartMenus checkout. Run it for every SmartMenus release.
# Usage: scripts/index.sh <SmartMenus checkout>
set -euo pipefail
checkout=$(cd "$1" && { pwd -W 2>/dev/null || pwd; })
cd "$(dirname "$0")/.."
resources="$checkout/src/main/resources"
# knowledge/ was checked by hand against the version in it. Read it again when SmartMenus changes.
published=("knowledge" "$checkout/README.md" "$checkout/docs/native-dialogs.md" "$checkout/docs/releases" "$resources/guis"
  "$resources/item_upgrades" "$resources/config.yml" "$resources/lang.yml" "$resources/plugin.yml")
export SIMON_INDEX_PUBLISHED=$(IFS=,; echo "${published[*]}")
export SIMON_INDEX_SOURCE="$checkout/src/main/java"
# README sections whose examples or commands do not work in 4.0 (text actions, value: on PERMISSION, /smartmenus list), or are not for server owners.
export SIMON_INDEX_OUTDATED="SmartMenus > (Commands|Features|Basic GUI Example|Full-Screen GUI.*|Conditions Example|Building|SmartMenus .* architecture|For plugin developers.*)"
export SIMON_INDEX_VERSION=$(sed -n 's:^    <version>\([0-9][^<]*\)</version>.*:\1:p' "$checkout/pom.xml" | head -1)
exec "${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar target/simon-0.1.0-SNAPSHOT.jar --spring.profiles.active=index
