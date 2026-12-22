package dev.rew1nd.sableschematicapi.compat.create;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBlock.PanelSlot;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBlockEntity;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelPosition;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkBlockEntity;
import dev.rew1nd.sableschematicapi.SableSchematicApi;
import dev.rew1nd.sableschematicapi.gametest.BlueprintGameTestFixtures;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder(SableSchematicApi.MODID)
@PrefixGameTestTemplate(false)
public final class CreateLinkGameTests {
    @GameTest(batch = "createLinks", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void createLinks(GameTestHelper h) {
        try (var fixtures = new BlueprintGameTestFixtures(h)) {
            var level = h.getLevel();
            var a = fixtures.body(AllBlocks.FACTORY_GAUGE.get());
            var b = fixtures.body(AllBlocks.FACTORY_GAUGE.get());
            var link = fixtures.body(AllBlocks.DISPLAY_LINK.get());
            var first = (FactoryPanelBlockEntity) level.getBlockEntity(a.getPlot().getCenterBlock());
            var second = (FactoryPanelBlockEntity) level.getBlockEntity(b.getPlot().getCenterBlock());
            var display = (DisplayLinkBlockEntity) level.getBlockEntity(link.getPlot().getCenterBlock());
            var network = UUID.randomUUID();
            first.addPanel(PanelSlot.TOP_LEFT, network);
            second.addPanel(PanelSlot.BOTTOM_RIGHT, network);
            var output = first.panels.get(PanelSlot.TOP_LEFT);
            var input = second.panels.get(PanelSlot.BOTTOM_RIGHT);
            input.addConnection(output.getPanelPosition());
            input.targetedBy.get(output.getPanelPosition()).amount = 7;
            input.addConnection(new FactoryPanelPosition(display.getBlockPos(), PanelSlot.TOP_LEFT));
            display.target(first.getBlockPos());
            // Reorder the plots so the old offset cannot be reused.
            var copies = fixtures.copyGroup(link, b, a);
            var copyDisplay = (DisplayLinkBlockEntity) level.getBlockEntity(copies.get(0).getPlot().getCenterBlock());
            var copyInput = ((FactoryPanelBlockEntity) level.getBlockEntity(copies.get(1).getPlot().getCenterBlock()))
                    .panels.get(PanelSlot.BOTTOM_RIGHT);
            var copyOutput = ((FactoryPanelBlockEntity) level.getBlockEntity(copies.get(2).getPlot().getCenterBlock()))
                    .panels.get(PanelSlot.TOP_LEFT);
            h.assertTrue(copyDisplay.getTargetPosition().equals(copyOutput.getPanelPosition().pos()), "Display target");
            h.assertTrue(copyDisplay.getSourcePosition().equals(copyInput.getPanelPosition().pos()), "LinkedGauges");
            h.assertTrue(copyInput.targetedByLinks.containsKey(copyDisplay.getBlockPos()), "TargetedByLinks");
            h.assertTrue(copyOutput.targeting.equals(java.util.Set.of(copyInput.getPanelPosition())), "Targeting");
            var edge = copyInput.targetedBy.get(copyOutput.getPanelPosition());
            h.assertTrue(edge != null && edge.amount == 7 && network.equals(copyInput.network), "TargetedBy");
            var isolated = (FactoryPanelBlockEntity) level.getBlockEntity(fixtures.duplicate(b).getPlot().getCenterBlock());
            var panel = isolated.panels.get(PanelSlot.BOTTOM_RIGHT);
            h.assertTrue(panel.targetedBy.isEmpty() && panel.targetedByLinks.isEmpty(), "External gauge link copied");
        }
        h.succeed();
    }
}
