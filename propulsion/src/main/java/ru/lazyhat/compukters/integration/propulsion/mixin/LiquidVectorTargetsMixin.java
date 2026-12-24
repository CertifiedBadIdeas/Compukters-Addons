/*
 * The Compukters Developers
 *
 * Copyright 2026 Vsevolod Petrov (lazyhat)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package ru.lazyhat.compukters.integration.propulsion.mixin;

import dev.propulsionteam.propulsionsimulated.content.thruster.vector_thruster.liquid_vector_thruster.LiquidVectorThrusterBlockEntity;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.lazyhat.compukters.integration.propulsion.PropulsionGuestIntegration;
import ru.lazyhat.compukters.integration.propulsion.VectorThrusterControl;
import ru.lazyhat.compukters.integration.propulsion.LiquidVectorTargets;

@Mixin(value = LiquidVectorThrusterBlockEntity.class, remap = false)
public abstract class LiquidVectorTargetsMixin implements LiquidVectorTargets {
    @Shadow private float targetVectorX;
    @Shadow private float targetVectorY;

    @Override @Invoker("updateMappedTargets")
    public abstract void compukters$refreshLiquidTargets();

    @Inject(method = "updateMappedTargets", at = @At("TAIL"))
    private void compukters$overrideLiquidTargets(CallbackInfo ci) {
        VectorThrusterControl control = (VectorThrusterControl) this;
        if (control.compukters$hasVectorOverride()) {
            targetVectorX = control.compukters$vectorX();
            targetVectorY = control.compukters$vectorY();
        }
    }

    @Inject(method = "write", at = @At("TAIL"))
    private void compukters$writeUnownedLiquidVector(CompoundTag tag, HolderLookup.Provider registries,
                                               boolean clientPacket, CallbackInfo callback) {
        if (!clientPacket && PropulsionGuestIntegration.isControlled(this)) {
            // Keep current redstone inputs and configuration, never a program's steering target or tween.
            float x = Math.clamp((tag.getFloat("WestSignal") - tag.getFloat("EastSignal")) / 15f, -1f, 1f);
            float y = Math.clamp((tag.getFloat("DownSignal") - tag.getFloat("UpSignal")) / 15f, -1f, 1f);
            tag.putFloat("TargetVectorX", x);
            tag.putFloat("TargetVectorY", y);
            tag.putFloat("CurrentVectorX", x);
            tag.putFloat("CurrentVectorY", y);
        }
    }
}
