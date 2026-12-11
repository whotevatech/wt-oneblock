package net.wtworkshop.oneblock.data;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.wtworkshop.oneblock.WTOneBlock;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/** Loads phases, phase additions and progressions from data packs and keeps the active progression. */
public final class PhaseData extends SimplePreparableReloadListener<PhaseData.Raw> {
    private static final Gson GSON = new Gson();
    private static volatile Snapshot current = Snapshot.EMPTY;

    record Raw(Map<ResourceLocation, JsonElement> phases, Map<ResourceLocation, JsonElement> additions,
               Map<ResourceLocation, JsonElement> progressions) {}

    /** Immutable view used by the engine; swapped atomically on reload. */
    public record Snapshot(Map<ResourceLocation, Phase> phases, @Nullable Progression progression, List<Phase> order) {
        static final Snapshot EMPTY = new Snapshot(Map.of(), null, List.of());

        @Nullable public Phase phase(@Nullable ResourceLocation id) { return id == null ? null : phases.get(id); }
        public int indexOf(ResourceLocation id) {
            for (int i = 0; i < order.size(); i++) if (order.get(i).id().equals(id)) return i;
            return -1;
        }
        @Nullable public Phase first() { return order.isEmpty() ? null : order.get(0); }
        /** Next phase, or the same one when it is the last (the last phase repeats forever). */
        @Nullable public Phase next(ResourceLocation id) {
            int i = indexOf(id);
            if (i < 0) return first();
            return order.get(Math.min(i + 1, order.size() - 1));
        }
        public boolean isLast(ResourceLocation id) { int i = indexOf(id); return i >= 0 && i == order.size() - 1; }
    }

    public static Snapshot get() { return current; }

    @Override
    protected Raw prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, JsonElement> phases = new HashMap<>(), additions = new HashMap<>(), progressions = new HashMap<>();
        SimpleJsonResourceReloadListener.scanDirectory(manager, WTOneBlock.ID + "/phase", GSON, phases);
        SimpleJsonResourceReloadListener.scanDirectory(manager, WTOneBlock.ID + "/phase_addition", GSON, additions);
        SimpleJsonResourceReloadListener.scanDirectory(manager, WTOneBlock.ID + "/progression", GSON, progressions);
        return new Raw(phases, additions, progressions);
    }

    @Override
    protected void apply(Raw raw, ResourceManager manager, ProfilerFiller profiler) {
        current = build(raw);
    }

    static Snapshot build(Raw raw) {
        List<String> warnings = new ArrayList<>();
        Map<ResourceLocation, JsonObject> phaseJson = new TreeMap<>();
        raw.phases.forEach((id, el) -> { if (el.isJsonObject()) phaseJson.put(id, el.getAsJsonObject().deepCopy()); });

        // Merge additions into their phase's "first"/"pool" arrays before parsing.
        new TreeMap<>(raw.additions).forEach((id, el) -> {
            if (!el.isJsonObject()) return;
            JsonObject add = el.getAsJsonObject();
            ResourceLocation target = ResourceLocation.tryParse(GsonHelper.getAsString(add, "phase", ""));
            JsonObject phase = target == null ? null : phaseJson.get(target);
            if (phase == null) { warnings.add("phase_addition " + id + ": unknown phase " + target); return; }
            for (String list : new String[]{"first", "pool"}) {
                if (!add.has(list)) continue;
                JsonArray into = phase.has(list) ? phase.getAsJsonArray(list) : new JsonArray();
                add.getAsJsonArray(list).forEach(into::add);
                phase.add(list, into);
            }
        });

        Map<ResourceLocation, Phase> phases = new LinkedHashMap<>();
        phaseJson.forEach((id, o) -> {
            try { phases.put(id, parsePhase(id, o, warnings::add)); }
            catch (Exception e) { warnings.add("phase " + id + ": " + e.getMessage()); }
        });

        Progression best = null;
        for (var e : new TreeMap<>(raw.progressions).entrySet()) {
            if (!e.getValue().isJsonObject()) continue;
            JsonObject o = e.getValue().getAsJsonObject();
            List<ResourceLocation> ids = new ArrayList<>();
            for (JsonElement p : GsonHelper.getAsJsonArray(o, "phases", new JsonArray())) {
                ResourceLocation rl = ResourceLocation.tryParse(p.getAsString());
                if (rl != null && phases.containsKey(rl)) ids.add(rl);
                else warnings.add("progression " + e.getKey() + ": unknown phase " + p.getAsString());
            }
            Map<String, ResourceLocation> legacy = new HashMap<>();
            if (o.has("legacy")) for (var l : o.getAsJsonObject("legacy").entrySet()) {
                ResourceLocation rl = ResourceLocation.tryParse(l.getValue().getAsString());
                if (rl != null) legacy.put(l.getKey(), rl);
            }
            Progression prog = new Progression(e.getKey(), GsonHelper.getAsInt(o, "priority", 0), List.copyOf(ids), Map.copyOf(legacy));
            if (ids.isEmpty()) continue;
            if (best == null || prog.priority() > best.priority()) best = prog;
        }
        List<Phase> order = new ArrayList<>();
        if (best != null) for (ResourceLocation id : best.phases()) order.add(phases.get(id));

        warnings.forEach(w -> WTOneBlock.LOG.warn("[WT OneBlock] {}", w));
        WTOneBlock.LOG.info("[WT OneBlock] Loaded {} phases; active progression {} ({} phases)",
                phases.size(), best == null ? "none" : best.id(), order.size());
        return new Snapshot(Map.copyOf(phases), best, List.copyOf(order));
    }

    static Phase parsePhase(ResourceLocation id, JsonObject o, java.util.function.Consumer<String> warn) {
        Component name = text(o.get("name"), Component.literal(id.getPath()));
        Component desc = text(o.get("description"), Component.empty());
        int length = Math.max(0, GsonHelper.getAsInt(o, "length", 0));
        List<Entry> first = entries(o, "first", id, warn), pool = entries(o, "pool", id, warn);
        ResourceKey<net.minecraft.world.level.storage.loot.LootTable> reward = null;
        String r = GsonHelper.getAsString(o, "end_reward", "");
        if (!r.isEmpty() && ResourceLocation.tryParse(r) != null)
            reward = ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.parse(r));
        if (pool.stream().noneMatch(Entry::isPlaceable)) warn.accept("phase " + id + " has no placeable blocks in its pool");
        return new Phase(id, name, desc, length, List.copyOf(first), List.copyOf(pool), reward);
    }

    private static List<Entry> entries(JsonObject o, String key, ResourceLocation id, java.util.function.Consumer<String> warn) {
        List<Entry> out = new ArrayList<>();
        if (!o.has(key)) return out;
        JsonArray arr = o.getAsJsonArray(key);
        for (int i = 0; i < arr.size(); i++) {
            if (!arr.get(i).isJsonObject()) continue;
            Entry e = Entry.parse(arr.get(i).getAsJsonObject(), "phase " + id + " " + key + "[" + i + "]", warn);
            if (e != null) out.add(e);
        }
        return out;
    }

    private static Component text(@Nullable JsonElement el, Component fallback) {
        if (el == null) return fallback;
        return ComponentSerialization.CODEC.parse(JsonOps.INSTANCE, el).result().orElse(fallback);
    }
}
