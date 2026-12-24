package de.hoernermod.effect;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Winziger Scheduler: ohne aktive Effekte kostet die Mod praktisch nichts. */
public final class Effects {
    private static final List<Effect> ACTIVE = new ArrayList<>();

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (!ACTIVE.isEmpty()) ACTIVE.removeIf(effect -> !effect.tick());
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            ACTIVE.forEach(Effect::abort);
            ACTIVE.clear();
        });
    }

    public static void add(Effect effect) {
        ACTIVE.add(effect);
    }

    /** Vanilla-Sound über seine ID, z. B. "entity.warden.sonic_boom". */
    public static SoundEvent sound(String id) {
        return SoundEvent.createVariableRangeEvent(Identifier.withDefaultNamespace(id));
    }

    public static void play(ServerLevel level, Vec3 pos, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, volume, pitch);
    }

    /** Setzt die Geschwindigkeit und sorgt dafür, dass auch Spieler sie spüren. */
    public static void launch(Entity entity, Vec3 velocity) {
        entity.setDeltaMovement(velocity);
        entity.push(0.0, 0.0, 0.0); // markiert die Bewegung zum Synchronisieren
        if (entity instanceof ServerPlayer player) {
            player.connection.send(new ClientboundSetEntityMotionPacket(player));
        }
    }
}
