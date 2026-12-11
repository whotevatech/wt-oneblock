package net.wtworkshop.oneblock;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.wtworkshop.oneblock.data.Entry;
import net.wtworkshop.oneblock.data.Phase;
import net.wtworkshop.oneblock.data.PhaseData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Picks and places the next block, tracks progress and moves sites between phases. */
public final class OneBlockEngine {
    private OneBlockEngine() {}

    /** Registers a OneBlock at {@code pos} (if new) and places its first block. */
    @Nullable
    public static SiteData.Site create(ServerLevel level, BlockPos pos, boolean announce) {
        PhaseData.Snapshot snap = PhaseData.get();
        Phase first = snap.first();
        if (first == null) {
            WTOneBlock.LOG.warn("[WT OneBlock] No progression is loaded; can't start a OneBlock at {}", pos);
            return null;
        }
        SiteData data = SiteData.get(level.getServer());
        SiteData.Site site = data.at(level.dimension(), pos);
        if (site == null) site = data.add(level.dimension(), pos, first.id());
        placeNext(level, site);
        if (announce) announce(level, site, first, null);
        data.setDirty();
        return site;
    }

    /** A player broke the block at a site: count it, maybe advance the phase, and place the next block. */
    public static void broken(ServerLevel level, SiteData.Site site, @Nullable UUID breaker) {
        PhaseData.Snapshot snap = PhaseData.get();
        Phase phase = snap.phase(site.phase);
        if (phase == null) {
            Phase first = snap.first();
            if (first == null) return;
            site.enterPhase(first.id());
            phase = first;
        }
        site.progress++;
        site.totalBroken++;
        Phase entered = null;
        if (phase.length() > 0 && site.progress >= phase.length()) {
            Phase next = snap.next(phase.id());
            if (next != null) {
                if (phase.endReward() != null) site.pendingReward = phase.endReward();
                if (snap.isLast(phase.id())) site.cycles++;
                site.enterPhase(next.id());
                entered = next;
            }
        }
        placeNext(level, site);
        ServerPlayer player = breaker == null ? null : level.getServer().getPlayerList().getPlayer(breaker);
        if (entered != null) announce(level, site, entered, player);
        if (player != null) progressBar(player, site, snap.phase(site.phase));
        SiteData.get(level.getServer()).setDirty();
    }

    /** Puts a block back at a site that lost its block without a player breaking it (explosions, pistons...). */
    public static void refill(ServerLevel level, SiteData.Site site) {
        placeNext(level, site);
        SiteData.get(level.getServer()).setDirty();
    }

    // ------------------------------------------------------------------------------------------------ selection

