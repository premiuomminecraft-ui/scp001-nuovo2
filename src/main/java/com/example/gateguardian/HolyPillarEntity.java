package com.example.gateguardian;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/** Pilastro di luce: cerchio di avviso, poi colonna e colpo. */
public class HolyPillarEntity extends Entity {
    public static final int ACTIVE_TIME = 18;

    private static final EntityDataAccessor<Integer> DELAY =
            SynchedEntityData.defineId(HolyPillarEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> RADIUS =
            SynchedEntityData.defineId(HolyPillarEntity.class, EntityDataSerializers.FLOAT);

    private LivingEntity owner;
    private float damage = 8F;

    public HolyPillarEntity(EntityType<? extends HolyPillarEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    public static void spawn(Level level, LivingEntity owner, double x, double y, double z,
                             int delay, float radius, float damage) {
        HolyPillarEntity pillar = new HolyPillarEntity(GateGuardianMod.PILLAR.get(), level);
        pillar.setPos(x, y, z);
        pillar.owner = owner;
        pillar.damage = damage;
        pillar.entityData.set(DELAY, delay);
        pillar.entityData.set(RADIUS, radius);
        level.addFreshEntity(pillar);
    }

    public int getDelay() { return entityData.get(DELAY); }
    public float getRadius() { return entityData.get(RADIUS); }

    @Override
    protected void defineSynchedData() {
        entityData.define(DELAY, 20);
        entityData.define(RADIUS, 2F);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (tickCount == getDelay()) strike();
        if (tickCount > getDelay() + ACTIVE_TIME) discard();
    }

    private void strike() {
        level().playSound(null, blockPosition(), SoundEvents.FIRECHARGE_USE,
                SoundSource.HOSTILE, 1.5F, 0.6F);
        float r = getRadius();
        AABB area = new AABB(getX() - r, getY() - 1, getZ() - r,
                getX() + r, getY() + 14, getZ() + r);
        for (LivingEntity entity : level().getEntitiesOfClass(LivingEntity.class, area)) {
            double dx = entity.getX() - getX();
            double dz = entity.getZ() - getZ();
            if (entity == owner || dx * dx + dz * dz > r * r) continue;
            if (entity instanceof Player player
                    && (player.isCreative() || player.isSpectator())) continue;
            if (entity.hurt(source(), damage)) entity.setSecondsOnFire(4);
        }
        if (level() instanceof net.minecraft.server.level.ServerLevel server) {
            server.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 0.5, getZ(),
                    6, r * 0.5, 0.3, r * 0.5, 0);
        }
    }

    private DamageSource source() {
        if (owner instanceof Player player) return damageSources().playerAttack(player);
        if (owner != null) return damageSources().mobAttack(owner);
        return damageSources().magic();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) { }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) { }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) { return distance < 12544; }

    @Override
    public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(6, 40, 6); }

    @Override
    public boolean isPickable() { return false; }
}
