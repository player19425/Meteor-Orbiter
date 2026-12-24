package orbiter.modules.render;

import orbiter.Orbiter;
import orbiter.util.ConfigModifier;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

public class Camera360 extends Module {

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgSync   = settings.createGroup("Server Sync");

    private final Setting<Boolean> noLimitPitch = sgGeneral.add(new BoolSetting.Builder()
        .name("unlock-pitch").description("Remove pitch (up/down) clamping (-90\u00b0 to +90\u00b0).").defaultValue(true).build());

    private final Setting<Boolean> invertMouse = sgGeneral.add(new BoolSetting.Builder()
        .name("invert-mouse").description("Invert mouse Y-axis.").defaultValue(false).build());

    private final Setting<Boolean> serverSync = sgSync.add(new BoolSetting.Builder()
        .name("server-sync").description("Send look packets to sync camera rotation to server (works on Paper).").defaultValue(true).build());

    private final Setting<Integer> syncInterval = sgSync.add(new IntSetting.Builder()
        .name("sync-interval").description("Ticks between server sync packets.").defaultValue(1).min(1).max(20).sliderRange(1, 10).visible(serverSync::get).build());

    private float rawPitch = 0f;
    private float rawYaw = 0f;
    private int syncTicks = 0;
    private boolean restoringPitch = false;

    public Camera360() {
        super(Orbiter.CATEGORY_STUPID, "360-camera", "Unlimited camera rotation.");
    }

    @Override
    public void onActivate() {
        if (!ConfigModifier.get().stupidModulesEnabled()) {
            info("Stupid Modules is disabled. Enable it in Meteor Config → Orbiter → Stupid Modules");
            toggle();
            return;
        }
        if (mc.player != null) {
            rawPitch = mc.player.getXRot();
            rawYaw = mc.player.getYRot();
        }
        syncTicks = 0;
    }

    @Override
    public void onDeactivate() {
        restoringPitch = true;
        if (mc.player != null) {
            mc.player.setXRot(Math.clamp(mc.player.getXRot(), -90f, 90f));
            rawPitch = mc.player.getXRot();
        }
        restoringPitch = false;
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        rawPitch = 0f;
        rawYaw = 0f;
        syncTicks = 0;
        restoringPitch = false;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null) return;

        if (!ConfigModifier.get().stupidModulesEnabled()) {
            info("Stupid Modules was disabled, 360 Camera auto-disabled.");
            toggle();
            return;
        }

        rawPitch = mc.player.getXRot();
        rawYaw = mc.player.getYRot();

        if (serverSync.get()) {
            syncTicks++;
            if (syncTicks >= syncInterval.get()) {
                syncTicks = 0;
                sendSyncPacket();
            }
        }
    }

    private void sendSyncPacket() {
        if (mc.getConnection() == null || mc.player == null) return;

        float syncYaw = Mth.wrapDegrees(rawYaw);
        float syncPitch = Math.clamp(rawPitch, -90f, 90f);

        mc.getConnection().send(new ServerboundMovePlayerPacket.Rot(syncYaw, syncPitch, mc.player.onGround(), mc.player.horizontalCollision));
    }

    public boolean shouldUnlockPitch() { return isActive() && !restoringPitch && noLimitPitch.get(); }
    public boolean shouldInvertMouse() { return isActive() && invertMouse.get(); }

    public static boolean isLocalPlayerUpsideDown(Entity self) {
        if (self != Minecraft.getInstance().player) return false;
        Camera360 mod = Modules.get().get(Camera360.class);
        if (mod == null || !mod.isActive()) return false;
        float normalized = Mth.wrapDegrees(self.getXRot());
        return normalized > 90f || normalized < -90f;
    }
}
