#!/usr/bin/env bash
# .claude/hooks/run-tests.sh
# Runs automatically after Claude edits test.java
# Requires: jq

INPUT=$(cat)

# Extract file path using jq
FILE_PATH=$(echo "$INPUT" | jq -r '
  .tool_input.path //
  .tool_input.new_path //
  ""
')

# Only proceed if the edited file is test.java
if [[ "$FILE_PATH" != *"LogEntryService.java" ]]; then
  exit 0
fi

echo "🔍 Detected edit to LogEntryService.java — running tests..."
echo "File: $FILE_PATH"
echo "-------------------------------------------"

# ── Choose your build tool ──────────────────────
# Option 1: Maven
mvn test -q 2>&1

# Option 2: Gradle — uncomment if you use Gradle
# ./gradlew test 2>&1

# Option 3: Run only the specific test class
# CLASS_NAME=$(basename "$FILE_PATH" .java)
# mvn test -Dtest="$CLASS_NAME" -q 2>&1

EXIT_CODE=$?

echo "-------------------------------------------"
if [ $EXIT_CODE -eq 0 ]; then
  echo "✅ Tests passed!"
else
  echo "❌ Tests FAILED (exit code: $EXIT_CODE)"
fi

exit $EXIT_CODE
