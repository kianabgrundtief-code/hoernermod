package de.hoernermod;

import de.hoernermod.effect.EarthChunk;
import de.hoernermod.effect.Effects;
import de.hoernermod.effect.SonicBeam;
import de.hoernermod.effect.WindBlast;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.phys.BlockHitResult;

public final class ModItems {
    private static final List<Item> ALL = new ArrayList<>();

    public static void register() {
        // Name, Fähigkeit, Hornklang, Tonhöhe, Cooldown (Ticks), Zielreichweite
        add("wind_horn", (level, player) -> {
            Effects.add(new WindBlast(level, player, player.isShiftKeyDown()));
            return true;
        }, 1, 1.15F, 120, 0);

        add("sonic_horn", (level, player) -> {
            Effects.add(new SonicBeam(level, player));
            return true;
        }, 7, 0.8F, 200, 0);

        add("earth_horn", (level, player) -> {
            if (!(player.pick(EarthChunk.RANGE, 1.0F, false) instanceof BlockHitResult hit)) return false;
            EarthChunk chunk = EarthChunk.tryCreate(level, player, hit.getBlockPos());
            if (chunk == null) return false;
            Effects.add(chunk);
            return true;
        }, 5, 0.7F, 160, EarthChunk.RANGE);

        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES)
                .register(output -> ALL.forEach(output::accept));
    }

    private static void add(String name, HornItem.Ability ability, int sound, float pitch,
                            int cooldown, double range) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM,
                Identifier.fromNamespaceAndPath(HoernerMod.ID, name));
        Item.Properties properties = new Item.Properties()
                .setId(key)
                .stacksTo(1)
                .rarity(Rarity.EPIC)
                .component(DataComponents.LORE, new ItemLore(List.of(
                        Component.translatable("lore.hoernermod." + name))));
        Item item = new HornItem(properties, ability, sound, pitch, cooldown, range);
        Registry.register(BuiltInRegistries.ITEM, key, item);
        ALL.add(item);
    }
}
