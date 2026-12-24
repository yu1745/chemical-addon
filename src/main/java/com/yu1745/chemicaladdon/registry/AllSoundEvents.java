package com.yu1745.chemicaladdon.registry;

import com.yu1745.chemicaladdon.ChemicalAddon;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public class AllSoundEvents {

	private static final DeferredRegister<SoundEvent> REGISTER = DeferredRegister.create(Registries.SOUND_EVENT, ChemicalAddon.MODID);

	public static final RegistryObject<SoundEvent> BALL_MILL = sound("ball_mill"), ROD_MILL = sound("rod_mill");

	private static RegistryObject<SoundEvent> sound(String name) {
		return REGISTER.register(name, () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(ChemicalAddon.MODID, name)));
	}

	public static void register(IEventBus modEventBus) {
		REGISTER.register(modEventBus);
	}
}
