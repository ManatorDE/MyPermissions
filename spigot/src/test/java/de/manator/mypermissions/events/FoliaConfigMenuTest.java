package de.manator.mypermissions.events;

import de.manator.mypermissions.FoliaMain;
import de.manator.mypermissions.Main;

/**
 * Clicks through the same menu with the schedulers of Folia
 */
class FoliaConfigMenuTest extends ConfigMenuTest {

	@Override
	protected Class<? extends Main> getPluginClass() {
		return FoliaMain.class;
	}
}
