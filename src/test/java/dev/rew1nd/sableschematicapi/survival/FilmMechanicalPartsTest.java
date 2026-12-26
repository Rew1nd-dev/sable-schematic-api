// Adapted from Sable SafeNBT 0.1.9 (MIT). Copyright (c) 2026 Sable SafeNBT contributors.
package dev.rew1nd.sableschematicapi.survival;

import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static dev.rew1nd.sableschematicapi.survival.FilmMechanicalParts.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

class FilmMechanicalPartsTest {
    private final UUID parent = new UUID(0, 1), child = new UUID(0, 2);
    private final BlueprintBlockRef a = new BlueprintBlockRef(1, BlockPos.ZERO);
    private final BlueprintBlockRef b = new BlueprintBlockRef(2, BlockPos.ZERO);
    private final FilmMechanicalParts parts = new FilmMechanicalParts();

    private CompoundTag bearingLink(UUID uuid) {
        var link = new CompoundTag();
        link.put("bearing_ref", BlueprintRefTags.write(a));
        link.put("plate_ref", BlueprintRefTags.write(b));
        link.putUUID("attached_sub_level_uuid", uuid);
        var links = new ListTag();
        links.add(link);
        var group = new CompoundTag();
        group.put("links", links);
        var root = new CompoundTag();
        root.put(FilmMechanicalParts.BEARINGS, group);
        return root;
    }

    @Test void bearingRequiresUniqueParentAndCorrectChildBody() {
        parts.add(a, BEARING, Direction.NORTH, true, parent, null);
        parts.add(b, PLATE, Direction.WEST, false, child, null);
        assertThrows(IllegalArgumentException.class, () -> parts.verify(bearingLink(parent)));
        assertDoesNotThrow(() -> parts.verify(bearingLink(child)));
        var root = bearingLink(child);
        var links = (ListTag) root.getCompound(FilmMechanicalParts.BEARINGS).get("links");
        links.add(links.getCompound(0).copy());
        assertThrows(IllegalArgumentException.class, () -> parts.verify(root));
    }

    @Test void orphanAndDisconnectedOwnerAreNotFree() {
        parts.add(b, PLATE, Direction.WEST, false, child, null);
        assertThrows(IllegalArgumentException.class, () -> parts.verify(new CompoundTag()));
        parts.add(a, BEARING, Direction.EAST, false, parent, null);
        assertThrows(IllegalArgumentException.class, () -> parts.verify(bearingLink(child)));
    }

    @Test void springHasOnePayingEndAndTwoOppositeRoles() {
        parts.add(a, SPRING, Direction.UP, true, parent, b);
        assertThrows(IllegalArgumentException.class, () -> parts.verify(new CompoundTag()));
        parts.add(b, SPRING, Direction.DOWN, false, child, a);
        assertDoesNotThrow(() -> parts.verify(new CompoundTag()));
        assertNotEquals(FilmMechanicalParts.paysSpring(a, b), FilmMechanicalParts.paysSpring(b, a));
        var near = new BlueprintBlockRef(1, BlockPos.ZERO.east());
        assertNotEquals(FilmMechanicalParts.paysSpring(a, near), FilmMechanicalParts.paysSpring(near, a));
        assertThrows(IllegalArgumentException.class, () -> FilmMechanicalParts.paysSpring(a, a));
    }

    @Test void nonCanonicalControllerCannotBeCoerced() {
        var tag = new CompoundTag();
        assertThrows(IllegalArgumentException.class, () -> FilmMechanicalParts.springController(tag));
        tag.putInt("Controller", 1);
        assertThrows(IllegalArgumentException.class, () -> FilmMechanicalParts.springController(tag));
        tag.putByte("Controller", (byte) 2);
        assertThrows(IllegalArgumentException.class, () -> FilmMechanicalParts.springController(tag));
        tag.putBoolean("Controller", false);
        assertFalse(FilmMechanicalParts.springController(tag));
        tag.putBoolean("Controller", true);
        assertTrue(FilmMechanicalParts.springController(tag));
    }

    @Test void duplicateOrSameRoleEndsAreRejected() {
        parts.add(a, SPRING, Direction.UP, true, parent, b);
        assertThrows(IllegalArgumentException.class, () -> parts.add(a, SPRING, Direction.UP, false, parent, b));
        parts.add(b, SPRING, Direction.DOWN, true, child, a);
        assertThrows(IllegalArgumentException.class, () -> parts.verify(new CompoundTag()));
    }

    private void dock(boolean powered, Direction facing, int distance) {
        var pair = new FilmMechanicalParts();
        pair.add(a, DOCK, facing, powered, parent, null);
        var pos = BlockPos.ZERO.east(distance);
        pair.add(new BlueprintBlockRef(1, pos), PAIRED, Direction.WEST, false, parent, new BlueprintBlockRef(1, pos.west()));
        pair.verify(new CompoundTag());
    }

    @Test void pairedDockNeedsPoweredAdjacentOpposingOwner() {
        assertDoesNotThrow(() -> dock(true, Direction.EAST, 1));
        assertThrows(IllegalArgumentException.class, () -> dock(false, Direction.EAST, 1));
        assertThrows(IllegalArgumentException.class, () -> dock(true, Direction.NORTH, 1));
        assertThrows(IllegalArgumentException.class, () -> dock(true, Direction.EAST, 2));
    }
}
