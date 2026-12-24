package orbiter.mixin;

import orbiter.modules.misc.ClientSideThings;
import orbiter.util.ClientSpoofState;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntitySpoofMixin {
    @Inject(method = "getHealth", at = @At("HEAD"), cancellable = true, require = 0)
    private void orbiter$getHealth(CallbackInfoReturnable<Float> cir) {
        if (!ClientSpoofState.isHudRenderScope()) return;
        ClientSideThings module = ClientSpoofState.module();
        if (module == null || !module.shouldFakeHealth()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if ((Object) this == mc.player) {
            cir.setReturnValue(Math.max(module.getFakeHealth(), 0.01f));
        }
    }

    @Inject(method = "getArmorValue", at = @At("HEAD"), cancellable = true, require = 0)
    private void orbiter$getArmor(CallbackInfoReturnable<Integer> cir) {
        if (!ClientSpoofState.isHudRenderScope()) return;
        ClientSideThings module = ClientSpoofState.module();
        if (module == null || !module.shouldFakeArmor()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if ((Object) this == mc.player) {
            cir.setReturnValue(module.getFakeArmor());
        }
    }

    @Inject(method = "getItemBySlot", at = @At("RETURN"), cancellable = true, require = 0)
    private void orbiter$getItemBySlot(EquipmentSlot slot, CallbackInfoReturnable<ItemStack> cir) {
        if (!ClientSpoofState.isHudRenderScope()) return;
        ClientSideThings module = ClientSpoofState.module();
        if (module == null) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if ((Object) this != mc.player) return;

        ItemStack current = cir.getReturnValue();
        ItemStack fake = module.getFakeEquipmentStack(slot, current);
        if (fake != null && fake != current) {
            cir.setReturnValue(fake);
        }
    }
}
