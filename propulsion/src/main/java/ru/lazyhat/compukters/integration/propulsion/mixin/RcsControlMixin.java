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

import dev.propulsionteam.propulsionsimulated.content.thruster.rcs_thruster.RcsThrusterBlockEntity;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.lazyhat.compukters.integration.propulsion.RcsControl;
import java.util.UUID;

@Mixin(value = RcsThrusterBlockEntity.class, remap = false)
public abstract class RcsControlMixin implements RcsControl {
    @Shadow @Final private float[] overridePower;
    @Unique private UUID compukters$id = UUID.randomUUID();

    @Override public String compukters$identity() {
        ((RcsThrusterBlockEntity) (Object) this).setChanged();
        return compukters$id.toString();
    }

    @Override public float compukters$override(int index) { return overridePower[index]; }

    @Inject(method = "write", at = @At("TAIL"))
    private void compukters$writeId(CompoundTag tag, HolderLookup.Provider registries, boolean packet, CallbackInfo ci) {
        if (!packet) tag.putUUID("compukters_propulsion:identity", compukters$id);
    }

    @Inject(method = "read", at = @At("TAIL"))
    private void compukters$readId(CompoundTag tag, HolderLookup.Provider registries, boolean packet, CallbackInfo ci) {
        if (!packet && tag.hasUUID("compukters_propulsion:identity"))
            compukters$id = tag.getUUID("compukters_propulsion:identity");
    }
}
