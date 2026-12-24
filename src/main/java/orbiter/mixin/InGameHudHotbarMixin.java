package orbiter.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import orbiter.modules.misc.ClientSideThings;
import orbiter.util.ClientSpoofState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Hud.class)
public abstract class InGameHudHotbarMixin {
    @WrapOperation(
        require = 0,
        method = "extractItemHotbar",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;extractSlot(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IILnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/ItemStack;I)V")
    )
    private void orbiter$extractSlot(Hud hud, GuiGraphicsExtractor extractor, int x, int y, Player player, ItemStack stack, int slot, Operation<Void> original) {
        ItemStack render = stack;
        int hotbarSlot = slot - 1;
        ClientSideThings module = ClientSpoofState.module();
        if (module != null && hotbarSlot >= 0 && hotbarSlot <= 8 && (module.isFakeHotbarItemsEnabled() || module.isFakeCountEnabled())) {
            ItemStack spoof = module.getFakeHotbarStack(hotbarSlot, stack);
            if (spoof != null && !spoof.isEmpty()) {
                ItemStack out = spoof.copy();
                int fallback = stack.isEmpty() ? out.getCount() : stack.getCount();
                int fake = module.getHotbarSpoofCount(hotbarSlot, fallback);
                int allowed = out.getMaxStackSize() <= 1 ? 1 : module.getMaxFakeHotbarCount();
                out.setCount(Math.min(allowed, Math.max(1, fake)));
                render = out;
            }
        }
        original.call(hud, extractor, x, y, player, render, slot);
    }
}
