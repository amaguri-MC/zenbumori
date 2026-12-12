package amaguri.zenbumori.mystery;

import java.util.ArrayList;
import java.util.List;

/**
 * 証拠 5 つ（番号 1〜5 = mansion.evidence[0..4]）の名前・説明文の組み立て。MC に依存しない純粋な Java。
 * 章の受け渡しの値（料理名・分身の数・扉の記録）が無いとき（/zenbu goto で直接来たとき）は既定値で補う。
 */
public final class Evidence {
	public static final int COUNT = 7;
	/** 探偵の名前（未定。ここだけ直せば全部変わる。台本は {DETECTIVE} / {detective}）。 */
	public static final String DETECTIVE_NAME = "探偵";
	public static final String DEFAULT_DISH = "特製オムライス";
	public static final int DEFAULT_CLONES = 128;

	/** 台の上に出す見た目の小物（ItemDisplay のアイテム ID。各証拠 1〜3 個）。 */
	public static final String[][] PROPS = {
		{"minecraft:rabbit_stew"},
		{"minecraft:map"},
		{"minecraft:brush"},
		{"minecraft:paper"},
		{"minecraft:writable_book"},
		{"minecraft:spyglass"},
		{},
	};

	private Evidence() {}

	public static String dish(String dish) {
		return dish == null || dish.isBlank() ? DEFAULT_DISH : dish.trim();
	}

	/** 分身の数（0 以下なら既定 128）。 */
	public static int clones(int clones) {
		return clones <= 0 ? DEFAULT_CLONES : clones;
	}

	/** 最後の部屋に実際にいた数（0 以下なら clones - 1）。 */
	public static int seen(int clones, int seen) {
		int c = clones(clones);
		return seen <= 0 ? Math.max(0, c - 1) : seen;
	}

	public static String gateLog(String log, int clones) {
		return log == null || log.isBlank() ? "+100 → ×2 → −30 → … = " + clones(clones) : log.trim();
	}

	/** 証拠の名前（n は 1〜7）。 */
	public static String name(int n, String dish) {
		return switch (n) {
			case 1 -> "食べかけの" + dish(dish);
			case 2 -> "館の見取り図";
			case 3 -> "壁の低い所のすり跡";
			case 4 -> "扉の記録";
			case 5 -> "出荷台帳と売上帳";
			case 6 -> "壁の小さな穴";
			case 7 -> "胸の傷口";
			default -> "？？？";
		};
	}

	/** 短い名前（カードの下の 1 行用）。 */
	public static String shortName(int n) {
		return switch (n) {
			case 1 -> "料理";
			case 2 -> "見取り図";
			case 3 -> "すり跡";
			case 4 -> "扉の記録";
			case 5 -> "台帳";
			case 6 -> "小さな穴";
			case 7 -> "傷口";
			default -> "？";
		};
	}

	/**
	 * 証拠の説明文（法廷の証拠ファイルにもそのまま出る）。
	 * 最後の気づき（数字の扉）より前に、分身・小さい人・子供・毒キノコ・小麦粉の話を匂わせない。
	 */
	public static String text(int n, String dish, int clones, int seen, String gateLog) {
		String d = dish(dish);
		int c = clones(clones);
		String log = gateLog(gateLog, clones);
		return switch (n) {
			case 1 -> "主人公が作った「" + d + "」。ひと口かじった跡がある。傷んではいない、ふつうの料理だ。";
			case 2 -> "館の最後の部屋の見取り図。部屋は石の壁に囲まれていて、出入口は扉がひとつだけ。";
			case 3 -> "扉の横の壁の、床に近い低い所に、何かが擦れたような跡が残っている。";
			case 4 -> "廊下の数字の扉を通った記録「" + log + "」。最後に記録された数は " + c + "。";
			case 5 -> "ノーリの出荷台帳とガランの売上帳。事件のあった時刻はどちらも仕事中で、記録がびっしり残っている。";
			case 6 -> "最後の部屋の扉の横の壁にあいた、ごく小さな穴。人は通れない大きさだ。部屋は密室のはずだったが…。";
			case 7 -> "倒れていた人の胸に、針で刺したような小さな傷。血は出ていない。死因は、小さな物での一突きのようだ。";
			default -> "";
		};
	}

	/** 拾った時のひとこと。 */
	public static String found(int n) {
		return switch (n) {
			case 1 -> "食べかけの料理。";
			case 2 -> "館の見取り図だ。";
			case 3 -> "壁の低い所に、擦れた跡がある。";
			case 4 -> "扉の記録だ。";
			case 5 -> "帳簿には、細かい記録がびっしり。";
			case 6 -> "壁に、小さな穴がある…？";
			case 7 -> "刺し傷…。";
			default -> "";
		};
	}

	/** "1,2,3" → [1,2,3]。範囲外・重複は捨てる。空なら全部。 */
	public static List<Integer> parseList(String s) {
		List<Integer> out = new ArrayList<>();
		if (s != null) {
			for (String p : s.split(",")) {
				try {
					int v = Integer.parseInt(p.trim());
					if (v >= 1 && v <= COUNT && !out.contains(v)) out.add(v);
				} catch (NumberFormatException ignored) {
				}
			}
		}
		if (out.isEmpty()) for (int i = 1; i <= COUNT; i++) out.add(i);
		return out;
	}

	/** ビット（bit n-1）で持った集めた証拠 → "1,3,5"。 */
	public static String listOf(int mask) {
		StringBuilder b = new StringBuilder();
		for (int i = 1; i <= COUNT; i++) {
			if ((mask & (1 << (i - 1))) != 0) {
				if (b.length() > 0) b.append(',');
				b.append(i);
			}
		}
		return b.toString();
	}

	public static int count(int mask) {
		return Integer.bitCount(mask & ((1 << COUNT) - 1));
	}
}
