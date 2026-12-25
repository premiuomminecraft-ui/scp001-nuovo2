package com.example.gateguardian;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * SCP-001 "The Gate Guardian".
 *
 * Macchina a stati autoritativa sul server:
 *   PHASE_1 (dormiente, sei ali lente, non attacca)
 *   PHASE_2 (Divine Judgment: sei ali spiegate, onda di energia divina)
 *   PHASE_3 (Wrath of Eden: ali in fiamme, onde multiple, distruzione)
 */
public class GateGuardianEntity extends Monster {

    // ------------------------------------------------------------ STATI
    public static final int IDLE = 0;
    public static final int SWEEP = 1;
    public static final int CLEAVE = 2;
    public static final int DASH = 3;
    public static final int PILLARS = 4;
    public static final int DIVINE_JUDGMENT = 5;
    public static final int WRATH_OF_EDEN = 6;
    public static final int TRANSITION = 7;
    public static final int AWAKENING = 8;

    public static final int AWAKEN_END = 60;
    public static final int WINGS_SPREAD_END = 90;

    public static final int JUDGMENT_CHARGE = 40;
    public static final int JUDGMENT_WAVES = 3;
    public static final float JUDGMENT_RADIUS = 26F;

    public static final int WRATH_CHARGE = 90;
    public static final int WRATH_STRIKE = 100;
    public static final float WRATH_RADIUS = 36F;
    public static final int WRATH_END = 190;

    public static final float BEAM_LENGTH = 26F;
    public static final int[] RING_STARTS = {60, 74, 88};
    public static final float RING_SPEED = 0.75F;
    public static final float RING_MAX = 28F;
    public static final int DEATH_DURATION = 110;

