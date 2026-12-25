#!/usr/bin/env bash
set -euo pipefail

install_tool() {
  local name=$1 url=$2 checksum=$3
  local file="$RUNNER_TEMP/$name.tar.gz"
  curl -fsSL --retry 3 "$url" -o "$file"
  echo "$checksum  $file" | sha256sum -c -
  tar -xzf "$file" -C "$RUNNER_TEMP" "$name"
}

install_tool gitleaks \
  https://github.com/gitleaks/gitleaks/releases/download/v8.30.1/gitleaks_8.30.1_linux_x64.tar.gz \
  551f6fc83ea457d62a0d98237cbad105af8d557003051f41f3e7ca7b3f2470eb
install_tool trivy \
  https://github.com/aquasecurity/trivy/releases/download/v0.77.0/trivy_0.77.0_Linux-64bit.tar.gz \
  c9504e6ff8184b91e8e7266c84ad8538f76347f1e5488e07cb083855883cd9a6
echo "$RUNNER_TEMP" >> "$GITHUB_PATH"
python -m pip install --quiet semgrep==1.190.0
