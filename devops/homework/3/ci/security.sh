#!/usr/bin/env bash
set -euo pipefail

project=devops/homework/1
mkdir -p reports
raw=$(mktemp)
trap 'rm "$raw"' EXIT
status=0

check_vulnerabilities() {
  jq -e 'all(.findings[]; .Severity != "HIGH" and .Severity != "CRITICAL")' "$1" >/dev/null
}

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
    check_vulnerabilities reports/trivy.json
    ;;
  image)
    trivy image --image-src docker --scanners vuln --quiet --timeout 6m \
      --format json --output "$raw" "${IMAGE:?Укажите собранный образ}"
    jq '{image: .ArtifactName, os: .Metadata.OS,
         targets: [.Results[] | {class: .Class, type: .Type, packages: (.Packages | length)}],
         findings: [.Results[].Vulnerabilities[]? |
           {VulnerabilityID, PkgName, InstalledVersion, FixedVersion, Severity}]}' \
      "$raw" | tee reports/trivy-image.json
    jq -e 'any(.targets[]; .class == "os-pkgs" and .packages > 0) and
           any(.targets[]; .type == "jar" and .packages > 0)' reports/trivy-image.json >/dev/null
    check_vulnerabilities reports/trivy-image.json
    ;;
  *) exit 2 ;;
esac
exit "$status"
