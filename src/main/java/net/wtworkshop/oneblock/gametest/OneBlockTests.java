package net.wtworkshop.oneblock.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.wtworkshop.oneblock.OneBlockEngine;
import net.wtworkshop.oneblock.SiteData;
import net.wtworkshop.oneblock.WTOneBlock;
import net.wtworkshop.oneblock.data.Entry;
import net.wtworkshop.oneblock.data.Phase;
import net.wtworkshop.oneblock.data.PhaseData;

import java.util.HashMap;
import java.util.Map;

@GameTestHolder(WTOneBlock.ID) @PrefixGameTestTemplate(false)
public final class OneBlockTests {
    private static final ResourceLocation MEADOW = WTOneBlock.id("meadow"), WOODS = WTOneBlock.id("woods");

    private static SiteData.Site site(GameTestHelper h, BlockPos rel) {
        ServerLevel level = h.getLevel();
        BlockPos pos = h.absolutePos(rel);
        SiteData.get(level.getServer()).remove(level.dimension(), pos);
        return OneBlockEngine.create(level, pos, false);
    }

    @GameTest(template = "empty")
    public static void defaultProgressionLoads(GameTestHelper h) {
        PhaseData.Snapshot s = PhaseData.get();
        if (s.progression() != null && s.progression().id().equals(WTOneBlock.id("default"))) {
            h.assertTrue(s.order().size() == 6, "expected 6 default phases, got " + s.order().size());
            h.assertTrue(s.first() != null && s.first().id().equals(MEADOW), "first phase should be meadow");
        }
        h.succeed();
    }

    /** The block an entry places (chests and suspicious blocks included). */
    private static net.minecraft.world.level.block.Block blockOf(Entry e) {
        return e.state() != null ? e.state().getBlock() : Blocks.CHEST;
    }

    @GameTest(template = "empty")
    public static void coreBlockStartsAOneBlock(GameTestHelper h) {
        BlockPos rel = new BlockPos(1, 2, 1);
        Phase first = PhaseData.get().first();
        SiteData.get(h.getLevel().getServer()).remove(h.getLevel().dimension(), h.absolutePos(rel));
        h.setBlock(rel, WTOneBlock.CORE.get());
        h.succeedWhen(() -> {
            h.assertBlockNotPresent(WTOneBlock.CORE.get(), rel);
            h.assertBlockNotPresent(Blocks.AIR, rel);
            if (!first.first().isEmpty()) h.assertBlockPresent(blockOf(first.first().get(0)), rel);
            h.assertTrue(SiteData.get(h.getLevel().getServer()).at(h.getLevel().dimension(), h.absolutePos(rel)) != null, "site not registered");
        });
    }

