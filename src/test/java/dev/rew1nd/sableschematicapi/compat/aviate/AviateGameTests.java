package dev.rew1nd.sableschematicapi.compat.aviate;

import com.cappe.aviate.CreateAirframes;
import com.cappe.aviate.content.AircraftEngineFamily;
import com.cappe.aviate.content.CableAttachmentBlock;
import com.cappe.aviate.content.CableEndpointBlockEntity;
import com.cappe.aviate.content.CopycatWeight;
import com.cappe.aviate.content.HoseConnectorBlockEntity;
import com.cappe.aviate.content.SimulatedCableBearingRuntime;
import com.cappe.aviate.content.VirtualCableSpools;
import com.cappe.aviate.content.VirtualHoseConnectors;
import com.cappe.aviate.content.WingSplits;
import com.cappe.aviate.content.paint.PaintData;
import com.cappe.aviate.content.paint.Painting;
import dev.rew1nd.sableschematicapi.SableSchematicApi;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintPlaceSession;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintSaveSession;
import dev.rew1nd.sableschematicapi.api.blueprint.SubLevelSaveFrame;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintExporter;
import dev.rew1nd.sableschematicapi.gametest.BlueprintGameTestFixtures;
import dev.ryanhcode.sable.api.physics.mass.MassTracker;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.util.LevelAccelerator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

import java.util.List;

