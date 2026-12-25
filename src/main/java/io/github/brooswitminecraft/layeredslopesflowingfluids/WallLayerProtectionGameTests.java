package io.github.brooswitminecraft.layeredslopesflowingfluids;

import io.github.brooswitminecraft.layeredslopes.LayeredSideBlock;
import io.github.brooswitminecraft.layeredslopes.LayeredSlopesMod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Layers on walls ({@link LayeredSideBlock}) are a block of their own, not a {@code LayeredBlock}, so
 * they need the same protection from fluids that floor and ceiling layers have.
 */
@GameTestHolder(LayeredSlopesFlowingFluidsMod.MODID)
@PrefixGameTestTemplate(false)
public final class WallLayerProtectionGameTests {
    private WallLayerProtectionGameTests() {}

    private static BlockState wallLayers(Direction wall, int layers) {
        return LayeredSlopesMod.LAYERED_DIRT_SIDE.get().defaultBlockState()
                .setValue(LayeredSideBlock.SUPPORT, wall).setValue(LayeredSideBlock.LAYERS, layers);
    }

    /** The real mod's own calls that write and remove fluid, on all four walls. */
    @GameTest(template = "flat_platform")
    public static void realFlowingFluidsCannotReplaceOrClearWallLayers(GameTestHelper helper) {
        if (!FlowingFluidsCompat.isLoaded()) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        BlockPos cell = new BlockPos(1, 1, 1);
        BlockPos pos = helper.absolutePos(cell);
        for (Direction wall : Direction.Plane.HORIZONTAL) {
            helper.setBlock(cell.relative(wall), Blocks.STONE);
            for (int layers : new int[] {1, 7, 16}) {
                BlockState before = wallLayers(wall, layers);
                for (Fluid fluid : new Fluid[] {Fluids.WATER, Fluids.LAVA}) {
                    for (int amount : new int[] {1, 4, 8, 0}) {
                        helper.setBlock(cell, before);
                        boolean written = FlowingFluidsCompat.setFluidAmountForTesting(level, pos, fluid, amount);
                        helper.assertTrue(helper.getBlockState(cell).equals(before), "setting " + fluid + " to " + amount
                                + " changed " + before + " into " + helper.getBlockState(cell));
                        helper.assertTrue(!written, "a refused write must say so, for " + before + " and " + amount);
                        helper.assertTrue(FlowingFluidsCompat.levelingDepth == 0,
                                "refused writes must not leave movement tracking active");
                    }
                    helper.setBlock(cell, before);
                    boolean removed = FlowingFluidsCompat.removeFluidForTesting(level, pos, fluid);
                    helper.assertTrue(helper.getBlockState(cell).equals(before),
                            "removing " + fluid + " changed " + before + " into " + helper.getBlockState(cell));
                    helper.assertTrue(!removed, "a refused removal must say so, for " + before);
                }
            }
            helper.setBlock(cell, Blocks.AIR);
            helper.setBlock(cell.relative(wall), Blocks.AIR);
        }
        helper.succeed();
    }

    @GameTest(template = "fluid_flow_platform", timeoutTicks = 200)
    public static void waterThatFlowsAgainstWallLayersLeavesThem(GameTestHelper helper) {
        flowsAgainst(helper, Blocks.WATER, 60);
    }

    @GameTest(template = "fluid_flow_platform", timeoutTicks = 400)
    public static void lavaThatFlowsAgainstWallLayersLeavesThem(GameTestHelper helper) {
        flowsAgainst(helper, Blocks.LAVA, 180);
    }

    /** Whichever engine is installed moves a source into the cell in front of the layers, by itself. */
    private static void flowsAgainst(GameTestHelper helper, Block fluid, int ticks) {
        BlockPos cell = new BlockPos(1, 2, 1);
        BlockPos front = cell.east();
        BlockPos source = front.east();
        BlockState before = wallLayers(Direction.WEST, 1);
        helper.setBlock(cell.west(), Blocks.STONE);
        helper.setBlock(cell.below(), Blocks.STONE);
        for (BlockPos wet : new BlockPos[] {front, source}) {
            for (Direction side : new Direction[] {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH}) {
                helper.setBlock(wet.relative(side), Blocks.STONE);
            }
        }
        helper.setBlock(source.east(), Blocks.STONE);
        helper.setBlock(cell, before);
        helper.setBlock(source, fluid);

        boolean[] arrived = new boolean[1];
        helper.onEachTick(() -> {
            arrived[0] |= !helper.getLevel().getFluidState(helper.absolutePos(front)).isEmpty();
            helper.assertTrue(helper.getBlockState(cell).equals(before),
                    "the fluid changed the wall layers into " + helper.getBlockState(cell));
        });
        helper.runAfterDelay(ticks, () -> {
            helper.assertTrue(arrived[0], "the fluid never reached the wall layers, so this proved nothing");
            helper.assertTrue(helper.getBlockState(cell).equals(before), "the wall layers must stay as they were");
            helper.succeed();
        });
    }
}
