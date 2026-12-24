package orbiter.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.world.inventory.Slot;
import orbiter.modules.misc.ItemStealer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Screen.class)
public class ScreenMixin {

    @Inject(method = "keyPressed(Lnet/minecraft/client/input/KeyEvent;)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void orbiter$onKeyPressed(KeyEvent input, CallbackInfoReturnable<Boolean> cir) {
        Screen self = (Screen) (Object) this;
        if (!(self instanceof AbstractContainerScreen<?> screen)) return;

        SlotWidget hoveredWidget = ((HandledScreenAccessor) screen).orbiter$getHoveredSlot();
        Slot hoveredSlot = hoveredWidget == null ? null : hoveredWidget.slot();
        if (hoveredSlot == null || !hoveredSlot.hasItem()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.options == null) return;

        KeyMapping pick = mc.options.keyPickItem;
        if (!pick.matches(input)) return;

        if (ItemStealer.bypassTrade(hoveredSlot)) {
            cir.setReturnValue(true);
            return;
        }

        if (ItemStealer.cloneGuiSlot(hoveredSlot)) {
            cir.setReturnValue(true);
        }
    }
}
