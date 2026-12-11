package net.wtworkshop.oneblock.gametest;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorPresets;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.wtworkshop.oneblock.OneBlockEngine;
import net.wtworkshop.oneblock.SiteData;
import net.wtworkshop.oneblock.WTOneBlock;
import net.wtworkshop.oneblock.data.PhaseData;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Development-only screenshot run for the mod page (excluded from the release JAR).
 * Run: ./gradlew runClient -PcaptureDir=/some/dir  (under xvfb-run)
 */
@EventBusSubscriber(modid = WTOneBlock.ID, value = Dist.CLIENT)
public final class OneBlockCapture {
    private static boolean worldRequested;
    private static int step = -1, wait;

    private record Scene(String name, boolean gui, int settle, Consumer<MinecraftServer> setup, Runnable client) {}

    private static final Scene[] SCENES = {
            new Scene("00-logo", true, 30, srv -> {}, () -> Minecraft.getInstance().setScreen(new Logo())),
            new Scene("01-island", false, 140, OneBlockCapture::island, null),
            new Scene("02-new-phase", true, 22, OneBlockCapture::newPhase, () -> Minecraft.getInstance().options.guiScale().set(2)),
            new Scene("03-island-sunset", false, 100, srv -> { level(srv).setDayTime(12650); look(srv, 7.2, 102.6, 8.6, 0, 101, 0); },
                    () -> Minecraft.getInstance().options.guiScale().set(3)),
            new Scene("04-phases", false, 140, OneBlockCapture::lineup, null),
            new Scene("05-chest-setup", false, 140, OneBlockCapture::chest, null),
            new Scene("06-chest-open", true, 30, srv -> {}, OneBlockCapture::openChest),
    };

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        String dir = System.getProperty("wt_oneblock.capture", "");
        if (dir.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { requestWorld(mc); return; }
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        if (step == -1) {
            mc.options.guiScale().set(3);
            MinecraftServer s = mc.getSingleplayerServer();
            s.execute(() -> prepare(s));
            step = 0; wait = 60; return;
        }
        if (--wait > 0) return;
        if (step > 0) {
            // capture the scene set up last time
            Scene done = SCENES[step - 1];
            try (NativeImage img = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                Files.createDirectories(Path.of(dir));
                img.writeToFile(Path.of(dir, done.name() + ".png"));
            } catch (Exception ex) { throw new RuntimeException(ex); }
        }
        if (step >= SCENES.length) { mc.stop(); return; }
        Scene next = SCENES[step++];
        if (!(mc.screen instanceof Logo) || next.client() == null) mc.setScreen(null);
        mc.options.hideGui = !next.gui();
        MinecraftServer s = mc.getSingleplayerServer();
        s.execute(() -> next.setup().accept(s));
        if (next.client() != null) next.client().run();
        wait = next.settle();
    }

    private static void requestWorld(Minecraft mc) {
        if (worldRequested || mc.getOverlay() != null || !(mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen)) return;
        worldRequested = true;
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        var settings = new LevelSettings("OneBlockCapture", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel("OneBlockCapture", settings, WorldOptions.defaultWithRandomSeed(), access -> {
            var dims = access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions();
            var voidSettings = access.registryOrThrow(Registries.FLAT_LEVEL_GENERATOR_PRESET).getHolderOrThrow(FlatLevelGeneratorPresets.THE_VOID).value().settings();
            return dims.replaceOverworldGenerator(access, new FlatLevelSource(voidSettings));
        }, mc.screen);
    }

    // ------------------------------------------------------------------------------------------------ scenes

    private static ServerLevel level(MinecraftServer s) { return s.overworld(); }
    private static ServerPlayer player(MinecraftServer s) { return s.getPlayerList().getPlayers().get(0); }
    private static void set(MinecraftServer s, int x, int y, int z, BlockState st) { level(s).setBlockAndUpdate(new BlockPos(x, y, z), st); }
    private static void cmd(MinecraftServer s, String c) { s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(), c); }

