package net.wtworkshop.oneblock;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The marker that starts a OneBlock. As soon as it exists in a server world it registers the position
 * and swaps itself for the first block of the active progression.
 */
public class CoreBlock extends Block {
    public CoreBlock(Properties properties) { super(properties); }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!level.isClientSide && !old.is(this)) level.scheduleTick(pos, this, 1);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) { activate(level, pos); }

    /** Fallback for cores placed without a block update (e.g. during chunk generation). */
    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) { activate(level, pos); }

    private static void activate(ServerLevel level, BlockPos pos) {
        if (level.getBlockState(pos).getBlock() instanceof CoreBlock) OneBlockEngine.create(level, pos, false);
    }
}
