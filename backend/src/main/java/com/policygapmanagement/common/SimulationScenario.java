package com.policygapmanagement.common;

/** What the simulated IT response reports. Defined in the Detailed Design, sheet 08_Transactions. */
public enum SimulationScenario {

	/** Every requested value is met. */
	ALL_FIXED,

	/** The screen lock stays one minute above its limit. For a limit of five minutes, that is six. */
	LOCK_6

}
