#!/usr/bin/env bash
set -euo pipefail

project=devops/homework/3
mkdir -p reports
status=0

hadolint --failure-threshold warning --format json "$project/Dockerfile" \
  | jq '{findings: map({code, level, file, line})}' \
  | tee reports/hadolint.json || status=1

ansible-lint --offline --strict --nocolor --format codeclimate \
  "$project/ansible/deploy.yml" "$project/ansible/inventory.yml" \
  | jq '{findings: map({check_name, severity, file: .location.path})}' \
  | tee reports/ansible-lint.json || status=1

# Проверяем итоговые параметры сервиса без подстановки переменных окружения.
docker compose -f "$project/ansible/compose.yml" config --no-interpolate --format json \
  | jq '.services.api | {
      unprivileged: (.privileged != true),
      read_only: (.read_only == true),
      drop_all: ((.cap_drop // []) | contains(["ALL"])),
      no_new_privileges: ((.security_opt // []) | contains(["no-new-privileges:true"])),
      loopback: ((.ports | length) == 1 and .ports[0].host_ip == "127.0.0.1"
                 and .ports[0].target == 8080 and .ports[0].published == "18083")
    }' | tee reports/compose.json
jq -e 'all(.[]; . == true)' reports/compose.json >/dev/null
exit "$status"
