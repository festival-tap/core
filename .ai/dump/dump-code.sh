#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
OUT_DIR="${SCRIPT_DIR}/output"
OUT_FILE="${OUT_DIR}/repo-dump.txt"
TO_STDOUT=false

if [[ "${1:-}" == "--stdout" ]]; then
  TO_STDOUT=true
fi

mkdir -p "${OUT_DIR}"

dump_stream() {
  echo "================================================================================"
  echo "REPOSITORY DUMP: $(basename "${REPO_ROOT}")"
  echo "GENERATED AT   : $(date -u +"%Y-%m-%dT%H:%M:%SZ")"
  echo "================================================================================"
  echo ""

  find "${REPO_ROOT}" \
    \( \
      -path "${REPO_ROOT}/.git" -o \
      -path "${REPO_ROOT}/target" -o \
      -path "${REPO_ROOT}/.idea" -o \
      -path "${OUT_DIR}" \
    \) -prune -o \
    -type f \
    ! -name "*.jar" \
    ! -name "*.class" \
    ! -name "*.png" \
    ! -name "*.jpg" \
    ! -name "*.jpeg" \
    ! -name "*.gif" \
    ! -name "*.webp" \
    ! -name "*.pdf" \
    ! -name "*.zip" \
    ! -name "*.tar" \
    ! -name "*.gz" \
    ! -name "*.lock" \
    ! -name ".DS_Store" \
    -print0 | LC_ALL=C sort -z | while IFS= read -r -d '' file; do
      rel_path="${file#"${REPO_ROOT}/"}"

      if grep -Iq . "${file}" 2>/dev/null; then
        echo "--------------------------------------------------------------------------------"
        echo "FILE: ${rel_path}"
        echo "--------------------------------------------------------------------------------"
        cat "${file}"
        echo ""
        echo ""
      fi
    done
}

if [[ "${TO_STDOUT}" == true ]]; then
  dump_stream
else
  dump_stream > "${OUT_FILE}"
  echo "Dumped repository to: ${OUT_FILE}"
fi