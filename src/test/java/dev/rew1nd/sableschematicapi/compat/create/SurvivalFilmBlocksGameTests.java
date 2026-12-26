package dev.rew1nd.sableschematicapi.compat.create;

import com.simibubi.create.AllBlocks;
import dev.rew1nd.sableschematicapi.SableSchematicApi;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.survival.filmprinter.BlueprintMaterialQuoteCompiler;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.Pose3d;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

import java.util.List;
import java.util.UUID;

@GameTestHolder(SableSchematicApi.MODID)
@PrefixGameTestTemplate(false)
public final class SurvivalFilmBlocksGameTests {
    @GameTest(batch = "filmBlocks", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void mixedStructure(GameTestHelper helper) {
        var powered = AllBlocks.POWERED_SHAFT.getDefaultState();
        var shaft = AllBlocks.POWERED_SHAFT.get().newBlockEntity(BlockPos.ZERO.east(2), powered);
        var data = shaft.saveWithFullMetadata(helper.getLevel().registryAccess());
        var body = new SableBlueprint.SubLevelData(7, UUID.randomUUID(), new Pose3d(),
                new BoundingBox3i(0, 0, 0, 8, 0, 0), BlockPos.ZERO,
                List.of(Blocks.OBSIDIAN.defaultBlockState(), Blocks.NETHER_PORTAL.defaultBlockState(),
                        powered, Blocks.WATER.defaultBlockState(),
                        Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 3), Blocks.LAVA.defaultBlockState(),
                        Blocks.LAVA.defaultBlockState().setValue(LiquidBlock.LEVEL, 8),
                        Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true),
                        Blocks.FIRE.defaultBlockState()),
                List.of(new SableBlueprint.BlockData(BlockPos.ZERO, 0, -1),
                        new SableBlueprint.BlockData(BlockPos.ZERO.east(), 1, -1),
                        new SableBlueprint.BlockData(BlockPos.ZERO.east(2), 2, 0),
                        new SableBlueprint.BlockData(BlockPos.ZERO.east(3), 3, -1),
                        new SableBlueprint.BlockData(BlockPos.ZERO.east(4), 4, -1),
                        new SableBlueprint.BlockData(BlockPos.ZERO.east(5), 5, -1),
                        new SableBlueprint.BlockData(BlockPos.ZERO.east(6), 6, -1),
                        new SableBlueprint.BlockData(BlockPos.ZERO.east(7), 7, -1),
                        new SableBlueprint.BlockData(BlockPos.ZERO.east(8), 8, -1)),
                List.of(data), List.of(), new CompoundTag(), null);
        var source = new SableBlueprint(new Vector3d(), new BoundingBox3d(0, 0, 0, 9, 1, 1), List.of(body), new CompoundTag());
        var film = source.forSurvivalFilm();
        helper.assertTrue(source.blockCount() == 9 && film.blockCount() == 7, "Unexpected source or film size");
        helper.assertTrue(film.subLevels().getFirst().blocks().equals(body.blocks().stream()
                        .filter(b -> b.paletteId() != 1 && b.paletteId() != 8).toList()),
                "Changed other states or positions");
        var compiler = new BlueprintMaterialQuoteCompiler(helper.getLevel(), BlockPos.ZERO, source);
        compiler.step(32);
        var quote = compiler.result();
        helper.assertTrue(quote.admitted() && quote.lines().size() == 4
                && quote.requiredCount(new ItemStack(Items.OBSIDIAN)) == 1
                && quote.requiredCount(new ItemStack(Items.LAVA_BUCKET)) == 1
                && quote.requiredCount(new ItemStack(Items.OAK_STAIRS)) == 1
                && quote.requiredCount(AllBlocks.SHAFT.asStack()) == 1, "Wrong film cost: " + quote);
        helper.succeed();
    }
}