    static void placeNext(ServerLevel level, SiteData.Site site) {
        RandomSource random = level.getRandom();
        BlockPos pos = site.pos;
        if (site.pendingReward != null) {
            place(level, pos, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
            fillLoot(level, pos, site.pendingReward, random);
            site.pendingReward = null;
            collectDrops(level, pos);
            return;
        }
        Phase phase = PhaseData.get().phase(site.phase);
        if (phase == null) { place(level, pos, net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState()); return; }
        Entry entry = choose(phase, site, random);
        if (entry == null) { place(level, pos, net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState()); return; }
        site.placed.merge(entry.key(), 1, Integer::sum);
        switch (entry.type()) {
            case MOB -> {
                Entry block = pickBlock(phase, random);
                place(level, pos, block == null ? net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState() : block.state());
                if (block != null && block.lootTable() != null) fillLoot(level, pos, block.lootTable(), random);
                for (int i = 0; i < entry.count(); i++) {
                    Entity e = entry.entity().spawn(level, pos.above(), MobSpawnType.EVENT);
                    if (e != null) e.moveTo(pos.getX() + 0.5 + random.nextGaussian() * 0.1, pos.getY() + 1.0, pos.getZ() + 0.5 + random.nextGaussian() * 0.1, random.nextFloat() * 360f, 0f);
                }
            }
            case CHEST, SUSPICIOUS -> { place(level, pos, entry.state()); fillLoot(level, pos, entry.lootTable(), random); }
            case BLOCK -> place(level, pos, entry.state());
        }
        collectDrops(level, pos);
    }

    @Nullable
    public static Entry choose(Phase phase, SiteData.Site site, RandomSource random) {
        if (site.progress < phase.first().size()) return phase.first().get(site.progress);
        List<Entry> pool = phase.pool();
        if (pool.isEmpty()) return null;
        // Guaranteed ("min") entries are spread over what is left of the phase.
        if (phase.length() > 0) {
            int remaining = Math.max(1, phase.length() - site.progress);
            int owed = 0;
            for (Entry e : pool) owed += Math.max(0, e.min() - site.placed.getOrDefault(e.key(), 0));
            if (owed > 0 && (owed >= remaining || random.nextInt(remaining) < owed)) {
                int roll = random.nextInt(owed);
                for (Entry e : pool) {
                    int left = Math.max(0, e.min() - site.placed.getOrDefault(e.key(), 0));
                    if (roll < left) return e;
                    roll -= left;
                }
            }
        }
        List<Entry> open = new ArrayList<>();
        int total = 0;
        for (Entry e : pool) {
            if (e.weight() <= 0) continue;
            if (e.max() > 0 && site.placed.getOrDefault(e.key(), 0) >= e.max()) continue;
            open.add(e); total += e.weight();
        }
        if (total <= 0) return pickBlock(phase, random);
        int roll = random.nextInt(total);
        for (Entry e : open) { if (roll < e.weight()) return e; roll -= e.weight(); }
        return open.get(open.size() - 1);
    }

    /** A plain block from the pool (used under mobs and as a fallback). */
    @Nullable
    static Entry pickBlock(Phase phase, RandomSource random) {
        int total = 0;
        for (Entry e : phase.pool()) if (e.type() == Entry.Type.BLOCK) total += Math.max(1, e.weight());
        if (total == 0) return null;
        int roll = random.nextInt(total);
        for (Entry e : phase.pool()) {
            if (e.type() != Entry.Type.BLOCK) continue;
            int w = Math.max(1, e.weight());
            if (roll < w) return e;
            roll -= w;
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------ placement

    static void place(ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_ALL);
        // A OneBlock floats on nothing: don't let sand or gravel fall out of it.
        if (state.getBlock() instanceof FallingBlock) level.getBlockTicks().clearArea(BoundingBox.fromCorners(pos, pos));
    }

    static void fillLoot(ServerLevel level, BlockPos pos, @Nullable net.minecraft.resources.ResourceKey<net.minecraft.world.level.storage.loot.LootTable> table, RandomSource random) {
        if (table == null) return;
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof RandomizableContainer c) c.setLootTable(table, random.nextLong());
        else if (be instanceof BrushableBlockEntity b) b.setLootTable(table, random.nextLong());
        if (be != null) be.setChanged();
    }

    /** Lift drops and XP that would otherwise be stuck inside (or fall off) the new block onto its top. */
    static void collectDrops(ServerLevel level, BlockPos pos) {
        AABB box = new AABB(pos).inflate(0.25);
        for (Entity e : level.getEntitiesOfClass(Entity.class, box, x -> x instanceof ItemEntity || x instanceof ExperienceOrb)) {
            e.setPos(pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5);
            e.setDeltaMovement(0, 0.1, 0);
        }
    }

    // ------------------------------------------------------------------------------------------------ feedback

    public static void announce(ServerLevel level, SiteData.Site site, Phase phase, @Nullable ServerPlayer breaker) {
        List<ServerPlayer> players = new ArrayList<>(level.getPlayers(p -> p.blockPosition().closerThan(site.pos, 48)));
        if (breaker != null && !players.contains(breaker)) players.add(breaker);
        Component title = phase.name().copy().withStyle(ChatFormatting.GOLD);
        for (ServerPlayer p : players) {
            p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 60, 20));
            p.connection.send(new ClientboundSetTitleTextPacket(title));
            p.connection.send(new ClientboundSetSubtitleTextPacket(phase.description().copy().withStyle(ChatFormatting.YELLOW)));
            p.sendSystemMessage(Component.translatable("message.wt_oneblock.phase", title)
                    .append(phase.description().getString().isEmpty() ? Component.empty()
                            : Component.literal(" - ").append(phase.description()).withStyle(ChatFormatting.GRAY)));
            WTOneBlock.PHASE_ENTERED.get().trigger(p, phase.id());
        }
        level.playSound(null, site.pos, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 1f, 1.2f);
    }

    public static void progressBar(ServerPlayer player, SiteData.Site site, @Nullable Phase phase) {
        if (phase == null) return;
        Component msg = phase.length() > 0
                ? Component.translatable("message.wt_oneblock.progress", phase.name(), site.progress, phase.length())
                : Component.translatable("message.wt_oneblock.progress_endless", phase.name(), site.totalBroken);
        player.displayClientMessage(msg.copy().withStyle(ChatFormatting.GOLD), true);
    }
}
