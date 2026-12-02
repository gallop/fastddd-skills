#!/usr/bin/env bash
set -euo pipefail

case_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
if [[ -d "$case_dir/fixture" ]]; then
    cp -R "$case_dir/fixture/." .
fi
case "$case_dir" in
    */create-project-login|*/cancel-order-item)
        cp -R "$case_dir/../_toolchain/." .
        ;;
esac
