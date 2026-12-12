package amaguri.zenbumori.card;

import amaguri.zenbumori.Director;
import amaguri.zenbumori.ScreenGames;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import net.minecraft.server.MinecraftServer;

/** 呪いのカードデュエルの入口（horror が呼ぶ）。シグネチャは契約どおり。 */
public final class CardDuel {
	public static final String GAME = "card";

	private CardDuel() {}

	/** 画面ゲーム card を開く（代表者・観戦）。勝ち/skip で done(true)、負けで done(false)（card.tries を +1）。 */
	public static void start(MinecraftServer s, Consumer<Boolean> done) {
		if (ScreenGames.isRunning(GAME)) return;
		int seed = Director.flag(s, "card.pack_seed");
		if (seed == 0) {
			seed = ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE);
			Director.setFlag(s, "card.pack_seed", seed);
		}
		String name = Director.heroineName(s);
		if (name == null || name.isBlank() || name.equals("たまご")) name = "タマコ";
		Map<String, String> args = args(Director.flag(s, "card.tries"), Director.flag(s, "horror.boxes"), seed,
			Director.flag(s, "card.opened") == 1, name);
		ScreenGames.start(s, GAME, args, result -> {
			// 開封は 1 回目だけ（再挑戦は同じカードのデッキで始める）
			Director.setFlag(s, "card.opened", 1);
			if (isWin(result)) {
				done.accept(true);
			} else {
				Director.addFlag(s, "card.tries", 1);
				done.accept(false);
			}
		});
	}

	/** 画面ゲームへの引数（テスト用に分けてある）。 */
	public static Map<String, String> args(int tries, int boxes, int packSeed, boolean opened, String name) {
		Map<String, String> a = new LinkedHashMap<>();
		a.put("tries", String.valueOf(Math.max(0, tries)));
		a.put("boxes", String.valueOf(CardEngine.packsFor(boxes)));
		a.put("pack_seed", String.valueOf(packSeed));
		if (opened) a.put("opened", "1");
		a.put("name", name);
		return a;
	}

	/** 結果の読み取り（win と /zenbu skip は勝ち扱い）。 */
	public static boolean isWin(String result) {
		return result != null && (result.startsWith("win") || result.startsWith("skip"));
	}

	public static boolean isRunning() {
		return ScreenGames.isRunning(GAME);
	}
}
