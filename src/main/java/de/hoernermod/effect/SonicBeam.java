package de.hoernermod.effect;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Lädt wie der Warden auf und feuert dann einen Schallstrahl in Blickrichtung. */
public final class SonicBeam implements Effect {
    private static final int CHARGE_TICKS = 34;
    private static final int RANGE = 24;
    private static final float DAMAGE = 18.0F; // 9 Herzen, ignoriert Rüstung

    private static final SoundEvent CHARGE = Effects.sound("entity.warden.sonic_charge");
    private static final SoundEvent BOOM = Effects.sound("entity.warden.sonic_boom");

    private final ServerLevel level;
    private final ServerPlayer caster;
    private int age;

    public SonicBeam(ServerLevel level, ServerPlayer caster) {
        this.level = level;
        this.caster = caster;
        Effects.play(level, caster.position(), CHARGE, 3.0F, 1.0F);
    }

    @Override
    public boolean tick() {
        if (!caster.isAlive() || caster.level() != level) return false;
        if (++age < CHARGE_TICKS) {
            drawCharge();
            return true;
        }
        fire();
        return false;
    }

    /** Drei Funken kreisen immer enger vor dem Horn. */
    private void drawCharge() {
        Vec3 look = caster.getLookAngle();
        Vec3 side = look.cross(new Vec3(0, 1, 0));
        side = side.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : side.normalize();
        Vec3 up = side.cross(look);
        Vec3 mouth = caster.getEyePosition().add(look.scale(1.4));
        double r = 0.1 + 1.1 * (1.0 - (double) age / CHARGE_TICKS);
        for (int i = 0; i < 3; i++) {
            double a = age * 0.55 + i * Math.PI * 2 / 3;
            Vec3 p = mouth.add(side.scale(Math.cos(a) * r)).add(up.scale(Math.sin(a) * r));
            level.sendParticles(ParticleTypes.SCULK_CHARGE_POP, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
        if (age % 5 == 0) {
            level.sendParticles(ParticleTypes.SCULK_SOUL, mouth.x, mouth.y, mouth.z, 1, 0.1, 0.1, 0.1, 0.01);
        }
    }

    private void fire() {
        Vec3 start = caster.getEyePosition();
        Vec3 look = caster.getLookAngle();
        Vec3 end = start.add(look.scale(RANGE));

        for (int i = 2; i <= RANGE; i++) {
            Vec3 p = start.add(look.scale(i));
            level.sendParticles(ParticleTypes.SONIC_BOOM, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
        Effects.play(level, start, BOOM, 3.0F, 1.0F);

        AABB box = new AABB(start, end).inflate(2.0);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != caster && e != caster.getVehicle() && e.isAlive() && !e.isSpectator())) {
            AABB hitbox = target.getBoundingBox().inflate(0.9);
            if (!hitbox.contains(start) && hitbox.clip(start, end).isEmpty()) continue;
            if (!target.hurtServer(level, level.damageSources().sonicBoom(caster), DAMAGE)) continue;

            double power = Math.max(0.0, 1.0 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
            Effects.launch(target, new Vec3(look.x * 2.2 * power, (0.4 + look.y * 0.8) * power,
                    look.z * 2.2 * power));
        }
    }
}
