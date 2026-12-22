package dev.rew1nd.sableschematicapi.gametest;

import com.mojang.authlib.GameProfile;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintExporter;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintPlacer;
import dev.rew1nd.sableschematicapi.sublevel.RuntimeSubLevelStaticService;
import dev.rew1nd.sableschematicapi.survival.projector.ProjectorForceLoadTickets;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** One fixture per test. A multi-tick test retains its plots until the last assertion. */
public final class BlueprintGameTestFixtures implements AutoCloseable {
    private static final String TICKET = "blueprint-gametest";
    private final GameTestHelper helper;
    private final ServerLevel level;
    private final Vec3 base;
    private final List<ServerSubLevel> bodies = new ArrayList<>();
    private FakePlayer player;

    public BlueprintGameTestFixtures(GameTestHelper helper) {
        this.helper = helper;
        level = helper.getLevel();
        base = Vec3.atCenterOf(helper.absolutePos(BlockPos.ZERO)).add(0, 10, 0);
    }

    public void addPlayer() {
        if (player != null) return;
        player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "BlueprintTest"));
        player.setPos(base.add(0, 4, 0));
        level.addNewPlayer(player);
    }

    public ServerSubLevel body(Block block) {
        var frame = new SableBlueprint.SubLevelData(0, UUID.randomUUID(),
                new Pose3d(new Vector3d(), new Quaterniond(), new Vector3d(), new Vector3d(1)),
                new BoundingBox3i(0, 0, 0, 0, 0, 0), BlockPos.ZERO, List.of(block.defaultBlockState()),
                List.of(new SableBlueprint.BlockData(BlockPos.ZERO, 0, -1)), List.of(), List.of(), new CompoundTag(), null);
        return place(new SableBlueprint(new Vector3d(), new BoundingBox3d(0, 0, 0, 1, 1, 1),
                List.of(frame), new CompoundTag()));
    }

    public ServerSubLevel duplicate(ServerSubLevel source) {
        return copyGroup(source).getFirst();
    }

    public List<ServerSubLevel> copyGroup(ServerSubLevel... sources) {
        var ids = Arrays.stream(sources).map(ServerSubLevel::getUniqueId).toList();
        var saved = SableBlueprintExporter.exportSelected(level, Vec3.ZERO, ids);
        return place(SableBlueprint.load(saved.save()), base.add(0, 10, 0), ids);
    }

    public ServerSubLevel place(SableBlueprint blueprint) {
        helper.assertTrue(blueprint.subLevels().size() == 1, "Expected a single fixture plot");
        return place(blueprint, base, List.of(blueprint.subLevels().getFirst().sourceUuid())).getFirst();
    }

    private List<ServerSubLevel> place(SableBlueprint blueprint, Vec3 target, List<UUID> sourceIds) {
        var result = SableBlueprintPlacer.place(level, blueprint, target);
        // Register cleanup before checking diagnostics, even for partially successful placement.
        for (var id : result.subLevelUuidMap().values()) track(id);
        helper.assertTrue(result.diagnostics().isEmpty(), result.diagnostics().diagnostics().toString());
        var container = SubLevelContainer.getContainer(level);
        return sourceIds.stream().map(id -> {
            var mapped = result.subLevelUuidMap().get(id);
            helper.assertTrue(mapped != null && !mapped.equals(id), "Missing copy of " + id);
            return (ServerSubLevel) container.getSubLevel(mapped);
        }).toList();
    }

    public ServerSubLevel track(UUID id) {
        var container = SubLevelContainer.getContainer(level);
        var body = (ServerSubLevel) container.getSubLevel(id);
        helper.assertTrue(body != null, "Missing test body " + id);
        bodies.add(body);
        ProjectorForceLoadTickets.retain(container, body, TICKET);
        return body;
    }

    public void fixBase(ServerSubLevel body) {
        helper.assertTrue(RuntimeSubLevelStaticService.ensureStatic(body).success(), "Could not lock base");
    }

    @Override
    public void close() {
        var container = SubLevelContainer.getContainer(level);
        try {
            for (var body : bodies.reversed()) {
                ProjectorForceLoadTickets.release(container, body, TICKET);
                if (container.getSubLevel(body.getUniqueId()) == body) {
                    container.removeSubLevel(body, SubLevelRemovalReason.REMOVED);
                }
            }
            bodies.clear();
        } finally {
            if (player != null) {
                level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
                player = null;
            }
        }
    }
}
