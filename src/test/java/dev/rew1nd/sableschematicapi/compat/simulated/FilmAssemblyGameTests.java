package dev.rew1nd.sableschematicapi.compat.simulated;

import dev.rew1nd.sableschematicapi.SableSchematicApi;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import dev.rew1nd.sableschematicapi.survival.filmprinter.BlueprintMaterialQuoteCompiler;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.index.SimBlocks;
import dev.simulated_team.simulated.index.SimItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

import java.util.List;
import java.util.UUID;

@GameTestHolder(SableSchematicApi.MODID)
@PrefixGameTestTemplate(false)
public final class FilmAssemblyGameTests {
    private static CompoundTag tag(GameTestHelper helper, BlockState state) {
        return ((EntityBlock) state.getBlock()).newBlockEntity(BlockPos.ZERO, state)
                .saveWithFullMetadata(helper.getLevel().registryAccess());
    }

    private static SableBlueprint.SubLevelData body(int id, BlockState state, CompoundTag tag) {
        return new SableBlueprint.SubLevelData(id, UUID.randomUUID(), new Pose3d(),
                new BoundingBox3i(0, 0, 0, 0, 0, 0), BlockPos.ZERO, List.of(state),
                List.of(new SableBlueprint.BlockData(BlockPos.ZERO, 0, 0)), List.of(tag), List.of(), new CompoundTag(), null);
    }

    private static CompoundTag ref(int id) {
        return BlueprintRefTags.write(new BlueprintBlockRef(id, BlockPos.ZERO));
    }

    @GameTest(batch = "filmAssemblies", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void linkedPartsAreNotSeparatePurchases(GameTestHelper helper) {
        var main = SimBlocks.SWIVEL_BEARING.getDefaultState().setValue(SwivelBearingBlock.ASSEMBLED, true);
        var plate = SimBlocks.SWIVEL_BEARING_LINK_BLOCK.getDefaultState();
        var bearing = body(1, main, tag(helper, main));
        var child = body(2, plate, tag(helper, plate));
        var link = new CompoundTag();
        link.put("bearing_ref", ref(1));
        link.put("plate_ref", ref(2));
        link.putUUID("attached_sub_level_uuid", child.sourceUuid());
        var links = new ListTag();
        links.add(link);
        var group = new CompoundTag();
        group.put("links", links);
        var extra = new CompoundTag();
        extra.put("sable_schematic_api:simulated/swivel_bearing", group);

        var spring = SimBlocks.SPRING.getDefaultState();
        var end = tag(helper, spring);
        end.putBoolean("sable_schematic_api:spring_goal_has_sub_level", true);
        end.putDouble("DesiredLength", 2);
        end.putBoolean("Controller", false);
        end.put("sable_schematic_api:spring_goal_ref", ref(4));
        var first = body(3, spring, end);
        end.putBoolean("Controller", true);
        end.put("sable_schematic_api:spring_goal_ref", ref(3));
        var second = body(4, spring, end);

        var dock = SimBlocks.DOCKING_CONNECTOR.getDefaultState().setValue(BlockStateProperties.POWERED, true)
                .setValue(BlockStateProperties.FACING, Direction.EAST);
        var pair = SimBlocks.PAIRED_DOCKING_CONNECTOR.getDefaultState().setValue(BlockStateProperties.FACING, Direction.WEST);
        var connectors = new SableBlueprint.SubLevelData(5, UUID.randomUUID(), new Pose3d(),
                new BoundingBox3i(0, 0, 0, 1, 0, 0), BlockPos.ZERO, List.of(dock, pair),
                List.of(new SableBlueprint.BlockData(BlockPos.ZERO, 0, 0), new SableBlueprint.BlockData(BlockPos.ZERO.east(), 1, -1)),
                List.of(tag(helper, dock)), List.of(), new CompoundTag(), null);
        var bp = new SableBlueprint(new Vector3d(), new BoundingBox3d(0, 0, 0, 2, 1, 1),
                List.of(child, bearing, second, first, connectors), extra);
        helper.assertTrue(bp.forSurvivalFilm().blockCount() == 6, "Lost a mechanical endpoint");
        var compiler = new BlueprintMaterialQuoteCompiler(helper.getLevel(), BlockPos.ZERO, bp);
        compiler.step(32);
        var quote = compiler.result();
        helper.assertTrue(quote.admitted() && quote.lines().size() == 3
                && quote.requiredCount(SimBlocks.SWIVEL_BEARING.asStack()) == 1
                && quote.requiredCount(SimItems.SPRING.asStack()) == 1
                && quote.requiredCount(SimBlocks.DOCKING_CONNECTOR.asStack()) == 1, "Unexpected assembly quote: " + quote);
        helper.succeed();
    }
}
