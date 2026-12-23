package com.yu1745.chemicaladdon.reactor;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ControlSignalTest {

	@Test
	void linearUsesLiveZeroAndReservesZeroForInvalid() {
		assertEquals(0, ControlSignal.analog(1, 5, 5));
		assertEquals(1, ControlSignal.analog(-10, 0, 100));
		assertEquals(8, ControlSignal.analog(50, 0, 100));
		assertEquals(15, ControlSignal.analog(999, 0, 100));
	}
}
