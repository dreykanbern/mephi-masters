#!/usr/bin/env bash
set -euo pipefail

project=devops/homework/1
mkdir -p reports
raw=$(mktemp)
trap 'rm "$raw"' EXIT
status=0

case "$1" in
  secrets)
    gitleaks git . --no-banner --no-color --redact=100 \
      --report-format json --report-path "$raw" || status=$?
    # В публичный отчёт не попадают найденные значения и строки исходного кода.
    jq '{count: length, findings: map({RuleID, File, StartLine})}' "$raw" \
      | tee reports/gitleaks.json
    ;;
  sast)
    semgrep scan --config p/java --metrics=off --disable-version-check \
      --strict --error --json "$project/src/main/java" > "$raw" || status=$?
    jq '{files: (.paths.scanned | length), count: (.results | length),
         findings: [.results[] | {check_id, path, line: .start.line}]}' "$raw" \
      | tee reports/semgrep.json
    jq -e '.files > 0' reports/semgrep.json >/dev/null
    ;;
  sca)
    mvn -B -ntp -f "$project/pom.xml" org.cyclonedx:cyclonedx-maven-plugin:2.9.3:makeBom \
      -DincludeTestScope=true -DoutputFormat=json -DincludeLicenseText=false
    bom="$project/target/bom.json"
    jq -e '.components | length > 0' "$bom" >/dev/null
    trivy sbom --quiet --format json --output "$raw" "$bom"
    jq '{packages: [.Results[].Packages[] | {Name, Version}],
         findings: [.Results[].Vulnerabilities[]? | {VulnerabilityID, PkgName, Severity}]}' \
       "$raw" | tee reports/trivy.json
    jq -e '.packages | length > 0' reports/trivy.json >/dev/null
    jq -e 'all(.findings[]; .Severity != "HIGH" and .Severity != "CRITICAL")' \
      reports/trivy.json >/dev/null
    ;;
  *) exit 2 ;;
esac
exit "$status"
