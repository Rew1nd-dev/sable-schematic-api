package dev.rew1nd.sableschematicapi.compat.aviate;

import dev.rew1nd.sableschematicapi.SableSchematicApi;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import com.cappe.aviate.content.paint.PaintData;
import com.cappe.aviate.content.paint.Painting;
import com.cappe.aviate.content.WingSplits;
import dev.rew1nd.sableschematicapi.api.blueprint.*;
import com.cappe.aviate.CreateAirframes;
import com.cappe.aviate.content.CableEndpointBlockEntity;
import com.cappe.aviate.content.HoseConnectorBlockEntity;
import com.cappe.aviate.content.VirtualHoseConnectors;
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

    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void hoseChain(GameTestHelper h) {
        var hook = CreateAirframes.HOSE_HOOK.get();
        var a = body(h, hook);
        var b = body(h, hook);
        var c = body(h, hook);
        var first = hose(h, a);
        var middle = hose(h, b);
        var last = hose(h, c);
        var item = CreateAirframes.FUEL_HOSE.get().getDefaultInstance();
        h.assertTrue(first.connect(0, middle, 1, item) && middle.connect(0, last, 1, item), "Cannot connect fixture");
        var isolated = hose(h, duplicate(h, b));
        h.assertTrue(isolated.link(0) == null && isolated.link(1) == null, "Dangling hose to original");
        var result = copyGroup(h, a, b, c);
        var copy = hose(h, result.get(1));
        h.assertTrue(copy.link(0) != null && copy.link(1) != null, "Lost a branch");
        h.assertTrue(VirtualHoseConnectors.findLinked(copy, copy.link(0)) == hose(h, result.get(2))
                && VirtualHoseConnectors.findLinked(copy, copy.link(1)) == hose(h, result.get(0)), "Wrong hose target");
        h.assertTrue(copy.link(0).origin() && !copy.link(1).origin(), "Reversed hose");
        h.succeed();
    }

    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void wireAcrossBodies(GameTestHelper h) {
        var a = body(h, CreateAirframes.CABLE_SPOOL.get());
        var b = body(h, CreateAirframes.CABLE_SPOOL.get());
        var first = cable(h, a);
        var last = cable(h, b);
        h.assertTrue(first.connect(last, CreateAirframes.MECHANICAL_WIRE.get().getDefaultInstance()), "Cannot connect spools");
        var result = copyGroup(h, a, b);
        var copy = cable(h, result.getFirst());
        h.assertTrue(copy.links().size() == 1 && copy.remote(copy.links().getFirst()) == cable(h, result.getLast()),
                "Wrong cable end");
        h.assertTrue(cable(h, duplicate(h, a)).links().isEmpty(), "External wire copied");
        h.succeed();
    }

    private static HoseConnectorBlockEntity hose(GameTestHelper h, ServerSubLevel body) {
        return (HoseConnectorBlockEntity) h.getLevel().getBlockEntity(body.getPlot().getCenterBlock());
    }

    private static CableEndpointBlockEntity cable(GameTestHelper h, ServerSubLevel body) {
        return (CableEndpointBlockEntity) h.getLevel().getBlockEntity(body.getPlot().getCenterBlock());
    }

    private static List<ServerSubLevel> copyGroup(GameTestHelper h, ServerSubLevel... bodies) {
        var level = h.getLevel();
        var ids = java.util.Arrays.stream(bodies).map(b -> b.getUniqueId()).toList();
        var saved = SableBlueprintExporter.exportSelected(level, Vec3.ZERO, ids);
        var target = Vec3.atCenterOf(h.absolutePos(BlockPos.ZERO)).add(0, 20, 0);
        var result = SableBlueprintPlacer.place(level, SableBlueprint.load(saved.save()), target);
        h.assertTrue(result.diagnostics().isEmpty(), result.diagnostics().diagnostics().toString());
        return ids.stream().map(id -> (ServerSubLevel) SubLevelContainer.getContainer(level)
                .getSubLevel(result.subLevelUuidMap().get(id))).toList();
    }

    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void simulatedBearingPair(GameTestHelper h) {
        var parent = body(h, CreateAirframes.SIMULATED_CABLE_BEARING.get());
        var child = body(h, Blocks.STONE);
        var endpoint = cable(h, parent);
        endpoint.setSimulatedSubLevel(child.getUniqueId(), BlockPos.ZERO, endpoint.getBlockPos().west(),
                child.getPlot().getCenterBlock().east());
        endpoint.setSplits(List.of(new WingSplits.Split(endpoint.getBlockPos(), 1, 2, 3, new CompoundTag())));
        var copies = copyGroup(h, parent, child);
        var placed = cable(h, copies.getFirst());
        h.assertTrue(copies.getLast().getUniqueId().equals(placed.simulatedSubLevel()), "Wrong bearing child");
        h.assertTrue(copies.getLast().getPlot().getCenterBlock().east().equals(placed.simulatedPlate()), "Wrong plate");
        h.assertTrue(placed.getBlockPos().west().equals(placed.simulatedAnchor()), "Wrong bearing anchor");
        h.assertTrue(placed.splits().size() == 1 && placed.splits().getFirst().pos().equals(placed.getBlockPos()),
                "Split did not follow bearing");
        h.assertTrue(cable(h, duplicate(h, parent)).simulatedSubLevel() == null, "Dangling bearing");
        h.succeed();
    }

    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void virtualControllerReference(GameTestHelper h) {
        var a = body(h, Blocks.STONE);
        var b = duplicate(h, a);
        var level = h.getLevel();
        var save = new BlueprintSaveSession(level, new Vector3d(), BoundingBox3d.EMPTY);
        var pos = a.getPlot().getCenterBlock();
        save.addFrame(new SubLevelSaveFrame(0, a.getUniqueId(), a, new BoundingBox3i(a.getPlot().getBoundingBox()), pos, a.logicalPose()));
        var place = new BlueprintPlaceSession(level, new Vector3d(), new CompoundTag());
        place.mapSubLevel(0, a.getUniqueId(), b, b.getPlot().getCenterBlock());
        var tag = new CompoundTag();
        tag.putLong("AviateBearingPos", pos.above().asLong());
        tag.putUUID("AviateBearingSpace", a.getUniqueId());
        ContraptionBearingTarget.capture(save, 0, tag);
        ContraptionBearingTarget.restore(place, tag);
        h.assertTrue(tag.getUUID("AviateBearingSpace").equals(b.getUniqueId())
                && tag.getLong("AviateBearingPos") == b.getPlot().getCenterBlock().above().asLong(), "Stale target");
        h.succeed();
    }

    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void panelAndCoverReferences(GameTestHelper h) {
        var first = body(h, Blocks.STONE);
        var second = body(h, Blocks.STONE);
        var level = h.getLevel();
        var save = new BlueprintSaveSession(level, new Vector3d(), BoundingBox3d.EMPTY);
        var place = new BlueprintPlaceSession(level, new Vector3d(), new CompoundTag());
        var sources = List.of(first, second);
        var copies = copyGroup(h, first, second);
        for (int i = 0; i < 2; i++) {
            var b = sources.get(i);
            save.addFrame(new SubLevelSaveFrame(i, b.getUniqueId(), b, new BoundingBox3i(b.getPlot().getBoundingBox()),
                    b.getPlot().getCenterBlock(), b.logicalPose()));
            place.mapSubLevel(i, b.getUniqueId(), copies.get(i), copies.get(i).getPlot().getCenterBlock());
        }
        long from = first.getPlot().getCenterBlock().asLong();
        long to = second.getPlot().getCenterBlock().asLong();
        var tag = new CompoundTag();
        tag.putLongArray("CoveredSpacers", new long[]{0, to});
        tag.putIntArray("SpacerCoverColors", new int[]{22, 33});
        tag.putLong("Controller", to);
        var modules = new ListTag();
        var module = new CompoundTag();
        module.putLongArray("create_aviate_links", new long[]{to, 0, from});
        module.putLongArray("create_aviate_sources", new long[]{to});
        module.putLong("seat_anchor", to);
        modules.add(module);
        tag.put("modules", modules);
        AviateReferences.capture(save, tag);
        var panel = copies.getFirst().getPlot().getCenterBlock();
        long target = copies.getLast().getPlot().getCenterBlock().asLong();
        AviateReferences.restore(place, panel, tag);
        h.assertTrue(tag.getLong("Controller") == target && tag.getIntArray("SpacerCoverColors")[0] == 33,
                "Lost controller or cover color");
        h.assertTrue(java.util.Arrays.equals(module.getLongArray("create_aviate_links"), new long[]{target, panel.asLong()})
                && module.getLong("create_aviate_link_from") == panel.asLong()
                && module.getLong("origin_panel") == panel.asLong() && module.getLong("seat_anchor") == target
                && module.getLongArray("create_aviate_sources")[0] == target, "Panel target or origin mismatch");
        h.succeed();
    }

    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void paintRoundTrip(GameTestHelper h) {
        var source = body(h, Blocks.STONE);
        var home = source.getPlot().getCenterBlock();
        var paint = new PaintData.BlockPaint();
        paint.set(0, 1, 0xFF1266FF);
        Painting.put(h.getLevel(), home, paint);
        var copy = duplicate(h, source);
        var restored = Painting.paintAt(h.getLevel(), copy.getPlot().getCenterBlock());
        h.assertTrue(restored != null && paint.save().equals(restored.save()), "Lost paint");
        restored.set(0, 1, 0);
        h.assertTrue(Painting.paintAt(h.getLevel(), home).get(0, 1) == 0xFF1266FF, "Shared paint");
        h.succeed();
    }

    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void mountConfigurationOnly(GameTestHelper h) {
        var entry = new CompoundTag();
        var mounts = new ListTag();
        var gun = new CompoundTag();
        gun.putInt("ammo", 100);
        gun.putFloat("yaw", 22);
        mounts.add(gun);
        entry.put("Mounts", mounts);
        var copy = AviateAttachments.unloadedMounts(entry).getCompound(0);
        h.assertTrue(copy.getInt("ammo") == 0 && copy.getFloat("yaw") == 22 && gun.getInt("ammo") == 100,
                "Mount inventory copied or original modified");
        h.succeed();
    }
}
