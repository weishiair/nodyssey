#!/usr/bin/env bash
# Folds a freshly recorded baseline profile into app/src/main/baseline-prof.txt.
#
# A merge rather than a copy because one recording covers one environment: a run on an emulator
# with the preset theme never touches the seed-colour code a reader with a custom colour runs on
# every launch, and overwriting would drop those rules even though the run exited cleanly. Rules
# for the same method have their H/S/P flags merged; the recorded order comes first.
#
#   bash benchmark/merge-baseline-profile.sh <recorded-baseline-prof.txt>
set -euo pipefail
recorded="${1:?usage: merge-baseline-profile.sh <recorded-baseline-prof.txt>}"
target="$(dirname "$0")/../app/src/main/baseline-prof.txt"
merged="$(mktemp)"
# Both files go to awk as separate operands rather than through `cat`: a recording that ends
# without a newline would otherwise run its last rule into the committed profile's first.
awk '
    { sub(/\r$/, "") }
    NF == 0 { next }
    {
        match($0, /^[HSP]*/)
        rule = substr($0, RLENGTH + 1)
        if (!(rule in flags)) order[++n] = rule
        flags[rule] = flags[rule] substr($0, 1, RLENGTH)
    }
    END {
        for (i = 1; i <= n; i++) {
            rule = order[i]; f = flags[rule]; out = ""
            if (f ~ /H/) out = out "H"
            if (f ~ /S/) out = out "S"
            if (f ~ /P/) out = out "P"
            print out rule
        }
    }
' "$recorded" "$target" > "$merged"
mv "$merged" "$target"
echo "merged into $target: $(wc -l < "$target") rules"
