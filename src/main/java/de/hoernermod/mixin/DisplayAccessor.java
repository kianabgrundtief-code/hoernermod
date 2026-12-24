package de.hoernermod.mixin;

import com.mojang.math.Transformation;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Display.class)
public interface DisplayAccessor {
    @Invoker("setTransformation")
    void hoerner$setTransformation(Transformation transformation);

    @Invoker("setTransformationInterpolationDuration")
    void hoerner$setInterpolationDuration(int ticks);

    @Invoker("setTransformationInterpolationDelay")
    void hoerner$setInterpolationDelay(int ticks);

    @Invoker("setBrightnessOverride")
    void hoerner$setBrightness(Brightness brightness);
}
