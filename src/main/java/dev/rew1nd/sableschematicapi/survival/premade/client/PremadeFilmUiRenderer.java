package dev.rew1nd.sableschematicapi.survival.premade.client;

import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import dev.rew1nd.sableschematicapi.survival.SurvivalMachineUiKit;
import dev.rew1nd.sableschematicapi.survival.client.ui.BlueprintLibraryUiKit;
import dev.rew1nd.sableschematicapi.survival.premade.PremadeFilmItem;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.network.chat.Component;

import java.util.List;

public final class PremadeFilmUiRenderer {
    private PremadeFilmUiRenderer() {
    }

    public static ModularUI render(final PremadeFilmItem.FilmHolder holder) {
        final var session = PremadeFilmClientSession.begin(holder);
        final UIElement root = new UIElement() {
            @Override
            public void screenTick() {
                session.tick();
                super.screenTick();
            }
        };
        root.layout(layout -> layout.width(320).height(200).paddingAll(7)
                .flexDirection(FlexDirection.COLUMN).gapAll(3));
        root.style(style -> style.backgroundTexture(SurvivalMachineUiKit.panelBackground()));
        final Label title = label(tr("title"), SurvivalMachineUiKit.TEXT_COLOR, 12);

        final UIElement toolbar = SurvivalMachineUiKit.row("premade_film_toolbar");
        toolbar.layout(layout -> layout.height(16).flexShrink(0));
        final var search = BlueprintLibraryUiKit.textField("premade_film_search", "");
        search.layout(layout -> layout.flex(1).height(16).minWidth(0));
        search.setTextValidator(value -> value != null && value.length() <= 256);
        search.setTextResponder(session::search);
        search.style(style -> style.tooltips(tr("search")));
        final Button clear = SurvivalMachineUiKit.iconButton(Icons.DELETE, tr("clear"));
        clear.setOnClick(event -> session.clear());
        final Button refresh = SurvivalMachineUiKit.iconButton(Icons.REPLAY, tr("refresh"));
        refresh.setOnClick(event -> session.refresh());
        toolbar.addChildren(search, clear, refresh);

        final Label status = SurvivalMachineUiKit.dynamicLabel(session::status, SurvivalMachineUiKit.MUTED_TEXT_COLOR);
        status.layout(layout -> layout.widthPercent(100).height(11).flexShrink(0));
        final Label current = SurvivalMachineUiKit.dynamicLabel(session::currentLabel, SurvivalMachineUiKit.TEXT_COLOR);
        current.layout(layout -> layout.widthPercent(100).height(11).flexShrink(0));
        root.addChildren(title, toolbar, new CatalogList(session), status, current);
        return ModularUI.of(UI.of(root, List.of(
                StylesheetManager.INSTANCE.getStylesheetSafe(StylesheetManager.ORE_MERGED))), holder.player);
    }

    private static Component tr(final String key) {
        return Component.translatable("gui.sable_schematic_api.premade_film." + key);
    }

    private static Label label(final Component text, final int color, final int height) {
        final Label label = SurvivalMachineUiKit.label(text, Horizontal.LEFT, color);
        label.layout(layout -> layout.widthPercent(100).height(height).flexShrink(0));
        return label;
    }

    private static final class CatalogList extends ScrollerView {
        private final PremadeFilmClientSession session;
        private long revision = -1;

        private CatalogList(final PremadeFilmClientSession session) {
            this.session = session;
            layout(layout -> layout.widthPercent(100).height(124).flexShrink(0));
            style(style -> style.backgroundTexture(SurvivalMachineUiKit.displayBackground()));
            viewPort(port -> port.layout(layout -> layout.paddingAll(2)));
            viewContainer(container -> container.layout(layout -> layout.widthPercent(100).heightAuto()
                    .flexDirection(FlexDirection.COLUMN).gapAll(1)));
        }

        @Override
        public void screenTick() {
            super.screenTick();
            if (this.revision == this.session.revision()) {
                return;
            }
            this.revision = this.session.revision();
            final float scroll = verticalScroller.getNormalizedValue();
            clearAllScrollViewChildren();
            String namespace = "";
            final var entries = this.session.visibleEntries();
            if (entries.isEmpty() && this.session.canSelect()) {
                addScrollViewChild(label(tr("no_matches"), SurvivalMachineUiKit.MUTED_TEXT_COLOR, 13));
            }
            for (final var id : entries) {
                if (!namespace.equals(id.getNamespace())) {
                    namespace = id.getNamespace();
                    addScrollViewChild(label(Component.literal(namespace + ":"),
                            SurvivalMachineUiKit.MUTED_TEXT_COLOR, 12));
                }
                final Button row = new Button();
                row.noText();
                row.layout(layout -> layout.widthPercent(100).height(13).paddingAll(0)
                        .paddingLeft(6).flexShrink(0));
                row.style(style -> style.tooltips(Component.literal(id.toString())));
                row.setActive(this.session.canSelect());
                row.buttonStyle(style -> style.baseTexture(SurvivalMachineUiKit.buttonTexture(
                        this.session.isSelected(id) ? SurvivalMachineUiKit.BUTTON_HOVER_COLOR
                                : SurvivalMachineUiKit.PANEL_COLOR,
                        SurvivalMachineUiKit.PANEL_COLOR)));
                row.addChild(label(Component.literal(id.getPath()), SurvivalMachineUiKit.TEXT_COLOR, 12));
                row.setOnClick(event -> this.session.select(id));
                addScrollViewChild(row);
            }
            verticalScroller.setNormalizedValue(Float.isFinite(scroll) ? scroll : 0, false);
        }
    }
}
