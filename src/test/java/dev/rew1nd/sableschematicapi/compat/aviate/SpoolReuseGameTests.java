package dev.rew1nd.sableschematicapi.compat.aviate;

import com.cappe.aviate.CreateAirframes;
import com.cappe.aviate.content.CableEndpointBlockEntity;
import com.cappe.aviate.content.CableShaftKinetics;
import com.cappe.aviate.content.VirtualCableSpools;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.rew1nd.sableschematicapi.SableSchematicApi;
import dev.rew1nd.sableschematicapi.gametest.BlueprintGameTestFixtures;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.function.Consumer;

@GameTestHolder(SableSchematicApi.MODID)
@PrefixGameTestTemplate(false)
public final class SpoolReuseGameTests {
    static void reusePlots(GameTestHelper h, BlueprintGameTestFixtures fixtures, Consumer<List<ServerSubLevel>> check,
                           ServerSubLevel... sources) {
        reusePlots(h, fixtures, ignored -> {}, check, sources);
    }

    private static void reusePlots(GameTestHelper h, BlueprintGameTestFixtures fixtures,
                                   Consumer<List<ServerSubLevel>> before, Consumer<List<ServerSubLevel>> check,
                                   ServerSubLevel... sources) {
        List<ServerSubLevel> last;
        try (var retired = new BlueprintGameTestFixtures(h)) {
            last = retired.copyGroup(sources);
            before.accept(last);
        }
        // Sable drains deleted chunks after the current tick.
        long when = h.getTick() + 3;
        h.onEachTick(() -> {
            if (h.getTick() != when) return;
            try {
                var result = fixtures.copyGroup(sources);
                for (int i = 0; i < result.size(); i++) {
                    var current = result.get(i);
                    var original = last.get(i);
                    h.assertTrue(!current.getUniqueId().equals(original.getUniqueId())
                            && current.getPlot().getCenterBlock().equals(original.getPlot().getCenterBlock()),
                            "Expected new UUID on the same plot");
                }
                check.accept(result);
            } catch (RuntimeException | AssertionError e) {
                fixtures.close();
                throw e;
            }
        });
    }

    static void checkIndex(GameTestHelper h, CableEndpointBlockEntity current) {
        h.assertTrue(current != null, "Missing module on reused plot");
        var level = h.getLevel();
        var pos = current.getBlockPos();
        var cells = VirtualCableSpools.atCell(level, pos);
        var first = VirtualCableSpools.find(level, pos);
        h.assertTrue(cells.contains(current) && VirtualCableSpools.resolve(level, pos, current.virtualSpace(),
                current.spoolLayer()) == current, "UUID lookup missed the new module");
        // byPos is not authoritative. Log collisions separately from the actual transmission assertions.
        SableSchematicApi.LOGGER.info("Aviate reuse {}: byPosCurrent={}, foreignCellEntries={}",
                current.getBlockState().getBlock(), first == current,
                cells.stream().filter(e -> !current.virtualSpace().equals(e.virtualSpace())).count());
    }

    private static CableEndpointBlockEntity spool(GameTestHelper h, ServerSubLevel body) {
        var pos = body.getPlot().getCenterBlock();
        var entry = new CompoundTag();
        entry.putLong("Pos", pos.asLong());
        entry.putUUID("Space", body.getUniqueId());
        entry.put("State", NbtUtils.writeBlockState(CreateAirframes.CABLE_SPOOL.get().defaultBlockState()));
        entry.put("Data", new CompoundTag());
        var list = new ListTag();
        list.add(entry);
        var root = new CompoundTag();
        root.put("Modules", list);
        VirtualCableSpools.pasteSchematic(h.getLevel(), root);
        return VirtualCableSpools.find(h.getLevel(), body.getUniqueId(), pos);
    }

