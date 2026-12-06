#!/usr/bin/env bash
# CI, pull requests: the number and the artifact name of the pull request's APK. See release.yml and README.md.
#   LAST: the latest release's tag (empty when there is none, otherwise fetched); PR: the pull request's number.
# Writes number=<N> and artifact=<name> to $GITHUB_OUTPUT. An empty number builds without -PrBuild (1.0.0,
# versionCode 1); an empty artifact means the APK is not uploaded.
#
# The APK carries the latest release's number (1.0.N, versionCode N), so it installs over the release and keeps its
# data. Not when its database version differs from the release's: installed over the release, it would migrate the
# owner's database, and a release without this exact schema (another pull request merged first, a review round
# changed it, its migration was renumbered) could then never open it again. Those are tried as the dev build.
# Before the first release there is nothing to go over: the APK is 1.0.0 and is uploaded.
set -euo pipefail
: "${PR:?the pull request number}" "${GITHUB_OUTPUT:?}"

db=app/src/main/java/com/santiifm/milou/data/local/MilouDatabase.kt
# The first `version = N` in MilouDatabase.kt, @Database's.
db_version() { sed -n '/^[[:space:]]*version[[:space:]]*=[[:space:]]*[0-9]/{s/^[^0-9]*\([0-9][0-9]*\).*$/\1/p;q;}'; }

if [ -z "${LAST:-}" ]; then
  echo "No release yet: the APK is 1.0.0 (versionCode 1)."
  { echo "number="; echo "artifact=retro-store-pr-$PR"; } >> "$GITHUB_OUTPUT"
  exit 0
fi
number=$(printf '%s' "$LAST" | sed -n 's/^1\.0\.\([0-9][0-9]*\)$/\1/p')
if [ -z "$number" ]; then
  echo "::warning::The latest release, '$LAST', isn't tagged 1.0.N, so this APK is 1.0.0 (versionCode 1), can't go over it and is not uploaded. The tests still run."
  { echo "number="; echo "artifact="; } >> "$GITHUB_OUTPUT"
  exit 0
fi
echo "number=$number" >> "$GITHUB_OUTPUT"

ours=$(db_version < "$db")
theirs=$( (git show "$LAST:$db" 2>/dev/null || true) | db_version)
if [ -z "$ours" ] || [ "$ours" != "$theirs" ]; then
  echo "::warning::This pull request's database is v${ours:-?} and $LAST's is v${theirs:-?}, so its APK is not uploaded: installed over the release it would migrate the owner's database, and a release without this exact schema could never open it again. Try it as the dev build (io.github.rakkateichou.retrostore.dev, from ./gradlew :app:assembleDebug), which has its own database."
  echo "artifact=" >> "$GITHUB_OUTPUT"
  exit 0
fi
echo "database v$ours, like $LAST"
echo "artifact=retro-store-pr-$PR-$LAST" >> "$GITHUB_OUTPUT"
