package orbiter.mixin;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.world.level.dimension.DimensionType;
import orbiter.modules.misc.ClientSideThings;
import orbiter.util.ClientSpoofState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class WorldSkySpoofMixin {
    @Shadow @Final private LevelRenderState levelRenderState;

    @Inject(method = "lambda$addSkyPass$0(Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;)V", at = @At("HEAD"), require = 0)
    private void orbiter$applySky(GpuBufferSlice fogBuffer, CallbackInfo ci) {
        ClientSideThings module = ClientSpoofState.module();
        if (module == null || !module.shouldSpoofSky()) return;

        SkyRenderState skyRenderState = levelRenderState == null ? null : levelRenderState.skyRenderState;
        if (skyRenderState == null) return;

        skyRenderState.skybox = switch (module.getSkyMode()) {
            case End -> DimensionType.Skybox.END;
            case Nether -> DimensionType.Skybox.NONE;
            case Overworld -> DimensionType.Skybox.OVERWORLD;
        };
    }
}