    @GameTest(batch = "shaftReuse", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void shaftReuse(GameTestHelper h) {
        var f = new BlueprintGameTestFixtures(h);
        try {
            f.addPlayer();
            var level = h.getLevel();
            var a = f.body(AllBlocks.SHAFT.get());
            var b = f.body(AllBlocks.SHAFT.get());
            f.fixBase(a);
            f.fixBase(b);
            var home = a.getPlot().getCenterBlock();
            var shaft = AllBlocks.SHAFT.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z);
            level.setBlockAndUpdate(home, shaft);
            level.setBlockAndUpdate(b.getPlot().getCenterBlock(), shaft);
            level.setBlockAndUpdate(home.north(), shaft);
            level.setBlockAndUpdate(home.north(2), AllBlocks.CREATIVE_MOTOR.getDefaultState()
                    .setValue(BlockStateProperties.FACING, Direction.SOUTH));
            var motor = (CreativeMotorBlockEntity) level.getBlockEntity(home.north(2));
            motor.generatedSpeed.setValue(32);
            h.assertTrue(spool(h, a).connect(spool(h, b), CreateAirframes.MECHANICAL_WIRE.get().getDefaultInstance()),
                    "Cannot wire shafts");
            reusePlots(h, f, first -> inspectShaft(h, first.getFirst(), "before removal"), copy -> {
                inspectShaft(h, copy.getFirst(), "after reuse");
                copy.forEach(f::fixBase);
                h.runAfterDelay(30, () -> {
                    try (f) {
                        assertDrive(h, a, b, false);
                        assertDrive(h, copy.getFirst(), copy.getLast(), true);
                    }
                    h.succeed();
                });
            }, a, b);
        } catch (RuntimeException | AssertionError e) {
            f.close();
            throw e;
        }
    }

    private static void inspectShaft(GameTestHelper h, ServerSubLevel body, String phase) {
        var level = h.getLevel();
        var pos = body.getPlot().getCenterBlock().south();
        var spool = VirtualCableSpools.find(level, body.getUniqueId(), pos);
        var indexed = VirtualCableSpools.find(level, pos);
        h.assertTrue(spool != null && level.getBlockState(pos.north()).is(AllBlocks.SHAFT.get())
                && level.isEmptyBlock(pos.south()), "Expected only a north shaft neighbor");
        var side = CableShaftKinetics.shaftSide(level, pos, spool.getBlockState());
        SableSchematicApi.LOGGER.info("Aviate shaft {}: pos={}, owner={}, indexed={}, side={}", phase, pos,
                body.getUniqueId(), indexed == null ? null : indexed.virtualSpace(), side);
        h.assertTrue(side == Direction.NORTH, "Wrong shaft side " + phase + ": " + side);
    }

    private static void assertDrive(GameTestHelper h, ServerSubLevel a, ServerSubLevel b, boolean reused) {
        var level = h.getLevel();
        var pos = a.getPlot().getCenterBlock().south(reused ? 1 : 0);
        var end = b.getPlot().getCenterBlock();
        var first = VirtualCableSpools.find(level, a.getUniqueId(), pos);
        var second = VirtualCableSpools.find(level, b.getUniqueId(), end);
        if (reused) checkIndex(h, first);
        h.assertTrue(first != null && second != null && first.links().size() == 1
                && first.remote(first.links().getFirst()) == second, "Cross-plot wire lost, reused=" + reused);
        var drive = (KineticBlockEntity) level.getBlockEntity(pos);
        var output = (KineticBlockEntity) level.getBlockEntity(end);
        var side = CableShaftKinetics.shaftSide(level, pos, first.getBlockState());
        SableSchematicApi.LOGGER.info("Aviate shaft reused={}: side={}, input={}, output={}", reused,
                side, drive.getSpeed(), output.getSpeed());
        h.assertTrue(side == Direction.NORTH, "Running shaft changed side, reused=" + reused);
        h.assertTrue(Math.abs(Math.abs(drive.getSpeed()) - 32) < 0.1
                && Math.abs(Math.abs(output.getSpeed()) - 32) < 0.1, "Expected driven shafts, reused=" + reused);
    }
}
