#!/usr/bin/env bash
# Mirror the working tree (tracked files + untracked files that are not ignored)
# to the Windows desktop over the ~/win CIFS mount, so `gradlew runClient` can run
# on Windows while development stays on Linux.
#
#   tools/sync-to-windows.sh [--dry-run] [target-dir]
#
# Default target: ~/win/wangyu/Desktop/chemical-addon.
# Only files listed by this script are ever written or deleted: the target keeps
# its own build/, run/, .gradle/ (they are gitignored, so never in the list).
# Files removed here since the last sync are removed there, using the manifest
# the previous sync left in the target (.sync-manifest).
set -euo pipefail

DRY=0
if [[ "${1:-}" == "--dry-run" ]]; then DRY=1; shift; fi
TARGET="${1:-$HOME/win/wangyu/Desktop/chemical-addon}"
ROOT="$(git -C "$(dirname "$0")/.." rev-parse --show-toplevel)"
MANIFEST="$TARGET/.sync-manifest"

if ! findmnt -T "$(dirname "$TARGET")" -t cifs >/dev/null; then
	echo "target parent $(dirname "$TARGET") is not on the CIFS mount" >&2
	exit 1
fi

cd "$ROOT"
NEW="$(mktemp)"
trap 'rm -f "$NEW"' EXIT
# tracked (minus ones deleted in the working tree) + untracked-not-ignored
git ls-files -z --cached --others --exclude-standard \
	| while IFS= read -r -d '' f; do [[ -f "$f" ]] && printf '%s\n' "$f"; done \
	| sort -u > "$NEW"

STALE=()
if [[ -f "$MANIFEST" ]]; then
	mapfile -t STALE < <(comm -23 <(sort -u "$MANIFEST") "$NEW")
fi

RSYNC=(rsync -rtL --modify-window=2 --files-from="$NEW" --itemize-changes)
if (( DRY )); then
	"${RSYNC[@]}" --dry-run ./ "$TARGET/"
	(( ${#STALE[@]} )) && printf 'would delete: %s\n' "${STALE[@]}"
	echo "dry run: $(wc -l < "$NEW") files, ${#STALE[@]} stale"
	exit 0
fi

mkdir -p "$TARGET"
"${RSYNC[@]}" ./ "$TARGET/" | grep -v '^\.' || true
for f in "${STALE[@]}"; do
	rm -f -- "$TARGET/$f" && echo "deleted $f"
done
cp "$NEW" "$MANIFEST"
echo "synced $(wc -l < "$NEW") files to $TARGET (${#STALE[@]} deleted)"
