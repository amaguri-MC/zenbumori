package amaguri.zenbumori.story;

import amaguri.zenbumori.Chapter;
import amaguri.zenbumori.ChapterLogic;
import amaguri.zenbumori.Director;
import amaguri.zenbumori.ScreenGames;
import java.util.Map;
import net.minecraft.server.MinecraftServer;

/** 担当: story。CONFESS（告白ノベル）と BATTLE（携帯モンスター RPG 風バトル）の進行。 */
public final class StoryInit {
	private StoryInit() {}

	public static void init() {
		Director.register(Chapter.CONFESS, new Confess());
		Director.register(Chapter.BATTLE, new Battle());
	}

	/** 名前が無ければ既定の「タマコ」にする（/zenbu goto で直接来たとき）。 */
	static void ensureName(MinecraftServer s) {
		String n = Director.heroineName(s);
		if (n.isBlank() || n.equals("たまご")) Director.setHeroineName(s, "タマコ");
	}

	/** 結果文字列 "choices=0,2" の最初の番号（無ければ -1）。 */
	public static int firstChoice(String result) {
		if (result == null || !result.startsWith("choices=")) return -1;
		String[] p = result.substring(8).split(",");
		try {
			return Integer.parseInt(p[0].trim());
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	private static final class Confess implements ChapterLogic {
		@Override
		public void enter(MinecraftServer s) {
			ensureName(s);
			Director.objective(s, Director.heroineName(s) + " の こくはくに こたえよう");
			ScreenGames.novel(s, "story_confess", null, result -> {
				if (Director.chapter(s) != Chapter.CONFESS) return;
				Director.setFlag(s, "story.confess_choice", firstChoice(result));
				Director.advance(s);
			});
		}

		@Override
		public void exit(MinecraftServer s) {
			ScreenGames.cancelAll(s);
		}
	}

	private static final class Battle implements ChapterLogic {
		@Override
		public void enter(MinecraftServer s) {
			ensureName(s);
			Director.objective(s, Director.heroineName(s) + " の HP を 赤まで へらそう");
			open(s, false);
		}

		private void open(MinecraftServer s, boolean retry) {
			Map<String, String> a = new java.util.LinkedHashMap<>();
			a.put("name", Director.heroineName(s));
			if (retry) a.put("retry", "1");
			ScreenGames.start(s, "battle", a, result -> {
				if (Director.chapter(s) != Chapter.BATTLE) return;
				if ("lose".equals(result)) {
					Director.addFlag(s, "story.battle_lose", 1);
					open(s, true);
				} else {
					// "jigen" と /zenbu skip（"skip"）は勝ち扱い。FPS 担当が「ジゲンシンカ」の 3D 演出を続ける
					Director.advance(s);
				}
			});
		}

		@Override
		public void exit(MinecraftServer s) {
			ScreenGames.cancelAll(s);
		}
	}
}
