package dev.rew1nd.sableschematicapi.compat.create;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBlockEntity;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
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
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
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

    @GameTest(batch = "filmNbt", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void contraptionChestIsEmptyWithoutDroppingEntities(GameTestHelper helper) {
        var level = helper.getLevel();
        var state = Blocks.CHEST.defaultBlockState();
        var chest = new ChestBlockEntity(BlockPos.ZERO, state);
        chest.setItem(0, new ItemStack(Items.DIAMOND, 7));
        var data = chest.saveWithFullMetadata(level.registryAccess());
        var palette = new ListTag();
        palette.add(NbtUtils.writeBlockState(state));
        var block = new CompoundTag();
        block.putLong("Pos", 0L);
        block.putInt("State", 0);
        block.put("Data", data);
        block.put("UpdateTag", data.copy());
        var list = new ListTag();
        list.add(block);
        var blocks = new CompoundTag();
        blocks.put("Palette", palette);
        blocks.put("BlockList", list);
        var contraption = new CompoundTag();
        contraption.put("Blocks", blocks);
        var entity = new CompoundTag();
        entity.putString("id", "create:stationary_contraption");
        entity.put("Contraption", contraption);
        var pig = new CompoundTag();
        pig.putString("id", "minecraft:pig");
        var passengers = new ListTag();
        passengers.add(pig);
        entity.put("Passengers", passengers);
        var body = new SableBlueprint.SubLevelData(0, UUID.randomUUID(), new Pose3d(),
                new BoundingBox3i(0, 0, 0, 0, 0, 0), BlockPos.ZERO, List.of(Blocks.STONE.defaultBlockState()),
                List.of(new SableBlueprint.BlockData(BlockPos.ZERO, 0, -1)), List.of(),
                List.of(new SableBlueprint.EntityData(new Vector3d(), entity)), new CompoundTag(), null);
        var source = new SableBlueprint(new Vector3d(), new BoundingBox3d(0, 0, 0, 1, 1, 1), List.of(body), new CompoundTag());
        var compiler = new BlueprintMaterialQuoteCompiler(level, BlockPos.ZERO, source);
        compiler.step(64);
        var quote = compiler.result();
        helper.assertTrue(quote.admitted() && quote.requiredCount(new ItemStack(Items.CHEST)) == 1
                && quote.requiredCount(new ItemStack(Items.DIAMOND)) == 0, "Unexpected nested chest cost");
        var out = source.forSurvivalProjection(level).subLevels().getFirst().entities().getFirst().tag();
        var nested = out.getCompound("Contraption").getCompound("Blocks").getList("BlockList", Tag.TAG_COMPOUND).getCompound(0);
        helper.assertTrue(!nested.contains("Data") && !nested.contains("UpdateTag"), "Nested inventory survived");
        helper.assertTrue(passengers.equals(out.get("Passengers")) && entity.equals(body.entities().getFirst().tag()),
                "Passenger or saved blueprint changed");
        helper.succeed();
    }

    @GameTest(batch = "filmNbt", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void gaugeRetainsConfigurationAndOnlyLocalTargets(GameTestHelper helper) {
        var state = AllBlocks.FACTORY_GAUGE.getDefaultState();
        var gauge = (FactoryPanelBlockEntity) AllBlocks.FACTORY_GAUGE.get().newBlockEntity(BlockPos.ZERO, state);
        var tag = gauge.saveWithFullMetadata(helper.getLevel().registryAccess());
        var slot = new CompoundTag();
        var network = UUID.randomUUID();
        slot.putUUID("Freq", network);
        slot.putInt("RecipeOutput", 3);
        slot.putInt("PromiseClearingInterval", 37);
        slot.putInt("PairSlot", 2);
        slot.put("PairPos", NbtUtils.writeBlockPos(new BlockPos(500, 1, 9)));
        slot.put(GaugeLinks.REF, BlueprintRefTags.write(new BlueprintBlockRef(0, BlockPos.ZERO)));
        tag.put("top_left", slot);
        tag.putBoolean("Restocker", true);
        var body = new SableBlueprint.SubLevelData(0, UUID.randomUUID(), new Pose3d(),
                new BoundingBox3i(0, 0, 0, 0, 0, 0), BlockPos.ZERO, List.of(state),
                List.of(new SableBlueprint.BlockData(BlockPos.ZERO, 0, 0)), List.of(tag), List.of(), new CompoundTag(), null);
        var source = new SableBlueprint(new Vector3d(), new BoundingBox3d(0, 0, 0, 1, 1, 1), List.of(body), new CompoundTag());
        var out = source.forSurvivalProjection(helper.getLevel()).subLevels().getFirst().blockEntities().getFirst();
        var result = out.getCompound("top_left");
        helper.assertTrue(out.getBoolean("Restocker") && network.equals(result.getUUID("Freq"))
                && result.getInt("RecipeOutput") == 3 && result.getInt("PromiseClearingInterval") == 37,
                "Gauge settings were lost");
        helper.assertTrue(result.contains(GaugeLinks.REF) && BlockPos.ZERO.equals(NbtUtils.readBlockPos(result, "PairPos").orElse(null)),
                "Expected a local reference and an inert position");
        helper.succeed();
    }
}
