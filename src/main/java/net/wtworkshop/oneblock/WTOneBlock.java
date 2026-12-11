package net.wtworkshop.oneblock;

import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.slf4j.Logger;

/** WT OneBlock: a single block that keeps coming back, driven entirely by data packs. */
@Mod(WTOneBlock.ID)
public final class WTOneBlock {
    public static final String ID = "wt_oneblock";
    public static final Logger LOG = LogUtils.getLogger();

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    public static final DeferredRegister<CriterionTrigger<?>> TRIGGERS = DeferredRegister.create(Registries.TRIGGER_TYPE, ID);

    /** Marker block. Place it (by hand, command or island template) and it becomes a OneBlock. */
    public static final DeferredBlock<CoreBlock> CORE = BLOCKS.register("core", () -> new CoreBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW).strength(0.5f).sound(SoundType.WOOD).randomTicks()));
    public static final DeferredHolder<Item, BlockItem> CORE_ITEM = ITEMS.registerSimpleBlockItem(CORE);
    public static final DeferredHolder<CriterionTrigger<?>, PhaseTrigger> PHASE_ENTERED = TRIGGERS.register("phase_entered", PhaseTrigger::new);

    public static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ID, path); }

    public WTOneBlock(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        TRIGGERS.register(modBus);
        modBus.addListener(WTOneBlock::aliases);
        NeoForge.EVENT_BUS.register(OneBlockEvents.class);
    }

    /**
     * Worlds made with the older "OneBlock" mod keep working: any of its marker blocks still waiting in a
     * world or island template load as our core block instead of turning into air.
     */
    private static void aliases(RegisterEvent event) {
        if (event.getRegistryKey().equals(Registries.BLOCK)) {
            BuiltInRegistries.BLOCK.addAlias(ResourceLocation.fromNamespaceAndPath("oneblock", "one_stone"), id("core"));
        } else if (event.getRegistryKey().equals(Registries.ITEM)) {
            BuiltInRegistries.ITEM.addAlias(ResourceLocation.fromNamespaceAndPath("oneblock", "one_stone"), id("core"));
        }
    }

    static Block coreBlock() { return CORE.get(); }
}