    private static void look(MinecraftServer s, double x, double y, double z, double tx, double ty, double tz) {
        double dx = tx + 0.5 - x, dy = ty + 0.5 - (y + 1.62), dz = tz + 0.5 - z;
        float yaw = (float) (Math.toDegrees(Math.atan2(-dx, dz)));
        float pitch = (float) (-Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
        ServerPlayer p = player(s);
        p.getAbilities().flying = true; p.onUpdateAbilities();
        p.connection.teleport(x, y, z, yaw, pitch);
    }

    private static void prepare(MinecraftServer s) {
        ServerLevel l = level(s);
        l.setDayTime(5000);
        l.setWeatherParameters(6000, 0, false, false);
        // clear the void preset's stone start platform
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) for (int y = 60; y <= 66; y++) l.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
        cmd(s, "gamemode creative @a");
        look(s, 0, 104, 8, 0, 100, 0);
    }

    private static void island(MinecraftServer s) {
        ServerLevel l = level(s);
        int[][] shape = {
                {0, 0, 1, 1, 1, 0, 0}, {0, 1, 1, 1, 1, 1, 0}, {1, 1, 1, 1, 1, 1, 1}, {1, 1, 1, 1, 1, 1, 1},
                {1, 1, 1, 1, 1, 1, 0}, {0, 1, 1, 1, 1, 0, 0}, {0, 0, 1, 1, 0, 0, 0}};
        for (int i = 0; i < 7; i++) for (int j = 0; j < 7; j++) {
            if (shape[i][j] == 0) continue;
            int x = i - 3, z = j - 3;
            set(s, x, 99, z, Blocks.GRASS_BLOCK.defaultBlockState());
            set(s, x, 98, z, Blocks.DIRT.defaultBlockState());
            if (Math.abs(x) + Math.abs(z) <= 3) set(s, x, 97, z, Blocks.DIRT.defaultBlockState());
            if (Math.abs(x) + Math.abs(z) <= 1) set(s, x, 96, z, Blocks.STONE.defaultBlockState());
        }
        // little oak tree with a bee nest
        for (int y = 100; y <= 103; y++) set(s, -2, y, -2, Blocks.OAK_LOG.defaultBlockState());
        for (int x = -4; x <= 0; x++) for (int z = -4; z <= 0; z++) for (int y = 102; y <= 104; y++)
            if (Math.abs(x + 2) + Math.abs(z + 2) + Math.max(0, y - 103) * 2 <= 3 && !(x == -2 && z == -2 && y <= 103))
                set(s, x, y, z, Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
        set(s, -2, 105, -2, Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
        set(s, -1, 101, -2, Blocks.BEE_NEST.defaultBlockState().setValue(net.minecraft.world.level.block.BeehiveBlock.FACING, net.minecraft.core.Direction.EAST));
        set(s, 2, 100, -1, Blocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.FACING, net.minecraft.core.Direction.SOUTH));
        set(s, 2, 100, -2, Blocks.CRAFTING_TABLE.defaultBlockState());
        set(s, 1, 100, 2, Blocks.POPPY.defaultBlockState());
        set(s, -1, 100, 2, Blocks.DANDELION.defaultBlockState());
        set(s, 3, 100, 1, Blocks.CORNFLOWER.defaultBlockState());
        set(s, -3, 100, 0, Blocks.OXEYE_DAISY.defaultBlockState());
        set(s, 0, 100, -3, Blocks.TORCH.defaultBlockState());
        // the OneBlock itself (gets the first block of the phase)
        SiteData.get(s).remove(l.dimension(), BlockPos.ZERO.atY(100));
        OneBlockEngine.create(l, new BlockPos(0, 100, 0), false);
        set(s, 0, 100, 0, Blocks.GRASS_BLOCK.defaultBlockState());
        cmd(s, "summon bee -1.2 101.9 0.6 {NoAI:1b,Rotation:[60f,0f]}");
        cmd(s, "summon bee 1.1 101.6 -0.8 {NoAI:1b,Rotation:[120f,0f]}");
        cmd(s, "summon sheep -2.3 100 1.6 {NoAI:1b,Rotation:[300f,0f]}");
        cmd(s, "summon chicken 1.6 100 1.9 {NoAI:1b,Rotation:[20f,0f]}");
        look(s, 4.6, 101.2, 5.6, 0, 100, 0);
    }

    private static void lineup(MinecraftServer s) {
        ServerLevel l = level(s);
        l.setDayTime(5000);
        BlockState[] blocks = {Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.DARK_OAK_LOG.defaultBlockState(), Blocks.IRON_ORE.defaultBlockState(),
                Blocks.PRISMARINE.defaultBlockState(), Blocks.NETHER_GOLD_ORE.defaultBlockState(), Blocks.END_STONE.defaultBlockState()};
        var order = PhaseData.get().order();
        for (int i = 0; i < 6; i++) {
            int x = 400 + i * 3;
            BlockPos p = new BlockPos(x, 100, 0);
            SiteData.get(s).remove(l.dimension(), p);
            var site = OneBlockEngine.create(l, p, false);
            if (site != null && i < order.size()) site.enterPhase(order.get(i).id());
            l.setBlockAndUpdate(p, blocks[i]);
            String name = i < order.size() ? order.get(i).name().getString() : "?";
            cmd(s, "summon text_display " + (x + 0.5) + " 101.25 0.5 {billboard:\"center\",text:'{\"text\":\"" + name
                    + "\",\"color\":\"gold\",\"bold\":true}',background:1073741824,transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[1.2f,1.2f,1.2f]}}");
        }
        look(s, 408, 100.3, 8.2, 407.5, 100.4, 0);
    }

    private static void newPhase(MinecraftServer s) {
        ServerLevel l = level(s);
        look(s, 4.6, 101.2, 5.6, 0, 100, 0);
        var snap = PhaseData.get();
        var site = SiteData.get(s).at(l.dimension(), new BlockPos(0, 100, 0));
        if (site == null || snap.order().size() < 3) return;
        var phase = snap.order().get(2);
        site.enterPhase(phase.id());
        site.progress = 37;
        set(s, 0, 100, 0, Blocks.IRON_ORE.defaultBlockState());
        ServerPlayer p = player(s);
        OneBlockEngine.announce(l, site, phase, p);
        OneBlockEngine.progressBar(p, site, phase);
    }

    private static final BlockPos CHEST = new BlockPos(800, 100, 0);

    private static void chest(MinecraftServer s) {
        ServerLevel l = level(s);
        l.setDayTime(5000);
        
        SiteData.get(s).remove(l.dimension(), CHEST);
        var site = OneBlockEngine.create(l, CHEST, false);
        var first = PhaseData.get().first();
        if (site != null && first != null && first.endReward() != null) {
            site.pendingReward = first.endReward();
            OneBlockEngine.refill(l, site);
        }
        look(s, 802.2, 100.6, 2.9, 800, 100, 0);
    }

    private static void openChest() {
        Minecraft mc = Minecraft.getInstance();
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(CHEST), net.minecraft.core.Direction.SOUTH, CHEST, false);
        mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
    }

    /** Big render of the core block for the project avatar. */
    private static final class Logo extends Screen {
        Logo() { super(Component.literal("WT OneBlock")); }
        @Override public void render(GuiGraphics g, int mx, int my, float pt) {
            g.fill(0, 0, width, height, 0xff2a1d0c);
            int size = Math.min(width, height);
            g.fillGradient(width / 2 - size / 2, 0, width / 2 + size / 2, height, 0xfff2b632, 0xffb8761a);
            float scale = size / 16f * 0.62f;
            g.pose().pushPose();
            g.pose().translate(width / 2f - 8 * scale, height / 2f - 8 * scale, 0);
            g.pose().scale(scale, scale, 1);
            g.renderItem(new ItemStack(WTOneBlock.CORE_ITEM.get()), 0, 0);
            g.pose().popPose();
        }
        @Override public boolean isPauseScreen() { return false; }
        @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) {}
    }
}