    private static final EntityDataAccessor<Integer> DATA_PHASE =
            SynchedEntityData.defineId(GateGuardianEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_ATTACK =
            SynchedEntityData.defineId(GateGuardianEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_AWAKE =
            SynchedEntityData.defineId(GateGuardianEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_WINGS_SPREAD =
            SynchedEntityData.defineId(GateGuardianEntity.class, EntityDataSerializers.BOOLEAN);

    private final ServerBossEvent bossEvent = new ServerBossEvent(
            Component.translatable("entity.gateguardian.gate_guardian"),
            BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.NOTCHED_12);

    public int attackTime;
    private int cooldown = 60;
    private int lastAttack = IDLE;
    private int nextPhase = 2;
    private int judgmentCooldown;
    private int wrathCooldown;
    private float lockedYaw;
    private Vec3 dashDirection = Vec3.ZERO;
    private int idleTicks;

    public GateGuardianEntity(EntityType<? extends GateGuardianEntity> type, Level level) {
        super(type, level);
        this.xpReward = 800;
        this.setMaxUpStep(1.5F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 700)
                .add(Attributes.ATTACK_DAMAGE, 16)
                .add(Attributes.ARMOR, 14)
                .add(Attributes.MOVEMENT_SPEED, 0.32)
                .add(Attributes.FOLLOW_RANGE, 72)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1);
    }

    @Override
    protected void registerGoals() {
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2,
                new NearestAttackableTargetGoal<>(this, Player.class, false));
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_PHASE, 1);
        this.entityData.define(DATA_ATTACK, IDLE);
        this.entityData.define(DATA_AWAKE, false);
        this.entityData.define(DATA_WINGS_SPREAD, false);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_ATTACK.equals(key)) this.attackTime = 0;
    }

    public int getPhase() { return this.entityData.get(DATA_PHASE); }
    public int getAttack() { return this.entityData.get(DATA_ATTACK); }
    public boolean isAwake() { return this.entityData.get(DATA_AWAKE); }
    public boolean wingsSpread() { return this.entityData.get(DATA_WINGS_SPREAD); }

    private void setAttack(int attack) {
        this.entityData.set(DATA_ATTACK, attack);
        this.attackTime = 0;
    }

    private void setPhase(int phase) {
        this.entityData.set(DATA_PHASE, phase);
        this.setNoGravity(phase >= 2);
        boolean wrath = phase == 3;
        this.entityData.set(DATA_WINGS_SPREAD, phase >= 2);
        this.bossEvent.setColor(wrath ? BossEvent.BossBarColor.RED
                : phase == 2 ? BossEvent.BossBarColor.YELLOW : BossEvent.BossBarColor.WHITE);
        this.bossEvent.setDarkenScreen(wrath);
        this.bossEvent.setCreateWorldFog(wrath);
    }

    public int phaseColor() {
        return switch (getPhase()) {
            case 2 -> 0xFFB93C;
            case 3 -> 0xFF5A18;
            default -> 0xFFE8B060;
        };
    }

    public static double beamAngle(float time, int index) {
        return Math.toRadians(time * 0.9F + index * 90F);
    }

    // --------------------------------------------------------------- TICK

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) return;
        if (getAttack() != IDLE) attackTime++;
        int count = isAwake() ? getPhase() + 1 : 1;
        for (int i = 0; i < count; i++) {
            ParticleOptions particle = getPhase() == 3 ? ParticleTypes.FLAME
                    : getPhase() == 2 ? ParticleTypes.END_ROD : ParticleTypes.ENCHANT;
            level().addParticle(particle,
                    getRandomX(1.8), getY() + random.nextDouble() * 6.2, getRandomZ(1.8),
                    0, 0.02, 0);
        }
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        bossEvent.setProgress(getHealth() / getMaxHealth());
        if (judgmentCooldown > 0) judgmentCooldown--;
        if (wrathCooldown > 0) wrathCooldown--;

        if (getAttack() != TRANSITION) {
            float ratio = getHealth() / getMaxHealth();
            double two = GuardianConfig.PHASE_ONE_THRESHOLD.get();
            double three = GuardianConfig.PHASE_TWO_THRESHOLD.get();
            int wanted = ratio > two ? 1 : ratio > three ? 2 : 3;
            if (wanted > getPhase()) {
                nextPhase = getPhase() + 1;
                setAttack(TRANSITION);
            }
        }

        LivingEntity target = getTarget();
        if (getAttack() != IDLE) {
            attackTime++;
            tickAttack(target);
            return;
        }

        if (!isAwake()) {
            tickDormant();
            return;
        }

        if (target == null || !target.isAlive()) {
            if (getPhase() >= 2) setDeltaMovement(getDeltaMovement().scale(0.8));
            return;
        }

        moveAround(target);
        if (getPhase() == 1 && tickCount % 30 == 0) approach(target);
        if (getPhase() == 3 && tickCount % 30 == 0) {
            spawnPillar(target.getX() + random.nextGaussian() * 6,
                    target.getZ() + random.nextGaussian() * 6, target.getY(), 28, 2.2F, 9F);
        }
        if (--cooldown <= 0) chooseAttack(target);
    }

    /** Fase 1: immobile, ali lente, osserva chi si avvicina. */
    private void tickDormant() {
        idleTicks++;
        setDeltaMovement(getDeltaMovement().scale(0.6));
        getNavigation().stop();

        LivingEntity nearest = level().getNearestPlayer(this, 40);
        if (nearest != null) face(nearest, 2F);
        else if (idleTicks % 200 == 0) setYRot(random.nextFloat() * 360F);

        if (idleTicks == 40) {
            title("SCP-001", "Il Guardiano del Cancello", ChatFormatting.GOLD);
            sound(SoundEvents.BELL_RESONATE, 0.6F);
        }
    }

    /** Si risveglia: quando viene colpito. */
    public void awaken(LivingEntity cause) {
        if (isAwake()) {
            if (cause != null) setTarget(cause);
            return;
        }
        this.entityData.set(DATA_AWAKE, true);
        if (cause != null) setTarget(cause);
        setAttack(AWAKENING);
        title("SI \u00C8 SVEGLIATO", "Non guardare la sua spada", ChatFormatting.GOLD);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return super.hurt(source, amount);
        }
        if (getAttack() == TRANSITION || source.getEntity() == this) return false;
        Entity attacker = source.getEntity();
        if (!isAwake() && attacker instanceof LivingEntity living) {
            awaken(living);
            return super.hurt(source, Math.min(amount, 40F));
        }
        return super.hurt(source, Math.min(amount, 45F));
    }

    // -------------------------------------------------------- MOVIMENTO

    private void moveAround(LivingEntity target) {
        face(target, 12F);
        if (getPhase() == 1) {
            getNavigation().stop();
            return;
        }
        getNavigation().stop();
        double angle = tickCount * 0.03;
        Vec3 goal = target.position().add(Math.cos(angle) * 5.5, 1.8, Math.sin(angle) * 5.5);
        Vec3 velocity = goal.subtract(position()).scale(0.08);
        if (velocity.length() > 0.4) velocity = velocity.normalize().scale(0.4);
        setDeltaMovement(getDeltaMovement().lerp(velocity, 0.2));
    }

    private void approach(LivingEntity target) {
        if (distanceTo(target) > 4.5F) getNavigation().moveTo(target, 1.15);
    }

    private void chooseAttack(LivingEntity target) {
        List<Integer> options = new ArrayList<>();
        options.add(CLEAVE);
        if (distanceTo(target) < 9F) {
            options.add(SWEEP);
            options.add(SWEEP);
        }
        if (getPhase() >= 2) {
            options.add(DASH);
            options.add(PILLARS);
            if (judgmentCooldown <= 0) options.add(DIVINE_JUDGMENT);
        }
        if (getPhase() == 3 && wrathCooldown <= 0) options.add(WRATH_OF_EDEN);

        if (options.stream().anyMatch(a -> a != lastAttack)) {
            options.removeIf(a -> a == lastAttack);
        }
        lastAttack = options.get(random.nextInt(options.size()));
        getNavigation().stop();
        setAttack(lastAttack);
    }

    private void finishAttack() {
        setAttack(IDLE);
        attackTime = 0;
        cooldown = switch (getPhase()) {
            case 2 -> 26;
            case 3 -> 16;
            default -> 40;
        };
    }

    // --------------------------------------------------------- ATTACCHI

    private void tickAttack(LivingEntity target) {
        if (getPhase() >= 2 && getAttack() != DASH) {
            setDeltaMovement(getDeltaMovement().scale(0.8));
        }
        switch (getAttack()) {
            case AWAKENING -> tickAwakening();
            case SWEEP -> tickSweep(target);
            case CLEAVE -> tickCleave(target);
            case DASH -> tickDash(target);
            case PILLARS -> tickPillars(target);
            case DIVINE_JUDGMENT -> tickJudgment();
            case WRATH_OF_EDEN -> tickWrath();
            case TRANSITION -> tickTransition();
            default -> finishAttack();
        }
    }

    /** Apertura delle sei ali al risveglio. */
    private void tickAwakening() {
        getNavigation().stop();
        if (attackTime == 1) sound(SoundEvents.WARDEN_HEARTBEAT, 0.6F);
        if (attackTime == AWAKEN_END) {
            sound(SoundEvents.GENERIC_EXPLODE, 0.5F);
            fx(ParticleTypes.FLASH, getX(), getY() + 3, getZ(), 2, 1, 1, 1, 0);
            fx(ParticleTypes.END_ROD, getX(), getY() + 3, getZ(), 160, 0.6, 1.2, 0.6, 0.4);
            for (LivingEntity entity : victims(10)) {
                damage(entity, 8F, 2);
                entity.knockback(2.2, getX() - entity.getX(), getZ() - entity.getZ());
            }
        }
        if (attackTime >= WINGS_SPREAD_END) finishAttack();
    }

    private void tickSweep(LivingEntity target) {
        if (attackTime == 1) sound(SoundEvents.BLAZE_SHOOT, 0.5F);
        if (target != null && attackTime < 12) {
            face(target, 15F);
            if (distanceTo(target) > 4F) {
                Vec3 push = target.position().subtract(position()).normalize().scale(0.25);
                setDeltaMovement(push.x, getDeltaMovement().y, push.z);
            }
        }
        if (attackTime == 14 || (getPhase() >= 2 && attackTime == 24)) sweepHit();
        if (attackTime >= 36) finishAttack();
    }

    private void sweepHit() {
        Vec3 forward = Vec3.directionFromRotation(0, getYRot());
        sound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.5F);
        sound(SoundEvents.FIRECHARGE_USE, 0.7F);
        for (int deg = -70; deg <= 70; deg += 5) {
            Vec3 dir = Vec3.directionFromRotation(0, getYRot() + deg);
            for (double r = 3; r <= 8; r += 1.3) {
                fx(getPhase() == 3 ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME,
                        getX() + dir.x * r, getY() + 1.4, getZ() + dir.z * r,
                        2, 0.1, 0.2, 0.1, 0.03);
            }
        }
        for (LivingEntity entity : victims(8.5)) {
            Vec3 to = entity.position().subtract(position()).multiply(1, 0, 1);
            boolean inside = to.length() < 8.5 && Math.abs(entity.getY() - getY()) < 5;
            if (inside && (to.length() < 1.5 || to.normalize().dot(forward) > 0.34)) {
                damage(entity, melee(), 4);
                entity.knockback(1.2, getX() - entity.getX(), getZ() - entity.getZ());
            }
        }
    }

    /** Colpo pesante dall'alto. */
    private void tickCleave(LivingEntity target) {
        if (target != null && attackTime < 18) face(target, 12F);
        if (attackTime == 1) sound(SoundEvents.RESPAWN_ANCHOR_CHARGE, 0.5F);
        if (attackTime == 20) {
            sound(SoundEvents.ANVIL_LAND, 0.6F);
            Vec3 from = getEyePosition();
            Vec3 to = target == null ? from.add(0, -3, 0) : target.position();
            for (double d = 0; d < 6; d += 0.35) {
                Vec3 point = from.lerp(to, d / 6);
                fx(ParticleTypes.LAVA, point.x, point.y, point.z, 1, 0.1, 0.1, 0.1, 0);
            }
            for (LivingEntity entity : victims(6)) {
                if (entity.getY() > getY() + 6) continue;
                damage(entity, melee() * 1.2F, 5);
                entity.knockback(1.0, getX() - entity.getX(), getZ() - entity.getZ());
            }
        }
        if (attackTime >= 42) finishAttack();
    }

    private void tickDash(LivingEntity target) {
        if (attackTime == 1) sound(SoundEvents.RESPAWN_ANCHOR_CHARGE, 0.5F);
        if (attackTime <= 14) {
            setDeltaMovement(getDeltaMovement().scale(0.6));
            if (target != null) {
                face(target, 25F);
                dashDirection = target.position().subtract(position()).normalize();
            }
        }
        if (attackTime >= 6 && attackTime < 20) {
            for (int i = 0; i < 20; i++) {
                Vec3 p = position().add(dashDirection.scale(i));
                fx(ParticleTypes.END_ROD, p.x, p.y + 1, p.z, 1, 0.1, 0.1, 0.1, 0);
            }
        }
        if (attackTime == 20) sound(SoundEvents.TRIDENT_THUNDER, 1.2F);
        if (attackTime >= 20 && attackTime < 33) {
            setDeltaMovement(dashDirection.scale(1.45));
            fx(getPhase() == 3 ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME,
                    getX(), getY() + 2, getZ(), 25, 0.7, 1.5, 0.7, 0.05);
            for (LivingEntity entity : victims(1.8)) {
                damage(entity, 18F, 5);
                entity.knockback(1.5, -dashDirection.x, -dashDirection.z);
            }
        }
        if (attackTime >= 33) setDeltaMovement(getDeltaMovement().scale(0.5));
        if (attackTime >= 46) finishAttack();
    }

    private void tickPillars(LivingEntity target) {
        if (target != null) face(target, 8F);
        if (attackTime == 1) sound(SoundEvents.BELL_RESONATE, 0.8F);
        if (attackTime >= 15 && attackTime <= 75 && attackTime % 8 == 0) {
            for (Player player : level().players()) {
                if (player.isAlive() && !player.isCreative() && !player.isSpectator()
                        && distanceTo(player) < 44F) {
                    spawnPillar(player.getX(), player.getZ(), player.getY(), 26, 2.6F, 13F);
                }
            }
            for (int i = 0; i < getPhase() * 2; i++) {
                spawnPillar(getX() + (random.nextDouble() - 0.5) * 34,
                        getZ() + (random.nextDouble() - 0.5) * 34, getY(), 26, 2.6F, 13F);
            }
        }
        if (attackTime >= 95) finishAttack();
    }

    // ---------------------------------------------- ABILITA' FASE 2

    /** DIVINE JUDGMENT: si carica, poi tre onde di energia divina concentriche. */
    private void tickJudgment() {
        getNavigation().stop();
        setDeltaMovement(getDeltaMovement().scale(0.85));

        if (attackTime == 1) {
            title("DIVINE JUDGMENT", "Lascia l'area", ChatFormatting.YELLOW);
            sound(SoundEvents.BEACON_ACTIVATE, 0.5F);
        }
        if (attackTime == JUDGMENT_CHARGE) {
            sound(SoundEvents.WARDEN_SONIC_BOOM, 0.8F);
            sound(SoundEvents.LIGHTNING_BOLT_THUNDER, 0.6F);
            fx(ParticleTypes.FLASH, getX(), getY() + 3, getZ(), 3, 1, 1, 1, 0);
        }

        int phase = attackTime - JUDGMENT_CHARGE;
        if (phase >= 0 && phase < JUDGMENT_WAVES * 12 + 30) {
            int wave = phase / 12;
            float progress = (phase % 12) / 12F;
            float radius = progress * JUDGMENT_RADIUS;

            for (int i = 0; i < 40; i++) {
                double angle = i * Math.PI / 20;
                fx(i % 2 == 0 ? ParticleTypes.END_ROD : ParticleTypes.SOUL_FIRE_FLAME,
                        getX() + Math.cos(angle) * radius, getY() + 0.4,
                        getZ() + Math.sin(angle) * radius, 1, 0, 0.05, 0, 0.01);
            }
            if (wave == 0) {
                for (LivingEntity entity : victims(JUDGMENT_RADIUS)) {
                    if (entity == this || !entity.isAlive()) continue;
                    if (entity instanceof Player player
                            && (player.isCreative() || player.isSpectator())) continue;
                    double distance = entity.position().distanceTo(position());
                    if (Math.abs(distance - radius) < 1.6 && entity.getY() < getY() + 6) {
                        damage(entity, 20F, 3);
                        entity.push(0, 0.35, 0);
                        entity.hurtMarked = true;
                    }
                }
            } else {
                for (LivingEntity entity : victims(JUDGMENT_RADIUS)) {
                    if (entity instanceof Player || entity == this) continue;
                    double distance = entity.position().distanceTo(position());
                    if (Math.abs(distance - radius) < 1.6) damage(entity, 26F, 4);
                }
            }
        }

        if (attackTime >= JUDGMENT_CHARGE + JUDGMENT_WAVES * 12 + 40) {
            judgmentCooldown = GuardianConfig.JUDGMENT_COOLDOWN.get() * 20;
            finishAttack();
        }
    }

    // ---------------------------------------------- ABILITA' FASE 3

    /** WRATH OF EDEN: carica, risucchia, anelli d'urto, raggi e distruzione. */
    private void tickWrath() {
        getNavigation().stop();
        setDeltaMovement(getDeltaMovement().scale(0.85));

        if (attackTime == 1) {
            title("WRATH OF EDEN", "Non c'\u00E8 rifugio", ChatFormatting.RED);
            sound(SoundEvents.WITHER_SPAWN, 0.6F);
        }
        if (attackTime < WRATH_CHARGE) {
            double radius = 7 * (1 - attackTime / (float) WRATH_CHARGE) + 1.5;
            for (int i = 0; i < 14; i++) {
                double a = i * Math.PI / 7 + attackTime * 0.2;
                fx(ParticleTypes.SOUL_FIRE_FLAME, getX() + Math.cos(a) * radius,
                        getY() + 2 + attackTime * 0.05, getZ() + Math.sin(a) * radius,
                        2, 0, 0, 0, 0.01);
            }
            for (LivingEntity entity : victims(20)) {
                if (!(entity instanceof Player player) || player.isCreative()
                        || player.isSpectator()) continue;
                Vec3 pull = position().subtract(entity.position()).multiply(1, 0, 1);
                if (pull.length() > 5) {
                    pull = pull.normalize().scale(0.05);
                    entity.push(pull.x, 0, pull.z);
                    entity.hurtMarked = true;
                }
            }
        }
        if (attackTime == WRATH_CHARGE) {
            sound(SoundEvents.GENERIC_EXPLODE, 1.0F);
            sound(SoundEvents.LIGHTNING_BOLT_THUNDER, 0.8F);
            fx(ParticleTypes.EXPLOSION_EMITTER, getX(), getY() + 3, getZ(), 4, 2, 1, 2, 0);
        }

        for (int start : RING_STARTS) {
            if (attackTime == start) sound(SoundEvents.GENERIC_EXPLODE, 0.6F);
            float radius = (attackTime - start) * RING_SPEED;
            if (attackTime < start || radius > RING_MAX) continue;
            for (int i = 0; i < 48; i++) {
                double a = i * Math.PI / 24;
                fx(ParticleTypes.FLAME, getX() + Math.cos(a) * radius, getY() + 0.2,
                        getZ() + Math.sin(a) * radius, 1, 0, 0.08, 0, 0.02);
            }
            for (LivingEntity entity : victims(RING_MAX)) {
                double dx = entity.getX() - getX();
                double dz = entity.getZ() - getZ();
                double height = entity.getY() - getY();
                if (Math.abs(Math.sqrt(dx * dx + dz * dz) - radius) < 0.9
                        && height < 0.9 && height > -3.5) {
                    damage(entity, 22F, 4);
                }
            }
        }

        if (attackTime == WRATH_STRIKE) sculptTerrain();

        if (attackTime >= WRATH_END) {
            wrathCooldown = GuardianConfig.WRATH_COOLDOWN.get() * 20;
            finishAttack();
        }
    }

    /** Scava una conca e incendia il bordo: solo dove il gioco lo consente. */
    private void sculptTerrain() {
        if (!(level() instanceof ServerLevel server)) return;
        int r = 7;
        BlockPos center = blockPosition();
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                for (int y = -2; y <= 1; y++) {
                    BlockPos pos = center.offset(x, y, z);
                    double distance = Math.sqrt(x * x + z * z);
                    if (distance > r || level().isEmptyBlock(pos)) continue;
                    if (level().getBlockState(pos).getDestroySpeed(level(), pos) < 0) continue;
                    if (distance > r - 1.5 && y >= 0) {
                        if (level().getBlockState(pos.above()).isAir()) {
                            server.setBlockAndUpdate(pos.above(),
                                    net.minecraft.world.level.block.Blocks.FIRE.defaultBlockState());
                        }
                    } else if (y < 0 || distance < r - 2.5) {
                        server.removeBlock(pos, false);
                    }
                }
            }
        }
        for (LivingEntity entity : victims(9)) {
            damage(entity, 30F, 6);
        }
    }

    private void tickTransition() {
        getNavigation().stop();
        setDeltaMovement(getDeltaMovement().scale(0.9));
        if (attackTime == 1) {
            sound(SoundEvents.WITHER_SPAWN, 0.6F);
            if (nextPhase == 2) {
                title("FASE II", "Divine Judgment", ChatFormatting.GOLD);
            } else {
                title("FASE III", "Wrath of Eden", ChatFormatting.DARK_RED);
            }
        }
        if (attackTime < 60) {
            double radius = 5 - attackTime * 0.06;
            for (int i = 0; i < 8; i++) {
                double a = attackTime * 0.35 + i * Math.PI / 4;
                fx(nextPhase == 3 ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME,
                        getX() + Math.cos(a) * radius, getY() + attackTime * 0.12,
                        getZ() + Math.sin(a) * radius, 3, 0.05, 0.05, 0.05, 0.01);
            }
        }
        if (attackTime == 60) {
            setPhase(nextPhase);
            sound(SoundEvents.LIGHTNING_BOLT_THUNDER, 0.8F);
            sound(SoundEvents.GENERIC_EXPLODE, 0.6F);
            fx(ParticleTypes.FLASH, getX(), getY() + 3, getZ(), 4, 1, 1, 1, 0);
            fx(ParticleTypes.END_ROD, getX(), getY() + 3, getZ(), 320, 0.6, 1.2, 0.6, 0.7);
            for (LivingEntity entity : victims(14)) {
                damage(entity, 10F, 3);
                entity.knockback(2.5, getX() - entity.getX(), getZ() - entity.getZ());
            }
        }
        if (attackTime >= 90) finishAttack();
    }

    // ------------------------------------------------------------ UTILITY

    private float melee() {
        return (float) GuardianConfig.MELEE_DAMAGE.get();
    }

    private void face(LivingEntity target, float maxTurn) {
        double dx = target.getX() - getX();
        double dz = target.getZ() - getZ();
        float wanted = (float) Math.toDegrees(Mth.atan2(dz, dx)) - 90F;
        float yaw = Mth.approachDegrees(getYRot(), wanted, maxTurn);
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = yaw;
    }

    private List<LivingEntity> victims(double range) {
        AABB area = getBoundingBox().inflate(range);
        return level().getEntitiesOfClass(LivingEntity.class, area,
                e -> e != this && e.isAlive() && !(e instanceof GateGuardianEntity));
    }

    private void damage(LivingEntity entity, float amount, int fireSeconds) {
        if (entity.hurt(damageSources().mobAttack(this), amount)) {
            entity.setSecondsOnFire(fireSeconds);
        }
    }

    private void spawnPillar(double x, double z, double y, int delay, float radius, float dmg) {
        HolyPillarEntity.spawn(level(), this, x, groundY(x, y, z), z, delay, radius, dmg);
    }

    private double groundY(double x, double y, double z) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(
                Mth.floor(x), Mth.floor(y) + 3, Mth.floor(z));
        for (int i = 0; i < 18; i++) {
            if (!level().getBlockState(pos).getCollisionShape(level(), pos).isEmpty()) {
                return pos.getY() + 1;
            }
            pos.move(0, -1, 0);
        }
        return y;
    }

    private void fx(ParticleOptions particle, double x, double y, double z,
                    int count, double dx, double dy, double dz, double speed) {
        if (level() instanceof ServerLevel server) {
            for (ServerPlayer player : server.players()) {
                server.sendParticles(player, particle, true, x, y, z, count, dx, dy, dz, speed);
            }
        }
    }

    private void sound(SoundEvent sound, float pitch) {
        level().playSound(null, blockPosition(), sound, getSoundSource(), 5F, pitch);
    }

    private void title(String title, String subtitle, ChatFormatting color) {
        if (!(level() instanceof ServerLevel server)) return;
        for (ServerPlayer player : server.players()) {
            if (distanceTo(player) > 72F) continue;
            player.connection.send(new ClientboundSetTitlesAnimationPacket(10, 45, 15));
            player.connection.send(new ClientboundSetSubtitleTextPacket(
                    Component.literal(subtitle).withStyle(ChatFormatting.WHITE)));
            player.connection.send(new ClientboundSetTitleTextPacket(
                    Component.literal(title).withStyle(color, ChatFormatting.BOLD)));
        }
    }

    // ------------------------------------------------------- MORTE / NBT

    @Override
    protected void tickDeath() {
        deathTime++;
        setDeltaMovement(0, 0.04, 0);
        if (level().isClientSide) return;
        bossEvent.setProgress(0);
        if (deathTime == 1) {
            setAttack(IDLE);
            title("IL CANCELLO \u00C8 APERTO", "", ChatFormatting.GOLD);
            sound(SoundEvents.BELL_RESONATE, 0.5F);
        }
        if (deathTime % 10 == 0) sound(SoundEvents.BEACON_DEACTIVATE, 0.5F + deathTime / 100F);
        fx(ParticleTypes.END_ROD, getX(), getY() + 3, getZ(),
                4 + deathTime / 6, 0.6, 1.5, 0.6, 0.12);
        if (deathTime >= DEATH_DURATION && !isRemoved()) {
            sound(SoundEvents.LIGHTNING_BOLT_THUNDER, 0.5F);
            fx(ParticleTypes.EXPLOSION_EMITTER, getX(), getY() + 3, getZ(), 3, 1, 1, 1, 0);
            fx(ParticleTypes.END_ROD, getX(), getY() + 3, getZ(), 450, 0.5, 1, 0.5, 0.8);
            remove(Entity.RemovalReason.KILLED);
        }
    }

    @Override
    protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {
        super.dropCustomDeathLoot(source, looting, recentlyHit);
        spawnAtLocation(GateGuardianMod.FLAMING_SWORD.get());
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        bossEvent.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        bossEvent.removePlayer(player);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Phase", getPhase());
        tag.putBoolean("Awake", isAwake());
        tag.putInt("Attack", getAttack());
        tag.putInt("JudgmentCooldown", judgmentCooldown);
        tag.putInt("WrathCooldown", wrathCooldown);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Phase")) setPhase(Mth.clamp(tag.getInt("Phase"), 1, 3));
        this.entityData.set(DATA_AWAKE, tag.getBoolean("Awake"));
        if (tag.contains("Attack")) setAttack(tag.getInt("Attack"));
        judgmentCooldown = tag.getInt("JudgmentCooldown");
        wrathCooldown = tag.getInt("WrathCooldown");
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) { return false; }

    @Override
    public boolean canChangeDimensions() { return false; }

    @Override
    public boolean canBeAffected(MobEffectInstance effect) { return false; }

    @Override
    public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(30); }

    @Override
    public boolean isPushable() { return false; }
}
