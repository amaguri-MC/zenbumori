package amaguri.zenbumori.fps;

import amaguri.zenbumori.Chapter;
import amaguri.zenbumori.Director;

/** 担当: fps。入口（シグネチャは変えない）。 */
public final class FpsInit {
	private FpsInit() {}

	public static void init() {
		FpsItems.init();
		Director.register(Chapter.FPS, new FpsLogic());
	}
}
