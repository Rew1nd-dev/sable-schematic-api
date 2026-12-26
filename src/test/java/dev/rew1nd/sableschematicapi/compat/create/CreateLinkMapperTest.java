package dev.rew1nd.sableschematicapi.compat.create;

import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class CreateLinkMapperTest {
    private static final BlockPos SOURCE = new BlockPos(-100, 20, 900);
    private static final BlockPos TARGET = new BlockPos(500, 30, 50);
    private static final BlueprintBlockRef REF = new BlueprintBlockRef(4, new BlockPos(1, 2, 3));
    private static final String DIM = "minecraft:the_nether";

    private static Optional<BlueprintBlockRef> lookup(BlockPos pos) {
        return Optional.of(REF).filter(ref -> pos.equals(TARGET));
    }

    @Test
    void repeatedPlacementUpdatesOffsetAndComponentWithoutChangingSource() {
        var saved = new CompoundTag();
        saved.put("TargetOffset", NbtUtils.writeBlockPos(TARGET.subtract(SOURCE)));
        var components = new CompoundTag();
        var click = new CompoundTag();
        click.put("selected_pos", NbtUtils.writeBlockPos(BlockPos.ZERO));
        click.putString("selected_dim", "minecraft:overworld");
        components.put("create:click_to_link_data", click);
        saved.put("components", components);
        CreateLinkMapper.capture(saved, SOURCE, CreateLinkMapperTest::lookup);
        for (var target : new BlockPos[]{SOURCE, TARGET, BlockPos.ZERO}) {
            var tag = saved.copy();
            CreateLinkMapper.restore(tag, SOURCE.above(), DIM, ref -> REF.equals(ref) ? target : null);
            assertEquals(target, SOURCE.above().offset(NbtUtils.readBlockPos(tag, "TargetOffset").orElseThrow()));
            var selection = tag.getCompound("components").getCompound("create:click_to_link_data");
            assertEquals(target, NbtUtils.readBlockPos(selection, "selected_pos").orElseThrow());
            assertEquals(DIM, selection.getString("selected_dim"));
            assertFalse(tag.contains("sable_schematic_api:link_target"));
        }
        CreateLinkMapper.restore(saved, SOURCE, DIM, ref -> null);
        assertEquals(BlockPos.ZERO, NbtUtils.readBlockPos(saved, "TargetOffset").orElseThrow());
        assertTrue(components.isEmpty());
    }

    @Test
    void extraGaugeEdgesAndCornerPairsKeepSlotsAndDropMissingTargets() {
        var tag = new CompoundTag();
        var panel = new CompoundTag();
        tag.put("bottom_left", panel);
        panel.put("PairPos", NbtUtils.writeBlockPos(TARGET));
        panel.putInt("PairSlot", 2);
        var inputs = new ListTag();
        panel.put("TargetedByExtra", inputs);
        for (var pos : new BlockPos[]{SOURCE, TARGET}) {
            var connection = new CompoundTag();
            var position = new CompoundTag();
            position.put("pos", NbtUtils.writeBlockPos(pos));
            position.putString("slot", "top_right");
            connection.put("position", position);
            connection.putInt("arrow_bending", 3);
            inputs.add(connection);
        }
        CreateLinkMapper.capture(tag, SOURCE, CreateLinkMapperTest::lookup);
        assertEquals(1, inputs.size());
        var missing = tag.copy();
        CreateLinkMapper.restore(tag, SOURCE, DIM, ref -> TARGET.above());
        assertEquals(TARGET.above(), NbtUtils.readBlockPos(panel, "PairPos").orElseThrow());
        assertEquals(2, panel.getInt("PairSlot"));
        var position = inputs.getCompound(0).getCompound("position");
        assertEquals(TARGET.above(), NbtUtils.readBlockPos(position, "pos").orElseThrow());
        assertEquals("top_right", position.getString("slot"));
        assertEquals(3, inputs.getCompound(0).getInt("arrow_bending"));
        CreateLinkMapper.restore(missing, SOURCE, DIM, ref -> null);
        var orphan = missing.getCompound("bottom_left");
        assertFalse(orphan.contains("PairSlot"));
        assertFalse(orphan.contains("PairPos"));
        assertTrue(((ListTag) orphan.get("TargetedByExtra")).isEmpty());
    }

    @Test
    void survivalViewDropsMissingTargetsAndNeverRestoresSourceCoordinates() {
        var source = new CompoundTag();
        source.put("TargetOffset", NbtUtils.writeBlockPos(TARGET.subtract(SOURCE)));
        source.putString("TargetDimension", DIM);
        source.put("Items", new ListTag());
        CreateLinkMapper.capture(source, SOURCE, CreateLinkMapperTest::lookup);
        var original = source.copy();
        var safe = new CompoundTag();
        safe.put("TargetOffset", NbtUtils.writeBlockPos(TARGET.subtract(SOURCE)));
        new GaugeLinks(java.util.List.of(), null).project("create:display_link", source, safe, null, null);
        assertFalse(safe.contains("Items"));
        assertFalse(safe.contains("TargetOffset"));
        assertFalse(safe.contains(GaugeLinks.REF));
        CreateLinkMapper.restore(safe, SOURCE, DIM, ref -> REF.equals(ref) ? TARGET.above() : null);
        assertFalse(safe.contains("TargetOffset"));
        assertEquals(original, source);
    }

    @Test
    void legacyOffsetsAreNotReinterpreted() {
        var tag = new CompoundTag();
        tag.put("TargetOffset", NbtUtils.writeBlockPos(TARGET.subtract(SOURCE)));
        var original = tag.copy();
        CreateLinkMapper.restore(tag, SOURCE, DIM, ref -> null);
        assertEquals(original, tag);
    }
}
