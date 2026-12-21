package dev.rew1nd.sableschematicapi.survival.premade;

import com.lowdragmc.lowdraglib2.gui.factory.HeldItemUIMenuType;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import dev.rew1nd.sableschematicapi.survival.SableSchematicApiDataComponents;
import dev.rew1nd.sableschematicapi.survival.premade.client.PremadeFilmUiRenderer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class PremadeFilmItem extends Item implements HeldItemUIMenuType.HeldItemUI {
    public PremadeFilmItem(final Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(final Level level, final Player player,
                                                 final InteractionHand hand) {
        return new InteractionResultHolder<>(interact(player, hand), player.getItemInHand(hand));
    }

    @Override
    public InteractionResult useOn(final UseOnContext context) {
        return context.getPlayer() == null ? InteractionResult.PASS
                : interact(context.getPlayer(), context.getHand());
    }

    private InteractionResult interact(final Player player, final InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        if (player.isShiftKeyDown()) {
            if (!canEdit(player)) {
                if (!player.level().isClientSide()) {
                    player.displayClientMessage(Component.translatable(
                            "message.sable_schematic_api.premade_film.permission"), true);
                }
                return InteractionResult.FAIL;
            }
            if (player instanceof final ServerPlayer serverPlayer) {
                HeldItemUIMenuType.openUI(serverPlayer, hand);
            }
            return InteractionResult.sidedSuccess(player.level().isClientSide());
        }
        if (player instanceof final ServerPlayer serverPlayer) {
            // Both use paths raycast on the server, including the miss endpoint; no client target is trusted.
            final var target = player.pick(player.blockInteractionRange(), 1.0F, false).getLocation();
            return PremadeFilmPlacement.place(serverPlayer, player.getItemInHand(hand), target)
                    ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public HeldItemUIMenuType.HeldItemUIHolder createUIHolder(final Player player,
                                                            final InteractionHand hand,
                                                            final ItemStack stack) {
        return new FilmHolder(this, player, hand, stack);
    }

    @Override
    public ModularUI createUI(final HeldItemUIMenuType.HeldItemUIHolder holder) {
        if (!holder.player.level().isClientSide()) {
            return ModularUI.of(UI.of(new UIElement().layout(layout -> layout.width(320).height(200))),
                    holder.player);
        }
        return PremadeFilmUiRenderer.render((FilmHolder) holder);
    }

    @Override
    public boolean stillValid(final HeldItemUIMenuType.HeldItemUIHolder holder) {
        return holder instanceof final FilmHolder film && film.matchesHeldStack() && canEdit(holder.player);
    }

    @Override
    public void appendHoverText(final ItemStack stack, final TooltipContext context,
                                final List<Component> lines, final TooltipFlag flag) {
        final var id = target(stack);
        lines.add((id == null
                ? Component.translatable("tooltip.sable_schematic_api.premade_film.empty")
                : Component.translatable("tooltip.sable_schematic_api.premade_film.target", id.toString()))
                .withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.sable_schematic_api.premade_film.edit")
                .withStyle(ChatFormatting.DARK_GRAY));
    }

    public static boolean canEdit(final Player player) {
        return player.getAbilities().instabuild && player.hasPermissions(2);
    }

    public static @Nullable ResourceLocation target(final ItemStack stack) {
        return stack.get(SableSchematicApiDataComponents.PREMADE_FILM_TARGET.get());
    }

    public static final class FilmHolder extends HeldItemUIMenuType.HeldItemUIHolder {
        private final int slot;

        private FilmHolder(final PremadeFilmItem item, final Player player,
                           final InteractionHand hand, final ItemStack stack) {
            super(item, player, hand, stack);
            this.slot = player.getInventory().selected;
        }

        public boolean matchesHeldStack() {
            final ItemStack held = this.player.getMainHandItem();
            return this.hand == InteractionHand.MAIN_HAND
                    && this.player.getInventory().selected == this.slot
                    && !held.isEmpty() && held.getItem() instanceof PremadeFilmItem
                    && (this.player.level().isClientSide()
                    ? ItemStack.matches(held, this.itemStack) : held == this.itemStack);
        }
    }
}
