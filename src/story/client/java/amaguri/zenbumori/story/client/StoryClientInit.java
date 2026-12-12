package amaguri.zenbumori.story.client;

import amaguri.zenbumori.client.game.GameRegistry;

/** 担当: story（クライアント）。入口（シグネチャは変えない）。画面ゲーム "novel" と "battle" を登録する。 */
public final class StoryClientInit {
	private StoryClientInit() {}

	public static void init() {
		GameRegistry.register("novel", NovelSim::new, sim -> new NovelView((NovelSim) sim));
		GameRegistry.register("battle", BattleSim::new, sim -> new BattleView((BattleSim) sim));
	}
}
