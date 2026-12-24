package orbiter.mixin;

import orbiter.modules.misc.ClientSideThings;
import orbiter.util.ClientSpoofState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(net.minecraft.world.level.Level.class)
public abstract class WorldWeatherMixin {
    @Inject(method = "getRainLevel", at = @At("HEAD"), cancellable = true, require = 0)
    private void orbiter$getRainGradient(float tickDelta, CallbackInfoReturnable<Float> cir) {
        if (!((Object) this instanceof net.minecraft.client.multiplayer.ClientLevel)) return;
        ClientSideThings module = ClientSpoofState.module();
        if (module == null) return;

        float value = module.getForcedRainGradient();
        if (value >= 0.0f) cir.setReturnValue(value);
    }

    @Inject(method = "getThunderLevel", at = @At("HEAD"), cancellable = true, require = 0)
    private void orbiter$getThunderGradient(float tickDelta, CallbackInfoReturnable<Float> cir) {
        if (!((Object) this instanceof net.minecraft.client.multiplayer.ClientLevel)) return;
        ClientSideThings module = ClientSpoofState.module();
        if (module == null) return;

        float value = module.getForcedThunderGradient();
        if (value >= 0.0f) cir.setReturnValue(value);
    }

    @Inject(method = "isRaining", at = @At("HEAD"), cancellable = true, require = 0)
    private void orbiter$isRaining(CallbackInfoReturnable<Boolean> cir) {
        if (!((Object) this instanceof net.minecraft.client.multiplayer.ClientLevel)) return;
        ClientSideThings module = ClientSpoofState.module();
        if (module == null) return;

        ClientSideThings.WeatherMode mode = module.getWeatherMode();
        if (mode == ClientSideThings.WeatherMode.Clear) cir.setReturnValue(false);
        else if (mode == ClientSideThings.WeatherMode.Rain || mode == ClientSideThings.WeatherMode.Snow) cir.setReturnValue(true);
    }

    @Inject(method = "getOverworldClockTime", at = @At("HEAD"), cancellable = true, require = 0)
    private void orbiter$getTimeOfDay(CallbackInfoReturnable<Long> cir) {
        if (!((Object) this instanceof net.minecraft.client.multiplayer.ClientLevel)) return;
        ClientSideThings module = ClientSpoofState.module();
        if (module == null || !module.shouldFakeTime()) return;

        cir.setReturnValue(module.getFakeTimeOfDay());
    }
}
