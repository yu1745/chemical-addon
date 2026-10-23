package com.yu1745.chemicaladdon.reactor;

import java.util.List;

import com.yu1745.chemicaladdon.composition.parity.EngineReadings;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;

/** Truthful pe transmitter. Values are centi-pe so the generic integer gauge remains exact. */
public class OrpGaugeBlockEntity extends AbstractVesselGaugeBlockEntity {
	public OrpGaugeBlockEntity(BlockPos pos,BlockState state){super(AllBlockEntities.ORP_GAUGE.get(),pos,state);}
	@Override protected String thresholdLabelKey(){return "orp_gauge.chemicaladdon.maximum";}
	@Override protected String thresholdUnit(){return " pe×0.01";}
	@Override protected int thresholdStep(){return 100;}
	@Override protected int thresholdMaxSteps(){return 31;}
	@Override protected int thresholdMilestoneSteps(){return 5;}
	@Override protected int defaultThresholdSteps(){return 14;}
	@Override protected int ambientValue(){return 0;}
	@Override protected int analogZero(){return 0;}
	@Override protected int needleTint(){return 0xffa050c0;}
	@Override protected int readValue(ReactorControllerBlockEntity reactor){EngineReadings.Snapshot s=EngineReadings.peek(reactor.getBlockPos());return s.valid?(int)Math.round(s.pe*100):0;}
	@Override public boolean addToGoggleTooltip(List<Component> tooltip,boolean sneaking){tooltip.add(Component.literal(" ").append(getBlockState().getBlock().getName()));tooltip.add(Component.translatable("goggles.chemicaladdon.orp",getValue()/100.0).withStyle(ChatFormatting.LIGHT_PURPLE));tooltip.add(Component.translatable("goggles.chemicaladdon.range",getMinimum()/100.0,getThreshold()/100.0).withStyle(ChatFormatting.GRAY));return true;}
}
