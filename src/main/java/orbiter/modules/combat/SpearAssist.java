package orbiter.modules.combat;

import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.HitResult;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import orbiter.compat.EntityCompat;
import orbiter.Orbiter;
import orbiter.systems.combat.CombatEngine;
import orbiter.systems.combat.CombatRequest;
import orbiter.util.ConfigModifier;
import orbiter.util.ComboTracker;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

public class SpearAssist extends Module {

    public enum TargetMode { Closest, Crosshair, LowestHealth }
    public enum AttackMode { JabOnly, ChargeOnly, JabCharge, Auto }
    public enum AimMode { Visible, Silent }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgTarget = settings.createGroup("Targeting");
    private final SettingGroup sgAim = settings.createGroup("Aiming");
    private final SettingGroup sgJab = settings.createGroup("Jab Attack");
    private final SettingGroup sgCharge = settings.createGroup("Charge Attack");
    private final SettingGroup sgCombo = settings.createGroup("Combo");
    private final SettingGroup sgHumanize = settings.createGroup("Humanization");

    private final Setting<AttackMode> attackMode = sgGeneral.add(new EnumSetting.Builder<AttackMode>()
        .name("attack-mode")
        .description("Auto switches to a charge attack once you move fast enough, jab otherwise.")
        .defaultValue(AttackMode.Auto)
        .build()
    );

    private final Setting<Boolean> autoAttack = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-attack")
        .description("Automatically attack when in range and aimed.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> onlyWhenHoldingSpear = sgGeneral.add(new BoolSetting.Builder()
        .name("only-when-holding-spear")
        .description("Only activate when holding a sword, axe, mace, trident or spear.")
        .defaultValue(true)
        .build()
    );

    private final Setting<TargetMode> targetMode = sgTarget.add(new EnumSetting.Builder<TargetMode>()
        .name("target-mode")
        .defaultValue(TargetMode.Closest)
        .build()
    );

    private final Setting<Double> range = sgTarget.add(new DoubleSetting.Builder()
        .name("range")
        .description("Max targeting distance. Spears have 4.5 block reach, other weapons 3.0.")
        .defaultValue(4.5)
        .min(1.0)
        .sliderRange(1.0, 8.0)
        .build()
    );

    private final Setting<Boolean> playersOnly = sgTarget.add(new BoolSetting.Builder()
        .name("players-only")
        .defaultValue(false)
        .build()
    );

    private final Setting<Set<EntityType<?>>> entities = sgTarget.add(new EntityTypeListSetting.Builder()
        .name("entities")
        .description("Which entity types to target. Empty targets all living entities.")
        .build()
    );