@GameTestHolder(SableSchematicApi.MODID)
@PrefixGameTestTemplate(false)
public final class AviateGameTests {
    @GameTest(batch = "aviateMass", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void aviateMass(GameTestHelper h) {
        try (var fixtures = new BlueprintGameTestFixtures(h)) {
            var level = h.getLevel();
            var source = fixtures.body(CreateAirframes.AIRCRAFT_ENGINES.get(AircraftEngineFamily.RADIAL).get());
            var home = source.getPlot().getCenterBlock();
            var panel = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:copycat_panel"));
            level.setBlockAndUpdate(home.east(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(home.east(2), panel.defaultBlockState());
            CopycatWeight.setTimes(level, level.getBlockEntity(home), 2);
            CopycatWeight.setTimes(level, level.getBlockEntity(home.east(2)), 0.3);
            var plain = fixtures.body(Blocks.STONE);
            var pair = fixtures.copyGroup(source, plain);
            var copy = pair.getFirst();
            var pos = copy.getPlot().getCenterBlock().west();
            h.assertTrue(CopycatWeight.of(level, pos) == 2 && CopycatWeight.of(level, pos.east(2)) == 0.3,
                    "Lost engine or Copycat weight");
            var expected = MassTracker.build(new LevelAccelerator(level), copy.getPlot().getBoundingBox());
            var self = copy.getSelfMassTracker();
            h.assertTrue(Math.abs(self.getMass() - expected.getMass()) < 1e-6
                    && Math.abs(copy.getMassTracker().getMass() - expected.getMass()) < 1e-6
                    && self.getCenterOfMass().distance(expected.getCenterOfMass()) < 1e-6
                    && self.getInertiaTensor().equals(expected.getInertiaTensor(), 1e-6), "Stale weighted mass properties");
            h.assertTrue(pair.getLast().getMassTracker().getMass() == plain.getMassTracker().getMass(),
                    "Changed unweighted sibling mass");
        }
        h.succeed();
    }

    @GameTest(batch = "aviateLoaded", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void aviateLoaded(GameTestHelper helper) {
        helper.assertTrue(SubLevelContainer.getContainer(helper.getLevel()) != null, "Missing Sable container");
        helper.assertTrue(BuiltInRegistries.BLOCK.containsKey(ResourceLocation.parse("create_aviate:cable_bearing")),
                "Missing Aviate cable bearing");
        helper.succeed();
    }

    @GameTest(batch = "virtualModuleRoundTrip", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void virtualModuleRoundTrip(GameTestHelper helper) {
        try (var fixtures = new BlueprintGameTestFixtures(helper)) {
            var level = helper.getLevel();
            var source = fixtures.body(Blocks.STONE);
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
            var copy = fixtures.duplicate(source);
            var module = VirtualCableSpools.find(level, copy.getUniqueId(), copy.getPlot().getCenterBlock().above());
            helper.assertTrue(module != null && module.mountTurn() == 3, "Virtual hook outside storage bounds lost");
        }
        helper.succeed();
    }

    @GameTest(batch = "hoseChain", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void hoseChain(GameTestHelper h) {
        try (var fixtures = new BlueprintGameTestFixtures(h)) {
            var hook = CreateAirframes.HOSE_HOOK.get();
            var a = fixtures.body(hook);
            var b = fixtures.body(hook);
            var c = fixtures.body(hook);
            var first = hose(h, a);
            var middle = hose(h, b);
            var last = hose(h, c);
            var item = CreateAirframes.FUEL_HOSE.get().getDefaultInstance();
            h.assertTrue(first.connect(0, middle, 1, item) && middle.connect(0, last, 1, item), "Cannot connect fixture");
            var isolated = hose(h, fixtures.duplicate(b));
            h.assertTrue(isolated.link(0) == null && isolated.link(1) == null, "Dangling hose to original");
            var result = fixtures.copyGroup(a, b, c);
            var copy = hose(h, result.get(1));
            h.assertTrue(copy.link(0) != null && copy.link(1) != null, "Lost a branch");
            h.assertTrue(VirtualHoseConnectors.findLinked(copy, copy.link(0)) == hose(h, result.get(2))
                    && VirtualHoseConnectors.findLinked(copy, copy.link(1)) == hose(h, result.get(0)), "Wrong hose target");
            h.assertTrue(copy.link(0).origin() && !copy.link(1).origin(), "Reversed hose");
        }
        h.succeed();
    }

    @GameTest(batch = "wireAcrossBodies", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void wireAcrossBodies(GameTestHelper h) {
        try (var fixtures = new BlueprintGameTestFixtures(h)) {
            var a = fixtures.body(CreateAirframes.CABLE_SPOOL.get());
            var b = fixtures.body(CreateAirframes.CABLE_SPOOL.get());
            var first = cable(h, a);
            var last = cable(h, b);
            h.assertTrue(first.connect(last, CreateAirframes.MECHANICAL_WIRE.get().getDefaultInstance()), "Cannot connect spools");
            var result = fixtures.copyGroup(a, b);
            var copy = cable(h, result.getFirst());
            h.assertTrue(copy.links().size() == 1 && copy.remote(copy.links().getFirst()) == cable(h, result.getLast()),
                    "Wrong cable end");
            h.assertTrue(cable(h, fixtures.duplicate(a)).links().isEmpty(), "External wire copied");
        }
        h.succeed();
    }

    private static HoseConnectorBlockEntity hose(GameTestHelper h, ServerSubLevel body) {
        return (HoseConnectorBlockEntity) h.getLevel().getBlockEntity(body.getPlot().getCenterBlock());
    }

    private static CableEndpointBlockEntity cable(GameTestHelper h, ServerSubLevel body) {
        return (CableEndpointBlockEntity) h.getLevel().getBlockEntity(body.getPlot().getCenterBlock());
    }

    @GameTest(batch = "simulatedBearingPair", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void simulatedBearingPair(GameTestHelper h) {
        try (var fixtures = new BlueprintGameTestFixtures(h)) {
            var parent = fixtures.body(CreateAirframes.SIMULATED_CABLE_BEARING.get());
            var child = fixtures.body(Blocks.STONE);
            var endpoint = cable(h, parent);
            endpoint.setSimulatedSubLevel(child.getUniqueId(), BlockPos.ZERO, endpoint.getBlockPos().west(),
                    child.getPlot().getCenterBlock().east());
            endpoint.setSplits(List.of(new WingSplits.Split(endpoint.getBlockPos(), 1, 2, 3, new CompoundTag())));
            var copies = fixtures.copyGroup(parent, child);
            var placed = cable(h, copies.getFirst());
            h.assertTrue(copies.getLast().getUniqueId().equals(placed.simulatedSubLevel()), "Wrong bearing child");
            h.assertTrue(copies.getLast().getPlot().getCenterBlock().east().equals(placed.simulatedPlate()), "Wrong plate");
            h.assertTrue(placed.getBlockPos().west().equals(placed.simulatedAnchor()), "Wrong bearing anchor");
            h.assertTrue(placed.splits().size() == 1 && placed.splits().getFirst().pos().equals(placed.getBlockPos()),
                    "Split did not follow bearing");
            SimulatedCableBearingRuntime.tick(h.getLevel(), placed);
            var swivel = SimulatedCableBearingRuntime.swivelAt(placed.simulatedAnchor());
            h.assertTrue(swivel != null && copies.getLast().getUniqueId().equals(swivel.getSubLevelID()),
                    "Native swivel did not reattach to the copied child");
            h.assertTrue(cable(h, fixtures.duplicate(parent)).simulatedSubLevel() == null, "Dangling bearing");
        }
        h.succeed();
    }

    @GameTest(batch = "virtualControllerReference", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void virtualControllerReference(GameTestHelper h) {
        try (var fixtures = new BlueprintGameTestFixtures(h)) {
            var a = fixtures.body(Blocks.STONE);
            var b = fixtures.duplicate(a);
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
        }
        h.succeed();
    }

    @GameTest(batch = "panelAndCoverReferences", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void panelAndCoverReferences(GameTestHelper h) {
        try (var fixtures = new BlueprintGameTestFixtures(h)) {
            var first = fixtures.body(Blocks.STONE);
            var second = fixtures.body(Blocks.STONE);
            var level = h.getLevel();
            var save = new BlueprintSaveSession(level, new Vector3d(), BoundingBox3d.EMPTY);
            var place = new BlueprintPlaceSession(level, new Vector3d(), new CompoundTag());
            var sources = List.of(first, second);
            var copies = fixtures.copyGroup(first, second);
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
        }
        h.succeed();
    }

    @GameTest(batch = "paintRoundTrip", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void paintRoundTrip(GameTestHelper h) {
        try (var fixtures = new BlueprintGameTestFixtures(h)) {
            var source = fixtures.body(Blocks.STONE);
            var home = source.getPlot().getCenterBlock();
            var paint = new PaintData.BlockPaint();
            paint.set(0, 1, 0xFF1266FF);
            Painting.put(h.getLevel(), home, paint);
            var copy = fixtures.duplicate(source);
            var restored = Painting.paintAt(h.getLevel(), copy.getPlot().getCenterBlock());
            h.assertTrue(restored != null && paint.save().equals(restored.save()), "Lost paint");
            restored.set(0, 1, 0);
            h.assertTrue(Painting.paintAt(h.getLevel(), home).get(0, 1) == 0xFF1266FF, "Shared paint");
        }
        h.succeed();
    }

    @GameTest(batch = "mountConfigurationOnly", templateNamespace = "minecraft", template = "bastion/mobs/empty")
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

    @GameTest(batch = "engineAndRadiator", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void engineAndRadiator(GameTestHelper h) {
        try (var fixtures = new BlueprintGameTestFixtures(h)) {
            var level = h.getLevel();
            var engine = fixtures.body(CreateAirframes.AIRCRAFT_ENGINES.get(AircraftEngineFamily.INLINE).get());
            var radiator = fixtures.body(CreateAirframes.RADIATOR.get());
            var inlet = engine.getPlot().getCenterBlock();
            var port = VirtualHoseConnectors.find(level, engine.getUniqueId(), inlet);
            if (port == null) {
                port = new HoseConnectorBlockEntity(inlet, CreateAirframes.HOSE_CONNECTOR.get().defaultBlockState());
                port.setLevel(level);
                port.initialize();
                port.markEngineOwned();
                h.assertTrue(VirtualHoseConnectors.embed(level, port), "Could not fit engine hose");
            }
            var outlet = HoseConnectorBlockEntity.fitToRadiator(level, radiator.getUniqueId(), radiator.getPlot().getCenterBlock());
            h.assertTrue(outlet != null && port.connect(6, outlet, 1, CreateAirframes.FUEL_HOSE.get().getDefaultInstance()),
                    "Could not connect ports");
            for (int i = 0; i < 2; i++) {
                var pair = fixtures.copyGroup(engine, radiator);
                var a = pair.getFirst();
                var b = pair.getLast();
                var copy = VirtualHoseConnectors.find(level, a.getUniqueId(), a.getPlot().getCenterBlock());
                var remote = VirtualHoseConnectors.find(level, b.getUniqueId(), b.getPlot().getCenterBlock());
                h.assertTrue(copy != null && copy.isEngineOwned() && remote != null && remote.isRadiatorHosted(), "Lost port");
                h.assertTrue(copy.link(6) != null && VirtualHoseConnectors.findLinked(copy, copy.link(6)) == remote
                        && remote.link(1) != null && VirtualHoseConnectors.findLinked(remote, remote.link(1)) == copy,
                        "Copied engine hose points outside its own pair");
            }
            h.assertTrue(VirtualHoseConnectors.findLinked(port, port.link(6)) == outlet, "Original changed");
        }
        h.succeed();
    }

    @GameTest(batch = "layeredSpools", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void layeredSpools(GameTestHelper h) {
        var fixtures = new BlueprintGameTestFixtures(h);
        try {
            var level = h.getLevel();
            var source = fixtures.body(CreateAirframes.CABLE_SPOOL.get());
            var remote = fixtures.body(CreateAirframes.CABLE_SPOOL.get());
            var home = source.getPlot().getCenterBlock();
            var root = new CompoundTag();
            var modules = new ListTag();
            for (int layer = 1; layer <= 2; layer++) {
                var entry = new CompoundTag();
                entry.putLong("Pos", home.asLong());
                entry.putUUID("Space", source.getUniqueId());
                entry.putInt("Layer", layer);
                entry.put("State", NbtUtils.writeBlockState(CreateAirframes.TINY_CABLE_SPOOL.get().defaultBlockState()));
                entry.put("Data", new CompoundTag());
                modules.add(entry);
            }
            root.put("Modules", modules);
            VirtualCableSpools.pasteSchematic(level, root);
            var upper = VirtualCableSpools.find(level, source.getUniqueId(), home, 2);
            h.assertTrue(upper.connect(cable(h, remote), CreateAirframes.MECHANICAL_WIRE.get().getDefaultInstance()),
                    "Could not wire upper spool");
            SpoolReuseGameTests.reusePlots(h, fixtures, pair -> {
                try (fixtures) {
                    checkLayers(h, fixtures, source, pair);
                }
                h.succeed();
            }, source, remote);
        } catch (RuntimeException | AssertionError e) {
            fixtures.close();
            throw e;
        }
    }

    private static void checkLayers(GameTestHelper h, BlueprintGameTestFixtures fixtures, ServerSubLevel source,
                                    List<ServerSubLevel> pair) {
        var level = h.getLevel();
        var copy = pair.getFirst();
        var pos = copy.getPlot().getCenterBlock();
        var lower = VirtualCableSpools.find(level, copy.getUniqueId(), pos, 1);
        var higher = VirtualCableSpools.find(level, copy.getUniqueId(), pos, 2);
        SpoolReuseGameTests.checkIndex(h, lower);
        SpoolReuseGameTests.checkIndex(h, higher);
        var end = cable(h, pair.getLast());
        h.assertTrue(lower != null && lower.links().isEmpty() && higher != null && higher.links().size() == 1
                && end.links().size() == 1 && end.remote(end.links().getFirst()) == higher, "Wrong spool layer");
        var skipped = fixtures.body(Blocks.STONE);
        var session = new BlueprintPlaceSession(level, new Vector3d(), new CompoundTag());
        session.mapSubLevel(0, source.getUniqueId(), skipped, skipped.getPlot().getCenterBlock());
        var saved = SableBlueprintExporter.exportSelected(level, Vec3.ZERO, List.of(source.getUniqueId()));
        var event = new AviateNetworkEvent();
        var data = saved.globalExtraData().getCompound(event.id().toString());
        h.assertTrue(!data.isEmpty(), "No module data");
        event.onPlaceAfterBlockEntities(session, data);
        h.assertTrue(VirtualCableSpools.find(level, skipped.getUniqueId(), skipped.getPlot().getCenterBlock(), 2)
                == null, "Module created on skipped host");
    }
}
