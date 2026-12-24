package de.hoernermod.effect;

import com.mojang.math.Transformation;
import de.hoernermod.mixin.BlockDisplayAccessor;
import de.hoernermod.mixin.DisplayAccessor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Reißt einen Erdbrocken heraus, lässt ihn schweben und kracht ihn zurück.
 * Die Bewegung interpoliert der Client (BlockDisplays): flüssig und billig.
 * Die Welt sieht danach wieder genauso aus wie vorher.
 */
public final class EarthChunk implements Effect {
    public static final double RANGE = 24.0;

    private record Piece(BlockPos pos, BlockState state, Display.BlockDisplay display) {}

    /** Keyframe: Start-Tick, Dauer, Höhe, Neigung in Grad. */
    private record Frame(int tick, int duration, float lift, float tiltX, float tiltZ) {}

    private static final Frame[] FRAMES = {
            new Frame(2, 6, 2.8F, 4, -3),    // Losreißen
            new Frame(8, 10, 4.0F, 8, -5),   // Ausschwingen
            new Frame(20, 22, 4.4F, -6, 6),  // Schweben
            new Frame(44, 4, 3.0F, -3, 3),   // Fallen
            new Frame(48, 3, 0.0F, 0, 0)     // Einschlag
    };
    private static final int IMPACT_TICK = 52;
    private static final int END_TICK = 55;

    // Schichten von oben nach unten: Höhe relativ zum Ziel und Radius
    private static final int[] LAYER_Y = {1, 0, -1, -2};
    private static final double[] LAYER_RADIUS = {1.8, 2.9, 2.2, 1.1};

    // Ohne Nachbar-Updates: Pflanzen, Sand usw. daneben bleiben unberührt
    private static final int FLAGS =
            Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    private static final SoundEvent RIP = Effects.sound("entity.warden.emerge");
    private static final SoundEvent SLAM = Effects.sound("item.mace.smash_ground_heavy");

    private final ServerLevel level;
    private final ServerPlayer caster;
    private final Vec3 pivot;
    private final List<Piece> pieces;
    private boolean restored;
    private boolean flip = true;
    private int age;

    private EarthChunk(ServerLevel level, ServerPlayer caster, Vec3 pivot, List<Piece> pieces) {
        this.level = level;
        this.caster = caster;
        this.pivot = pivot;
        this.pieces = pieces;
    }

    public static EarthChunk tryCreate(ServerLevel level, ServerPlayer caster, BlockPos center) {
        if (!caster.mayBuild()) return null;

        BlockPos above = center.above(2);
        Brightness light = new Brightness(
                level.getBrightness(LightLayer.BLOCK, above), level.getBrightness(LightLayer.SKY, above));
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE
                .getValue(Identifier.withDefaultNamespace("block_display"));

        List<Piece> pieces = new ArrayList<>();
        for (int i = 0; i < LAYER_Y.length; i++) {
            double r = LAYER_RADIUS[i];
            for (int x = -3; x <= 3; x++) {
                for (int z = -3; z <= 3; z++) {
                    if (x * x + z * z > r * r) continue;
                    BlockPos pos = center.offset(x, LAYER_Y[i], z);
                    BlockState state = level.getBlockState(pos);
                    if (!liftable(level, caster, pos, state)) continue;

                    Entity entity = type.create(level, EntitySpawnReason.TRIGGERED);
                    if (!(entity instanceof Display.BlockDisplay display)) continue;
                    display.setPos(pos.getX(), pos.getY(), pos.getZ());
                    ((BlockDisplayAccessor) display).hoerner$setBlockState(state);
                    ((DisplayAccessor) display).hoerner$setBrightness(light);
                    display.addTag("hoerner_chunk");
                    pieces.add(new Piece(pos, state, display));
                }
            }
        }
        if (pieces.isEmpty()) return null;

        for (Piece piece : pieces) {
            level.addFreshEntity(piece.display());
            level.setBlock(piece.pos(), Blocks.AIR.defaultBlockState(), FLAGS);
        }
        EarthChunk chunk = new EarthChunk(level, caster, Vec3.atCenterOf(center), pieces);
        chunk.erupt();
        return chunk;
    }

