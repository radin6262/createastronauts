package com.radin6262.create.astronauts.client.ponder;

import com.radin6262.create.astronauts.block.ModBlocks;

import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The tutorial scenes. Open them with the Ponder key (W) while you look at one
 * of the items of this mod.
 */
public final class AstronautsPonderScenes {

    private static void put(SceneBuilder scene, SceneBuildingUtil util, BlockPos pos, BlockState state) {
        scene.world().setBlocks(util.select().position(pos), state, false);
        scene.world().showSection(util.select().position(pos), Direction.UP);
    }

    /** Calculating a route. */
    public static void navigationComputer(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("navigation_computer", "Calculating a Route");
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos computer = util.grid().at(2, 1, 2);
        put(scene, util, computer, ModBlocks.NAVIGATION_COMPUTER.get().defaultBlockState());
        scene.overlay().showText(90)
                .text("The Navigation Computer calculates a route from one planet to another.")
                .pointAt(util.vector().centerOf(computer))
                .placeNearTarget();
        scene.idle(100);

        scene.world().createItemEntity(util.vector().centerOf(computer.above()), util.vector().of(0, 0.1, 0),
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.AMETHYST_SHARD, 2));
        scene.overlay().showText(90)
                .text("Right click it and put one Sturdy Sheet and one Amethyst Shard in the two input slots.")
                .colored(PonderPalette.INPUT)
                .pointAt(util.vector().centerOf(computer.above()))
                .placeNearTarget();
        scene.idle(100);

        scene.overlay().showText(90)
                .text("Choose the target, then press Calculate. A route takes five to twenty minutes.")
                .pointAt(util.vector().centerOf(computer))
                .placeNearTarget();
        scene.idle(100);

        scene.overlay().showText(90)
                .text("When it is done, the Navigation Computer shows the route to the target planet.")
                .colored(PonderPalette.OUTPUT)
                .pointAt(util.vector().centerOf(computer))
                .placeNearTarget();
        scene.idle(100);
        scene.markAsFinished();
    }

    /** Sand to wafers. */
    public static void siliconChain(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("silicon_chain", "From Sand to Wafers");
        scene.configureBasePlate(0, 0, 7);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos oven = util.grid().at(1, 1, 2);
        BlockPos purifier = util.grid().at(3, 1, 2);
        BlockPos cutter = util.grid().at(5, 1, 2);

        scene.world().setBlocks(util.select().position(oven.below()), Blocks.MAGMA_BLOCK.defaultBlockState(), false);
        scene.world().showSection(util.select().position(oven.below()), Direction.UP);
        put(scene, util, oven, ModBlocks.SILICON_OVEN.get().defaultBlockState());
        scene.overlay().showText(90)
                .text("The Silicon Oven melts sand into silicon. Heat it from below with a burner or magma.")
                .pointAt(util.vector().centerOf(oven))
                .placeNearTarget();
        scene.idle(100);

        put(scene, util, purifier, ModBlocks.SILICON_PURIFIER.get().defaultBlockState());
        scene.overlay().showText(90)
                .text("The Silicon Purifier turns advanced silicon into purified silicon. It needs super heated heat.")
                .colored(PonderPalette.RED)
                .pointAt(util.vector().centerOf(purifier))
                .placeNearTarget();
        scene.idle(100);

        put(scene, util, cutter, ModBlocks.SILICON_CUTTER.get().defaultBlockState());
        scene.overlay().showText(90)
                .text("The Silicon Cutter cuts silicon into wafers. Give it rotational power from a shaft.")
                .colored(PonderPalette.MEDIUM)
                .pointAt(util.vector().centerOf(cutter))
                .placeNearTarget();
        scene.idle(100);
        scene.markAsFinished();
    }

    private AstronautsPonderScenes() {
    }
}
