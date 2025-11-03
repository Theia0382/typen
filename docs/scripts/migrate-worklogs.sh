#!/bin/bash
# Migrate Worklogs from YYYYMMDD/ to YYYYMM/DD/ structure
# Usage: bash migrate-worklogs.sh

set -e  # Exit on error

WIKI_ROOT="/workspaces/Docunote/Docunote.wiki"
cd "$WIKI_ROOT"

echo "=== Worklog Migration Script ==="
echo "Current directory: $(pwd)"
echo ""

# Check git status
if ! git diff-index --quiet HEAD --; then
    echo "Warning: You have uncommitted changes. Please commit or stash them first."
    exit 1
fi

# Create monthly folders
echo "[1/3] Creating monthly folders..."
mkdir -p Worklogs/202510
mkdir -p Worklogs/202511
echo "✓ Monthly folders created"
echo ""

# Migrate 202510 (October) folders and index files
echo "[2/3] Migrating October (202510) folders..."
OCTOBER_DATES=(07 08 09 10 11 12 13 14 15 16 17 18 19 20 21 22 25 26 27 28 30 31)

for day in "${OCTOBER_DATES[@]}"; do
    old_dir="Worklogs/202510${day}"
    new_dir="Worklogs/202510/${day}"
    old_index="Worklogs/202510${day}.md"
    new_index="Worklogs/202510/${day}.md"

    if [ -d "$old_dir" ]; then
        echo "  Moving $old_dir → $new_dir"
        git mv "$old_dir" "$new_dir"
    else
        echo "  Warning: $old_dir not found, skipping"
    fi

    if [ -f "$old_index" ]; then
        echo "  Moving $old_index → $new_index"
        git mv "$old_index" "$new_index"
    else
        echo "  Warning: $old_index not found, skipping"
    fi
done
echo "✓ October migration complete"
echo ""

# Migrate 202511 (November) folders and index files
echo "[3/3] Migrating November (202511) folders..."
NOVEMBER_DATES=(01 02 03)

for day in "${NOVEMBER_DATES[@]}"; do
    old_dir="Worklogs/202511${day}"
    new_dir="Worklogs/202511/${day}"
    old_index="Worklogs/202511${day}.md"
    new_index="Worklogs/202511/${day}.md"

    if [ -d "$old_dir" ]; then
        echo "  Moving $old_dir → $new_dir"
        git mv "$old_dir" "$new_dir"
    else
        echo "  Warning: $old_dir not found, skipping"
    fi

    if [ -f "$old_index" ]; then
        echo "  Moving $old_index → $new_index"
        git mv "$old_index" "$new_index"
    else
        echo "  Warning: $old_index not found, skipping"
    fi
done
echo "✓ November migration complete"
echo ""

echo "=== Migration Complete ==="
echo "Next steps:"
echo "1. Run update-links.sh to update all markdown links"
echo "2. Create monthly index pages (202510.md, 202511.md)"
echo "3. Update CLAUDE.md"
echo "4. Verify and commit changes"
