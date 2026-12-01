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

package ru.lazyhat.compukters.integration.create

import com.simibubi.create.api.behaviour.display.DisplaySource
import com.simibubi.create.api.registry.CreateRegistries
import com.simibubi.create.content.redstone.displayLink.DisplayLinkContext
import com.simibubi.create.content.redstone.displayLink.source.SingleLineDisplaySource
import com.simibubi.create.content.redstone.displayLink.target.DisplayTargetStats
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.neoforged.bus.api.IEventBus
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent
import net.neoforged.neoforge.registries.DeferredRegister
import ru.lazyhat.compukters.api.addon.AddonCallResult
import ru.lazyhat.compukters.api.addon.addonCompleted
import ru.lazyhat.compukters.api.addon.addonFailed
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersComputerContext
import ru.lazyhat.compukters.lang.runtime.vm.HostFailureKind
import java.util.function.Supplier

internal class ComputerTextSource : SingleLineDisplaySource() {
    override fun provideLine(
        context: DisplayLinkContext,
        stats: DisplayTargetStats,
    ) = Component.literal(
        context.sourceBlockEntity
            ?.persistentData
            ?.getString(TEXT_KEY)
            .orEmpty(),
    )

    override fun allowsLabeling(context: DisplayLinkContext) = false

    override fun getPassiveRefreshTicks() = 20

    companion object {
        private const val TEXT_KEY = "compukters_create:display_text"
        private val computerBlock = ResourceLocation.fromNamespaceAndPath("compukters", "compukter")
        private val sources = DeferredRegister.create(CreateRegistries.DISPLAY_SOURCE, CompuktersCreateMod.MOD_ID)
        private val computerText = sources.register("computer_text", Supplier { ComputerTextSource() })

        fun register(bus: IEventBus) {
            sources.register(bus)
            bus.addListener(::setup)
        }

        private fun setup(event: FMLCommonSetupEvent) {
            event.enqueueWork {
                DisplaySource.BY_BLOCK.add(BuiltInRegistries.BLOCK.getOptional(computerBlock).orElseThrow(), computerText.get())
            }
        }

        fun publish(
            computer: CompuktersComputerContext,
            text: String,
        ): AddonCallResult<Unit> {
            if (text.any { it.isISOControl() || it == '\u2028' || it == '\u2029' }) {
                return addonFailed(HostFailureKind.OTHER, "Display Link text must be a single line without control characters")
            }
            val entity = computer.level.getBlockEntity(computer.position)
            if (entity == null || BuiltInRegistries.BLOCK.getKey(entity.blockState.block) != computerBlock) {
                return addonFailed(HostFailureKind.UNAVAILABLE, "Display Link source computer is unavailable")
            }
            if (entity.persistentData.getString(TEXT_KEY) != text) {
                if (text.isEmpty()) entity.persistentData.remove(TEXT_KEY) else entity.persistentData.putString(TEXT_KEY, text)
                entity.setChanged()
            }
            return addonCompleted(Unit)
        }
    }
}
