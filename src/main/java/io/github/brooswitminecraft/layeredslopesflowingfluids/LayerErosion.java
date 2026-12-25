package io.github.brooswitminecraft.layeredslopesflowingfluids;

import io.github.brooswitminecraft.layeredslopes.Anchor;
import io.github.brooswitminecraft.layeredslopes.LayerMath;
import io.github.brooswitminecraft.layeredslopes.LayeredBlock;
import io.github.brooswitminecraft.layeredslopes.LayeredGrassBlock;
import io.github.brooswitminecraft.layeredslopes.LayeredSideBlock;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * erode(amount): a probabilistic policy over direct layer removal. Callers only report how much
 * fluid abuse a block took; this class alone decides whether a layer is actually removed.
 *
 * <p>Unlike Dynamic Terrain's generic {@code Erosion} (which moves material downhill and only
 * degrades in place when it cannot move), this mod's explicit ticket scope (MINECRAFT-513) is
 * narrower: flowing fluid "has a chance to lower that block by removing a layer", full stop --
 * no redistribution to a neighbour. Only a full block's first hit takes part, converting it into
 * a 15-layer layered block (first conversion); an already-layered Layered Blocks block never
 * takes part at all (MINECRAFT-631) -- its block ID, layer count and anchor survive flowing
 * fluid untouched. Erosion of a full block always disturbs grass-group material into dirt,
 * matching Dynamic Terrain's established disturb semantic for erosion (as opposed to manual
 * grading, which does not disturb).
 *
 * <p>The success chance is {@link ErosionMath#successChance}'s hardness/blast-resistance-based
 * curve scaled by the bounded, operator-facing {@link FlowingFluidsConfig#CHANCE_SCALE} (default
 * 1.0 leaves the curve as designed; 0.0 disables erosion entirely regardless of amount) --
 * {@code samplesPerSecond} alone only configures cadence, not probability, so both halves of the
 * ticket's "configurable bounded chance/cadence" requirement are covered independently.
 */
public final class LayerErosion {
    private LayerErosion() {}

    public enum Result { DISABLED, UNLOADED, SKIPPED, RESISTED, PROTECTED, ERODED }

    /**
     * {@code pos}'s own caller (currently {@link FlowingFluidErosion#sampleAround}) already
     * checks {@code level.isLoaded(pos)} before ever reaching here, but this is a public
     * entrypoint any other caller can reach directly -- {@code level.getBlockState(pos)} on an
     * unloaded position forces a synchronous chunk load/generation (confirmed via
     * {@code ServerLevel#getChunk}'s default {@code requireChunk=true}), so this guard must be
     * the FIRST thing checked here, before any block/fluid state read, not merely relied upon at
     * the existing caller.
     */
    public static Result erode(Level level, BlockPos pos, double amount, RandomSource random) {
        if (level.isClientSide() || !FlowingFluidsConfig.EROSION_ENABLED.get()) {
            return Result.DISABLED;
        }
        if (!level.isLoaded(pos)) {
            return Result.UNLOADED;
        }
        BlockState state = level.getBlockState(pos);
        if (!takesPart(state)) {
            return Result.SKIPPED;
        }
        double resistance = ErosionMath.resistance(state.getDestroySpeed(level, pos), state.getBlock().getExplosionResistance());
        double chance = ErosionMath.successChance(amount, resistance) * FlowingFluidsConfig.CHANCE_SCALE.get();
        if (random.nextDouble() >= chance) {
            return Result.RESISTED;
        }
        if (!Protection.mayErode(level, pos)) {
            return Result.PROTECTED;
        }
        applyErosion(level, pos, state);
        return Result.ERODED;
    }

    /**
     * A full block with a registered layered variant -- first conversion only. An already-layered
     * block never takes part: existing Layered Blocks layers (block ID, layer count, anchor,
     * migrated snow state) must survive flowing fluid untouched (MINECRAFT-631).
     */
    public static boolean takesPart(BlockState state) {
        return !isLayers(state) && LayeredMaterials.layeredFor(state.getBlock()) != null;
    }

    /** Layers of any mod's material, on a floor, a ceiling or a wall. No fluid may change these. */
    public static boolean isLayers(BlockState state) {
        return state.getBlock() instanceof LayeredBlock || state.getBlock() instanceof LayeredSideBlock;
    }

    private static void applyErosion(Level level, BlockPos pos, BlockState state) {
        LayeredBlock settled = LayeredMaterials.disturbed(LayeredMaterials.layeredFor(state.getBlock()));
        BlockState next = settled.defaultBlockState().setValue(LayeredBlock.LAYERS, LayerMath.MAX_LAYERS - 1).setValue(LayeredBlock.ANCHOR, Anchor.FLOOR);
        if (settled instanceof LayeredGrassBlock grass) {
            next = grass.withSnowy(level, pos, next);
        }
        level.setBlock(pos, next, Block.UPDATE_ALL);
    }
}
