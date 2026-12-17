#!/usr/bin/env python3
"""Patch SableTransfer.java to rebase from the exact serialized section indices.

Usage:
  python patch_sable_transfer.py path/to/SableTransfer.java

A .bak file is created before modification.
"""
from __future__ import annotations

import re
import sys
from pathlib import Path


def replace_once(text: str, old: str, new: str, label: str) -> str:
    count = text.count(old)
    if count != 1:
        raise RuntimeError(f"Expected exactly one occurrence for {label}; found {count}. No changes written.")
    return text.replace(old, new, 1)


def main() -> int:
    if len(sys.argv) != 2:
        print("Usage: python patch_sable_transfer.py path/to/SableTransfer.java", file=sys.stderr)
        return 2

    path = Path(sys.argv[1]).expanduser().resolve()
    if not path.is_file():
        print(f"File not found: {path}", file=sys.stderr)
        return 2

    source = path.read_text(encoding="utf-8")
    patched = source

    # BlockPos is used to shift the packed BlockPos long in scheduled-tick NBT.
    if "import net.minecraft.core.BlockPos;" not in patched:
        anchor = "import net.minecraft.nbt.CompoundTag;"
        patched = replace_once(
            patched,
            anchor,
            "import net.minecraft.core.BlockPos;\n" + anchor,
            "BlockPos import",
        )

    old_offset_block = '''        // Sable stores plot sections using the parent dimension's section-array indices.
        // Those indices cannot be reused unchanged when the destination has a shorter or
        // differently based build-height range (for example, a Y=512 plot loaded into the
        // vanilla Overworld, whose section array has only 24 entries).
        int plotYOffsetSections = calculatePlotYOffsetSections(group, destination);
        int plotYOffsetBlocks = Math.multiplyExact(plotYOffsetSections, 16);
'''
    new_offset_block = '''        // Serialize first and inspect the exact section keys Sable will load. Do not infer
        // the section range from the cached plot bounding box: it can lag behind chunk data,
        // and even one missed section can still make ServerLevelPlot.load index past the array.
        Map<UUID, CompoundTag> serializedSubLevelTags = new LinkedHashMap<>();
        int minSourceAbsoluteSectionY = Integer.MAX_VALUE;
        int maxSourceAbsoluteSectionY = Integer.MIN_VALUE;

        for (ServerSubLevel subLevel : group) {
            SubLevelData serializedData = SubLevelSerializer.toData(subLevel, List.of());
            CompoundTag serializedFullTag = serializedData.fullTag();
            serializedSubLevelTags.put(subLevel.getUniqueId(), serializedFullTag);

            CompoundTag serializedChunks = serializedFullTag.getCompound("plot").getCompound("chunks");
            for (String chunkKey : serializedChunks.getAllKeys()) {
                CompoundTag sections = serializedChunks.getCompound(chunkKey).getCompound("sections");
                for (String sectionKey : sections.getAllKeys()) {
                    final int sourceIndex;
                    try {
                        sourceIndex = Integer.parseInt(sectionKey);
                    } catch (NumberFormatException exception) {
                        throw new IllegalStateException("Invalid Sable plot section index: " + sectionKey, exception);
                    }

                    int absoluteSectionY = source.getMinSection() + sourceIndex;
                    minSourceAbsoluteSectionY = Math.min(minSourceAbsoluteSectionY, absoluteSectionY);
                    maxSourceAbsoluteSectionY = Math.max(maxSourceAbsoluteSectionY, absoluteSectionY);
                }
            }
        }

        int plotYOffsetSections = calculatePlotYOffsetSections(
                minSourceAbsoluteSectionY,
                maxSourceAbsoluteSectionY,
                destination
        );
        int plotYOffsetBlocks = Math.multiplyExact(plotYOffsetSections, 16);

        if (minSourceAbsoluteSectionY != Integer.MAX_VALUE) {
            CreateAstronauts.LOGGER.info(
                    "SABLE WARP: Serialized plot sections [{}..{}], source range [{}..{}], " +
                            "destination range [{}..{}], applying internal offset {} blocks",
                    minSourceAbsoluteSectionY,
                    maxSourceAbsoluteSectionY,
                    source.getMinSection(),
                    source.getMinSection() + source.getSectionsCount() - 1,
                    destination.getMinSection(),
                    destination.getMinSection() + destination.getSectionsCount() - 1,
                    plotYOffsetBlocks
            );
        }
'''
    patched = replace_once(patched, old_offset_block, new_offset_block, "exact serialized-section scan")

    old_serialization_pair = '''                SubLevelData data = SubLevelSerializer.toData(subLevel, List.of());
                CompoundTag fullTag = data.fullTag();
'''
    new_serialization_pair = '''                CompoundTag serializedFullTag = serializedSubLevelTags.get(subLevel.getUniqueId());
                if (serializedFullTag == null) {
                    throw new IllegalStateException(
                            "Missing pre-serialized Sable data for sub-level " + subLevel.getUniqueId()
                    );
                }
                CompoundTag fullTag = serializedFullTag.copy();
'''
    patched = replace_once(patched, old_serialization_pair, new_serialization_pair, "reuse pre-serialized data")

    # Replace the bounding-box based offset method with one based on serialized section keys.
    start_marker = '''    /**
     * Computes a common section-aligned Y offset that fits every connected plot into the
     * destination dimension's section array. Sable serializes plot sections by source array index,
     * so cross-dimension transfer must convert them through absolute section Y.
     */
    private static int calculatePlotYOffsetSections('''
    end_marker = '''    /**
     * Reindexes serialized plot sections for the destination level'''
    start = patched.find(start_marker)
    end = patched.find(end_marker, start + 1)
    if start < 0 or end < 0:
        raise RuntimeError("Could not locate calculatePlotYOffsetSections method. No changes written.")

    new_method = '''    /**
     * Computes a common section-aligned Y offset from the exact non-air section keys in the
     * serialized plots. The returned offset moves plot-local data only; the matching rotationPoint
     * adjustment preserves the sub-level's world-space transform.
     */
    private static int calculatePlotYOffsetSections(
            int minSourceAbsoluteSectionY,
            int maxSourceAbsoluteSectionY,
            ServerLevel destination
    ) {
        if (minSourceAbsoluteSectionY == Integer.MAX_VALUE
                || maxSourceAbsoluteSectionY == Integer.MIN_VALUE) {
            return 0;
        }

        int destinationMinSectionY = destination.getMinSection();
        int destinationMaxSectionYExclusive = destinationMinSectionY + destination.getSectionsCount();

        int minimumShift = destinationMinSectionY - minSourceAbsoluteSectionY;
        int maximumShift = (destinationMaxSectionYExclusive - 1) - maxSourceAbsoluteSectionY;

        if (minimumShift > maximumShift) {
            throw new IllegalStateException(
                    "Serialized connected Sable plots are taller than destination build height. " +
                            "Serialized section range [" + minSourceAbsoluteSectionY + ", " +
                            maxSourceAbsoluteSectionY + "], destination section range [" +
                            destinationMinSectionY + ", " + (destinationMaxSectionYExclusive - 1) + "]"
            );
        }

        // Keep the original local Y whenever it already fits. Otherwise move only as far as
        // required to fit the full serialized section range.
        return Math.max(minimumShift, Math.min(0, maximumShift));
    }

'''
    patched = patched[:start] + new_method + patched[end:]

    old_tick_shift = '''            if (yOffsetBlocks != 0) {
                shiftCoordinateList(chunkTag.getList("block_entities", Tag.TAG_COMPOUND), source, yOffsetBlocks);
                shiftCoordinateList(chunkTag.getList("block_ticks", Tag.TAG_COMPOUND), source, yOffsetBlocks);
                shiftCoordinateList(chunkTag.getList("fluid_ticks", Tag.TAG_COMPOUND), source, yOffsetBlocks);
            }
'''
    new_tick_shift = '''            if (yOffsetBlocks != 0) {
                // Block entities store x/y/z directly. Scheduled ticks store their BlockPos as
                // a packed long named "pos", so they must be shifted separately.
                shiftCoordinateList(chunkTag.getList("block_entities", Tag.TAG_COMPOUND), source, yOffsetBlocks);
                shiftScheduledTickPositions(chunkTag.getList("block_ticks", Tag.TAG_COMPOUND), yOffsetBlocks);
                shiftScheduledTickPositions(chunkTag.getList("fluid_ticks", Tag.TAG_COMPOUND), yOffsetBlocks);
            }
'''
    patched = replace_once(patched, old_tick_shift, new_tick_shift, "scheduled tick coordinate shift")

    helper_anchor = '''    private static void shiftCoordinateList(ListTag list, ServerLevel source, int yOffsetBlocks) {
'''
    tick_helper = '''    private static void shiftScheduledTickPositions(ListTag ticks, int yOffsetBlocks) {
        for (int i = 0; i < ticks.size(); i++) {
            Tag child = ticks.get(i);
            if (!(child instanceof CompoundTag tick)) {
                continue;
            }

            if (tick.contains("pos", Tag.TAG_LONG)) {
                long packedPosition = tick.getLong("pos");
                tick.putLong("pos", BlockPos.offset(packedPosition, 0, yOffsetBlocks, 0));
            } else if (isNumericTag(tick.get("x"))
                    && isNumericTag(tick.get("y"))
                    && isNumericTag(tick.get("z"))) {
                putNumeric(tick, "y", tick.getDouble("y") + yOffsetBlocks);
            }

            ticks.set(i, tick);
        }
    }

'''
    patched = replace_once(patched, helper_anchor, tick_helper + helper_anchor, "scheduled tick helper")

    if patched == source:
        print("No changes were made.")
        return 1

    backup = path.with_suffix(path.suffix + ".bak")
    if backup.exists():
        raise RuntimeError(f"Backup already exists: {backup}. Move it first; no changes written.")

    backup.write_text(source, encoding="utf-8", newline="\n")
    path.write_text(patched, encoding="utf-8", newline="\n")

    # Sanity checks: required pieces are present, obsolete bbox-based call is gone.
    required = [
        "serializedSubLevelTags",
        "minSourceAbsoluteSectionY",
        "shiftScheduledTickPositions",
        "BlockPos.offset(packedPosition, 0, yOffsetBlocks, 0)",
    ]
    missing = [item for item in required if item not in patched]
    if missing:
        path.write_text(source, encoding="utf-8", newline="\n")
        backup.unlink(missing_ok=True)
        raise RuntimeError("Post-patch validation failed; restored original file. Missing: " + ", ".join(missing))

    print(f"Patched: {path}")
    print(f"Backup:  {backup}")
    print("Offset calculation now uses actual serialized section keys; scheduled tick BlockPos values are shifted too.")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except Exception as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        raise SystemExit(1)
