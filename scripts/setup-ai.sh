#!/usr/bin/env bash
set -euo pipefail

repo_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
venv_path="$repo_root/.venv-ai"

python3 -m venv "$venv_path"
"$venv_path/bin/python" -m pip install -r "$repo_root/requirements-ai.txt"
"$venv_path/bin/collider" --version

printf '\nFermion Collider is ready in %s\n' "$venv_path"
printf 'Model weights are downloaded by Fermion on first use and are not stored in Git.\n'
