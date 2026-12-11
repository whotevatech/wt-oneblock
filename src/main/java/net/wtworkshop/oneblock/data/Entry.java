package net.wtworkshop.oneblock.data;

import com.google.gson.JsonObject;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jetbrains.annotations.Nullable;

/**
 * One thing a OneBlock can turn into.
 * <ul>
 *   <li>{@code block}: {@code "block": "minecraft:oak_log[axis=y]"}</li>
 *   <li>{@code chest}: a chest filled from {@code "loot_table"}</li>
 *   <li>{@code suspicious}: suspicious sand/gravel ({@code "block"}) brushed for {@code "loot_table"}</li>
 *   <li>{@code mob}: spawns {@code "count"} x {@code "entity"} on top, and a normal block from the pool is placed</li>
 * </ul>
 * Every entry takes {@code weight} (default 1), {@code min} (guaranteed times per phase) and {@code max} (cap per phase, 0 = none).
 */
public record Entry(Type type, @Nullable BlockState state, @Nullable EntityType<?> entity, int count,
                    @Nullable ResourceKey<LootTable> lootTable, int weight, int min, int max, String key) {

    public enum Type { BLOCK, CHEST, SUSPICIOUS, MOB }

    public boolean isPlaceable() { return type != Type.MOB; }

    /** Parses an entry, or returns null (with a reason) when it references something not installed. */
    @Nullable
    public static Entry parse(JsonObject o, String where, java.util.function.Consumer<String> warn) {
        String typeName = GsonHelper.getAsString(o, "type", "block").toLowerCase(java.util.Locale.ROOT);
        Type type = switch (typeName) {
            case "block" -> Type.BLOCK;
            case "chest", "gift" -> Type.CHEST;
            case "suspicious", "archaeology" -> Type.SUSPICIOUS;
            case "mob", "entity" -> Type.MOB;
            default -> null;
        };
        if (type == null) { warn.accept(where + ": unknown entry type '" + typeName + "'"); return null; }
        int weight = GsonHelper.getAsInt(o, "weight", 1);
        int min = GsonHelper.getAsInt(o, "min", GsonHelper.getAsInt(o, "min_times", 0));
        int max = GsonHelper.getAsInt(o, "max", GsonHelper.getAsInt(o, "max_times", 0));
        BlockState state = null; EntityType<?> entity = null; ResourceKey<LootTable> loot = null; int count = 1;
        String target;
        switch (type) {
            case BLOCK, SUSPICIOUS -> {
                target = GsonHelper.getAsString(o, "block", GsonHelper.getAsString(o, "id",
                        type == Type.SUSPICIOUS ? "minecraft:suspicious_sand" : ""));
                state = parseState(target);
                if (state == null) { warn.accept(where + ": block '" + target + "' is not installed, skipped"); return null; }
                if (type == Type.SUSPICIOUS) loot = lootKey(o, where, warn);
                if (type == Type.SUSPICIOUS && loot == null) return null;
            }
            case CHEST -> {
                target = GsonHelper.getAsString(o, "block", "minecraft:chest");
                state = parseState(target);
                if (state == null) state = Blocks.CHEST.defaultBlockState();
                loot = lootKey(o, where, warn);
                if (loot == null) return null;
            }
            case MOB -> {
                target = GsonHelper.getAsString(o, "entity", GsonHelper.getAsString(o, "id", ""));
                ResourceLocation rl = ResourceLocation.tryParse(target);
                entity = rl == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(rl).orElse(null);
                if (entity == null) { warn.accept(where + ": entity '" + target + "' is not installed, skipped"); return null; }
                count = Math.max(1, GsonHelper.getAsInt(o, "count", 1));
            }
            default -> throw new IllegalStateException();
        }
        String key = typeName + "|" + target + "|" + (loot == null ? "" : loot.location());
        return new Entry(type, state, entity, count, loot, Math.max(0, weight), Math.max(0, min), Math.max(0, max), key);
    }

    @Nullable
    private static ResourceKey<LootTable> lootKey(JsonObject o, String where, java.util.function.Consumer<String> warn) {
        String s = GsonHelper.getAsString(o, "loot_table", "");
        ResourceLocation rl = ResourceLocation.tryParse(s);
        if (s.isEmpty() || rl == null) { warn.accept(where + ": missing or invalid loot_table"); return null; }
        return ResourceKey.create(Registries.LOOT_TABLE, rl);
    }

    @Nullable
    public static BlockState parseState(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            BlockState st = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), s, false).blockState();
            return st.isAir() ? null : st;
        } catch (CommandSyntaxException e) {
            return null;
        }
    }
}
