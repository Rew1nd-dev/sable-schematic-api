package dev.rew1nd.sableschematicapi.survival;

import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintBuildBlockPayload;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintNbtLoadDecision;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.compat.create.CreateSurvivalNbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Resolves the effective survival payload for a blueprint block.
 *
 * <p>Both placement and preflight quoting must use this path so palette
 * validation, raw block-entity lookup, and NBT policy decisions cannot drift.</p>
 */
public final class BlueprintBuildPayloads {
    private BlueprintBuildPayloads() {
    }

    /** Per-pass validation state. FULL bypasses the generic sanitizer, not Create's safe writer. */
    @ApiStatus.Internal
    public static final class Pass {
        private final ServerLevel level;
        private final SableBlueprint source;
        private final BlueprintBuildProgress progress;
        private final boolean create;
        private CreateSurvivalNbt nbt;

        public Pass(ServerLevel level, SableBlueprint source, @Nullable BlueprintBuildProgress progress) {
            this.level = level;
            this.source = source;
            this.progress = progress;
            create = ModList.get() != null && ModList.get().isLoaded("create");
        }

        public BlueprintBuildBlockPayload resolve(SableBlueprint.SubLevelData body, SableBlueprint.BlockData block) {
            var payload = BlueprintBuildPayloads.resolve(source, body, block);
            if (!create || !payload.nbtDecision().loadsNbt()) return payload;
            if (nbt == null) nbt = new CreateSurvivalNbt(source, progress);
            var decision = nbt.project(level, payload);
            return new BlueprintBuildBlockPayload(payload.ref(), body, block, payload.state(),
                    payload.rawBlockEntityTag(), decision);
        }

        public void verify() {
            if (nbt != null) nbt.verify();
        }

        public void projectEntity(CompoundTag copy) {
            if (create) CreateSurvivalNbt.projectEntity(level, copy);
        }
    }

    public static BlueprintBuildBlockPayload resolve(final SableBlueprint blueprint,
                                                     final SableBlueprint.SubLevelData subLevel,
                                                     final SableBlueprint.BlockData block) {
        if (block.paletteId() < 0 || block.paletteId() >= subLevel.blockPalette().size()) {
            throw new IllegalStateException("Invalid blueprint palette id " + block.paletteId());
        }

        final BlockState state = subLevel.blockPalette().get(block.paletteId());
        final CompoundTag rawTag = rawBlockEntityTag(subLevel, block);
        final BlueprintNbtLoadDecision decision =
                BlueprintNbtPolicies.resolve(blueprint, subLevel, block, state, rawTag);
        return new BlueprintBuildBlockPayload(
                new BlueprintBlockRef(subLevel.id(), block.localPos()),
                subLevel,
                block,
                state,
                rawTag,
                decision
        );
    }

    private static @Nullable CompoundTag rawBlockEntityTag(final SableBlueprint.SubLevelData subLevel,
                                                           final SableBlueprint.BlockData block) {
        if (!block.hasBlockEntityData()) {
            return null;
        }
        if (block.blockEntityDataId() < 0 || block.blockEntityDataId() >= subLevel.blockEntities().size()) {
            return null;
        }
        return subLevel.blockEntities().get(block.blockEntityDataId()).copy();
    }
}
