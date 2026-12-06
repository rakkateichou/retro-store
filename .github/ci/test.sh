#!/usr/bin/env bash
# Tests for pr-apk.sh and check-schemas.sh, each case in a scratch repository, and checks of the workflows' steps:
# bash .github/ci/test.sh
set -uo pipefail
here=$(cd "$(dirname "$0")" && pwd)
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
failures=0
db=app/src/main/java/com/santiifm/milou/data/local/MilouDatabase.kt
schema=app/schemas/com.santiifm.milou.data.local.MilouDatabase

fail() { echo "FAIL $case: $*"; failures=$((failures + 1)); }
pass() { echo "ok   $case"; }

# A repository with the app's layout at database version 4, its 4.json committed.
repo() {
  dir="$scratch/$1"
  git init -q "$dir"
  cd "$dir" || exit 1
  git config user.name test; git config user.email test@example.com; git config core.autocrlf false
  mkdir -p "$(dirname "$db")" "$schema"
  set_version 4
  echo '{"version": 4, "identityHash": "17e75ea5"}' > "$schema/4.json"
  git add -A; git commit -qm v4
}
set_version() { printf '@Database(\n    entities = [],\n    version = %s,\n    exportSchema = true\n)\n' "$1" > "$db"; }
commit() { git add -A; git commit -qm "$1"; }
release() { git tag "$1"; }

# Runs pr-apk.sh with LAST=$1 and sets $out (its log) and $outputs (what it wrote to GITHUB_OUTPUT).
pr_apk() {
  : > "$scratch/outputs"
  out=$(LAST=$1 PR=7 GITHUB_OUTPUT="$scratch/outputs" bash "$here/pr-apk.sh" 2>&1) || fail "exit $?: $out"
  outputs=$(cat "$scratch/outputs")
}
expect_outputs() { [ "$outputs" = "$(printf 'number=%s\nartifact=%s' "$1" "$2")" ] || fail "outputs: $outputs"; }
# Runs check-schemas.sh with LAST=$1; expect_schemas pass|fail.
expect_schemas() {
  out=$(LAST=$1 bash "$here/check-schemas.sh" 2>&1); code=$?
  case $2 in
    pass) [ $code = 0 ] || fail "should pass: $out" ;;
    fail) [ $code != 0 ] || fail "should fail: $out" ;;
  esac
}
case="pr-apk: the database is the release's: the APK goes over it"
before=$failures
repo same; release 1.0.14; echo x > other.kt; commit change
pr_apk 1.0.14; expect_outputs 14 retro-store-pr-7-1.0.14
[ $failures = "$before" ] && pass

case="pr-apk: a new database version: number, no artifact, a warning"
before=$failures
repo bumped; release 1.0.14; set_version 5; commit v5
pr_apk 1.0.14; expect_outputs 14 ""
grep -q '::warning::.*database is v5 and 1.0.14.s is v4' <<< "$out" || fail "no warning: $out"
[ $failures = "$before" ] && pass

case="pr-apk: an older database version than the release's: no artifact"
before=$failures
repo older; set_version 5; commit v5; release 1.0.15; git checkout -q HEAD~1
pr_apk 1.0.15; expect_outputs 15 ""
[ $failures = "$before" ] && pass

case="pr-apk: the release's tag can't be read: no artifact"
before=$failures
repo untagged
pr_apk 1.0.14; expect_outputs 14 ""
[ $failures = "$before" ] && pass

case="pr-apk: no release yet: 1.0.0, uploaded"
before=$failures
repo none
pr_apk ""; expect_outputs "" retro-store-pr-7
[ $failures = "$before" ] && pass

case="pr-apk: a release not tagged 1.0.N (Milou r's): no number, no artifact, a warning"
before=$failures
repo foreign; release 1.0.5-r.14
pr_apk 1.0.5-r.14; expect_outputs "" ""
grep -q "::warning::.*isn't tagged 1.0.N" <<< "$out" || fail "no warning: $out"
[ $failures = "$before" ] && pass

case="schemas: committed and as released"
before=$failures
repo clean; release 1.0.15
expect_schemas 1.0.15 pass
expect_schemas "" pass
[ $failures = "$before" ] && pass

case="schemas: the latest release has none yet"
before=$failures
repo first; git rm -rq app/schemas; commit "no schemas"; release 1.0.14
git checkout -q HEAD~1
expect_schemas 1.0.14 pass
[ $failures = "$before" ] && pass

case="schemas: the build rewrote a committed schema (an entity changed without a new version)"
before=$failures
repo rewritten; release 1.0.15
echo '{"version": 4, "identityHash": "79b3f4e7"}' > "$schema/4.json"
expect_schemas 1.0.15 fail
expect_schemas "" fail
[ $failures = "$before" ] && pass

case="schemas: a new version's schema isn't committed"
before=$failures
repo uncommitted; release 1.0.15; set_version 5; commit v5
echo '{"version": 5}' > "$schema/5.json"
expect_schemas 1.0.15 fail
[ $failures = "$before" ] && pass

case="schemas: a new version, committed"
before=$failures
repo new; release 1.0.15; set_version 5; echo '{"version": 5}' > "$schema/5.json"; commit v5
expect_schemas 1.0.15 pass
[ $failures = "$before" ] && pass

case="schemas: a released schema edited in place and committed"
before=$failures
repo edited; set_version 5; echo '{"version": 5, "identityHash": "1aa206e7"}' > "$schema/5.json"; commit v5
release 1.0.15
echo '{"version": 5, "identityHash": "b864ebbc"}' > "$schema/5.json"; commit "v5 again"
expect_schemas 1.0.15 fail
expect_schemas "" pass
[ $failures = "$before" ] && pass

case="schemas: a released schema deleted"
before=$failures
repo deleted; release 1.0.15; git rm -q "$schema/4.json"; commit "no 4.json"
expect_schemas 1.0.15 fail
[ $failures = "$before" ] && pass

# Prints the step named $2 of the workflow $1, from its "- name:" line to the next step's.
step() {
  awk -v name="- name: $2" '{ sub(/$/, ""); line = $0; sub(/^ +/, "", line) }
    line == name { found = 1; print; next }
    found && line ~ /^- name:/ { exit }
    found { print }' "$here/../workflows/$1"
}

# The index builder compiles the app's core/media and PlatformCatalog.kt: a change to them that breaks it would
# otherwise fail only the Monday run, which then publishes nothing and devices keep the old index.
case="workflows: pull requests and releases test the media index builder"
if step release.yml "Test and build" | grep -q '^ *\./gradlew -p tools/media-index test$'; then pass
else fail "release.yml's Test and build step doesn't run ./gradlew -p tools/media-index test"; fi

# A standalone app: nothing fetches, rebases onto or replays onto another repository, and nothing runs on a timer.
case="workflows: the release has no upstream, rebase or schedule"
if grep -qiE 'upstream|rebase|replay|schedule:|cron:' "$here/../workflows/release.yml"; then
  fail "release.yml still mentions: $(grep -niE 'upstream|rebase|replay|schedule:|cron:' "$here/../workflows/release.yml" | head -3)"
else pass; fi

# Every device fetches media-data: a run started by hand on another branch must not replace it.
case="workflows: only the default branch publishes the media index"
if step media-index.yml "Publish on media-data" |
  grep -qF "if: github.ref == format('refs/heads/{0}', github.event.repository.default_branch)"; then pass
else fail "media-index.yml's Publish on media-data step isn't limited to the default branch"; fi

echo
if [ $failures = 0 ]; then echo "all passed"; else echo "$failures failed"; exit 1; fi
