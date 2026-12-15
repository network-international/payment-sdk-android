#!/usr/bin/env bash
# Fails if signing material or hardcoded signing passwords are committed (PF-24).
#
# CI:          scripts/check-signing-secrets.sh            (checks all tracked files)
# Pre-commit:  ln -s ../../scripts/check-signing-secrets.sh .git/hooks/pre-commit
#              (checks staged files only)
set -euo pipefail

cd "$(git rev-parse --show-toplevel)"

if [[ "$(basename "$0")" == "pre-commit" ]]; then
  files=$(git diff --cached --name-only --diff-filter=ACMR)
else
  files=$(git ls-files)
fi

status=0

# 1. Keystore / key container files
keystores=$(printf '%s\n' "$files" | grep -iE '\.(jks|keystore|p12|pfx)$' || true)
if [[ -n "$keystores" ]]; then
  echo "ERROR: keystore files must not be committed:"
  printf '  %s\n' $keystores
  status=1
fi

# 2. Literal storePassword / keyPassword values in Gradle files.
#    Values read via System.getenv("NAME") are allowed; any other quoted literal is not.
gradle_files=$(printf '%s\n' "$files" | grep -E '\.gradle(\.kts)?$' || true)
for f in $gradle_files; do
  [[ -f "$f" ]] || continue
  hits=$(grep -nE '(storePassword|keyPassword)' "$f" \
    | sed -E 's/getenv\("[^"]*"\)//g' \
    | grep -E "[\"']" || true)
  if [[ -n "$hits" ]]; then
    echo "ERROR: hardcoded signing password in $f (line numbers only shown):"
    printf '%s\n' "$hits" | cut -d: -f1 | sed 's/^/  line /'
    status=1
  fi
done

if [[ $status -eq 0 ]]; then
  echo "Signing secrets check passed."
fi
exit $status
