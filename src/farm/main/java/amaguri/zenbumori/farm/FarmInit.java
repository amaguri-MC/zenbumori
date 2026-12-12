package amaguri.zenbumori.farm;

import amaguri.zenbumori.Chapter;
import amaguri.zenbumori.Director;

/** 担当: farm。INTRO と FARM。入口（シグネチャは変えない）。 */
public final class FarmInit {
	private FarmInit() {}

	public static void init() {
		FarmBlocks.init();
		FarmItems.init();
		Director.register(Chapter.INTRO, new IntroLogic());
		Director.register(Chapter.FARM, new FarmLogic());
		FarmLogic.init();
		FarmEvents.init();
	}
}
