#!/usr/bin/env bash
# VF-3 guard (ADR 0003): shell UI code must take colours, corner radii and the
# monospace family from design tokens. Literal values belong only in ui/theme.
# A line may opt out with a trailing "// token-exempt: <reason>" comment.
set -euo pipefail
cd "$(dirname "$0")/.."

root=app/src/main/java/dev/hyprdroid/launcher
pattern='Mocha\.[A-Z]|Color\(0x|RoundedCornerShape\([0-9]|FontFamily\.Monospace|0x[fF]{2}[0-9a-fA-F]{6}\.toInt\(\)'

violations=$(grep -rnE "$pattern" "$root" --include='*.kt' \
  | grep -v "^$root/ui/theme/" \
  | grep -v 'token-exempt:' || true)

if [ -n "$violations" ]; then
  echo "Hard-coded styling outside ui/theme (use Hypr.colors / Hypr.shapes / Hypr.monoFamily):" >&2
  echo "$violations" >&2
  exit 1
fi
echo "Token check passed."
