package com.yu1745.chemicaladdon.gametest;

import java.util.Map;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.reactor.ReactorControllerBlockEntity;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** L1 sea salt (plans/near-term.md, 核心产线 L1): crude brine purification. */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class SaltLineGameTests {

	private static final ResourceLocation LIMESTONE = new ResourceLocation(ChemicalAddon.MODID, "limestone");
	private static final ResourceLocation BRUCITE = new ResourceLocation(ChemicalAddon.MODID, "magnesium_hydroxide");

	/** Crude sea-salt brine keeps some Ca and Mg; slaked lime drops the Mg, soda ash the Ca. */
	@GameTest(template = "empty_15", timeoutTicks = 20 * 30)
	public static void limeAndSodaAshStripCalciumAndMagnesiumFromCrudeBrine(GameTestHelper helper) {
		ReactorControllerBlockEntity be = GameTestFixtures.buildReactor5x5x5(helper);
		be.getTank().fill(GameTestFixtures.declared(1.0, Map.of("NaCl", 4.0, "CaSO4", 0.03, "MgCl2", 0.05), 1000),
			FluidAction.EXECUTE);
		be.getTank().fill(GameTestFixtures.declared(0.5, Map.of("Ca(OH)2", 0.02, "Na2CO3", 0.12), 500),
			FluidAction.EXECUTE);
		GameTestFixtures.waitFor(helper.startSequence(), () -> {
				var solids = GameTestFixtures.solids(be.getTank());
				return solids.containsKey(LIMESTONE) && solids.containsKey(BRUCITE);
			})
			.thenExecute(() -> ChemicalAddon.LOGGER.info("[brine] solids {}", GameTestFixtures.solids(be.getTank())))
			.thenSucceed();
	}
}
