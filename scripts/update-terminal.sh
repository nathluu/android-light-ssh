#!/usr/bin/env bash
# Maintains the vendored Termux terminal code in terminal/ (DESIGN.md §6.2.1).
#
#   scripts/update-terminal.sh apply <tag>   pristine upstream at <tag> + terminal/patches/*.patch -> terminal/src
#   scripts/update-terminal.sh check         re-apply the pinned tag; fails if terminal/src differs from HEAD
#   scripts/update-terminal.sh diff          print pristine(pinned tag) -> current terminal/src as one patch
#
# `apply` stages terminal/ in the git index (git apply --3way needs that). Review, then commit.
set -euo pipefail
ROOT=$(git rev-parse --show-toplevel)
cd "$ROOT"
UPSTREAM_URL=https://github.com/termux/termux-app.git
T=terminal
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

pinned_tag() { sed -n 's/^- Tag: `\(.*\)`$/\1/p' "$T/UPSTREAM.md"; }

fetch() { # $1 tag -> clones into $WORK/up
  git clone -q --depth 1 --branch "$1" "$UPSTREAM_URL" "$WORK/up" 2>/dev/null
}

# Copies the upstream files we vendor into $1 (a terminal/ module dir). Nothing else is copied:
# no jni/, no build.gradle, no manifests.
pristine_into() {
  local out=$1 up=$WORK/up
  mkdir -p "$out/src/main/java" "$out/src/main/res" "$out/src/test/java"
  cp -R "$up/terminal-emulator/src/main/java/." "$out/src/main/java/"
  cp -R "$up/terminal-view/src/main/java/." "$out/src/main/java/"
  cp -R "$up/terminal-view/src/main/res/." "$out/src/main/res/"
  cp -R "$up/terminal-emulator/src/test/java/." "$out/src/test/java/"
}

cmd_apply() {
  local tag=${1:?usage: apply <tag>}
  fetch "$tag"
  local sha; sha=$(git -C "$WORK/up" rev-parse HEAD)
  rm -rf "$T/src"
  pristine_into "$T"
  cp "$WORK/up/LICENSE.md" "$T/UPSTREAM-LICENSE.md"
  git add -A "$T/src" "$T/UPSTREAM-LICENSE.md"   # pristine blobs in the index so --3way can merge
  for p in "$T"/patches/*.patch; do
    [ -e "$p" ] || continue
    echo "applying $(basename "$p")"
    git apply --3way "$p" || { echo "PATCH FAILED: $p — resolve conflicts in $T/src, then regenerate it (see DESIGN.md §6.2.1)" >&2; exit 1; }
  done
  cat > "$T/UPSTREAM.md" <<MD
# Upstream

Vendored by \`scripts/update-terminal.sh\`. Do not edit \`src/\` by hand (DESIGN.md §6.2.1).

- Repository: $UPSTREAM_URL
- Tag: \`$tag\`
- Commit: \`$sha\`
- Imported: $(date -u +%Y-%m-%d)
- Copied paths: \`terminal-emulator/src/main/java\`, \`terminal-view/src/main/java\`,
  \`terminal-view/src/main/res\`, \`terminal-emulator/src/test/java\`
- Patches: $(ls "$T/patches" | tr '\n' ' ')

## License

\`terminal-emulator\` and \`terminal-view\` are Apache-2.0 (derived from Jack Palevich's Terminal
Emulator for Android); the rest of termux-app is GPLv3. Upstream's \`LICENSE.md\` is kept verbatim
in \`UPSTREAM-LICENSE.md\`. This project (GPLv3) can include Apache-2.0 code.
MD
  git add -A "$T"
  echo "terminal/ now at $tag ($sha). Run: ./gradlew :terminal:testDebugUnitTest :app:assembleDebug"
}

cmd_check() {
  cmd_apply "$(pinned_tag)" >/dev/null
  # Ignore the import date line; everything else must match HEAD exactly.
  if git diff --cached --quiet HEAD -- "$T/src" "$T/UPSTREAM-LICENSE.md"; then
    git reset -q HEAD -- "$T" && git checkout -q HEAD -- "$T"
    echo "OK: terminal/src matches pristine $(pinned_tag) + patches"
  else
    git diff --cached --stat HEAD -- "$T/src"
    echo "MISMATCH: terminal/src was edited outside the patch series" >&2
    exit 1
  fi
}

cmd_diff() {
  fetch "$(pinned_tag)"
  mkdir -p "$WORK/pristine" "$WORK/current"
  pristine_into "$WORK/pristine"
  cp -R "$T/src" "$WORK/current/"
  (cd "$WORK" && git diff --no-index --full-index pristine/src current/src || true) |
    sed -E -e 's#(a|b)/(pristine|current)/src/#\1/terminal/src/#g' -e 's# (pristine|current)/src/# terminal/src/#g'
}

case "${1:-}" in
  apply) shift; cmd_apply "$@" ;;
  check) cmd_check ;;
  diff) cmd_diff ;;
  *) sed -n '2,9p' "$0"; exit 2 ;;
esac
