#!/usr/bin/env bash
# Points the release links at a new version.
#
#   .github/scripts/sync-docs-version.sh 2.0.11            # old version read from README.md
#   .github/scripts/sync-docs-version.sh 2.0.11 2.0.10     # old version given explicitly
#
# Rewrites, and nothing else:
#   README.md  - the "Version x.y.z" badge, every /releases/ link, the
#                "## Get BBM-Tube x.y.z" heading and packaged filenames such as
#                BBM-Tube-2.0.10.apk or bbm-tube_2.0.10_amd64.deb
#   SECURITY.md  - the example filenames in "Check a download"
#   desktop/packaging/linux/io.github.xskysharma.BBMTube.metainfo.xml
#                - the version and date of the newest <release> entry
#
# Left alone on purpose: prose, screenshot paths and captions, the hand-written
# "What's new in x.y.z" notes and the <release> description, which all need a
# person. Anything still mentioning the old version is reported as a warning.
set -euo pipefail

new="${1:?usage: sync-docs-version.sh <new-version> [old-version]}"
old="${2:-}"

if ! printf '%s' "$new" | grep -Eq '^[0-9]+\.[0-9]+\.[0-9]+$'; then
  echo "not a plain x.y.z version: $new" >&2
  exit 1
fi

cd "$(dirname "$0")/../.."

METAINFO="desktop/packaging/linux/io.github.xskysharma.BBMTube.metainfo.xml"

if [ -z "$old" ]; then
  old="$(grep -oE 'Version [0-9]+\.[0-9]+\.[0-9]+' README.md | head -1 | awk '{print $2}')" || true
fi
if [ -z "$old" ]; then
  echo "could not work out the current version from README.md" >&2
  exit 1
fi
if [ "$old" = "$new" ]; then
  echo "README.md, SECURITY.md and the metainfo already point at $new"
  exit 0
fi

for file in README.md SECURITY.md; do
  [ -f "$file" ] || { echo "missing $file" >&2; exit 1; }
  OLD="$old" NEW="$new" perl -i -pe '
    my ($o, $n) = @ENV{qw(OLD NEW)};
    if (   m{releases/(?:download|tag)/v\Q$o\E}
        || m{<strong>Version \Q$o\E</strong>}
        || /^\*\*Version \Q$o\E\*\*/
        || /^## Get BBM-Tube \Q$o\E\b/
        || m{BBM-Tube(?:-(?:Android-TV|Setup))?-?\Q$o\E}
        || m{bbm-tube_\Q$o\E}) {
      s/\Q$o\E/$n/g;
    }
  ' "$file"
  echo "checked $file"
done

if [ -f "$METAINFO" ]; then
  OLD="$old" NEW="$new" TODAY="$(date -u +%F)" perl -0i -pe '
    my ($o, $n, $d) = @ENV{qw(OLD NEW TODAY)};
    # Only the newest entry is kept current; older ones stay as they were.
    s{<release version="\Q$o\E" date="[^"]*"}{<release version="$n" date="$d"};
  ' "$METAINFO"
  echo "checked $METAINFO"
fi

leftover="$(grep -nF "$old" README.md SECURITY.md "$METAINFO" 2>/dev/null || true)"
if [ -n "$leftover" ]; then
  echo "::warning::Some $old mentions were left alone on purpose. Update them by hand if they should follow $new:"
  printf '%s\n' "$leftover"
fi

echo "README.md, SECURITY.md and the metainfo now point at $new"
