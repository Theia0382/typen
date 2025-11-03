#!/bin/bash
# Update all Worklog links from /Worklogs/YYYYMMDD/ to /Worklogs/YYYYMM/DD/
# Usage: bash update-links.sh

WIKI_ROOT="/workspaces/Docunote/Docunote.wiki"
cd "$WIKI_ROOT"

echo "=== Worklog Link Update Script ==="
echo "Current directory: $(pwd)"
echo ""

# Function to update links in a file
update_file_links() {
    local file="$1"

    # Update directory links: /Worklogs/YYYYMMDD/ → /Worklogs/YYYYMM/DD/
    # Pattern: /Worklogs/20251007/ → /Worklogs/202510/07/
    sed -i.bak 's|/Worklogs/\([0-9]\{4\}\)\([0-9]\{2\}\)\([0-9]\{2\}\)/|/Worklogs/\1\2/\3/|g' "$file" 2>/dev/null || return 1

    # Update index file links: /Worklogs/YYYYMMDD) → /Worklogs/YYYYMM/DD)
    # Pattern: (/Worklogs/20251007) → (/Worklogs/202510/07)
    sed -i.bak 's|(/Worklogs/\([0-9]\{4\}\)\([0-9]\{2\}\)\([0-9]\{2\}\))|(/Worklogs/\1\2/\3)|g' "$file" 2>/dev/null || return 1

    # Update index file links with .md extension (should not have .md but just in case)
    # Pattern: /Worklogs/20251007.md → /Worklogs/202510/07.md (this shouldn't exist, but clean it)
    sed -i.bak 's|/Worklogs/\([0-9]\{4\}\)\([0-9]\{2\}\)\([0-9]\{2\}\)\.md|/Worklogs/\1\2/\3.md|g' "$file" 2>/dev/null || return 1

    # Remove backup files
    rm -f "${file}.bak"
    return 0
}

# Count files to update
echo "[1/3] Scanning for files with Worklog links..."
WORKLOG_FILES=$(grep -rl "/Worklogs/2025[0-9]\{4\}/" Worklogs/ Docs/ 2>/dev/null || true)
WORKLOG_COUNT=$(echo "$WORKLOG_FILES" | grep -c . || echo 0)

echo "Found $WORKLOG_COUNT files with Worklog links"
echo ""

if [ "$WORKLOG_COUNT" -eq 0 ]; then
    echo "No files to update. Exiting."
    exit 0
fi

# Update Worklogs directory
echo "[2/3] Updating links in Worklogs/..."
FILE_COUNT=0
for file in $(find Worklogs -name "*.md" -type f 2>/dev/null); do
    if grep -q "/Worklogs/2025[0-9]\{4\}/" "$file" 2>/dev/null; then
        echo "  Updating: $file"
        update_file_links "$file"
        ((FILE_COUNT++))
    fi
done
echo "✓ Updated $FILE_COUNT files in Worklogs/"
echo ""

# Update Docs directory
echo "[3/3] Updating links in Docs/..."
FILE_COUNT=0
for file in $(find Docs -name "*.md" -type f 2>/dev/null); do
    if grep -q "/Worklogs/2025[0-9]\{4\}/" "$file" 2>/dev/null; then
        echo "  Updating: $file"
        update_file_links "$file"
        ((FILE_COUNT++))
    fi
done
echo "✓ Updated $FILE_COUNT files in Docs/"
echo ""

echo "=== Link Update Complete ==="
echo "Verifying: Checking for any remaining old-style links..."
REMAINING=$(grep -r "/Worklogs/2025[0-9]\{8\}/" Worklogs/ Docs/ 2>/dev/null | wc -l || echo 0)

if [ "$REMAINING" -eq 0 ]; then
    echo "✓ All links successfully updated!"
else
    echo "⚠ Warning: Found $REMAINING instances of old-style links. Please review manually."
    grep -r "/Worklogs/2025[0-9]\{8\}/" Worklogs/ Docs/ 2>/dev/null | head -10
fi
