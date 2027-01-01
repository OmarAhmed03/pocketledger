#!/usr/bin/env bash
# Turn a failed Gradle run into GitHub annotations: Kotlin compile errors (or
# Gradle's "What went wrong"), plus failing tests with the top of their stack
# traces. Usage: report-failures.sh <gradle log> <JUnit XML results dir>
log="$1"
results="$2"

esc() {
  sed -e 's/%/%25/g' -e 's|file:///home/runner/work/[^ ]*/android/app/src/||' |
    awk 'BEGIN{ORS="%0A"}{print}'
}

if [ -f "$log" ]; then
  if grep -qE '^e: ' "$log"; then
    echo "::error title=Kotlin compile errors::$(grep -E '^e: ' "$log" | head -40 | esc)"
  else
    echo "::error title=Build failed::$(grep -A30 'What went wrong' "$log" | head -50 | esc)"
  fi
fi

python3 - "$results" <<'PY'
import glob, sys, xml.etree.ElementTree as ET

out = []
for f in glob.glob(sys.argv[1] + '/**/*.xml', recursive=True):
    for tc in ET.parse(f).getroot().iter('testcase'):
        for fl in tc.findall('failure') + tc.findall('error'):
            trace = (fl.text or '').strip().splitlines()
            head = [l.strip() for l in trace[:8]]
            out.append(f"{tc.get('classname')}.{tc.get('name')}: "
                       f"{(fl.get('message') or '')[:3000]}\n    " + "\n    ".join(head))
if out:
    msg = '\n'.join(out[:20]).replace('%', '%25').replace('\r', '').replace('\n', '%0A')
    print(f"::error title=Test failures::{msg}")
PY
