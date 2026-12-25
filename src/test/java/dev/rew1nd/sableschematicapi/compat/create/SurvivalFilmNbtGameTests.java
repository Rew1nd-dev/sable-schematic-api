package dev.rew1nd.sableschematicapi.compat.create;

import dev.rew1nd.sableschematicapi.SableSchematicApi;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.survival.BlueprintPayloads;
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
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@GameTestHolder(SableSchematicApi.MODID)
@PrefixGameTestTemplate(false)
public final class SurvivalFilmNbtGameTests {
    @GameTest(batch = "filmNbt", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void chestContentsAreNotRestored(GameTestHelper helper) throws IOException {
        var level = helper.getLevel();
        var state = Blocks.CHEST.defaultBlockState();
        var chest = new ChestBlockEntity(BlockPos.ZERO, state);
        chest.setItem(0, new ItemStack(Items.DIAMOND, 7));
        var tag = chest.saveWithFullMetadata(level.registryAccess());
        var body = new SableBlueprint.SubLevelData(0, UUID.randomUUID(), new Pose3d(),
                new BoundingBox3i(0, 0, 0, 0, 0, 0), BlockPos.ZERO, List.of(state),
                List.of(new SableBlueprint.BlockData(BlockPos.ZERO, 0, 0)), List.of(tag), List.of(), new CompoundTag(), null);
        var original = new SableBlueprint(new Vector3d(), new BoundingBox3d(0, 0, 0, 1, 1, 1), List.of(body), new CompoundTag());
        var compiler = new BlueprintMaterialQuoteCompiler(level, BlockPos.ZERO, original);
        compiler.step(32);
        var quote = compiler.result();
        helper.assertTrue(quote.admitted() && quote.requiredCount(new ItemStack(Items.CHEST)) == 1
                && quote.requiredCount(new ItemStack(Items.DIAMOND)) == 0, "Unexpected chest cost");
        var film = BlueprintPayloads.readCompressed(BlueprintPayloads.writeCompressed(original));
        var projected = film.forSurvivalProjection(level).subLevels().getFirst();
        helper.assertTrue(!projected.blocks().getFirst().hasBlockEntityData() && projected.blockEntities().isEmpty(),
                "The default no_nbt_load chest still has a loadable inventory");
        helper.assertTrue(film.subLevels().getFirst().blockEntities().getFirst().equals(tag), "Film was mutated");
        helper.succeed();
    }
}
