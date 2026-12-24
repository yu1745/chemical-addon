package com.yu1745.chemicaladdon.registry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/**
 * Pure source-based check that every registered chemicaladdon item appears exactly once
 * across {@link CreativeTabLayout#EQUIPMENT_ORDER} and {@link CreativeTabLayout#SUBSTANCES_ORDER},
 * or is deliberately listed in {@link CreativeTabLayout#HIDDEN_ITEMS}.
 */
class AllCreativeModeTabsTest {

	private static final Path REGISTRY_DIR = Path.of("src/main/java/com/yu1745/chemicaladdon/registry");

	@Test
	void noDuplicatesAndHiddenItemsAreDisjoint() {
		Set<String> seen = new HashSet<>();
		for (String id : CreativeTabLayout.EQUIPMENT_ORDER) {
			assertTrue(seen.add(id), "Duplicate in EQUIPMENT_ORDER: " + id);
		}
		for (String id : CreativeTabLayout.SUBSTANCES_ORDER) {
			assertTrue(seen.add(id), "Duplicate across tabs: " + id);
		}
		for (String hidden : CreativeTabLayout.HIDDEN_ITEMS) {
			assertTrue(!seen.contains(hidden), "Hidden item is also listed as visible: " + hidden);
		}
	}

	@Test
	void everyRegisteredItemIsAccountedForExactlyOnce() throws IOException {
		Set<String> registered = collectRegisteredItemIds();
		assertTrue(registered.size() >= 100, "Expected >=100 registered items, found " + registered.size());

		Set<String> layoutAll = new HashSet<>();
		layoutAll.addAll(CreativeTabLayout.EQUIPMENT_ORDER);
		layoutAll.addAll(CreativeTabLayout.SUBSTANCES_ORDER);
		layoutAll.addAll(CreativeTabLayout.HIDDEN_ITEMS);

		Set<String> missing = new TreeSet<>(registered);
		missing.removeAll(layoutAll);

		Set<String> unknown = new TreeSet<>(layoutAll);
		unknown.removeAll(registered);

		assertEquals(Set.of(), missing, "Registered items missing from CreativeTabLayout");
		assertEquals(Set.of(), unknown, "CreativeTabLayout entries with no registered item");
	}

	private static Set<String> collectRegisteredItemIds() throws IOException {
		Set<String> ids = new TreeSet<>();

		// Standalone items: AllItems, AllGameplayItems, AllDebugItems
		Pattern itemPat = Pattern.compile("REGISTRATE\\.item\\(\"([a-z0-9_]+)\"");
		for (String file : new String[] { "AllItems.java", "AllGameplayItems.java", "AllDebugItems.java" }) {
			Matcher m = itemPat.matcher(Files.readString(REGISTRY_DIR.resolve(file)));
			while (m.find()) {
				ids.add(m.group(1));
			}
		}

		// AllContainers: fluid_vial + SOLUTION_SPECIES + SLURRY_SPECIES buckets
		String containers = Files.readString(REGISTRY_DIR.resolve("AllContainers.java"));
		Matcher cm = itemPat.matcher(containers);
		while (cm.find()) {
			ids.add(cm.group(1));
		}
		Matcher speciesPat = Pattern.compile("\\{\\s*\"([a-z0-9_]+)\"\\s*,\\s*\"[^\"]+\"\\s*\\}").matcher(containers);
		while (speciesPat.find()) {
			ids.add(speciesPat.group(1) + "_bucket");
		}

		// AllFluids: every standardFluid registers a <id>_bucket item
		String fluids = Files.readString(REGISTRY_DIR.resolve("AllFluids.java"));
		Matcher fm = Pattern.compile("REGISTRATE\\.standardFluid\\(\"([a-z0-9_]+)\"").matcher(fluids);
		while (fm.find()) {
			ids.add(fm.group(1) + "_bucket");
		}

		// AllBlocks: blocks with .simpleItem() / .item( / filterPressPart(
		String blocks = Files.readString(REGISTRY_DIR.resolve("AllBlocks.java"));
		String[] chunks = blocks.split("REGISTRATE\\.block\\(\"");
		for (int i = 1; i < chunks.length; i++) {
			String chunk = chunks[i];
			String id = chunk.substring(0, chunk.indexOf('"'));
			int end = chunk.indexOf(".register();");
			String body = end >= 0 ? chunk.substring(0, end) : chunk;
			if (body.contains(".simpleItem()") || body.contains(".item(")) {
				ids.add(id);
			}
		}
		Matcher fpPat = Pattern.compile("filterPressPart\\(\"([a-z0-9_]+)\"").matcher(blocks);
		while (fpPat.find()) {
			ids.add(fpPat.group(1));
		}

		return ids;
	}
}
