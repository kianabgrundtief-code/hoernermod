package de.hoernermod.effect;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Kurz Luft holen, dann rollt eine Sturmfront nach vorne (Schleichen: rundum). */
public final class WindBlast implements Effect {
    private static final int CHARGE_TICKS = 8;
    private static final double RANGE = 18.0;
    private static final double SPEED = 1.6;             // Blöcke pro Tick
    private static final double HALF_ANGLE = Math.toRadians(55);

    private static final SoundEvent BURST = Effects.sound("entity.wind_charge.wind_burst");
    private static final SoundEvent RUSH = Effects.sound("item.elytra.flying");

    private final ServerLevel level;
    private final ServerPlayer caster;
    private final boolean allAround;
    private final Set<Integer> alreadyHit = new HashSet<>();
    private Vec3 origin;
    private double yaw;
    private double radius;
    private int age;

    public WindBlast(ServerLevel level, ServerPlayer caster, boolean allAround) {
        this.level = level;
        this.caster = caster;
        this.allAround = allAround;
    }

    @Override
    public boolean tick() {
        if (!caster.isAlive() || caster.level() != level) return false;
        if (++age <= CHARGE_TICKS) {
            inhale();
            return true;
        }
        if (origin == null) release();
        double previous = radius;
        radius = Math.min(RANGE, radius + SPEED);
        drawFront();
        pushEntities();
        if (caster.mayBuild()) clearPlants(previous);
        return radius < RANGE;
    }

    private void inhale() {
        Vec3 mouth = caster.getEyePosition().add(caster.getLookAngle().scale(0.8));
        for (int i = 0; i < 5; i++) {
            double a = age * 0.9 + i * Math.PI * 2 / 5;
            Vec3 from = mouth.add(Math.cos(a) * 1.6, Math.sin(a * 2) * 0.5, Math.sin(a) * 1.6);
            Vec3 to = mouth.subtract(from);
            // count = 0: dx/dy/dz werden als Flugrichtung benutzt
            level.sendParticles(ParticleTypes.CLOUD, from.x, from.y, from.z, 0, to.x, to.y, to.z, 0.14);
        }
    }

    private void release() {
        origin = caster.position();
        yaw = Math.toRadians(caster.getYRot() + 90.0F);
        Vec3 mouth = caster.getEyePosition().add(caster.getLookAngle().scale(1.5));
        level.sendParticles(ParticleTypes.GUST_EMITTER_LARGE, mouth.x, mouth.y, mouth.z, 1, 0, 0, 0, 0);
        Effects.play(level, origin, BURST, 3.0F, 0.6F);
        Effects.play(level, origin, RUSH, 1.5F, 1.4F);
    }

    private double halfAngle() {
        return allAround ? Math.PI : HALF_ANGLE;
    }

    private void drawFront() {
        int points = (int) Math.min(allAround ? 40 : 18, 6 + radius * (allAround ? 2.5 : 1.0));
        for (int i = 0; i < points; i++) {
            double a = yaw - halfAngle() + 2 * halfAngle() * (i + 0.5) / points;
            double dx = Math.cos(a), dz = Math.sin(a);
            double x = origin.x + dx * radius, z = origin.z + dz * radius;
            double y = origin.y + 0.3 + level.getRandom().nextDouble() * 1.6;
            level.sendParticles(ParticleTypes.CLOUD, x, y, z, 0, dx, 0.05, dz, 0.55);
            if (i % 4 == age % 4) {
                level.sendParticles(ParticleTypes.GUST, x, origin.y + 1.0, z, 1, 0, 0, 0, 0);
            }
        }
    }

    private void pushEntities() {
        AABB box = new AABB(origin, origin).inflate(radius, 6.0, radius);
        for (Entity target : level.getEntities(caster, box, this::canBlow)) {
            Vec3 offset = target.position().subtract(origin);
            double distance = Math.sqrt(offset.x * offset.x + offset.z * offset.z);
            if (distance > radius || alreadyHit.contains(target.getId())) continue;

            Vec3 direction = distance < 0.5
                    ? new Vec3(Math.cos(yaw), 0, Math.sin(yaw))
                    : new Vec3(offset.x / distance, 0, offset.z / distance);
            double dot = direction.x * Math.cos(yaw) + direction.z * Math.sin(yaw);
            if (!allAround && distance > 1.5 && dot < Math.cos(HALF_ANGLE)) continue;

            alreadyHit.add(target.getId());
            double strength = 3.4 - 2.0 * (distance / RANGE);
            if (target instanceof LivingEntity living) {
                double resistance = living.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
                strength *= Math.max(0.25, 1.0 - resistance);
            }
            Effects.launch(target, direction.scale(strength).add(0, 0.8, 0));
        }
    }

    private boolean canBlow(Entity e) {
        if (e.isSpectator() || e == caster.getVehicle()) return false;
        if (e instanceof ServerPlayer p && p.isCreative() && p.getAbilities().flying) return false;
        return e instanceof LivingEntity || e instanceof ItemEntity
                || e instanceof Projectile || e.isPushable();
    }

    /** Weht Gras, Blumen und Feuer weg (nur ersetzbare, sichtbare Blöcke). */
    private void clearPlants(double previous) {
        for (double r = previous + 0.8; r <= radius; r += 0.8) {
            double step = 0.8 / Math.max(1.0, r);
            for (double a = yaw - halfAngle(); a <= yaw + halfAngle(); a += step) {
                for (int dy = -1; dy <= 2; dy++) {
                    BlockPos pos = BlockPos.containing(
                            origin.x + Math.cos(a) * r, origin.y + dy, origin.z + Math.sin(a) * r);
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir() || !state.canBeReplaced() || !state.getFluidState().isEmpty()
                            || state.getRenderShape() == RenderShape.INVISIBLE
                            || !level.mayInteract(caster, pos)) continue;
                    level.removeBlock(pos, false);
                    level.sendParticles(ParticleTypes.POOF,
                            pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, 1, 0.2, 0.1, 0.2, 0.05);
                }
            }
        }
    }
}
