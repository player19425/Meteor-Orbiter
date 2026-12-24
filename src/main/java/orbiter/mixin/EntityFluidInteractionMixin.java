package orbiter.mixin;

import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityFluidInteraction;
import orbiter.modules.movement.AntiPush;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityFluidInteraction.class)
public abstract class EntityFluidInteractionMixin {
    @Inject(method = "applyCurrentsTo", at = @At("HEAD"), cancellable = true, require = 1)
    private void orbiter$blockFluidCurrent(Entity entity, CallbackInfo ci) {
        if (entity != Minecraft.getInstance().player) return;

        Modules modules = Modules.get();
        AntiPush module = modules == null ? null : modules.get(AntiPush.class);
        if (module == null || !module.isActive()) return;

        EntityFluidInteraction self = (EntityFluidInteraction) (Object) this;
        if ((self.isInFluid(FluidTags.WATER) && module.shouldBlock(FluidTags.WATER))
                || (self.isInFluid(FluidTags.LAVA) && module.shouldBlock(FluidTags.LAVA))) {
            ci.cancel();
        }
    }
}
