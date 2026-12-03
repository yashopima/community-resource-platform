#!/usr/bin/env bash
# Repeatable demonstration (against the REAL MySQL stack) that stock can never be over-reserved.
#
#   1. start the stack:   docker compose up --build -d
#   2. run this script:   ./scripts/concurrency-demo.sh
#
# It creates a donation with STOCK units, fires ATTEMPTS parallel requests (1 unit each, all with different
# requestReference values) at Inventory Service, then checks:
#   successes == STOCK, rejected == ATTEMPTS - STOCK, final availableQuantity == 0, reservedQuantity == STOCK.
# Requires: curl. (python3 is used only to read JSON; if missing the script falls back to grep.)
set -u

BASE_URL="${INVENTORY_URL:-http://localhost:8081}"
STOCK="${STOCK:-20}"
ATTEMPTS="${ATTEMPTS:-100}"
PARALLEL="${PARALLEL:-25}"
RUN_ID="$(date +%s)-$RANDOM"

iso_in_days() {   # GNU date first, then BSD/macOS date
  date -u -d "+$1 days" +%Y-%m-%dT%H:%M:%SZ 2>/dev/null || date -u -v+"$1"d +%Y-%m-%dT%H:%M:%SZ
}

json_field() {    # json_field <field> reads JSON on stdin
  if command -v python3 >/dev/null 2>&1; then
    python3 -c "import sys,json; print(json.load(sys.stdin)['$1'])"
  else
    grep -o "\"$1\":[^,}]*" | head -1 | cut -d: -f2 | tr -d '"'
  fi
}

echo "Creating a donation with $STOCK units at $BASE_URL ..."
RESPONSE=$(curl -s -X POST "$BASE_URL/api/donations" -H 'Content-Type: application/json' -d "{
  \"title\": \"Concurrency demo $RUN_ID\",
  \"category\": \"FOOD\",
  \"donorName\": \"Demo Donor\",
  \"donorEmail\": \"demo@example.org\",
  \"unit\": \"packets\",
  \"quantity\": $STOCK,
  \"city\": \"Bengaluru\",
  \"area\": \"Demo\",
  \"expiryDate\": \"$(iso_in_days 3)\",
  \"collectionDeadline\": \"$(iso_in_days 2)\"
}")
DONATION_ID=$(echo "$RESPONSE" | json_field id)
if [ -z "$DONATION_ID" ]; then echo "Could not create donation. Response: $RESPONSE"; exit 1; fi
echo "Donation id = $DONATION_ID"

echo "Firing $ATTEMPTS reservations ($PARALLEL at a time) ..."
RESULTS_FILE=$(mktemp)
export BASE_URL DONATION_ID RUN_ID
seq 1 "$ATTEMPTS" | xargs -P "$PARALLEL" -I{} sh -c '
  curl -s -o /dev/null -w "%{http_code}\n" -X POST "$BASE_URL/api/donations/$DONATION_ID/reservations" \
    -H "Content-Type: application/json" \
    -d "{\"requestReference\":\"demo-$RUN_ID-{}\",\"recipientName\":\"Demo NGO {}\",\"quantity\":1}"
' > "$RESULTS_FILE"

CREATED=$(grep -c '^201$' "$RESULTS_FILE")
CONFLICT=$(grep -c '^409$' "$RESULTS_FILE")
OTHER=$((ATTEMPTS - CREATED - CONFLICT))
rm -f "$RESULTS_FILE"

FINAL=$(curl -s "$BASE_URL/api/donations/$DONATION_ID")
AVAILABLE=$(echo "$FINAL" | json_field availableQuantity)
RESERVED=$(echo "$FINAL" | json_field reservedQuantity)

echo
echo "HTTP 201 (reserved)           : $CREATED   (expected $STOCK)"
echo "HTTP 409 (insufficient stock) : $CONFLICT   (expected $((ATTEMPTS - STOCK)))"
echo "Other responses               : $OTHER   (expected 0)"
echo "Final availableQuantity       : $AVAILABLE   (expected 0)"
echo "Final reservedQuantity        : $RESERVED   (expected $STOCK)"

if [ "$CREATED" -eq "$STOCK" ] && [ "$AVAILABLE" -eq 0 ] && [ "$RESERVED" -eq "$STOCK" ] && [ "$OTHER" -eq 0 ]; then
  echo "RESULT: PASS - no over-allocation."
else
  echo "RESULT: FAIL - investigate (see README, 'Concurrency demonstration')."
  exit 1
fi
