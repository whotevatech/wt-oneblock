package net.wtworkshop.oneblock.data;

import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;

/**
 * The ordered list of phases a OneBlock moves through. The highest-priority progression wins, so a modpack can
 * replace the built-in one simply by shipping its own with a higher priority.
 * <pre>
 * data/&lt;ns&gt;/wt_oneblock/progression/&lt;id&gt;.json
 * {
 *   "priority": 100,
 *   "phases": ["ns:meadow", "ns:caves", ...],   // the last phase repeats forever
 *   "legacy": { "oneblock.phases.00": "ns:meadow" }  // optional: how to map phases from the old OneBlock mod
 * }
 * </pre>
 */
public record Progression(ResourceLocation id, int priority, List<ResourceLocation> phases, Map<String, ResourceLocation> legacy) {
}
