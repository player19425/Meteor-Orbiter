package orbiter.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import orbiter.modules.misc.ClientSideThings;
import orbiter.util.ClientSpoofState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SlotWidget.class)
public abstract class SlotWidgetMixin {
    @Inject(method = "mouseScrolled(DDDD)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void orbiter$onMouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount, CallbackInfoReturnable<Boolean> cir) {
        ClientSideThings module = ClientSpoofState.module();
        if (module == null || !module.isFakeCountEnabled()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (!mc.options.keyShift.isDown()) return;

        Slot slot = ((SlotWidget) (Object) this).slot();
        if (slot == null || !slot.hasItem()) return;
        if (!(slot.container instanceof Inventory)) return;

        int containerIndex = slot.getContainerSlot();
        if (containerIndex < 0 || containerIndex >= 9) return;

        int sign = verticalAmount > 0 ? 1 : (verticalAmount < 0 ? -1 : 0);
        if (sign == 0) return;

        int delta = module.getCountEditStep() * sign;
        module.adjustHotbarCount(containerIndex, delta);
        cir.setReturnValue(true);
    }
}
