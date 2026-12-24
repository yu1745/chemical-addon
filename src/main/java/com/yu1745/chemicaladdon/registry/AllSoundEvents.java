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
	public static final RegistryObject<SoundEvent> JAW_CRUSHER_CRUNCH = sound("jaw_crusher_crunch"),
		JAW_CRUSHER_THUMP = sound("jaw_crusher_thump"),
		JAW_CRUSHER_HUM = sound("jaw_crusher_hum");
	public static final RegistryObject<SoundEvent> ROTARY_KILN_RUMBLE = sound("rotary_kiln_rumble"),
		ROTARY_KILN_TUMBLE = sound("rotary_kiln_tumble"),
		ROTARY_KILN_FIRE = sound("rotary_kiln_fire");

	private static RegistryObject<SoundEvent> sound(String name) {
		return REGISTER.register(name, () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(ChemicalAddon.MODID, name)));
	}

	public static void register(IEventBus modEventBus) {
		REGISTER.register(modEventBus);
	}
}
