package net.wtworkshop.oneblock;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.wtworkshop.oneblock.data.PhaseData;

import java.util.*;

public final class OneBlockEvents {
    private OneBlockEvents() {}

    /** Breaks waiting to be resolved at the end of the tick: site -> (breaker, state that was broken). */
    private record Pending(UUID breaker, BlockState broken) {}
    private static final Map<ResourceKey<Level>, Map<BlockPos, Pending>> PENDING = new HashMap<>();

    @SubscribeEvent
    public static void reload(AddReloadListenerEvent event) { event.addListener(new PhaseData()); }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) { OneBlockCommands.register(event.getDispatcher()); }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) { LegacyImport.run(event.getServer()); }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) { PENDING.clear(); }

    // Runs last so protection mods (claims, spawn protection) get to cancel first.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void broken(BlockEvent.BreakEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof ServerLevel level)) return;
        SiteData.Site site = SiteData.get(level.getServer()).at(level.dimension(), event.getPos());
        if (site == null) return;
        PENDING.computeIfAbsent(level.dimension(), d -> new HashMap<>())
                .put(site.pos, new Pending(event.getPlayer().getUUID(), event.getState()));
    }

    @SubscribeEvent
    public static void tick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Map<BlockPos, Pending> pending = PENDING.get(level.dimension());
        SiteData data = null;
        if (pending != null && !pending.isEmpty()) {
            data = SiteData.get(level.getServer());
            for (var e : List.copyOf(pending.entrySet())) {
                SiteData.Site site = data.at(level.dimension(), e.getKey());
                pending.remove(e.getKey());
                if (site == null || !level.isLoaded(site.pos)) continue;
                BlockState now = level.getBlockState(site.pos);
                // Only count it if the block really went away (or turned into something else, e.g. ice -> water).
                if (now.isAir() || !now.getFluidState().isEmpty() || !now.is(e.getValue().broken().getBlock()))
                    OneBlockEngine.broken(level, site, e.getValue().breaker());
            }
        }
        // Every two seconds, put back blocks lost to explosions, pistons, endermen and the like (not counted as progress).
        if (level.getGameTime() % 40 == 0) {
            if (data == null) data = SiteData.get(level.getServer());
            for (SiteData.Site site : List.copyOf(data.in(level.dimension()))) {
                if (!level.isLoaded(site.pos)) continue;
                BlockState now = level.getBlockState(site.pos);
                if (now.isAir() || (now.getBlock() instanceof CoreBlock)) OneBlockEngine.refill(level, site);
            }
        }
    }

    /** Sand or gravel at a OneBlock would fall into the void; keep it in place instead. */
    @SubscribeEvent
    public static void falling(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof FallingBlockEntity falling) || !(event.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = falling.blockPosition();
        if (SiteData.get(level.getServer()).at(level.dimension(), pos) == null) return;
        if (!level.getBlockState(pos).isAir() && level.getBlockState(pos).getFluidState().isEmpty()) return;
        event.setCanceled(true);
        level.setBlock(pos, falling.getBlockState(), 3);
        level.getBlockTicks().clearArea(BoundingBox.fromCorners(pos, pos));
    }
}
