package orbiter.mixin;

import orbiter.modules.misc.ClientSideThings;
import orbiter.modules.misc.ItemStealer;
import orbiter.util.ClientSpoofState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractContainerScreen.class)
public abstract class HandledScreenMixin {
    @Shadow protected abstract SlotWidget getHoveredSlot();

    @Inject(method = "mouseClicked(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void orbiter$onMouseClicked(MouseButtonEvent click, boolean doubled, CallbackInfoReturnable<Boolean> cir) {
        SlotWidget widget = getHoveredSlot();
        Slot hoveredSlot = widget == null ? null : widget.slot();
        if (hoveredSlot == null || !hoveredSlot.hasItem()) return;

        if (ItemStealer.bypassTrade(hoveredSlot)) {
            cir.setReturnValue(true);
            return;
        }

        int button = click.button();
        if (button == 0) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && mc.options.keyShift.isDown() && ItemStealer.onShiftClickSlot(hoveredSlot.index, 0, ContainerInput.QUICK_MOVE)) {
                cir.setReturnValue(true);
                return;
            }
        }

        boolean cloneAllowed = button == 2 || button == 1 && ItemStealer.isRightClickCloneEnabled();
        if (!cloneAllowed) return;

        if (ItemStealer.cloneGuiSlot(hoveredSlot)) {
            cir.setReturnValue(true);
            return;
        }

        ClientSideThings module = ClientSpoofState.module();
        if (module == null || !module.isFakeCountEnabled()) return;

        int hotbarSlot = orbiter$resolveHotbarSlot(hoveredSlot);
        if (hotbarSlot < 0) return;

        module.setHotbarCount(hotbarSlot, module.getMaxFakeHotbarCount());
        cir.setReturnValue(true);
    }

    private int orbiter$resolveHotbarSlot(Slot slot) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || slot == null) return -1;
        if (!(slot.container instanceof Inventory)) return -1;

        int containerIndex = slot.getContainerSlot();
        if (containerIndex >= 0 && containerIndex < 9) return containerIndex;
        return -1;
    }
}
