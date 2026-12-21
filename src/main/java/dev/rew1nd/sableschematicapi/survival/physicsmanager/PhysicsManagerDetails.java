package dev.rew1nd.sableschematicapi.survival.physicsmanager;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import org.joml.Vector3dc;

import java.util.UUID;

/** Reads only loaded runtime state; never loads plots or serializes block entities. */
public final class PhysicsManagerDetails {
    private PhysicsManagerDetails() {
    }

    public static CompoundTag snapshot(final MinecraftServer server, final UUID id, final long request) {
        final CompoundTag result = new CompoundTag();
        result.putBoolean("details", true);
        result.putBoolean("authorized", true);
        result.putUUID("uuid", id);
        result.putLong("request", request);
        result.putLong("sampled_at", System.currentTimeMillis());
        final ListTag rows = new ListTag();
        result.put("rows", rows);
        for (final var level : server.getAllLevels()) {
            final var container = SubLevelContainer.getContainer(level);
            if (container == null || !(container.getSubLevel(id) instanceof ServerSubLevel body) || body.isRemoved()) {
                continue;
            }
            result.putBoolean("available", true);
            final var bounds = body.getPlot().getBoundingBox();
            row(rows, "plot_min", bounds.minX() + ", " + bounds.minY() + ", " + bounds.minZ());
            row(rows, "plot_max", bounds.maxX() + ", " + bounds.maxY() + ", " + bounds.maxZ());
            row(rows, "contraptions", Integer.toString(body.getPlot().getContraptions().size()));
            final var pose = body.logicalPose();
            row(rows, "pose_position", vector(pose.position()));
            row(rows, "rotation_point", vector(pose.rotationPoint()));
            final var rotation = pose.orientation();
            row(rows, "orientation", rotation.x() + ", " + rotation.y() + ", " + rotation.z() + ", " + rotation.w());
            row(rows, "scale", vector(pose.scale()));
            final var mass = body.getMassTracker();
            if (mass != null) {
                row(rows, "mass", Double.toString(mass.getMass()));
                row(rows, "center_of_mass", vector(mass.getCenterOfMass()));
                final var self = body.getSelfMassTracker();
                if (self != null) {
                    row(rows, "self_mass", Double.toString(self.getMass()));
                    row(rows, "self_center_of_mass", vector(self.getCenterOfMass()));
                }
            }
            break;
        }
        return result;
    }

    private static String vector(final Vector3dc value) {
        return value.x() + ", " + value.y() + ", " + value.z();
    }

    private static void row(final ListTag rows, final String key, final String value) {
        final CompoundTag row = new CompoundTag();
        row.putString("key", key);
        row.putString("value", value);
        rows.add(row);
    }
}
