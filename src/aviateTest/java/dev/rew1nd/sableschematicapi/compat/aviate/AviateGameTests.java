package dev.rew1nd.sableschematicapi.compat.aviate;

import dev.rew1nd.sableschematicapi.SableSchematicApi;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import com.cappe.aviate.content.CableAttachmentBlock;
import com.cappe.aviate.content.VirtualCableSpools;
import dev.rew1nd.sableschematicapi.blueprint.*;
import dev.ryanhcode.sable.companion.math.*;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.List;
import java.util.UUID;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(SableSchematicApi.MODID)
@PrefixGameTestTemplate(false)
public final class AviateGameTests {
    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void aviateLoaded(GameTestHelper helper) {
        helper.assertTrue(SubLevelContainer.getContainer(helper.getLevel()) != null, "Missing Sable container");
        helper.assertTrue(BuiltInRegistries.BLOCK.containsKey(ResourceLocation.parse("create_aviate:cable_bearing")),
                "Missing Aviate cable bearing");
        helper.succeed();
    }

    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void virtualModuleRoundTrip(GameTestHelper helper) {
        var level = helper.getLevel();
        var source = body(helper, Blocks.STONE);
        var pos = source.getPlot().getCenterBlock().above();
        var root = new CompoundTag();
        var entries = new ListTag();
        var entry = new CompoundTag();
        entry.putLong("Pos", pos.asLong());
        entry.putUUID("Space", source.getUniqueId());
        var hook = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create_aviate:wire_hook"));
        entry.put("State", NbtUtils.writeBlockState(hook.defaultBlockState().setValue(CableAttachmentBlock.FACING, Direction.UP)));
        var config = new CompoundTag();
        config.putInt("CableMountTurn16", 3);
        entry.put("Data", config);
        entries.add(entry);
        root.put("Modules", entries);
        VirtualCableSpools.pasteSchematic(level, root);
        var copy = duplicate(helper, source);
        var module = VirtualCableSpools.find(level, copy.getUniqueId(), copy.getPlot().getCenterBlock().above());
        helper.assertTrue(module != null && module.mountTurn() == 3, "Virtual hook outside storage bounds lost");
        helper.succeed();
    }

    private static ServerSubLevel body(GameTestHelper helper, Block block) {
        var id = UUID.randomUUID();
        var body = new SableBlueprint.SubLevelData(0, id,
                new Pose3d(new Vector3d(), new Quaterniond(), new Vector3d(), new Vector3d(1)),
                new BoundingBox3i(0, 0, 0, 0, 0, 0), BlockPos.ZERO, List.of(block.defaultBlockState()),
                List.of(new SableBlueprint.BlockData(BlockPos.ZERO, 0, -1)), List.of(), List.of(), new CompoundTag(), null);
        return place(helper, new SableBlueprint(new Vector3d(), new BoundingBox3d(0, 0, 0, 1, 1, 1),
                List.of(body), new CompoundTag()), id);
    }

    private static ServerSubLevel duplicate(GameTestHelper helper, ServerSubLevel source) {
        var blueprint = SableBlueprintExporter.exportSelected(helper.getLevel(), Vec3.ZERO, List.of(source.getUniqueId()));
        return place(helper, SableBlueprint.load(blueprint.save()), source.getUniqueId());
    }

    private static ServerSubLevel place(GameTestHelper helper, SableBlueprint blueprint, UUID source) {
        var level = helper.getLevel();
        var result = SableBlueprintPlacer.place(level, blueprint, Vec3.atCenterOf(helper.absolutePos(BlockPos.ZERO)).add(0, 10, 0));
        helper.assertTrue(result.diagnostics().isEmpty(), result.diagnostics().diagnostics().toString());
        return (ServerSubLevel) SubLevelContainer.getContainer(level).getSubLevel(result.subLevelUuidMap().get(source));
    }
}