    private final Setting<Boolean> ignoreFriends = sgTarget.add(new BoolSetting.Builder()
        .name("ignore-friends")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> ignoreInvisibles = sgTarget.add(new BoolSetting.Builder()
        .name("ignore-invisibles")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> ignoreWalls = sgTarget.add(new BoolSetting.Builder()
        .name("ignore-walls")
        .description("Spear jabs reach through cobwebs and tall grass, so those are not walls.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> ignoreCreative = sgTarget.add(new BoolSetting.Builder()
        .name("ignore-creative")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> minAttackRange = sgTarget.add(new DoubleSetting.Builder()
        .name("min-attack-range")
        .description("Closest a target can be. Spears can't hit anything nearer than 2 blocks.")
        .defaultValue(2.0)
        .min(0.5)
        .sliderRange(0.5, 4.0)
        .build()
    );

    private final Setting<AimMode> aimMode = sgAim.add(new EnumSetting.Builder<AimMode>()
        .name("aim-mode")
        .defaultValue(AimMode.Visible)
        .build()
    );

    private final Setting<Integer> priority = sgAim.add(new IntSetting.Builder()
        .name("priority")
        .description("Who wins when several combat modules want to aim at once.")
        .defaultValue(50)
        .min(0)
        .max(100)
        .sliderRange(0, 100)
        .build()
    );

    private final Setting<Double> aimSpeed = sgHumanize.add(new DoubleSetting.Builder()
        .name("aim-speed")
        .description("Aim responsiveness toward the target.")
        .defaultValue(0.35)
        .min(0.05)
        .sliderRange(0.05, 1.0)
        .build()
    );

    private final Setting<Double> aimDamping = sgHumanize.add(new DoubleSetting.Builder()
        .name("aim-damping")
        .description("Velocity damping applied to aim movement.")
        .defaultValue(0.75)
        .min(0.3)
        .sliderRange(0.3, 1.0)
        .build()
    );

    private final Setting<Double> jitterYaw = sgHumanize.add(new DoubleSetting.Builder()
        .name("jitter-yaw")
        .description("Maximum horizontal jitter in degrees.")
        .defaultValue(0.0)
        .min(0.0)
        .sliderRange(0.0, 3.0)
        .build()
    );

    private final Setting<Double> jitterPitch = sgHumanize.add(new DoubleSetting.Builder()
        .name("jitter-pitch")
        .description("Maximum vertical jitter in degrees.")
        .defaultValue(0.0)
        .min(0.0)
        .sliderRange(0.0, 3.0)
        .build()
    );

    private final Setting<Double> overshoot = sgHumanize.add(new DoubleSetting.Builder()
        .name("overshoot")
        .description("Overshoot factor applied near the target angle.")
        .defaultValue(0.1)
        .min(0.0)
        .sliderRange(0.0, 1.0)
        .build()
    );

    private final Setting<Double> maxDegrees = sgHumanize.add(new DoubleSetting.Builder()
        .name("max-degrees-per-tick")
        .description("Maximum degrees the aim can rotate per tick.")
        .defaultValue(40.0)
        .min(5.0)
        .sliderRange(5.0, 90.0)
        .build()
    );

    private final Setting<Double> maxAimAngle = sgAim.add(new DoubleSetting.Builder()
        .name("max-aim-angle")
        .description("Max angle (degrees) between look and target before aim kicks in.")
        .defaultValue(60.0)
        .min(5.0)
        .sliderRange(5.0, 180.0)
        .build()
    );

    private final Setting<Boolean> aimAtCenter = sgAim.add(new BoolSetting.Builder()
        .name("aim-at-center")
        .description("Aim at the target's bounding box center (true) or eye level (false).")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> ignoreJabCooldown = sgJab.add(new BoolSetting.Builder()
        .name("ignore-jab-cooldown")
        .description("Attack without waiting for the jab cooldown to reach 100%.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> jabCooldownTicks = sgJab.add(new IntSetting.Builder()
        .name("jab-cooldown-ticks")
        .description("Ticks to wait between jab attacks (manual cooldown).")
        .defaultValue(13)
        .min(1)
        .sliderRange(1, 40)
        .build()
    );

    private final Setting<Boolean> critOnly = sgJab.add(new BoolSetting.Builder()
        .name("crit-only")
        .description("Only jab while falling. Spears can't crit at all.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> enableChargeAttack = sgCharge.add(new BoolSetting.Builder()
        .name("enable-charge-attack")
        .description("Enable charge attacks (hold use button, deal damage based on velocity).")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> minChargeSpeed = sgCharge.add(new DoubleSetting.Builder()
        .name("min-charge-speed")
        .description("Minimum relative speed (blocks/sec) for charge attack damage. Vanilla: 5.1")
        .defaultValue(5.1)
        .min(1.0)
        .sliderRange(1.0, 15.0)
        .visible(enableChargeAttack::get)
        .build()
    );

    private final Setting<Boolean> autoChargeWhenMoving = sgCharge.add(new BoolSetting.Builder()
        .name("auto-charge-when-moving")
        .description("Automatically start a charge attack when sprinting toward a target.")
        .defaultValue(true)
        .visible(enableChargeAttack::get)
        .build()
    );

    private final Setting<Boolean> trackCombo = sgCombo.add(new BoolSetting.Builder()
        .name("track-combo")
        .defaultValue(true)
        .build()
    );

    private LivingEntity currentTarget;
    private int jabCooldown = 0;
    private boolean isCharging = false;
    private boolean lastJabWasJab = false;

    public SpearAssist() {
        super(Orbiter.CATEGORY_WIP, "spear-assist",
            "Melee assist for close combat.");
    }

    @Override
    public void onActivate() {
        if (!ConfigModifier.get().wipModulesEnabled()) {
            info("WIP Modules is disabled. Enable it in Meteor Config, Orbiter section.");
            toggle();
            return;
        }
        resetState();
    }

    @Override
    public void onDeactivate() {
        stopCharging();
        resetState();
        ComboTracker.clearAll();
    }

    private void resetState() {
        currentTarget = null;
        jabCooldown = 0;
        isCharging = false;
        lastJabWasJab = false;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.level == null) {
            stopCharging();
            return;
        }
        if (jabCooldown > 0) jabCooldown--;

        if (onlyWhenHoldingSpear.get() && !isHoldingMeleeWeapon()) {
            currentTarget = null;
            stopCharging();
            return;
        }

        currentTarget = findBestTarget();
        if (currentTarget == null) {
            stopCharging();
            return;
        }

        Vec3 eyes = mc.player.getEyePosition();
        Vec3 targetCenter = currentTarget.getBoundingBox().getCenter();
        double dist = eyes.distanceTo(targetCenter);

        if (dist < minAttackRange.get()) {
            stopCharging();
            return;
        }
        if (dist > range.get()) {
            stopCharging();
            return;
        }

        Vec3 aimPos = aimAtCenter.get() ? targetCenter : new Vec3(currentTarget.getX(), currentTarget.getEyeY(), currentTarget.getZ());
        float targetYaw = (float) (Math.toDegrees(Math.atan2(aimPos.z - eyes.z, aimPos.x - eyes.x)) - 90.0f);

        float angleDiff = Math.abs(Mth.wrapDegrees(targetYaw - mc.player.getYRot()));
        if (angleDiff > maxAimAngle.get().floatValue()) {
            stopCharging();
            return;
        }

        if (!autoAttack.get()) {
            stopCharging();
            return;
        }

        AttackMode effectiveMode = attackMode.get();
        if (effectiveMode == AttackMode.Auto) {

            double playerSpeed = new Vec3(mc.player.getDeltaMovement().x, 0, mc.player.getDeltaMovement().z).length() * 20;
            if (enableChargeAttack.get() && playerSpeed >= minChargeSpeed.get()) {
                effectiveMode = AttackMode.ChargeOnly;
            } else {
                effectiveMode = AttackMode.JabOnly;
            }
        }

        switch (effectiveMode) {
            case JabOnly -> {
                stopCharging();
                submitAim(aimPos);
            }
            case ChargeOnly -> {
                submitAim(aimPos);
                tryChargeAttack(currentTarget, dist);
            }
            case JabCharge -> {
                if (lastJabWasJab) {
                    submitAim(aimPos);
                    boolean chargeStarted = tryChargeAttack(currentTarget, dist);
                    if (chargeStarted) lastJabWasJab = false;
                } else {
                    stopCharging();
                    submitAim(aimPos);
                }
            }
            case Auto -> {
                stopCharging();
                submitAim(aimPos);
            }
        }
    }

    private void submitAim(Vec3 aimPos) {
        if (CombatEngine.get().isFrozen()) return;

        LivingEntity target = currentTarget;
        CombatRequest.Mode mode = aimMode.get() == AimMode.Silent ? CombatRequest.Mode.Silent : CombatRequest.Mode.Visible;

        CombatEngine.get().submit(CombatRequest.rotation(this, priority.get(), aimPos, mode, buildProfile(), () -> {
            if (!isActive() || CombatEngine.get().isFrozen()) return;
            if (!autoAttack.get()) return;
            if (target == null || !target.isAlive() || !isValidTarget(target)) return;
            if (mc.player == null) return;

            double distNow = mc.player.getEyePosition().distanceTo(target.getBoundingBox().getCenter());
            if (distNow < minAttackRange.get() || distNow > range.get()) return;

            stopCharging();
            lastJabWasJab = tryJabAttack(target, distNow);
        }));
    }

    private CombatRequest.Profile buildProfile() {
        return new CombatRequest.Profile(aimSpeed.get(), aimDamping.get(), jitterYaw.get(), jitterPitch.get(), overshoot.get(), maxDegrees.get());
    }

    private boolean tryJabAttack(LivingEntity target, double dist) {
        if (jabCooldown > 0) return false;

        if (!ignoreJabCooldown.get() && mc.player.getAttackStrengthScale(0.5f) < 1.0f) return false;

        if (critOnly.get()) {
            boolean canCrit = !mc.player.onGround() && mc.player.getDeltaMovement().y < -0.08;
            if (!canCrit) return false;
        }

        if (dist > range.get()) return false;

        if (mc.gameMode != null) {
            mc.gameMode.attack(mc.player, target);
            EntityCompat.swingWithAttackAnimation(mc.player, InteractionHand.MAIN_HAND);
            if (trackCombo.get()) ComboTracker.registerHit(target.getUUID());
            jabCooldown = jabCooldownTicks.get();
            return true;
        }
        return false;
    }

    private boolean tryChargeAttack(LivingEntity target, double dist) {
        if (CombatEngine.get().isFrozen()) {
            stopCharging();
            return false;
        }
        if (!enableChargeAttack.get()) return false;

        double playerSpeed = new Vec3(mc.player.getDeltaMovement().x, 0, mc.player.getDeltaMovement().z).length() * 20;
        double targetSpeed = new Vec3(target.getDeltaMovement().x, 0, target.getDeltaMovement().z).length() * 20;
        double relativeSpeed = Math.abs(playerSpeed - targetSpeed);

        if (relativeSpeed < minChargeSpeed.get()) {

            if (autoChargeWhenMoving.get() && mc.player.isSprinting() && !isCharging) {
                Vec3 toTarget = target.getBoundingBox().getCenter().subtract(mc.player.getEyePosition()).normalize();
                Vec3 moveDir = mc.player.getDeltaMovement().normalize();
                if (toTarget.dot(moveDir) > 0.5) {

                    mc.options.keyUse.setDown(true);
                    isCharging = true;
                }
            }
            return isCharging;
        }

        if (isCharging) {

            if (target == null || !target.isAlive() || dist > range.get() + 2) {
                stopCharging();
            }
        }
        return isCharging;
    }

    private void stopCharging() {
        if (!isCharging) return;
        mc.options.keyUse.setDown(false);
        isCharging = false;
    }

    private boolean isHoldingMeleeWeapon() {
        if (mc.player == null) return false;
        Item item = mc.player.getMainHandItem().getItem();

        return item instanceof MaceItem
            || item instanceof TridentItem
            || item == Items.MACE
            || item == Items.TRIDENT
            || item == Items.WOODEN_SPEAR
            || item == Items.STONE_SPEAR
            || item == Items.COPPER_SPEAR
            || item == Items.IRON_SPEAR
            || item == Items.GOLDEN_SPEAR
            || item == Items.DIAMOND_SPEAR
            || item == Items.NETHERITE_SPEAR
            || item == Items.NETHERITE_SWORD
            || item == Items.DIAMOND_SWORD
            || item == Items.IRON_SWORD
            || item == Items.GOLDEN_SWORD
            || item == Items.STONE_SWORD
            || item == Items.WOODEN_SWORD
            || item == Items.NETHERITE_AXE
            || item == Items.DIAMOND_AXE
            || item == Items.IRON_AXE
            || item == Items.GOLDEN_AXE
            || item == Items.STONE_AXE
            || item == Items.WOODEN_AXE;
    }

    private LivingEntity findBestTarget() {
        Vec3 eyes = mc.player.getEyePosition();
        List<LivingEntity> candidates = new ArrayList<>();

        for (Entity entity : ((meteordevelopment.meteorclient.mixin.LevelAccessor) mc.level).meteor$getEntityLookup().getAll()) {
            if (!(entity instanceof LivingEntity living)) continue;
            if (!isValidTarget(living)) continue;

            double dist = eyes.distanceTo(living.getBoundingBox().getCenter());
            if (dist > range.get()) continue;

            if (!ignoreWalls.get() && !hasLineOfSight(eyes, living)) continue;

            candidates.add(living);
        }

        if (candidates.isEmpty()) return null;

        switch (targetMode.get()) {
            case Closest -> candidates.sort(Comparator.comparingDouble(e -> eyes.distanceTo(e.getBoundingBox().getCenter())));
            case Crosshair -> candidates.sort(Comparator.comparingDouble(e -> getAngleToEntity(e)));
            case LowestHealth -> candidates.sort(Comparator.comparingDouble(e -> e.getHealth()));
        }

        return candidates.get(0);
    }

    private boolean isValidTarget(LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity.isSpectator()) return false;
        if (entity == mc.player) return false;
        if (!entity.isAttackable()) return false;
        if (entity instanceof Player p) {
            if (ignoreFriends.get() && Friends.get().isFriend(p)) return false;
            if (ignoreCreative.get() && p.getAbilities().instabuild) return false;
        }
        if (playersOnly.get() && !(entity instanceof Player)) return false;
        if (!entities.get().isEmpty() && !entities.get().contains(entity.getType())) return false;
        if (ignoreInvisibles.get() && entity.isInvisible()) return false;
        return true;
    }

    private double getAngleToEntity(LivingEntity entity) {
        Vec3 playerEyes = mc.player.getEyePosition();
        Vec3 targetCenter = entity.getBoundingBox().getCenter();
        Vec3 diff = targetCenter.subtract(playerEyes).normalize();
        float yaw = mc.player.getYRot() * ((float) Math.PI / 180f);
        float pitch = mc.player.getXRot() * ((float) Math.PI / 180f);
        Vec3 look = new Vec3(
            -Mth.sin(yaw) * Mth.cos(pitch),
            -Mth.sin(pitch),
            Mth.cos(yaw) * Mth.cos(pitch)
        ).normalize();
        double dot = look.dot(diff);
        return Math.toDegrees(Math.acos(Math.clamp(dot, -1.0, 1.0)));
    }

    private boolean hasLineOfSight(Vec3 from, LivingEntity target) {
        Vec3 to = target.getBoundingBox().getCenter();
        if (mc.level == null) return true;
        var result = mc.level.clip(new ClipContext(
            from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        return result.getType() == HitResult.Type.MISS;
    }

    @Override
    public String getInfoString() {
        if (currentTarget == null) return "No target";

        StringBuilder sb = new StringBuilder();
        String name = currentTarget instanceof Player p
            ? p.getName().getString() : currentTarget.getName().getString();
        sb.append("\u2192 ").append(name);

        if (isCharging) sb.append(" | charging");
        if (jabCooldown > 0) sb.append(" | cd: ").append(jabCooldown);

        if (trackCombo.get()) {
            int combo = ComboTracker.getCombo(currentTarget.getUUID());
            if (combo > 0) sb.append(" | combo: ").append(combo);
        }

        return sb.toString();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        stopCharging();
        resetState();
        ComboTracker.clearAll();
    }
}