    @GameTest(template = "empty")
    public static void breakingCountsAndFollowsFirstList(GameTestHelper h) {
        BlockPos rel = new BlockPos(1, 2, 1);
        Phase first = PhaseData.get().first();
        h.assertTrue(first.first().size() >= 3, "test needs a first phase with 3+ 'first' entries");
        SiteData.Site site = site(h, rel);
        h.assertBlockPresent(blockOf(first.first().get(0)), rel);
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(h.getLevel());
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        player.gameMode.destroyBlock(h.absolutePos(rel));
        h.runAfterDelay(2, () -> {
            h.assertTrue(site.progress == 1, "progress should be 1, was " + site.progress);
            h.assertBlockPresent(blockOf(first.first().get(1)), rel);
            player.gameMode.destroyBlock(h.absolutePos(rel));
            h.runAfterDelay(2, () -> {
                h.assertTrue(site.progress == 2, "progress should be 2, was " + site.progress);
                h.assertBlockPresent(blockOf(first.first().get(2)), rel);
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty")
    public static void finishingAPhaseMovesOnWithAReward(GameTestHelper h) {
        BlockPos rel = new BlockPos(1, 2, 1);
        var snap = PhaseData.get();
        Phase first = snap.first(), second = snap.order().get(1);
        SiteData.Site site = site(h, rel);
        site.progress = first.length() - 1;
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(h.getLevel());
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        player.gameMode.destroyBlock(h.absolutePos(rel));
        h.runAfterDelay(2, () -> {
            h.assertTrue(site.phase.equals(second.id()), "should be in " + second.id() + ", is " + site.phase);
            h.assertTrue(site.progress == 0, "progress should reset");
            h.assertBlockPresent(Blocks.CHEST, rel);
            h.assertTrue(h.getLevel().getBlockEntity(h.absolutePos(rel)) instanceof ChestBlockEntity c
                    && c.getLootTable() != null && c.getLootTable().equals(first.endReward()), "reward chest missing");
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void sandDoesNotFallOutOfTheOneBlock(GameTestHelper h) {
        BlockPos rel = new BlockPos(1, 3, 1);
        site(h, rel);
        h.setBlock(rel, Blocks.SAND);
        h.getLevel().scheduleTick(h.absolutePos(rel), Blocks.SAND, 1);
        h.runAfterDelay(6, () -> {
            h.assertBlockPresent(Blocks.SAND, rel);
            h.assertBlockNotPresent(Blocks.SAND, rel.below());
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void lostBlocksAreRefilledWithoutProgress(GameTestHelper h) {
        BlockPos rel = new BlockPos(1, 2, 1);
        SiteData.Site site = site(h, rel);
        h.setBlock(rel, Blocks.AIR);
        h.succeedWhen(() -> {
            h.assertBlockNotPresent(Blocks.AIR, rel);
            h.assertTrue(site.progress == 0, "explosion-style loss must not count");
        });
    }

    @GameTest(template = "empty")
    public static void guaranteedAndCappedEntriesAreRespected(GameTestHelper h) {
        for (Phase phase : PhaseData.get().order()) {
            if (phase.length() == 0) continue;
            for (int run = 0; run < 20; run++) {
                SiteData.Site fake = SiteData.Site.detached(phase.id());
                Map<String, Integer> seen = new HashMap<>();
                for (fake.progress = phase.first().size(); fake.progress < phase.length(); fake.progress++) {
                    Entry e = OneBlockEngine.choose(phase, fake, h.getLevel().getRandom());
                    h.assertTrue(e != null, phase.id() + " picked nothing");
                    fake.placed.merge(e.key(), 1, Integer::sum);
                    seen.merge(e.key(), 1, Integer::sum);
                }
                for (Entry e : phase.pool()) {
                    int n = seen.getOrDefault(e.key(), 0);
                    h.assertTrue(n >= e.min(), phase.id() + ": " + e.key() + " appeared " + n + " < min " + e.min());
                    h.assertTrue(e.max() == 0 || n <= e.max(), phase.id() + ": " + e.key() + " appeared " + n + " > max " + e.max());
                }
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void oldOneBlockMarkerLoadsAsCore(GameTestHelper h) {
        var old = ResourceLocation.fromNamespaceAndPath("oneblock", "one_stone");
        h.assertTrue(net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(old) == WTOneBlock.CORE.get(), "alias for oneblock:one_stone missing");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void oldPhaseNamesMapByNumber(GameTestHelper h) {
        var snap = PhaseData.get();
        var order = snap.order();
        var last = order.get(order.size() - 1).id();
        h.assertTrue(net.wtworkshop.oneblock.LegacyImportAccess.map(snap, "oneblock.phases.00").id().equals(order.get(0).id()), "00 -> first");
        h.assertTrue(net.wtworkshop.oneblock.LegacyImportAccess.map(snap, "oneblock.phases.01").id().equals(order.get(1).id()), "01 -> second");
        h.assertTrue(net.wtworkshop.oneblock.LegacyImportAccess.map(snap, "oneblock.phases.13").id().equals(order.get(Math.min(13, order.size() - 1)).id()), "13 -> 14th or last");
        h.assertTrue(net.wtworkshop.oneblock.LegacyImportAccess.map(snap, "oneblock.phases.all").id().equals(last), "all -> last");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void sitesSurviveSaveAndLoad(GameTestHelper h) {
        var data = new SiteData();
        var s = data.add(h.getLevel().dimension(), new BlockPos(5, 64, -3), WOODS);
        s.progress = 42; s.totalBroken = 300; s.placed.put("chest|x|y", 2);
        var tag = data.save(new net.minecraft.nbt.CompoundTag(), h.getLevel().registryAccess());
        var back = SiteData.loadForTest(tag, h.getLevel().registryAccess()).at(h.getLevel().dimension(), new BlockPos(5, 64, -3));
        h.assertTrue(back != null && back.progress == 42 && back.totalBroken == 300 && back.phase.equals(WOODS) && back.placed.get("chest|x|y") == 2, "round trip lost data");
        h.succeed();
    }

    /** Imports a real save file from the old mod when one is supplied with -Dwt_oneblock.legacyTestFile=... */
    @GameTest(template = "empty", required = false)
    public static void importsARealOldSave(GameTestHelper h) throws Exception {
        String file = System.getProperty("wt_oneblock.legacyTestFile");
        if (file == null) { h.succeed(); return; }
        var data = new SiteData();
        int n = net.wtworkshop.oneblock.LegacyImportAccess.importFrom(java.nio.file.Path.of(file), data, PhaseData.get());
        var s = data.at(net.minecraft.world.level.Level.OVERWORLD, new BlockPos(0, 64, 0));
        net.wtworkshop.oneblock.WTOneBlock.LOG.info("[WT OneBlock test] imported {} site(s); 0,64,0 -> {} progress {} total {}", n, s == null ? null : s.phase, s == null ? -1 : s.progress, s == null ? -1 : s.totalBroken);
        h.assertTrue(n == 1 && s != null, "expected the one island at 0,64,0");
        h.succeed();
    }

    /** Every loot table the active progression points at must exist (catches typos in pack data). */
    @GameTest(template = "empty")
    public static void everyReferencedLootTableExists(GameTestHelper h) {
        var server = h.getLevel().getServer();
        java.util.List<String> missing = new java.util.ArrayList<>();
        for (Phase p : PhaseData.get().order()) {
            java.util.List<net.minecraft.resources.ResourceKey<net.minecraft.world.level.storage.loot.LootTable>> keys = new java.util.ArrayList<>();
            if (p.endReward() != null) keys.add(p.endReward());
            for (Entry e : p.first()) if (e.lootTable() != null) keys.add(e.lootTable());
            for (Entry e : p.pool()) if (e.lootTable() != null) keys.add(e.lootTable());
            for (var k : keys)
                if (server.reloadableRegistries().getLootTable(k) == net.minecraft.world.level.storage.loot.LootTable.EMPTY)
                    missing.add(p.id() + " -> " + k.location());
        }
        WTOneBlock.LOG.info("[WT OneBlock test] progression {} with {} phases, missing loot tables: {}",
                PhaseData.get().progression() == null ? null : PhaseData.get().progression().id(), PhaseData.get().order().size(), missing);
        h.assertTrue(missing.isEmpty(), "missing loot tables: " + missing);
        h.succeed();
    }
}