    private static boolean liftable(ServerLevel level, ServerPlayer caster, BlockPos pos, BlockState state) {
        if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()) return false;
        float hardness = state.getDestroySpeed(level, pos);
        return hardness >= 0 && hardness <= 30          // kein Bedrock, kein Obsidian
                && state.isCollisionShapeFullBlock(level, pos)
                && level.mayInteract(caster, pos);       // Spawnschutz beachten
    }

    private void erupt() {
        Effects.play(level, pivot, RIP, 2.0F, 1.4F);
        burst(2);
        for (Entity e : level.getEntities(caster, new AABB(pivot, pivot).inflate(3.2, 3.0, 3.2),
                EarthChunk::movable)) {
            Vec3 out = e.position().subtract(pivot).multiply(0.12, 0, 0.12);
            Effects.launch(e, out.add(0, 1.15, 0));
        }
    }

    private static boolean movable(Entity e) {
        return !e.isSpectator() && (e instanceof LivingEntity || e instanceof ItemEntity);
    }

    @Override
    public boolean tick() {
        age++;
        for (Frame frame : FRAMES) {
            if (frame.tick() == age) apply(frame);
        }
        if (age > 6 && age < 44 && age % 3 == 0) crumble();
        if (age == IMPACT_TICK) impact();
        if (age >= END_TICK) {
            pieces.forEach(p -> p.display().discard());
            return false;
        }
        return true;
    }

    /** Dreht alle Blöcke als einen starren Körper um die Mitte. */
    private void apply(Frame frame) {
        Quaternionf rotation = new Quaternionf().rotationXYZ(
                (float) Math.toRadians(frame.tiltX()), 0, (float) Math.toRadians(frame.tiltZ()));
        int delay = flip ? -1 : 0; // Wert muss sich ändern, sonst startet keine neue Interpolation
        flip = !flip;
        for (Piece piece : pieces) {
            Vector3f d = new Vector3f(
                    (float) (pivot.x - piece.pos().getX()),
                    (float) (pivot.y - piece.pos().getY()),
                    (float) (pivot.z - piece.pos().getZ()));
            Vector3f translation = new Vector3f(d)
                    .sub(rotation.transform(new Vector3f(d)))
                    .add(0, frame.lift(), 0);
            DisplayAccessor display = (DisplayAccessor) piece.display();
            display.hoerner$setInterpolationDelay(delay);
            display.hoerner$setInterpolationDuration(frame.duration());
            display.hoerner$setTransformation(
                    new Transformation(translation, rotation, new Vector3f(1, 1, 1), new Quaternionf()));
        }
    }

    /** Ein paar Krümel rieseln unter dem schwebenden Brocken. */
    private void crumble() {
        for (int i = 0; i < 4; i++) {
            Piece piece = pieces.get(level.getRandom().nextInt(pieces.size()));
            level.sendParticles(new BlockParticleOption(ParticleTypes.FALLING_DUST, piece.state()),
                    piece.pos().getX() + 0.5, piece.pos().getY() + 3.8, piece.pos().getZ() + 0.5,
                    1, 0.3, 0.1, 0.3, 0);
        }
    }

    private void burst(int perPiece) {
        for (int i = 0; i < pieces.size(); i += 3) {
            Piece piece = pieces.get(i);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, piece.state()),
                    piece.pos().getX() + 0.5, pivot.y + 0.7, piece.pos().getZ() + 0.5,
                    perPiece * 3, 0.4, 0.2, 0.4, 0.15);
        }
    }

    private void impact() {
        restore();
        burst(3);
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, pivot.x, pivot.y + 1, pivot.z,
                18, 2.0, 0.1, 2.0, 0.01);
        Effects.play(level, pivot, SLAM, 3.0F, 0.7F);

        for (Entity e : level.getEntities(caster, new AABB(pivot, pivot).inflate(4.5, 2.5, 4.5),
                EarthChunk::movable)) {
            if (e instanceof LivingEntity living) {
                living.hurtServer(level, level.damageSources().playerAttack(caster), 6.0F);
            }
            Vec3 out = e.position().subtract(pivot).multiply(1, 0, 1);
            out = out.lengthSqr() < 0.01 ? Vec3.ZERO : out.normalize().scale(0.8);
            Effects.launch(e, out.add(0, 0.5, 0));
        }
    }

    /** Setzt die Originalblöcke zurück. Geht dabei nichts verloren. */
    private void restore() {
        if (restored) return;
        restored = true;
        for (Piece piece : pieces) {
            if (level.getBlockState(piece.pos()).canBeReplaced()) {
                level.setBlock(piece.pos(), piece.state(), FLAGS);
            } else { // jemand hat dort etwas gebaut: Original als Item ausgeben
                Block.popResource(level, piece.pos().above(), new ItemStack(piece.state().getBlock()));
            }
        }
        // Niemand soll in der Erde stecken bleiben
        AABB area = new AABB(pivot, pivot).inflate(4.0, 3.0, 4.0);
        for (Entity e : level.getEntities((Entity) null, area, EarthChunk::movable)) {
            double lift = 0;
            while (lift < 5 && !level.noCollision(e, e.getBoundingBox().move(0, lift, 0))) lift += 0.25;
            if (lift > 0) e.teleportTo(e.getX(), e.getY() + lift, e.getZ());
        }
    }

    @Override
    public void abort() {
        restore();
        pieces.forEach(p -> p.display().discard());
    }
}
