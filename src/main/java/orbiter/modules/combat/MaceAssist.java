package orbiter.modules.combat;

import orbiter.Orbiter;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.movement.NoFall;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.InteractionHand;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import orbiter.compat.EntityCompat;
import orbiter.systems.combat.CombatEngine;
import orbiter.systems.combat.CombatRequest;

import java.util.Set;

public class MaceAssist extends Module {
    public enum TargetMode {
        Closest,
        Crosshair
    }

    public enum AimMode {
        Visible,
        Silent
    }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgTargeting = settings.createGroup("Targeting");
    private final SettingGroup sgElytra = settings.createGroup("Elytra Swap");
    private final SettingGroup sgAim = settings.createGroup("Aiming");
    private final SettingGroup sgHumanize = settings.createGroup("Humanization");

    private final Setting<AimMode> aimMode = sgAim.add(new EnumSetting.Builder<AimMode>()
        .name("aim-mode")
        .description("Visible = rotate client view. Silent = server-side only (anticheat risk).")
        .defaultValue(AimMode.Silent)
        .build()
    );

    private final Setting<Integer> priority = sgAim.add(new IntSetting.Builder()
        .name("priority")
        .description("Who wins when several combat modules want to aim at once.")
        .defaultValue(65)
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

    private final Setting<Double> range = sgGeneral.add(new DoubleSetting.Builder()
        .name("range")
        .description("Maximum targeting range for mace attacks.")
        .defaultValue(4.0)
        .min(1.0)
        .max(10.0)
        .sliderRange(1.0, 10.0)
        .build()
    );

    private final Setting<Boolean> onlyCrits = sgGeneral.add(new BoolSetting.Builder()
        .name("only-crits")
        .description("Only strike when a critical hit is possible.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> ignoreCooldown = sgGeneral.add(new BoolSetting.Builder()
        .name("ignore-cooldown")
        .description("Attack without waiting for the attack cooldown bar to reach 100%.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> smashOnly = sgGeneral.add(new BoolSetting.Builder()
        .name("smash-only")
        .description("Only strike while airborne, past min-fall-blocks, with no elytra out.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> ignoreWalls = sgGeneral.add(new BoolSetting.Builder()
        .name("ignore-walls")
        .description("Attack targets through blocks without requiring line of sight.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Double> minFallBlocks = sgGeneral.add(new DoubleSetting.Builder()
        .name("min-fall-blocks")
        .description("Minimum fall distance required before a smash attack is attempted.")
        .defaultValue(1.5)
        .min(1.5)
        .max(50.0)
        .sliderRange(1.5, 20.0)
        .visible(smashOnly::get)
        .build()
    );

    private final Setting<Boolean> autoEquip = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-equip")
        .description("Automatically swap to the mace when a target is in range and conditions are met.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> enableNoFall = sgGeneral.add(new BoolSetting.Builder()
        .name("enable-no-fall")
        .description("Turns on Meteor NoFall so smash attacks take no fall damage.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> ignoreFriends = sgGeneral.add(new BoolSetting.Builder()
        .name("ignore-friends")
        .description("Don't target friends.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Set<EntityType<?>>> entities = sgGeneral.add(new EntityTypeListSetting.Builder()
        .name("entities")
        .description("Which entity types to target. Empty targets all living entities.")
        .build()
    );

    private final Setting<TargetMode> targetMode = sgTargeting.add(new EnumSetting.Builder<TargetMode>()
        .name("target-mode")
        .description("How to select the target.")
        .defaultValue(TargetMode.Closest)
        .build()
    );

    private final Setting<Boolean> ignoreInvisibles = sgTargeting.add(new BoolSetting.Builder()
        .name("ignore-invisibles")
        .description("Don't target invisible entities.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> ignoreCreative = sgTargeting.add(new BoolSetting.Builder()
        .name("ignore-creative")
        .description("Don't target players in creative mode.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> elytraSwap = sgElytra.add(new BoolSetting.Builder()
        .name("elytra-swap")
        .description("Automatically swap Elytra and chestplate for critical hits on landing.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> swapTicks = sgElytra.add(new IntSetting.Builder()
        .name("swap-ticks")
        .description("Ticks before landing to swap Elytra to chestplate.")
        .defaultValue(3)
        .min(1)
        .max(10)
        .sliderRange(1, 10)
        .visible(elytraSwap::get)
        .build()
    );

    private LivingEntity target;
    private boolean wasAutoSwapped = false;
    private boolean weToggledNoFall = false;

    public MaceAssist() {
        super(Orbiter.CATEGORY_VANILLA, "mace-assist", "Auto-aim and strike with the Mace.");
    }

    @Override
    public void onActivate() {
        target = null;
        wasAutoSwapped = false;
        weToggledNoFall = false;
        if (enableNoFall.get()) toggleNoFall(true);
    }

    @Override
    public void onDeactivate() {
        restoreElytra();
        target = null;
        toggleNoFall(false);
    }

    private void toggleNoFall(boolean on) {
        Modules modules = Modules.get();
        if (modules == null) return;
        NoFall noFall = modules.get(NoFall.class);
        if (noFall == null) return;
        if (on && !noFall.isActive()) {
            noFall.toggle();
            weToggledNoFall = true;
        } else if (!on && weToggledNoFall && noFall.isActive()) {
            noFall.toggle();
            weToggledNoFall = false;
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.level == null) return;
        if (CombatEngine.get().isFrozen()) return;

        if (!isHoldingMace()) {
            if (autoEquip.get()) {
                target = findTarget();
                if (target != null) {
                    int maceSlot = findMaceSlot();
                    if (maceSlot != -1) {
                        InvUtils.swap(maceSlot, false);
                        return;
                    }
                }
            }
            target = null;
            restoreElytra();
            return;
        }

        target = findTarget();
        if (target == null) {
            restoreElytra();
            return;
        }

        boolean canCrit = canCriticalHit();

        handleElytraSwap(target, canCrit);

        LivingEntity attackTarget = target;
        Vec3 aimPoint = attackTarget.getBoundingBox().getCenter();
        CombatRequest.Mode mode = aimMode.get() == AimMode.Silent ? CombatRequest.Mode.Silent : CombatRequest.Mode.Visible;
        CombatEngine.get().submit(CombatRequest.rotation(this, priority.get(), aimPoint, mode, buildProfile(), () -> strike(attackTarget)));
    }

    private void strike(LivingEntity attackTarget) {
        if (!isActive() || CombatEngine.get().isFrozen()) return;
        if (attackTarget == null || !attackTarget.isAlive() || mc.player == null || mc.gameMode == null) return;
        if (!isHoldingMace()) return;

        if (smashOnly.get() && !canSmashAttack()) return;

        if (onlyCrits.get() && !canCriticalHit()) return;
        if (!ignoreCooldown.get() && mc.player.getAttackStrengthScale(0.5f) < 1) return;
        if (mc.player.getEyePosition().distanceToSqr(attackTarget.getBoundingBox().getCenter()) > range.get() * range.get()) return;

        mc.gameMode.attack(mc.player, attackTarget);
        EntityCompat.swingWithAttackAnimation(mc.player, InteractionHand.MAIN_HAND);
    }

    private CombatRequest.Profile buildProfile() {
        return new CombatRequest.Profile(aimSpeed.get(), aimDamping.get(), jitterYaw.get(), jitterPitch.get(), overshoot.get(), maxDegrees.get());
    }

    private boolean isHoldingMace() {
        return mc.player.getMainHandItem().is(Items.MACE);
    }

    private LivingEntity findTarget() {
        LivingEntity bestTarget = null;
        double bestScore = Double.MAX_VALUE;

        for (var entity : ((meteordevelopment.meteorclient.mixin.LevelAccessor) mc.level).meteor$getEntityLookup().getAll()) {
            if (!(entity instanceof LivingEntity living)) continue;
            if (!isValidTarget(living)) continue;

            double distSq = mc.player.distanceToSqr(living);
            if (distSq > range.get() * range.get()) continue;

            if (targetMode.get() == TargetMode.Closest) {
                if (distSq < bestScore) {
                    bestScore = distSq;
                    bestTarget = living;
                }
            } else if (targetMode.get() == TargetMode.Crosshair) {
                double angle = getAngleToEntity(living);
                if (angle < bestScore) {
                    bestScore = angle;
                    bestTarget = living;
                }
            }
        }

        return bestTarget;
    }

    private boolean isValidTarget(LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity.isSpectator()) return false;
        if (entity == mc.player) return false;
        if (!entity.isAttackable()) return false;

        if (entity instanceof Player player) {
            if (ignoreFriends.get() && !Friends.get().shouldAttack(player)) return false;
            if (ignoreCreative.get() && player.getAbilities().instabuild) return false;
        }

        if (!entities.get().isEmpty() && !entities.get().contains(entity.getType())) return false;

        if (ignoreInvisibles.get() && entity.isInvisible()) return false;

        if (!ignoreWalls.get()) {
            if (mc.level != null && mc.player != null) {
                var result = mc.level.clip(new net.minecraft.world.level.ClipContext(
                    mc.player.getEyePosition(),
                    entity.getBoundingBox().getCenter(),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE,
                    mc.player
                ));
                if (result.getType() != net.minecraft.world.phys.HitResult.Type.MISS) return false;
            }
        }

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
        return Math.acos(Math.clamp(dot, -1.0, 1.0));
    }

    private boolean canCriticalHit() {
        if (mc.player == null) return false;
        if (mc.player.onGround() || mc.player.onClimbable()) return false;
        if (mc.player.isInWater() || mc.player.isMobilityRestricted() || mc.player.isPassenger()) return false;
        if (mc.player.isSprinting()) return false;
        return mc.player.getDeltaMovement().y < -0.08;
    }

    private boolean canSmashAttack() {
        if (mc.player == null) return false;
        if (mc.player.onGround()) return false;
        if (mc.player.isFallFlying()) return false;
        double fallDist = mc.player.fallDistance;
        return fallDist >= minFallBlocks.get();
    }

    private int findMaceSlot() {
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getItem(i).is(Items.MACE)) {
                return i;
            }
        }
        return -1;
    }

    private void handleElytraSwap(LivingEntity target, boolean canCrit) {
        if (!elytraSwap.get()) return;

        ItemStack chestItem = mc.player.getItemBySlot(EquipmentSlot.CHEST);
        boolean hasElytraEquipped = chestItem.hasNonDefault(DataComponents.GLIDER);

        if (hasElytraEquipped && canCrit && mc.player.getDeltaMovement().y < -0.5) {
            if (willHitTargetSoon(target)) {
                int cpSlot = findChestplateSlot();
                if (cpSlot != -1) {
                    InvUtils.move().from(cpSlot).toArmor(2);
                    wasAutoSwapped = true;
                }
            }
        } else if (wasAutoSwapped) {
            if (!canCrit || mc.player.onGround() || mc.player.getDeltaMovement().y >= 0) {
                restoreElytra();
            } else if (!willHitTargetSoon(target)) {
                restoreElytra();
            }
        }
    }

    private boolean willHitTargetSoon(LivingEntity target) {
        Vec3 vel = mc.player.getDeltaMovement();
        Vec3 futurePos = new Vec3(mc.player.getX(), mc.player.getY(), mc.player.getZ()).add(vel.scale(swapTicks.get()));
        double futureDistSq = futurePos.distanceToSqr(target.getX(), target.getY(), target.getZ());
        double rangeSq = range.get() * range.get();
        return futureDistSq <= rangeSq * 1.5;
    }

    private void restoreElytra() {
        if (!wasAutoSwapped || mc.player == null) return;

        int elytra = findElytraSlot();
        if (elytra != -1) {
            InvUtils.move().from(elytra).toArmor(2);
        }

        wasAutoSwapped = false;
    }

    private int findChestplateSlot() {
        for (int i = 0; i < 36; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (stack.isEmpty()) continue;
            if (isChestplate(stack)) return i;
        }
        return -1;
    }

    private int findElytraSlot() {
        for (int i = 0; i < 36; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (stack.has(DataComponents.GLIDER)) return i;
        }
        return -1;
    }

    private boolean isChestplate(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.has(DataComponents.GLIDER)) return false;
        if (!stack.has(DataComponents.EQUIPPABLE)) return false;
        var equippable = stack.get(DataComponents.EQUIPPABLE);
        return equippable != null && equippable.slot() == EquipmentSlot.CHEST;
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        target = null;
        toggleNoFall(false);
        wasAutoSwapped = false;
    }
}
