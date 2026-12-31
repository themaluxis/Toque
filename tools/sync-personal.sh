#!/usr/bin/env bash
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
[[ -z $(git status --porcelain) ]] || { echo "Arbre modifié"; exit 1; }
git fetch --no-tags upstream '+refs/heads/main:refs/remotes/upstream/main' '+refs/tags/v*:refs/toque/stable/v*'
case ${1:-stable} in
  stable) name=$(git for-each-ref --format='%(refname:strip=3)' refs/toque/stable | grep -Ex 'v[0-9]+[.][0-9]+[.][0-9]+' | sort -V | tail -1)
          ref=refs/toque/stable/$name ;;
  main) name=main; ref=upstream/main ;;
  *) exit 2 ;;
esac
git log --oneline "personal..$ref"
if git merge-base --is-ancestor "$ref" personal; then echo "Déjà intégré ($name)"; exit 0; fi
if [[ ${2:-} == --check ]]; then exit 0; fi
git switch -c "sync/$name-$(git rev-parse --short "$ref")" personal
if ! git merge --no-ff --no-edit "$ref"; then
  git diff --name-only --diff-filter=U
  exit 1
fi
echo "Valider les tests et relire le diff avant intégration dans personal."
