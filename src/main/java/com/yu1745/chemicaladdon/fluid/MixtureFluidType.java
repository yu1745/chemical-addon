package com.yu1745.chemicaladdon.fluid;

import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import com.yu1745.chemicaladdon.composition.Chemistry;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import net.minecraftforge.fluids.FluidStack;

/**
 * Fluid type for the generic mixture fluid (chemicaladdon:mixture). Unlike the
 * species fluids (whose colour is baked into their texture), a mixture has no
 * fixed colour — it is a neutral base texture tinted by the per-stack blended
 * colour stored in the FluidStack NBT (see {@link Mixture}). This is the one
 * place the fluid render pipeline offers a per-stack hook
 * ({@code IClientFluidTypeExtensions#getTintColor(FluidStack)}), so the mixture
 * shows its blended colour in pipes, tanks, and the vessel renderer with zero
 * renderer-specific code.
 */
public class MixtureFluidType extends ChemFluidType {

	public MixtureFluidType(Properties properties, ResourceLocation still, ResourceLocation flowing) {
		super(properties, still, flowing, false); // a mixture is a liquid
	}

	@Override
	public void initializeClient(Consumer<IClientFluidTypeExtensions> consumer) {
		consumer.accept(new IClientFluidTypeExtensions() {
			@Override
			public ResourceLocation getStillTexture() {
				return still;
			}

			@Override
			public ResourceLocation getFlowingTexture() {
				return flowing;
			}

			@Override
			public int getTintColor(FluidStack stack) {
				// the cached weight-blended ARGB from the stack's component composition;
				// falls back to white (no tint) if the stack carries no composition yet
				return Mixture.getColor(stack);
			}
		});
	}

	/** Below this dissolved/water ratio (about 0.05 mol per kg) the liquid is just water. */
	private static final double FRESH_WATER = 0.1;

	/** Named after its main dissolved salt and strength, e.g. "Brine 24°Bé", so pipes and tanks tell liquids apart. */
	@Override
	public Component getDescription(FluidStack stack) {
		if (!stack.hasTag()) return super.getDescription(stack);
		long water = Mixture.deriveUnitAmounts(stack).getOrDefault(Chemistry.WATER, 0);
		long dissolved = Mixture.dissolvedUnits(stack);
		if (water <= 0) return super.getDescription(stack);
		Map<String, Integer> ions = Mixture.deriveUnitIonAmounts(stack);
		Component name;
		if (dissolved < FRESH_WATER * water) {
			name = Component.translatable("mixture.chemicaladdon.water");
		} else {
			// bleach made from chlorine holds as much salt as hypochlorite, but it is the hypochlorite one makes it for
			String salt = ions.getOrDefault("OCl-1", 0) * 10L > dissolved ? "bleach" : main(ions, true) + main(ions, false);
			name = Component.translatable("mixture.chemicaladdon.strength",
				Component.translatable(SALTS.contains(salt) ? "mixture.chemicaladdon." + salt : "mixture.chemicaladdon.mixed"),
				Mixture.baume(stack));
		}
		return Mixture.getSuspended(stack).isEmpty() ? name : Component.translatable("mixture.chemicaladdon.cloudy", name);
	}

	private static final Set<String> SALTS = Set.of("na_cl", "k_cl", "ca_cl", "mg_cl", "nh4_cl", "h_cl", "na_so4", "mg_so4",
		"cu_so4", "h_so4", "na_oh", "ca_oh", "na_co3", "na_hco3", "bleach");

	/** The most abundant cation or anion as a key part, by charge so that e.g. Na2SO4 is not outvoted by its own sodium. */
	private static String main(Map<String, Integer> ions, boolean cation) {
		String best = "";
		long most = 0;
		for (var e : ions.entrySet()) {
			int sign = Math.max(e.getKey().lastIndexOf('+'), e.getKey().lastIndexOf('-'));
			if (sign <= 0 || (e.getKey().charAt(sign) == '+') != cation) continue;
			long charge = (long) e.getValue() * Math.max(1, e.getKey().charAt(e.getKey().length() - 1) - '0');
			if (charge > most) {
				most = charge;
				best = e.getKey().substring(0, sign).toLowerCase(java.util.Locale.ROOT);
			}
		}
		return cation ? best + "_" : best;
	}
}
