package dev.rew1nd.sableschematicapi.compat.aviate;

import dev.rew1nd.sableschematicapi.SableSchematicApi;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(SableSchematicApi.MODID)
@PrefixGameTestTemplate(false)
public final class AviateGameTests {
    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void aviateLoaded(GameTestHelper helper) {
        helper.assertTrue(SubLevelContainer.getContainer(helper.getLevel()) != null, "Missing Sable container");
        helper.assertTrue(BuiltInRegistries.BLOCK.containsKey(ResourceLocation.parse("create_aviate:cable_bearing")),
                "Missing Aviate cable bearing");
        helper.succeed();
    }
}
