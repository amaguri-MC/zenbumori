package amaguri.zenbumori.ikusei;

import amaguri.zenbumori.ChapterLogic;
import amaguri.zenbumori.Director;
import amaguri.zenbumori.Prompts;
import amaguri.zenbumori.ScreenGames;
import amaguri.zenbumori.Stage;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * IKUSEI：画面ゲーム egg（卵を温める）→ 名前入力（代表者）→ ikusei（育成＋料理の音ゲー）→ CONFESS へ。
 * 実体・アイテムは出さない（全部画面の中）。
 */
public final class IkuseiLogic implements ChapterLogic {
	static final String DEFAULT_NAME = "タマコ";
	static final int DEFAULT_BOND = 80;

	private enum Phase { EGG, NAMING, GROW, DONE }

	private Phase phase = Phase.DONE;
	/** 章に入るたびに増やす。古い画面・入力待ちからの返事を捨てる。 */
	private int gen;
	private int askToken;
	private UUID asked;

	@Override
	public void enter(MinecraftServer s) {
		gen++;
		asked = null;
		Stage.tpAll(s, "farm.watch");
		Director.objective(s, "たまごを あたためよう（ひだり・みぎ を こうごに れんだ）");
		phase = Phase.EGG;
		int g = gen;
		ScreenGames.start(s, "egg", Map.of("help", "1"), r -> {
			if (g == gen) onEgg(s, r);
		});
	}

	@Override
	public void tick(MinecraftServer s) {
		if (phase != Phase.NAMING || Director.serverTicks() % 10 != 0) return;
		// 名前入力中の代表者が抜けた（か代表者が替わった）ら、新しい代表者に聞き直す
		ServerPlayer rep = Director.rep(s);
		if (rep == null) return;
		if (asked == null || !asked.equals(rep.getUUID())) askName(s);
	}

	@Override
	public void exit(MinecraftServer s) {
		gen++;
		asked = null;
		phase = Phase.DONE;
		Director.objective(s, "");
		// 孵卵器のブロックは次の章が何でも残さない
		amaguri.zenbumori.farm.Farming.clearIncubator(amaguri.zenbumori.Stage.level(s));
	}

	@Override
	public void join(ServerPlayer player) {
		Stage.tp(player, "farm.watch");
	}

	private void onEgg(MinecraftServer s, String result) {
		if ("skip".equals(result)) {
			// skip は既定値で進める（名前もそのまま）
			Director.setHeroineName(s, DEFAULT_NAME);
			startGrow(s);
			return;
		}
		phase = Phase.NAMING;
		Director.objective(s, "名前を つけてあげよう");
		Director.telop(s, "うまれた！", "なまえを つけてあげよう", 0xFFE08A, 60);
		askName(s);
	}

	private void askName(MinecraftServer s) {
		ServerPlayer rep = Director.rep(s);
		if (rep == null) {
			asked = null;
			return;
		}
		asked = rep.getUUID();
		int token = ++askToken;
		int g = gen;
		Prompts.ask(rep, "名前をつけてあげよう", "ひらがな・カタカナ 8 文字まで", 8, text -> {
			if (g != gen || token != askToken || phase != Phase.NAMING) return;
			Director.setHeroineName(s, cleanName(text));
			startGrow(s);
		});
	}

	/** 名前の整形（空白・記号を除いて 8 文字まで。空なら既定値）。 */
	static String cleanName(String raw) {
		if (raw == null) return DEFAULT_NAME;
		StringBuilder b = new StringBuilder();
		raw.codePoints().forEach(cp -> {
			if (!Character.isWhitespace(cp) && !Character.isISOControl(cp) && cp != '=' && cp != ';') b.appendCodePoint(cp);
		});
		String t = b.toString();
		if (t.codePointCount(0, t.length()) > 8) t = t.substring(0, t.offsetByCodePoints(0, 8));
		return t.isEmpty() ? DEFAULT_NAME : t;
	}

	private void startGrow(MinecraftServer s) {
		phase = Phase.GROW;
		asked = null;
		String name = Director.heroineName(s);
		Director.objective(s, name + " を そだてて、きずなを ふかめよう（ごはん・あそぶ・おふろ）");
		int g = gen;
		ScreenGames.start(s, "ikusei", Map.of("name", name, "help", "1"), r -> {
			if (g == gen) onGrown(s, r);
		});
	}

	private void onGrown(MinecraftServer s, String result) {
		Grown gr = parse(result);
		Director.setText(s, "ikusei.dish", gr.dish());
		Director.setFlag(s, "ikusei.bond", gr.bond());
		phase = Phase.DONE;
		Director.advance(s);
	}

	record Grown(String dish, int bond) {}

	/** "grown;dish=特製オムライス;bond=87" を読む。skip・壊れた値は既定値。 */
	static Grown parse(String result) {
		String dish = IkuseiRules.SPECIAL_DISH;
		int bond = DEFAULT_BOND;
		if (result != null && result.startsWith("grown")) {
			for (String part : result.split(";")) {
				if (part.startsWith("dish=") && part.length() > 5) dish = part.substring(5);
				else if (part.startsWith("bond=")) {
					try {
						bond = Math.max(0, Math.min(100, Integer.parseInt(part.substring(5).trim())));
					} catch (NumberFormatException ignored) {
					}
				}
			}
		}
		return new Grown(dish, bond);
	}
}
