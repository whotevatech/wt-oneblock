package net.wtworkshop.oneblock.data;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * A phase of a progression.
 * <pre>
 * data/&lt;ns&gt;/wt_oneblock/phase/&lt;id&gt;.json
 * {
 *   "name": "The Meadow",                 // text or text component
 *   "description": "Flowers, logs and the first bees.",
 *   "length": 240,                        // breaks to finish the phase
 *   "first": [ entry, ... ],              // placed in order at the start of the phase
 *   "pool":  [ entry, ... ],              // weighted random after that
 *   "end_reward": "ns:loot/table"         // optional chest given as the first block of the next phase
 * }
 * </pre>
 * Extra entries can be appended from other packs with {@code wt_oneblock/phase_addition/*.json}:
 * {@code {"phase": "ns:id", "pool": [...], "first": [...]}}.
 */
public record Phase(ResourceLocation id, Component name, Component description, int length,
                    List<Entry> first, List<Entry> pool, @Nullable ResourceKey<LootTable> endReward) {
}
