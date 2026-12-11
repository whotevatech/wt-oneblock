package net.wtworkshop.oneblock;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.wtworkshop.oneblock.data.Phase;
import net.wtworkshop.oneblock.data.PhaseData;
import net.wtworkshop.oneblock.data.Progression;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One-time import of block positions and progress saved by the older "OneBlock" mod
 * ({@code <world>/data/oneblock.dat}), so existing islands carry on where they were. The old file is left untouched.
 */
final class LegacyImport {
    private static final Pattern NUMBER = Pattern.compile("(\\d+)$");

    private LegacyImport() {}

    static void run(MinecraftServer server) {
        SiteData data = SiteData.get(server);
        if (data.legacyImported) return;
        Path file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve("oneblock.dat");
        if (!Files.isRegularFile(file)) { data.legacyImported = true; data.setDirty(); return; }
        PhaseData.Snapshot snap = PhaseData.get();
        if (snap.first() == null) {
            WTOneBlock.LOG.warn("[WT OneBlock] Found {} but no progression is loaded yet; will retry next start", file);
            return;
        }
        try {
            int imported = importFrom(file, data, snap);
            data.legacyImported = true;
            data.setDirty();
            WTOneBlock.LOG.info("[WT OneBlock] Imported {} OneBlock(s) from the old OneBlock mod's save data", imported);
        } catch (Exception e) {
            WTOneBlock.LOG.error("[WT OneBlock] Couldn't read old OneBlock data from {}", file, e);
        }
    }

    /** Reads an old {@code oneblock.dat} into {@code data}; returns how many sites were added. */
    static int importFrom(Path file, SiteData data, PhaseData.Snapshot snap) throws java.io.IOException {
        int imported = 0;
        CompoundTag root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
        ListTag list = root.getCompound("data").getList("oneblock", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            BlockPos pos = new BlockPos(t.getInt("x"), t.getInt("y"), t.getInt("z"));
            if (data.at(Level.OVERWORLD, pos) != null) continue;
            Phase phase = map(snap, t.getString("name"));
            SiteData.Site site = data.add(Level.OVERWORLD, pos, phase.id());
            int counter = t.getInt("counter");
            site.progress = phase.length() > 0 ? Math.min(counter, phase.length() - 1) : counter;
            site.totalBroken = counter;
            imported++;
        }
        return imported;
    }

    /** Old phase name (e.g. "oneblock.phases.03") -> our phase: explicit mapping first, else by phase number. */
    static Phase map(PhaseData.Snapshot snap, String oldName) {
        Progression prog = snap.progression();
        if (prog != null) {
            ResourceLocation mapped = prog.legacy().get(oldName);
            Phase p = snap.phase(mapped);
            if (p != null) return p;
        }
        if (oldName.endsWith(".all")) return snap.order().get(snap.order().size() - 1);
        Matcher m = NUMBER.matcher(oldName);
        if (m.find()) {
            int n = Integer.parseInt(m.group(1));
            return snap.order().get(Math.min(n, snap.order().size() - 1));
        }
        return snap.first();
    }
}
