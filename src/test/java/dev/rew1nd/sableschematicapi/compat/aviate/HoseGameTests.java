package dev.rew1nd.sableschematicapi.compat.aviate;

import com.cappe.aviate.CreateAirframes;
import com.cappe.aviate.compat.SableCompat;
import com.cappe.aviate.content.AircraftEngineBlockEntity;
import com.cappe.aviate.content.AircraftEngineFamily;
import com.cappe.aviate.content.HoseConnectorBlock;
import com.cappe.aviate.content.HoseConnectorBlockEntity;
import com.cappe.aviate.content.VirtualHoseConnectors;
import com.simibubi.create.AllBlocks;
import dev.rew1nd.sableschematicapi.SableSchematicApi;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintDiagnosticCategory;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintPlaceSession;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintExporter;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintPlacer;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import dev.rew1nd.sableschematicapi.gametest.BlueprintGameTestFixtures;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

import java.util.List;

@GameTestHolder(SableSchematicApi.MODID)
@PrefixGameTestTemplate(false)
public final class HoseGameTests {
    private static HoseConnectorBlockEntity port(GameTestHelper h, ServerSubLevel body, boolean engine) {
        var level = h.getLevel();
        var pos = body.getPlot().getCenterBlock().west(engine ? 0 : 3);
        var existing = VirtualHoseConnectors.find(level, body.getUniqueId(), pos);
        if (existing != null) return existing;
        var port = new HoseConnectorBlockEntity(pos, CreateAirframes.HOSE_CONNECTOR.get().defaultBlockState()
                .setValue(HoseConnectorBlock.SUPPORT, engine ? Direction.DOWN : Direction.WEST));
        port.setLevel(level);
        port.initialize();
        if (engine) port.markEngineOwned();
        h.assertTrue(VirtualHoseConnectors.embed(level, port), "Cannot embed test port");
        return port;
    }

    // From west to east: tank, covered outlet, two supports, radial engine.
    private static CompoundTag aircraft(GameTestHelper h, BlueprintGameTestFixtures fixtures) {
        return aircraft(h, fixtures, 4);
    }

