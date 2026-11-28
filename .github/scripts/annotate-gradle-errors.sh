#!/usr/bin/env bash
# Turns the important lines of Gradle log files into GitHub error annotations, so build
# failures are visible on the run page and through the public API without opening raw logs.
# Usage: annotate-gradle-errors.sh <log-file>...
set -u

for log in "$@"; do
  [ -f "$log" ] || continue

  # Kotlin compiler errors, Gradle failure summaries, Room/KSP and test failures.
  lines=$(grep -E '^e: |^w: .*Unresolved|error:|FAILURE:|What went wrong|Execution failed|Could not |> Task .* FAILED|FAILED$|AssertionError|Unresolved reference|Missing class|missing_rules|R8:|-dontwarn|Cannot access|Type mismatch|No value passed' "$log" \
    | grep -v '^w: ' | head -n 60)

  if [ -z "$lines" ]; then
    # Nothing recognisable: only worth reporting if this Gradle run actually failed.
    grep -q 'BUILD FAILED' "$log" || continue
    lines=$(tail -n 40 "$log")
  fi

  # Workflow commands need %, CR and LF escaped inside the message.
  msg=${lines//'%'/'%25'}
  msg=${msg//$'\r'/'%0D'}
  msg=${msg//$'\n'/'%0A'}

  echo "::error title=Gradle problems in $(basename "$log")::${msg:0:60000}"
done
