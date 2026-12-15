#!/usr/bin/env bash
set -Eeuo pipefail

PROJECT_PATH="${1:-/mnt/c/Users/user/CacheBreak-full-attack-lab}"
PROJECT_PATH="$(realpath -m "$PROJECT_PATH")"
SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"

if [[ "$(basename "$PROJECT_PATH")" != "CacheBreak-full-attack-lab" ]]; then
  echo "[ERROR] Safety stop: target must be CacheBreak-full-attack-lab." >&2
  exit 1
fi
if [[ ! -f "$PROJECT_PATH/pom.xml" || ! -f "$PROJECT_PATH/src/main/resources/static/index.html" ]]; then
  echo "[ERROR] CacheBreak lab project not found: $PROJECT_PATH" >&2
  exit 1
fi
if ! grep -q 'CACHEBREAK FULL CAMPAIGN INTEGRATION v1' "$PROJECT_PATH/src/main/resources/static/index.html"; then
  echo "[ERROR] Windows dashboard integration has not completed successfully." >&2
  exit 1
fi

TOOLS_DIR="$PROJECT_PATH/tools"
mkdir -p "$TOOLS_DIR"

copy_if_same_or_missing() {
  local source="$1" target="$2"
  if [[ -e "$target" ]]; then
    if cmp -s "$source" "$target"; then
      echo "[OK] Already installed: $(basename "$target")"
      return
    fi
    echo "[ERROR] Refusing to overwrite a different existing file: $target" >&2
    exit 1
  fi
  install -m 0644 "$source" "$target"
  echo "[OK] Installed: $(basename "$target")"
}

for file in cachebreak_redteam.py requirements.txt install-linux.sh; do
  [[ -f "$SCRIPT_DIR/$file" ]] || { echo "[ERROR] Missing package file: $SCRIPT_DIR/$file" >&2; exit 1; }
done

copy_if_same_or_missing "$SCRIPT_DIR/cachebreak_redteam.py" "$TOOLS_DIR/cachebreak_redteam.py"
copy_if_same_or_missing "$SCRIPT_DIR/requirements.txt" "$TOOLS_DIR/requirements-redteam.txt"
copy_if_same_or_missing "$SCRIPT_DIR/install-linux.sh" "$TOOLS_DIR/install-linux.sh"

VENV_PATH="$HOME/.cache/cachebreak-full-campaign-venv"
if [[ ! -x "$VENV_PATH/bin/python" ]]; then
  if ! python3 -m venv "$VENV_PATH"; then
    echo "[ERROR] Python venv support is missing. Install it with:" >&2
    echo "sudo apt update && sudo apt install -y python3-venv" >&2
    exit 1
  fi
fi
"$VENV_PATH/bin/python" -m pip install --disable-pip-version-check -r "$TOOLS_DIR/requirements-redteam.txt"

LAUNCHER="$TOOLS_DIR/cachebreak-attack"
cat > "$LAUNCHER" <<EOF
#!/usr/bin/env bash
set -Eeuo pipefail
exec "$VENV_PATH/bin/python" "$TOOLS_DIR/cachebreak_redteam.py" "\$@"
EOF
chmod 0755 "$LAUNCHER" "$TOOLS_DIR/cachebreak_redteam.py"

mkdir -p "$HOME/.local/bin"
ln -sfn "$LAUNCHER" "$HOME/.local/bin/cachebreak-attack"
if ! grep -Fq 'export PATH="$HOME/.local/bin:$PATH"' "$HOME/.bashrc" 2>/dev/null; then
  printf '\n# CacheBreak Full Red Team Campaign\nexport PATH="$HOME/.local/bin:$PATH"\n' >> "$HOME/.bashrc"
fi
export PATH="$HOME/.local/bin:$PATH"

printf '\n[PASS] Ubuntu Red Team command installed.\n'
printf 'Lab     : %s\n' "$PROJECT_PATH"
printf 'Command : cachebreak-attack\n'
printf 'Reports : %s/CacheBreak-Evidence/Campaigns\n' "$HOME"
printf '\nStart the isolated Windows lab, then run: cachebreak-attack\n'
