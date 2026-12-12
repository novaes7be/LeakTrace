#!/usr/bin/env bash
# Sobe o demo com o agente, faz as requisições dos vazamentos plantados e encerra (SIGTERM),
# para o agente gravar os relatórios. Uso: demo-app/scripts/run-with-agent.sh <saida.sarif> [porta]
# Pré-requisito: ./mvnw -pl demo-app,leaktrace-agent -am package -DskipTests
set -euo pipefail

SARIF="${1:?uso: $0 <saida.sarif> [porta]}"
PORT="${2:-18080}"
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
AGENT="$(ls "$ROOT"/leaktrace-agent/target/leaktrace-agent-*.jar | grep -v -e bootstrap -e sources -e javadoc | head -1)"
DEMO="$(ls "$ROOT"/demo-app/target/demo-app-*.jar | grep -v -e sources -e javadoc -e original | head -1)"
LOG="$(mktemp)"

java -javaagent:"$AGENT" -Dleaktrace.report.json=off -Dleaktrace.report.sarif="$SARIF" \
  -jar "$DEMO" --server.port="$PORT" >"$LOG" 2>&1 &
PID=$!
trap 'kill "$PID" 2>/dev/null || true' EXIT

for _ in $(seq 1 90); do
  grep -q "Started DemoApplication" "$LOG" && break
  kill -0 "$PID" 2>/dev/null || { cat "$LOG"; exit 1; }
  sleep 1
done
grep -q "Started DemoApplication" "$LOG" || { echo "demo não subiu"; exit 1; }

BASE="http://localhost:$PORT"
JSON="Content-Type: application/json"
curl -s -o /dev/null -H "$JSON" -d '{"name":"Ana","cpf":"111.444.777-35"}' "$BASE/api/customers"
curl -s -o /dev/null -H "$JSON" -d '{"username":"demo","password":"senha-errada-0000"}' "$BASE/api/login"
curl -s -o /dev/null "$BASE/api/me"
curl -s -o /dev/null "$BASE/api/diagnostics"
curl -s -o /dev/null "$BASE/api/customers/lookup?cpf=52998224725"

kill -TERM "$PID"
wait "$PID" || true
trap - EXIT
grep "\[LeakTrace\]" "$LOG" | grep -v "WARN\|INFO" || true
test -s "$SARIF" || { echo "SARIF não gerado: $SARIF"; exit 1; }
