package com.yu1745.chemicaladdon.gametest;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.dev.Showcase;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** The dev showcase (every structure in a row) builds and every vessel in it assembles. */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class ShowcaseGameTests {

	@GameTest(template = "empty_15", batch = "showcase")
	public static void showcaseBuildsAndAssembles(GameTestHelper helper) {
		var report = Showcase.build(helper.getLevel(), helper.absolutePos(new BlockPos(0, 1, 3)));
		ChemicalAddon.LOGGER.info("[showcase] {}", report);
		helper.assertTrue(report.stream().noneMatch(l -> l.contains("NOT assembled")), "every vessel assembles: " + report);
		helper.succeed();
	}
}
