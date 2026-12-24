package dev.rew1nd.sableschematicapi.compat.aviate;

import com.cappe.aviate.CreateAirframes;
import com.cappe.aviate.content.CableAttachmentBlock;
import com.cappe.aviate.content.CableEndpointBlockEntity;
import com.cappe.aviate.content.SimulatedCableBearingRuntime;
import com.cappe.aviate.content.VirtualCableBearingRuntime;
import com.cappe.aviate.content.VirtualCableSpools;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import dev.rew1nd.sableschematicapi.SableSchematicApi;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.gametest.BlueprintGameTestFixtures;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.DoubleSupplier;
import java.util.function.Consumer;

@GameTestHolder(SableSchematicApi.MODID)
@PrefixGameTestTemplate(false)
public final class BearingMotionGameTests {
    @GameTest(batch = "mechanicalMotion", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void mechanicalMotion(GameTestHelper h) {
        mechanical(h, false);
    }

    @GameTest(batch = "mechanicalReuse", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void mechanicalReuse(GameTestHelper h) {
        mechanical(h, true);
    }

    private static void mechanical(GameTestHelper h, boolean reuse) {
        var rig = new Rig(h);
        rig.step(() -> {
            var source = rig.build(CreateAirframes.CABLE_BEARING.get());
            VirtualCableBearingRuntime.assembleNow(rig.bearing(source));
            rig.after(4, () -> {
                var original = rig.rotor(source);
                rig.copy(reuse, pair -> rig.after(4, () -> {
                    var copy = pair.getFirst();
                    var rotor = rig.rotor(copy);
                    h.assertTrue(rotor != original && rotor.getContraption().getBlocks().values().stream()
                            .anyMatch(info -> info.state().is(Blocks.OAK_STAIRS)), "Missing copied rotor");
                    rig.checkMotion(copy, () -> original.getAngle(1), () -> {
                        h.assertTrue(!rotor.isRemoved() && rig.rotor(copy) == rotor, "Replaced rotor");
                        var pivot = rig.bearing(copy).getBlockPos();
                        h.assertTrue(pivot.equals(rotor.getContraption().anchor)
                                && rotor.position().distanceTo(Vec3.atLowerCornerOf(pivot)) < 1, "Rotor left copied pivot");
                        return rotor.getAngle(1);
                    });
                }), source);
            });
        });
    }

    @GameTest(batch = "simulatedMotion", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void simulatedMotion(GameTestHelper h) {
        simulated(h, false);
    }

    @GameTest(batch = "simulatedReuse", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void simulatedReuse(GameTestHelper h) {
        simulated(h, true);
    }

    private static void simulated(GameTestHelper h, boolean reuse) {
        var rig = new Rig(h);
        rig.step(() -> {
            var source = rig.build(CreateAirframes.SIMULATED_CABLE_BEARING.get());
            var bearing = rig.bearing(source);
            SimulatedCableBearingRuntime.assembleNow(bearing);
            h.assertTrue(bearing.simulatedSubLevel() != null, "Could not assemble simulated rotor");
            var child = rig.fixtures.track(bearing.simulatedSubLevel());
            rig.after(4, () -> {
                rig.copy(reuse, pair -> {
                    var parent = pair.getFirst();
                    var rotor = pair.getLast();
                    h.assertTrue(rotor != child && h.getLevel().getBlockState(rotor.getPlot().getCenterBlock())
                            .is(Blocks.OAK_STAIRS), "Missing copied child structure");
                    rig.after(4, () -> rig.checkMotion(parent, () -> rig.heading(source, child),
                            () -> rig.heading(parent, rotor)));
                }, source, child);
            });
        });
    }

    private static final class Rig {
        private final GameTestHelper h;
        private final ServerLevel level;
        private final BlueprintGameTestFixtures fixtures;
        private final Map<Long, Runnable> steps = new HashMap<>();

        Rig(GameTestHelper h) {
            this.h = h;
            level = h.getLevel();
            fixtures = new BlueprintGameTestFixtures(h);
            // VirtualCableSpools skips server ticks when no players are present.
            fixtures.addPlayer();
            h.onEachTick(() -> {
                var action = steps.remove(h.getTick());
                if (action != null) step(action);
            });
        }

        void step(Runnable action) {
            try {
                action.run();
            } catch (RuntimeException | AssertionError e) {
                fixtures.close();
                throw e;
            }
        }

        void after(int ticks, Runnable action) {
            steps.put(h.getTick() + ticks, action);
        }

        ServerSubLevel build(Block bearingBlock) {
            var id = UUID.randomUUID();
            var blocks = new ArrayList<SableBlueprint.BlockData>();
            for (int x = -2; x <= 2; x++) blocks.add(new SableBlueprint.BlockData(new BlockPos(x, 0, 0), 0, -1));
            blocks.add(new SableBlueprint.BlockData(BlockPos.ZERO.above(), 1, -1));
            var frame = new SableBlueprint.SubLevelData(0, id,
                    new Pose3d(new Vector3d(), new Quaterniond(), new Vector3d(), new Vector3d(1)),
                    new BoundingBox3i(-2, 0, 0, 2, 1, 0), BlockPos.ZERO,
                    List.of(Blocks.STONE.defaultBlockState(), Blocks.OAK_STAIRS.defaultBlockState()),
                    blocks, List.of(), List.of(), new CompoundTag(), null);
            var parent = fixtures.place(new SableBlueprint(new Vector3d(),
                    new BoundingBox3d(-2, 0, 0, 3, 2, 1), List.of(frame), new CompoundTag()));
            fixtures.fixBase(parent);
            var root = new CompoundTag();
            var entries = new ListTag();
            entries.add(module(parent, bearingBlock, 0));
            entries.add(module(parent, CreateAirframes.REDSTONE_MOTOR.get(), 2));
            root.put("Modules", entries);
            VirtualCableSpools.pasteSchematic(level, root);
            return parent;
        }

        CompoundTag module(ServerSubLevel parent, Block block, int x) {
            var entry = new CompoundTag();
            entry.putLong("Pos", parent.getPlot().getCenterBlock().above().east(x).asLong());
            entry.putUUID("Space", parent.getUniqueId());
            entry.put("State", NbtUtils.writeBlockState(block.defaultBlockState().setValue(CableAttachmentBlock.FACING, Direction.UP)));
            entry.put("Data", new CompoundTag());
            return entry;
        }

        CableEndpointBlockEntity bearing(ServerSubLevel body) {
            return VirtualCableSpools.find(level, body.getUniqueId(), body.getPlot().getCenterBlock().above());
        }

        CableEndpointBlockEntity motor(ServerSubLevel body) {
            return VirtualCableSpools.find(level, body.getUniqueId(), body.getPlot().getCenterBlock().above().east(2));
        }

        void copy(boolean reuse, Consumer<List<ServerSubLevel>> check, ServerSubLevel... sources) {
            // Assemble first: splitting a plot can invalidate wires in the source fixture.
            var source = sources[0];
            h.assertTrue(motor(source).connect(bearing(source), CreateAirframes.MECHANICAL_WIRE.get().getDefaultInstance()),
                    "Failed to wire assembled bearing");
            Consumer<List<ServerSubLevel>> verify = placed -> {
                fixtures.fixBase(placed.getFirst());
                var end = bearing(placed.getFirst());
                if (reuse) SpoolReuseGameTests.checkIndex(h, end);
                h.assertTrue(end != null && end.links().size() == 1 && end.remote(end.links().getFirst()) == motor(placed.getFirst()),
                        "Copied mechanical wire did not reach its own motor");
                check.accept(placed);
            };
            if (reuse) SpoolReuseGameTests.reusePlots(h, fixtures, verify, sources);
            else verify.accept(fixtures.copyGroup(sources));
        }

        ControlledContraptionEntity rotor(ServerSubLevel body) {
            var rotors = body.getPlot().getContraptions().stream()
                    .filter(ControlledContraptionEntity.class::isInstance).map(ControlledContraptionEntity.class::cast)
                    .filter(e -> !e.isRemoved()).toList();
            h.assertTrue(rotors.size() == 1, "Expected one rotor on " + body.getUniqueId() + ", got " + rotors.size());
            return rotors.getFirst();
        }

        double heading(ServerSubLevel parent, ServerSubLevel rotor) {
            h.assertTrue(rotor.getUniqueId().equals(bearing(parent).simulatedSubLevel()), "Lost child");
            // Project the child's local X axis onto the parent's horizontal plane.
            var relative = new Quaterniond(parent.logicalPose().orientation()).invert()
                    .mul(rotor.logicalPose().orientation());
            var axis = relative.transform(new Vector3d(1, 0, 0));
            h.assertTrue(Math.abs(axis.y) < 0.05, "Rotor tilted off the vertical bearing axis");
            return Math.toDegrees(Math.atan2(-axis.z, axis.x));
        }

        void checkMotion(ServerSubLevel copy, DoubleSupplier source, DoubleSupplier angle) {
            double original = source.getAsDouble();
            double idle = angle.getAsDouble();
            after(5, () -> {
                double start = angle.getAsDouble();
                h.assertTrue(Math.abs(Math.IEEEremainder(start - idle, 360)) < 3, "Rotor drifting without power");
                motor(copy).directThrottle(4);
                // Let the motor signal propagate, then sample three 5-tick windows across the angle wrap.
                var samples = new double[4];
                for (int i = 0; i < samples.length; i++) {
                    int sample = i;
                    after(7 + 5 * i, () -> {
                        float rpm = bearing(copy).cableDriveSpeed();
                        h.assertTrue(Math.abs(rpm - 32) < 0.1, "Expected 32 RPM, got " + rpm);
                        samples[sample] = angle.getAsDouble();
                        if (sample > 0) {
                            double turn = Math.IEEEremainder(samples[sample] - samples[sample - 1], 360);
                            // 32 RPM * 360 degrees * 5 ticks / 1200 ticks per minute.
                            h.assertTrue(Math.abs(turn - 48) < 6, "Expected 48 degrees per 5 ticks, got " + turn);
                        }
                        h.assertTrue(Math.abs(Math.IEEEremainder(source.getAsDouble() - original, 360)) < 3,
                                "Copy drove original rotor");
                    });
                }
                after(23, () -> {
                    fixtures.close();
                    h.succeed();
                });
            });
        }
    }
}
