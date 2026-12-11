package net.wtworkshop.oneblock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/** Every OneBlock in the world, saved with the overworld. */
public final class SiteData extends SavedData {
    public static final String NAME = "wt_oneblock";

    /** One OneBlock and its progress. */
    public static final class Site {
        public final ResourceKey<Level> dimension;
        public final BlockPos pos;
        public ResourceLocation phase;
        public int progress;          // breaks done in the current phase
        public long totalBroken;      // breaks over the block's lifetime
        public int cycles;            // times the final phase has been completed
        public final Map<String, Integer> placed = new HashMap<>(); // per entry key, this phase
        @Nullable public ResourceKey<LootTable> pendingReward;

        Site(ResourceKey<Level> dimension, BlockPos pos, ResourceLocation phase) {
            this.dimension = dimension; this.pos = pos.immutable(); this.phase = phase;
        }

        /** A site not stored anywhere; for tests and previews. */
        public static Site detached(ResourceLocation phase) { return new Site(Level.OVERWORLD, BlockPos.ZERO, phase); }

        public void enterPhase(ResourceLocation id) { phase = id; progress = 0; placed.clear(); }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("dim", dimension.location().toString());
            t.put("pos", NbtUtils.writeBlockPos(pos));
            t.putString("phase", phase.toString());
            t.putInt("progress", progress);
            t.putLong("total", totalBroken);
            t.putInt("cycles", cycles);
            CompoundTag p = new CompoundTag();
            placed.forEach(p::putInt);
            t.put("placed", p);
            if (pendingReward != null) t.putString("reward", pendingReward.location().toString());
            return t;
        }

        @Nullable
        static Site load(CompoundTag t) {
            ResourceLocation dim = ResourceLocation.tryParse(t.getString("dim"));
            ResourceLocation phase = ResourceLocation.tryParse(t.getString("phase"));
            Optional<BlockPos> pos = NbtUtils.readBlockPos(t, "pos");
            if (dim == null || phase == null || pos.isEmpty()) return null;
            Site s = new Site(ResourceKey.create(Registries.DIMENSION, dim), pos.get(), phase);
            s.progress = t.getInt("progress");
            s.totalBroken = t.getLong("total");
            s.cycles = t.getInt("cycles");
            CompoundTag p = t.getCompound("placed");
            for (String k : p.getAllKeys()) s.placed.put(k, p.getInt(k));
            if (t.contains("reward")) {
                ResourceLocation r = ResourceLocation.tryParse(t.getString("reward"));
                if (r != null) s.pendingReward = ResourceKey.create(Registries.LOOT_TABLE, r);
            }
            return s;
        }
    }

    private final Map<ResourceKey<Level>, Map<BlockPos, Site>> sites = new HashMap<>();
    public boolean legacyImported;

    public static SiteData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(SiteData::new, SiteData::load), NAME);
    }

    @Nullable public Site at(ResourceKey<Level> dim, BlockPos pos) {
        Map<BlockPos, Site> m = sites.get(dim);
        return m == null ? null : m.get(pos);
    }

    public Collection<Site> in(ResourceKey<Level> dim) {
        Map<BlockPos, Site> m = sites.get(dim);
        return m == null ? List.of() : m.values();
    }

    public List<Site> all() {
        List<Site> out = new ArrayList<>();
        sites.values().forEach(m -> out.addAll(m.values()));
        return out;
    }

    public Site add(ResourceKey<Level> dim, BlockPos pos, ResourceLocation phase) {
        Site s = new Site(dim, pos, phase);
        sites.computeIfAbsent(dim, d -> new HashMap<>()).put(s.pos, s);
        setDirty();
        return s;
    }

    public boolean remove(ResourceKey<Level> dim, BlockPos pos) {
        Map<BlockPos, Site> m = sites.get(dim);
        boolean removed = m != null && m.remove(pos) != null;
        if (removed) setDirty();
        return removed;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Site s : all()) list.add(s.save());
        tag.put("sites", list);
        tag.putBoolean("legacyImported", legacyImported);
        return tag;
    }

    public static SiteData loadForTest(CompoundTag tag, HolderLookup.Provider registries) { return load(tag, registries); }

    private static SiteData load(CompoundTag tag, HolderLookup.Provider registries) {
        SiteData d = new SiteData();
        ListTag list = tag.getList("sites", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            Site s = Site.load(list.getCompound(i));
            if (s != null) d.sites.computeIfAbsent(s.dimension, k -> new HashMap<>()).put(s.pos, s);
        }
        d.legacyImported = tag.getBoolean("legacyImported");
        return d;
    }
}
