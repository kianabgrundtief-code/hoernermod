package de.hoernermod;

import de.hoernermod.effect.Effects;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;

public final class HornItem extends Item {
    /** Liefert false, wenn nichts passiert ist (dann kein Cooldown). */
    @FunctionalInterface
    public interface Ability {
        boolean activate(ServerLevel level, ServerPlayer player);
    }

    private final Ability ability;
    private final SoundEvent sound;
    private final float pitch;
    private final int cooldownTicks;
    private final double requiredBlockRange; // 0 = braucht kein Ziel

    public HornItem(Properties properties, Ability ability, int goatSound, float pitch,
                    int cooldownTicks, double requiredBlockRange) {
        super(properties);
        this.ability = ability;
        this.sound = Effects.sound("item.goat_horn.sound." + goatSound);
        this.pitch = pitch;
        this.cooldownTicks = cooldownTicks;
        this.requiredBlockRange = requiredBlockRange;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (requiredBlockRange > 0
                && player.pick(requiredBlockRange, 1.0F, false).getType() != HitResult.Type.BLOCK) {
            return InteractionResult.FAIL;
        }
        ItemStack stack = player.getItemInHand(hand);
        if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
            if (!ability.activate(serverLevel, serverPlayer)) {
                return InteractionResult.FAIL;
            }
            Effects.play(serverLevel, player.position(), sound, 4.0F, pitch);
            player.getCooldowns().addCooldown(stack, cooldownTicks);
        }
        player.startUsingItem(hand);
        return InteractionResult.CONSUME;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return 40;
    }

    @Override
    public ItemUseAnimation getUseAnimation(ItemStack stack) {
        return ItemUseAnimation.TOOT_HORN;
    }
}
