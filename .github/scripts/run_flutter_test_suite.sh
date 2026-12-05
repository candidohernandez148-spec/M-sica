#!/usr/bin/env bash
# Run one Flutter test suite, preserving its complete output and a concise
# failure diagnosis for GitHub Actions. A timeout is reported distinctly.
set +e
suite="${1:?Nombre de suite requerido}"
test_file="${2:?Archivo de test requerido}"
report_dir="${RUNNER_TEMP:-/tmp}/flutter-test-reports"
mkdir -p "$report_dir"
safe_name="$(printf '%s' "$suite" | tr '[:upper:] ' '[:lower:]_')"
log_file="$report_dir/$safe_name.log"
status_file="$report_dir/$safe_name.status"

echo "== Suite: $suite =="
echo "== Archivo: $test_file =="
echo "== Límite: 120 s por proceso; 90 s por test =="
timeout --foreground --signal=TERM --kill-after=10s 2m \
  flutter test "$test_file" --concurrency=1 --reporter expanded --timeout 90s \
  2>&1 | tee "$log_file"
test_status=${PIPESTATUS[0]}

case "$test_status" in
  0) result="PASS";;
  124|137|143) result="TIMEOUT";;
  *) result="FAIL";;
esac
printf '%s\n' "$test_status" > "$status_file"

{
  echo "## $suite"
  echo "- Archivo: \`$test_file\`"
  echo "- Resultado: **$result** (código $test_status)"
  if [ "$result" != "PASS" ]; then
    echo
    echo "### Diagnóstico (coincidencias relevantes)"
    if ! grep -n -E -C 3 'Expected:|Actual:|Which:|TestFailure|Exception|Error:|FAILED|Some tests failed|Timed out|TimeoutException|Stack Trace|package:flutter_test' "$log_file" | tail -n 100; then
      echo "No se detectaron patrones conocidos; revisar el log completo adjunto."
    fi
    echo
    echo "### Últimas 50 líneas"
    echo '~~~text'
    tail -n 50 "$log_file"
    echo '~~~'
  fi
  echo
} >> "${GITHUB_STEP_SUMMARY:-/dev/null}"

if [ "$result" = "TIMEOUT" ]; then
  echo "::error::La suite '$suite' superó el límite global de 2 minutos. Log: $log_file"
elif [ "$result" = "FAIL" ]; then
  echo "::error::La suite '$suite' falló con código $test_status. Log: $log_file"
fi
exit "$test_status"
