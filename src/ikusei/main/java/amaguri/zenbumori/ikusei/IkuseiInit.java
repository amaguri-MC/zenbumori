package amaguri.zenbumori.ikusei;

import amaguri.zenbumori.Chapter;
import amaguri.zenbumori.Director;

/** 担当: ikusei。入口（シグネチャは変えない）。 */
public final class IkuseiInit {
	private IkuseiInit() {}

	public static void init() {
		Director.register(Chapter.IKUSEI, new IkuseiLogic());
	}
}
