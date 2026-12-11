package net.wtworkshop.oneblock;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.wtworkshop.oneblock.data.Phase;
import net.wtworkshop.oneblock.data.PhaseData;

/**
 * /wtoneblock info               - phase and progress of the nearest OneBlock (anyone)
 * /wtoneblock list               - every OneBlock (ops)
 * /wtoneblock create &lt;pos&gt;       - start a OneBlock (ops)
 * /wtoneblock remove &lt;pos&gt;       - stop tracking a OneBlock (ops)
 * /wtoneblock setphase &lt;phase&gt;   - move the nearest OneBlock to a phase (ops)
 * /wtoneblock setprogress &lt;n&gt;    - set progress in the current phase (ops)
 */
final class OneBlockCommands {
    private static final SimpleCommandExceptionType NONE_NEAR = new SimpleCommandExceptionType(Component.translatable("commands.wt_oneblock.none_near"));
    private static final SimpleCommandExceptionType NO_PHASE = new SimpleCommandExceptionType(Component.translatable("commands.wt_oneblock.no_phase"));

    private OneBlockCommands() {}

    static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("wtoneblock")
                .then(Commands.literal("info").executes(OneBlockCommands::info))
                .then(Commands.literal("list").requires(s -> s.hasPermission(2)).executes(OneBlockCommands::list))
                .then(Commands.literal("create").requires(s -> s.hasPermission(2))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                            BlockPos pos = BlockPosArgument.getLoadedBlockPos(c, "pos");
                            if (OneBlockEngine.create(c.getSource().getLevel(), pos, true) == null) throw NO_PHASE.create();
                            c.getSource().sendSuccess(() -> Component.translatable("commands.wt_oneblock.created", pos.toShortString()), true);
                            return 1;
                        })))
                .then(Commands.literal("remove").requires(s -> s.hasPermission(2))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                            BlockPos pos = BlockPosArgument.getLoadedBlockPos(c, "pos");
                            boolean ok = SiteData.get(c.getSource().getServer()).remove(c.getSource().getLevel().dimension(), pos);
                            if (!ok) throw NONE_NEAR.create();
                            c.getSource().sendSuccess(() -> Component.translatable("commands.wt_oneblock.removed", pos.toShortString()), true);
                            return 1;
                        })))
                .then(Commands.literal("setphase").requires(s -> s.hasPermission(2))
                        .then(Commands.argument("phase", ResourceLocationArgument.id())
                                .suggests((c, b) -> SharedSuggestionProvider.suggestResource(PhaseData.get().order().stream().map(Phase::id), b))
                                .executes(c -> {
                                    SiteData.Site site = nearest(c);
                                    ResourceLocation id = ResourceLocationArgument.getId(c, "phase");
                                    Phase phase = PhaseData.get().phase(id);
                                    if (phase == null) throw NO_PHASE.create();
                                    site.enterPhase(id);
                                    SiteData.get(c.getSource().getServer()).setDirty();
                                    OneBlockEngine.announce(c.getSource().getLevel(), site, phase, c.getSource().getPlayer());
                                    c.getSource().sendSuccess(() -> Component.translatable("commands.wt_oneblock.set_phase", phase.name()), true);
                                    return 1;
                                })))
                .then(Commands.literal("setprogress").requires(s -> s.hasPermission(2))
                        .then(Commands.argument("progress", IntegerArgumentType.integer(0)).executes(c -> {
                            SiteData.Site site = nearest(c);
                            site.progress = IntegerArgumentType.getInteger(c, "progress");
                            SiteData.get(c.getSource().getServer()).setDirty();
                            return info(c);
                        }))));
    }

    private static SiteData.Site nearest(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerLevel level = c.getSource().getLevel();
        BlockPos at = BlockPos.containing(c.getSource().getPosition());
        SiteData.Site best = null;
        double bestDist = 64 * 64;
        for (SiteData.Site s : SiteData.get(c.getSource().getServer()).in(level.dimension())) {
            double d = s.pos.distSqr(at);
            if (d < bestDist) { best = s; bestDist = d; }
        }
        if (best == null) throw NONE_NEAR.create();
        return best;
    }

    private static int info(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        SiteData.Site site = nearest(c);
        PhaseData.Snapshot snap = PhaseData.get();
        Phase phase = snap.phase(site.phase);
        Component name = phase == null ? Component.literal(site.phase.toString()) : phase.name();
        int index = snap.indexOf(site.phase) + 1;
        String length = phase == null || phase.length() == 0 ? "∞" : String.valueOf(phase.length());
        c.getSource().sendSuccess(() -> Component.translatable("commands.wt_oneblock.info",
                site.pos.toShortString(), index, snap.order().size(), name, site.progress, length, site.totalBroken), false);
        return site.progress;
    }

    private static int list(CommandContext<CommandSourceStack> c) {
        var all = SiteData.get(c.getSource().getServer()).all();
        c.getSource().sendSuccess(() -> Component.translatable("commands.wt_oneblock.list", all.size()), false);
        for (SiteData.Site s : all) {
            Phase p = PhaseData.get().phase(s.phase);
            c.getSource().sendSuccess(() -> Component.literal(" - " + s.dimension.location() + " " + s.pos.toShortString() + ": ")
                    .append(p == null ? Component.literal(s.phase.toString()) : p.name())
                    .append(" (" + s.progress + ", total " + s.totalBroken + ")"), false);
        }
        return all.size();
    }
}