    private static CompoundTag aircraft(GameTestHelper h, BlueprintGameTestFixtures fixtures, int width) {
        var level = h.getLevel();
        var source = fixtures.body(CreateAirframes.AIRCRAFT_ENGINES.get(AircraftEngineFamily.RADIAL).get());
        fixtures.fixBase(source);
        var home = source.getPlot().getCenterBlock();
        level.setBlockAndUpdate(home.west(4), AllBlocks.FLUID_TANK.getDefaultState());
        level.setBlockAndUpdate(home.west(3), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(home.west(2), Blocks.IRON_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(home.west(), Blocks.IRON_BLOCK.defaultBlockState());
        for (int x = 0; x <= width; x++) level.setBlockAndUpdate(home.west(x).below(), Blocks.IRON_BLOCK.defaultBlockState());
        var tank = level.getCapability(Capabilities.FluidHandler.BLOCK, home.west(4), Direction.EAST);
        h.assertTrue(tank != null && tank.fill(new FluidStack(CreateAirframes.OCTANATED_LAVA.get(), 4000),
                IFluidHandler.FluidAction.EXECUTE) == 4000, "Cannot fill source tank");
        h.assertTrue(port(h, source, false).connect(1, port(h, source, true), 0,
                CreateAirframes.FUEL_HOSE.get().getDefaultInstance()), "Cannot connect engine");
        return SableBlueprintExporter.exportSelected(level, Vec3.ZERO, List.of(source.getUniqueId())).save();
    }

    private static void omit(CompoundTag saved, String name) {
        var sub = saved.getList("sub_levels", Tag.TAG_COMPOUND).getCompound(0);
        for (var item : sub.getList("block_palette", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) item;
            if (name.equals(entry.getString("Name"))) entry.putString("Name", "missing_mod:absent");
        }
    }

    private static void useLegacyCover(GameTestHelper h, CompoundTag saved) {
        var nodes = saved.getCompound("global_extra_data").getCompound(new AviateNetworkEvent().id().toString())
                .getList("nodes", Tag.TAG_COMPOUND);
        var outlet = nodes.stream().map(CompoundTag.class::cast)
                .filter(n -> n.getBoolean("hose") && !n.getCompound("Data").getBoolean("EngineOwnedPort"))
                .findFirst().orElseThrow();
        var ref = BlueprintRefTags.read(outlet, "host").orElseThrow();
        h.assertTrue(ref.localPos().getX() == 0 && outlet.getLong("offset") == BlockPos.ZERO.east().asLong(),
                "Expected tank support and east offset");
        outlet.put("host", BlueprintRefTags.write(new BlueprintBlockRef(ref.subLevelId(), ref.localPos().east())));
        outlet.putLong("offset", 0);
    }

    @GameTest(batch = "hoseSupport", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void hoseSupport(GameTestHelper h) {
        try (var f = new BlueprintGameTestFixtures(h)) {
            var saved = aircraft(h, f);
            var covered = f.place(SableBlueprint.load(saved.copy()));
            var port = VirtualHoseConnectors.find(h.getLevel(), covered.getUniqueId(), covered.getPlot().getCenterBlock().west().above());
            h.assertTrue(port != null && port.hasLink(1), "Lost covered outlet");

            // Legacy records named the cover, which can survive even when the actual support is missing.
            useLegacyCover(h, saved);
            omit(saved, "create:fluid_tank");
            var result = SableBlueprintPlacer.place(h.getLevel(), SableBlueprint.load(saved), Vec3.ZERO);
            var skipped = f.track(result.subLevelUuidMap().values().iterator().next());
            h.assertTrue(result.diagnostics().count(BlueprintDiagnosticCategory.EVENT_FAILED) == 1
                    && VirtualHoseConnectors.find(h.getLevel(), skipped.getUniqueId(),
                    skipped.getPlot().getCenterBlock().west().above()) == null, "Restored unsupported port");
        }
        h.succeed();
    }

    @GameTest(batch = "hoseCover", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void hoseCover(GameTestHelper h) {
        var f = new BlueprintGameTestFixtures(h);
        try {
            f.addPlayer();
            var saved = aircraft(h, f);
            useLegacyCover(h, saved);
            omit(saved, "minecraft:stone");
            var level = h.getLevel();
            var result = SableBlueprintPlacer.place(level, SableBlueprint.load(saved),
                    Vec3.atCenterOf(h.absolutePos(BlockPos.ZERO)).add(0, 25, 0));
            var copy = f.track(result.subLevelUuidMap().values().iterator().next());
            f.fixBase(copy);
            var center = copy.getPlot().getCenterBlock();
            h.assertTrue(result.diagnostics().count(BlueprintDiagnosticCategory.SKIPPED_BLOCK) == 1
                    && level.getBlockEntity(center.west().above()) instanceof HoseConnectorBlockEntity,
                    "Expected a restored port at missing cover: " + result.diagnostics().diagnostics());
            h.runAfterDelay(35, () -> {
                try (f) {
                    var inlet = VirtualHoseConnectors.find(level, copy.getUniqueId(), center.east(2).above());
                    h.assertTrue(level.getBlockEntity(center.west().above()) instanceof HoseConnectorBlockEntity outlet
                            && inlet != null && inlet.hasLink(0) && outlet.hasLink(1)
                            && VirtualHoseConnectors.findLinked(inlet, inlet.link(0)) == outlet
                            && VirtualHoseConnectors.findLinked(outlet, outlet.link(1)) == inlet,
                            "Aviate did not restore an uncovered hose with reciprocal links");
                }
                h.succeed();
            });
        } catch (RuntimeException | AssertionError e) {
            f.close();
            throw e;
        }
    }

    @GameTest(batch = "protectHose", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void protectHose(GameTestHelper h) {
        try (var f = new BlueprintGameTestFixtures(h)) {
            var level = h.getLevel();
            var body = f.body(CreateAirframes.HOSE_HOOK.get());
            var pos = body.getPlot().getCenterBlock();
            var physical = level.getBlockEntity(pos);
            var session = new BlueprintPlaceSession(level, new Vector3d(), new CompoundTag());
            var host = session.recordPlacedBlock(0, body.getUniqueId(), body, BlockPos.ZERO, pos, level.getBlockState(pos), -1);
            h.assertTrue(physical instanceof HoseConnectorBlockEntity
                    && !AviateHoses.prepareCell(session, host.ref(), pos, host)
                    && level.getBlockEntity(pos) == physical, "Physical hose was not protected");
        }
        h.succeed();
    }

    @GameTest(batch = "hoseReuse", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void hoseReuse(GameTestHelper h) {
        var level = h.getLevel();
        var f = new BlueprintGameTestFixtures(h);
        try {
            f.addPlayer();
            // The long frame puts the outlet east of center, opposite the hoseWest case.
            var saved = SableBlueprint.load(aircraft(h, f, 8));
            var previous = retire(h, saved);
            h.runAfterDelay(3, () -> {
                try {
                    var next = retire(h, saved);
                    h.assertTrue(next.equals(previous), "Test did not reuse a plot " + previous + " -> " + next);
                } catch (RuntimeException | AssertionError e) {
                    f.close();
                    throw e;
                }
            });
            h.runAfterDelay(6, () -> {
                try {
                    var copy = f.place(saved);
                    f.fixBase(copy);
                    var pos = copy.getPlot().getCenterBlock().east(4).above();
                    var engine = (AircraftEngineBlockEntity) level.getBlockEntity(pos);
                    var port = VirtualHoseConnectors.find(level, copy.getUniqueId(), pos);
                    h.assertTrue(pos.equals(previous) && port != null && VirtualHoseConnectors.findLocal(engine, pos) == port,
                            "Engine resolved the wrong plot occupant");
                    h.assertTrue(engine.fluidCapability().getFluidInTank(0).isEmpty()
                            && port.fluidCapability().getFluidInTank(0).isEmpty(), "Expected empty fuel buffers");
                } catch (RuntimeException | AssertionError e) {
                    f.close();
                    throw e;
                }
            });
            h.runAfterDelay(46, () -> {
                try (f) {
                    var engine = (AircraftEngineBlockEntity) level.getBlockEntity(previous);
                    var fuel = engine.fluidCapability().getFluidInTank(0);
                    SableSchematicApi.LOGGER.info("Aviate reused inlet after 40 ticks: {} mB", fuel.getAmount());
                    h.assertTrue(fuel.getFluid() == CreateAirframes.OCTANATED_LAVA.get() && fuel.getAmount() == 1000,
                            "Hose failed to refuel copied engine: " + fuel);
                }
                h.succeed();
            });
        } catch (RuntimeException | AssertionError e) {
            f.close();
            throw e;
        }
    }

    private static BlockPos retire(GameTestHelper h, SableBlueprint saved) {
        try (var retired = new BlueprintGameTestFixtures(h)) {
            var body = retired.place(saved);
            var pos = body.getPlot().getCenterBlock().east(4).above();
            var current = VirtualHoseConnectors.find(h.getLevel(), body.getUniqueId(), pos);
            h.assertTrue(current != null && VirtualHoseConnectors.findLocal(h.getLevel().getBlockEntity(pos), pos)
                    == current, "Wrong intermediate inlet");
            return pos;
        }
    }

    @GameTest(batch = "aviateChunkBounds", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void aviateChunkBounds(GameTestHelper h) {
        try (var f = new BlueprintGameTestFixtures(h)) {
            var body = f.body(Blocks.STONE);
            var level = h.getLevel();
            var id = body.getUniqueId();
            var center = body.getPlot().getCenterBlock();
            var chunk = body.getPlot().getCenterChunk();
            h.assertTrue(level.hasChunkAt(center), "Missing center chunk");
            for (int x : new int[]{-1, 0, 7, 8, 15, 16}) {
                for (int z : new int[]{-1, 0, 7, 8, 15, 16}) {
                    var pos = new BlockPos(chunk.getMinBlockX() + x, center.getY(), chunk.getMinBlockZ() + z);
                    boolean loaded = level.hasChunkAt(pos);
                    h.assertTrue(SableCompat.hostChunkLoaded(level, id, pos) == loaded,
                            "Wrong Aviate chunk at " + pos + ", expected loaded=" + loaded);
                    h.assertTrue(level.hasChunkAt(pos) == loaded, "Lookup changed chunk availability");
                }
            }
            var distant = center.offset(64, 0, 64);
            h.assertTrue(!level.hasChunkAt(distant) && !SableCompat.hostChunkLoaded(level, id, distant)
                    && !level.hasChunkAt(distant), "Lookup must not load a distant plot chunk");
            h.assertTrue(SableCompat.hostChunkLoaded(level, null, center) == level.hasChunkAt(center)
                    && !SableCompat.hostChunkLoaded(level, java.util.UUID.randomUUID(), center),
                    "World or unknown-space lookup changed");
        }
        h.succeed();
    }

    @GameTest(batch = "hoseWest", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void hoseWest(GameTestHelper h) {
        var f = new BlueprintGameTestFixtures(h);
        try {
            f.addPlayer();
            var level = h.getLevel();
            var copy = f.place(SableBlueprint.load(aircraft(h, f)));
            f.fixBase(copy);
            var id = copy.getUniqueId();
            var outlet = copy.getPlot().getCenterBlock().west().above();
            var inlet = outlet.east(3);
            h.runAfterDelay(40, () -> {
                try (f) {
                    var engine = (AircraftEngineBlockEntity) level.getBlockEntity(inlet);
                    var port = VirtualHoseConnectors.findLocal(engine, inlet);
                    var supply = VirtualHoseConnectors.find(level, id, outlet);
                    h.assertTrue(supply != null && port != null && port.hasLink(0)
                            && VirtualHoseConnectors.findLinked(port, port.link(0)) == supply,
                            "Lost west outlet or stale local lookup");
                    var fuel = engine.fluidCapability().getFluidInTank(0).getAmount();
                    boolean ticking = SableCompat.hostChunkLoaded(level, id, outlet);
                    SableSchematicApi.LOGGER.info("Aviate west outlet: hasChunkAt={}, hostChunkLoaded={}, fuel={} mB",
                            level.hasChunkAt(outlet), ticking, fuel);
                    h.assertTrue(level.hasChunkAt(outlet) && ticking, "West outlet incorrectly considered unloaded");
                    h.assertTrue(fuel == 1000, "Expected full engine from west outlet, got " + fuel + " mB");
                }
                h.succeed();
            });
        } catch (RuntimeException | AssertionError e) {
            f.close();
            throw e;
        }
    }
}
