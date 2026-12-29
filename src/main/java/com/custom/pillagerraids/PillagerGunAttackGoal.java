package com.custom.pillagerraids;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

public class PillagerGunAttackGoal extends Goal {
    private final Pillager pillager;
    private final double speedModifier;
    private final float attackRadiusSqr;

    private int seeTime;
    private int strafingTime = -1;
    private boolean strafingClockwise;
    private boolean strafingBackwards;

    private int reloadTicks = 0;
    private int nextShotDelay = 0;
    private int burstRemaining = 0;
    private boolean gunDrawn = false;

    public PillagerGunAttackGoal(Pillager pillager, double speedModifier, float attackRadius) {
        this.pillager = pillager;
        this.speedModifier = speedModifier;
        this.attackRadiusSqr = attackRadius * attackRadius;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        LivingEntity target = this.pillager.getTarget();
        return target != null
                && target.isAlive()
                && TaczCompat.isTaczGun(this.pillager.getMainHandItem());
    }

    @Override
    public boolean canContinueToUse() {
        return (this.canUse() || !this.pillager.getNavigation().isDone())
                && TaczCompat.isTaczGun(this.pillager.getMainHandItem());
    }

    @Override
    public void start() {
        super.start();
        this.pillager.setAggressive(true);
        if (!this.gunDrawn || !TaczCompat.hasCacheProperty(this.pillager)) {
            TaczCompat.initAndDraw(this.pillager);
            this.gunDrawn = true;
        }
    }

    @Override
    public void stop() {
        super.stop();
        this.pillager.setAggressive(false);
        this.seeTime = 0;
        this.nextShotDelay = 0;
        this.burstRemaining = 0;
        TaczCompat.setAiming(this.pillager, false);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        LivingEntity target = this.pillager.getTarget();
        if (target == null || !target.isAlive()) {
            return;
        }

        ItemStack gunStack = this.pillager.getMainHandItem();
        if (!TaczCompat.isTaczGun(gunStack)) {
            return;
        }

        if (!this.gunDrawn || !TaczCompat.hasCacheProperty(this.pillager)) {
            TaczCompat.initAndDraw(this.pillager);
            this.gunDrawn = true;
            return;
        }

        double distSqr = this.pillager.distanceToSqr(target.getX(), target.getY(), target.getZ());
        boolean canSee = this.pillager.getSensing().hasLineOfSight(target);

        if (canSee) {
            ++this.seeTime;
        } else {
            this.seeTime = 0;
        }

        if (distSqr <= (double) this.attackRadiusSqr && this.seeTime >= 10) {
            this.pillager.getNavigation().stop();
            ++this.strafingTime;
        } else {
            this.pillager.getNavigation().moveTo(target, this.speedModifier);
            this.strafingTime = -1;
        }

        if (this.strafingTime >= 20) {
            if (this.pillager.getRandom().nextFloat() < 0.3F) {
                this.strafingClockwise = !this.strafingClockwise;
            }
            if (this.pillager.getRandom().nextFloat() < 0.3F) {
                this.strafingBackwards = !this.strafingBackwards;
            }
            this.strafingTime = 0;
        }

        if (this.strafingTime > -1) {
            if (distSqr > (double) (this.attackRadiusSqr * 0.70F)) {
                this.strafingBackwards = false;
            } else if (distSqr < (double) (this.attackRadiusSqr * 0.12F)) {
                this.strafingBackwards = true;
            }
            this.pillager.getMoveControl().strafe(
                    this.strafingBackwards ? -0.55F : 0.55F,
                    this.strafingClockwise ? 0.55F : -0.55F
            );
            this.pillager.lookAt(target, 30.0F, 30.0F);
        } else {
            this.pillager.getLookControl().setLookAt(target, 30.0F, 30.0F);
        }

        if (this.reloadTicks > 0) {
            --this.reloadTicks;
            TaczCompat.setAiming(this.pillager, false);
            if (this.reloadTicks == 0) {
                TaczCompat.refillGun(gunStack);
            }
            return;
        }

        if (this.nextShotDelay > 0) {
            --this.nextShotDelay;
            return;
        }

        if (!canSee || distSqr > (double) (this.attackRadiusSqr * 1.15F)) {
            TaczCompat.setAiming(this.pillager, false);
            return;
        }

        if (TaczCompat.getDrawCooldown(this.pillager) > 0L || TaczCompat.isBolting(this.pillager)) {
            return;
        }

        if (!TaczCompat.hasAmmoLoaded(gunStack)) {
            this.reloadTicks = 50;
            return;
        }

        if (TaczCompat.getShootCooldown(this.pillager) > 0L) {
            return;
        }

        this.pillager.setSprinting(false);
        TaczCompat.setAiming(this.pillager, true);

        Vec3 eyePos = this.pillager.getEyePosition();
        double dx = target.getX() - eyePos.x;
        double dy = target.getY(0.55D) - eyePos.y;
        double dz = target.getZ() - eyePos.z;
        double horizDist = Math.sqrt(dx * dx + dz * dz);

        float spreadYaw = (this.pillager.getRandom().nextFloat() - 0.5F) * 4.5F;
        float spreadPitch = (this.pillager.getRandom().nextFloat() - 0.5F) * 3.5F;

        float yaw = (float) (Mth.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F + spreadYaw;
        float pitch = (float) (-(Mth.atan2(dy, horizDist) * (180.0D / Math.PI))) + spreadPitch;

        this.pillager.setYRot(yaw);
        this.pillager.setYHeadRot(yaw);
        this.pillager.setXRot(pitch);

        String result = TaczCompat.shoot(this.pillager, pitch, yaw);
        switch (result) {
            case "SUCCESS" -> applyFiringCadence(gunStack);
            case "NEED_BOLT" -> {
                TaczCompat.bolt(this.pillager);
                this.nextShotDelay = 12;
            }
            case "NO_AMMO" -> this.reloadTicks = 50;
            case "NOT_DRAW" -> {
                TaczCompat.drawGun(this.pillager);
                this.nextShotDelay = 10;
            }
            case "OVERHEATED" -> {
                TaczCompat.resetHeat(gunStack);
                this.nextShotDelay = 30;
            }
            default -> this.nextShotDelay = 4;
        }
    }

    private void applyFiringCadence(ItemStack gunStack) {
        ResourceLocation gunId = TaczCompat.getGunId(gunStack);
        String type = TaczCompat.getGunType(gunId);

        if ("smg".equalsIgnoreCase(type) || "rifle".equalsIgnoreCase(type)) {
            if (this.burstRemaining <= 0) {
                this.burstRemaining = 2 + this.pillager.getRandom().nextInt(3);
            }
            --this.burstRemaining;
            if (this.burstRemaining > 0) {
                this.nextShotDelay = 3;
            } else {
                this.nextShotDelay = 16 + this.pillager.getRandom().nextInt(12);
            }
        } else {
            // pistol
            this.nextShotDelay = 11 + this.pillager.getRandom().nextInt(8);
        }
    }
}
