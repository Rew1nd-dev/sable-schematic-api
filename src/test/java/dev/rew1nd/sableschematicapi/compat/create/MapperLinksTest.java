// Adapted from Sable SafeNBT 0.1.9 (MIT). Copyright (c) 2026 Sable SafeNBT contributors.
package dev.rew1nd.sableschematicapi.compat.create;

import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MapperLinksTest {
    static final String SPRING = "dev.rew1nd.sableschematicapi.compat.simulated.SpringBlueprintMapper";
    static final String KEY = "sable_schematic_api:spring_goal_ref";
    final BlueprintBlockRef a = new BlueprintBlockRef(1, new BlockPos(0, 4, 0));
    final BlueprintBlockRef b = new BlueprintBlockRef(2, new BlockPos(1, 0, 3));
    final MapperLinks links = new MapperLinks(java.util.List.of(), null);

    private CompoundTag at(BlueprintBlockRef target) {
        var tag = new CompoundTag();
        tag.put(KEY, BlueprintRefTags.write(target));
        tag.putBoolean("sable_schematic_api:spring_goal_has_sub_level", true);
        tag.putString("Unrelated", "not mapper state");
        return tag;
    }

    @Test void rebuildOnlyValidatedReferences() {
        var safe = new CompoundTag();
        safe.putLong("Goal", 123L);
        safe.putBoolean("CreateConfig", true);
        var raw = at(b);
        links.mergeKnown(SPRING, a, raw, safe);
        links.mergeKnown(SPRING, b, at(a), new CompoundTag());
        links.verify();
        assertEquals(b, BlueprintRefTags.read(safe, KEY).orElseThrow());
        assertFalse(safe.contains("Goal"));
        assertFalse(safe.contains("Unrelated"));
        assertTrue(safe.getBoolean("CreateConfig"));
        assertTrue(raw.contains("Unrelated"));
    }

    @Test void noBlanketTrustForThirdPartyMappers() {
        var safe = new CompoundTag();
        links.mergeKnown("thirdparty.SpringBlueprintMapper", a, at(b), safe);
        assertTrue(safe.isEmpty());
    }

    @Test void mapperRemovalBeatsWriterOutput() {
        var safe = new CompoundTag();
        safe.putString("Strand", "old-world");
        safe.putString("CreateConfig", "retained");
        links.mergeKnown("dev.rew1nd.sableschematicapi.compat.simulated.RopeStrandBlueprintMapper", a, at(b), safe);
        assertFalse(safe.contains("Strand"));
        assertEquals("retained", safe.getString("CreateConfig"));
    }

    @Test void refuseBrokenOrNonCanonicalLinks() {
        var extended = at(b);
        extended.getCompound(KEY).putBoolean("unexpected", true);
        assertThrows(IllegalArgumentException.class, () -> links.mergeKnown(SPRING, a, extended, new CompoundTag()));
        assertThrows(IllegalArgumentException.class, () -> links.mergeKnown(SPRING, a, at(a), new CompoundTag()));
        links.mergeKnown(SPRING, a, at(b), new CompoundTag());
        assertThrows(IllegalArgumentException.class, links::verify);
    }

    @Test void universalJointRequiresSameKindAndReciprocalTarget() {
        var joint = "dev.rew1nd.sableschematicapi.compat.universalJoint.UniversalJointBlueprintMapper";
        var key = "sable_schematic_api:universal_joint_link_ref";
        var source = new CompoundTag();
        source.put(key, BlueprintRefTags.write(b));
        var safe = new CompoundTag();
        safe.putLong("LinkedPos", 42);
        safe.putUUID("LinkedSubLevel", new java.util.UUID(2, 7));
        links.mergeKnown(joint, a, source, safe);
        assertFalse(safe.contains("LinkedPos"));
        assertFalse(safe.contains("LinkedSubLevel"));
        assertThrows(IllegalArgumentException.class, links::verify);
        source.put(key, BlueprintRefTags.write(a));
        links.mergeKnown(joint, b, source, new CompoundTag());
        assertDoesNotThrow(links::verify);
        var mixed = new MapperLinks(java.util.List.of(), null);
        mixed.mergeKnown(joint, b, source, new CompoundTag());
        mixed.mergeKnown(SPRING, a, at(b), new CompoundTag());
        assertThrows(IllegalArgumentException.class, mixed::verify);
    }

    @Test void crossBodySpringCannotLoseTheBodyFlag() {
        var source = at(b);
        source.remove("sable_schematic_api:spring_goal_has_sub_level");
        assertThrows(IllegalArgumentException.class, () -> links.mergeKnown(SPRING, a, source, new CompoundTag()));
    }
}
