package io.github.brooswitminecraft.layeredslopesflowingfluids;

import io.github.brooswitminecraft.layeredslopes.LayeredBlock;
import io.github.brooswitminecraft.layeredslopes.LayeredCells;
import io.github.brooswitminecraft.layeredslopes.LayeredSideBlock;
import io.github.brooswitminecraft.layeredslopes.LayeredSlopesMod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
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

    // ---- Fluid that moves by itself, against all four sides of one block ----

    /** The layers are there first, and the fluid comes. */
    @GameTest(template = "fluid_flow_platform", timeoutTicks = 200)
    public static void waterThatFlowsAgainstWallLayersLeavesThem(GameTestHelper helper) {
        new FourWalls(helper, Fluids.WATER).layersFirst(60);
    }

    @GameTest(template = "fluid_flow_platform", timeoutTicks = 500)
    public static void lavaThatFlowsAgainstWallLayersLeavesThem(GameTestHelper helper) {
        new FourWalls(helper, Fluids.LAVA).layersFirst(180);
    }

    /** The fluid stands there first, and the layers are put beside it. */
    @GameTest(template = "fluid_flow_platform", timeoutTicks = 300)
    public static void wallLayersPutBesideWaterStay(GameTestHelper helper) {
        new FourWalls(helper, Fluids.WATER).fluidFirst(60);
    }

    @GameTest(template = "fluid_flow_platform", timeoutTicks = 700)
    public static void wallLayersPutBesideLavaStay(GameTestHelper helper) {
        new FourWalls(helper, Fluids.LAVA).fluidFirst(180);
    }

    /** The fluid stands in the very cell the layers would take: they don't go there, and it loses nothing. */
    @GameTest(template = "fluid_flow_platform")
    public static void wallLayersNeverTakeACellWithFluid(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos cell = new BlockPos(4, 2, 4);
        BlockPos pos = helper.absolutePos(cell);
        for (Direction wall : Direction.Plane.HORIZONTAL) {
            helper.setBlock(cell.relative(wall), Blocks.GLASS);
            for (FlowingFluid fluid : new FlowingFluid[] {Fluids.WATER, Fluids.LAVA}) {
                for (int amount = 1; amount <= 8; amount++) {
                    BlockState wet = (amount == 8 ? fluid.getSource(false) : fluid.getFlowing(amount, false)).createLegacyBlock();
                    helper.setBlock(cell, wet);
                    helper.assertTrue(!LayeredCells.addLayer(level, pos, LayeredSlopesMod.LAYERED_DIRT.get(), wall),
                            "a layer was put into " + wet + " and counted");
                    helper.assertTrue(helper.getBlockState(cell) == wet, "a refused layer changed " + wet + " into " + helper.getBlockState(cell));
                    helper.setBlock(cell, Blocks.AIR);
                }
            }
            helper.setBlock(cell.relative(wall), Blocks.AIR);
        }
        helper.succeed();
    }

    /**
     * One block with a cell for layers on each of its four sides. Outside every such cell is a closed
     * channel two cells long: the {@link #front} cell beside the layers, and the {@link #source} cell
     * behind it, where the fluid starts. Whichever engine is installed moves the fluid. All of it is
     * glass, which flowing fluid never wears down.
     */
    private record FourWalls(GameTestHelper helper, FlowingFluid fluid) {
        private static final BlockPos MIDDLE = new BlockPos(4, 2, 4);
        private static final int HAD = 3;

        private static BlockPos cell(Direction out) {
            return MIDDLE.relative(out);
        }

        private static BlockPos front(Direction out) {
            return MIDDLE.relative(out, 2);
        }

        private static BlockPos source(Direction out) {
            return MIDDLE.relative(out, 3);
        }

        private static BlockState layers(Direction out) {
            return wallLayers(out.getOpposite(), HAD);
        }

        void layersFirst(int ticks) {
            channels();
            for (Direction out : Direction.Plane.HORIZONTAL) {
                helper.setBlock(cell(out), layers(out));
                helper.setBlock(source(out), fluid.getSource(false).createLegacyBlock());
            }
            staysFor(helper.startSequence(), ticks);
        }

        void fluidFirst(int ticks) {
            channels();
            for (Direction out : Direction.Plane.HORIZONTAL) {
                helper.setBlock(cell(out), Blocks.GLASS);
                helper.setBlock(source(out), fluid.getSource(false).createLegacyBlock());
            }
            staysFor(helper.startSequence()
                    .thenWaitUntil(this::fluidIsInFront)
                    .thenExecute(() -> {
                        for (Direction out : Direction.Plane.HORIZONTAL) {
                            helper.setBlock(cell(out), Blocks.AIR);
                            for (int i = 0; i < HAD; i++) {
                                helper.assertTrue(LayeredCells.addLayer(helper.getLevel(), helper.absolutePos(cell(out)),
                                        LayeredSlopesMod.LAYERED_DIRT.get(), out.getOpposite()),
                                        "a layer beside " + fluid + " was refused on the " + out + " side");
                            }
                        }
                    }), ticks);
        }

        private void staysFor(GameTestSequence sequence, int ticks) {
            sequence.thenExecuteFor(ticks, this::nothingWashedAwayLostOrDoubled)
                    .thenExecute(this::fluidIsInFront)
                    .thenSucceed();
        }

        private void channels() {
            helper.setBlock(MIDDLE, Blocks.GLASS);
            for (Direction out : Direction.Plane.HORIZONTAL) {
                helper.setBlock(cell(out).below(), Blocks.GLASS);
                for (BlockPos wet : new BlockPos[] {front(out), source(out)}) {
                    for (Direction side : Direction.values()) {
                        if (side.getAxis() != out.getAxis()) {
                            helper.setBlock(wet.relative(side), Blocks.GLASS);
                        }
                    }
                }
                helper.setBlock(source(out).relative(out), Blocks.GLASS);
            }
        }

        /** Without this the rest would prove nothing. */
        private void fluidIsInFront() {
            for (Direction out : Direction.Plane.HORIZONTAL) {
                helper.assertTrue(at(front(out)).getType().isSame(fluid), fluid + " isn't beside the layers on the " + out + " side");
            }
        }

        private void nothingWashedAwayLostOrDoubled() {
            for (Direction out : Direction.Plane.HORIZONTAL) {
                helper.assertTrue(helper.getBlockState(cell(out)) == layers(out),
                        fluid + " changed the layers on the " + out + " side into " + helper.getBlockState(cell(out)));
                int amount = at(front(out)).getAmount() + at(source(out)).getAmount();
                // Flowing Fluids moves a finite amount and the channel is closed, so all of it is still there.
                // The game's own fluids spread without being used up, so an amount says nothing about them.
                helper.assertTrue(amount == 8 || !FlowingFluidsCompat.isGoverning(fluid.getSource(false)),
                        "one source of 8 became " + amount + " on the " + out + " side");
            }
            int found = 0;
            BlockPos.MutableBlockPos any = new BlockPos.MutableBlockPos();
            for (int x = 0; x <= 8; x++) {
                for (int y = 1; y <= 3; y++) {
                    for (int z = 0; z <= 8; z++) {
                        BlockState state = helper.getBlockState(any.set(x, y, z));
                        found += state.getBlock() instanceof LayeredSideBlock || state.getBlock() instanceof LayeredBlock ? 1 : 0;
                    }
                }
            }
            helper.assertTrue(found == 4, "there are layers in " + found + " cells instead of four");
            // This test's own room: the next one's items are none of its business.
            AABB room = new AABB(helper.absolutePos(MIDDLE)).inflate(4, 1, 4);
            for (ItemEntity dropped : helper.getLevel().getEntitiesOfClass(ItemEntity.class, room)) {
                helper.fail(dropped.getItem() + " dropped at " + helper.relativePos(dropped.blockPosition()));
            }
        }

        private FluidState at(BlockPos cell) {
            return helper.getLevel().getFluidState(helper.absolutePos(cell));
        }
    }
}
