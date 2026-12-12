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
		{"minecraft:red_mushroom"},
		{"minecraft:sugar", "minecraft:leather_boots"},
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

	/** 証拠の名前（n は 1〜5）。 */
	public static String name(int n, String dish) {
		return switch (n) {
			case 1 -> "食べかけの" + dish(dish);
			case 2 -> "毒キノコのかけら";
			case 3 -> "小麦粉の足あと";
			case 4 -> "扉の記録";
			case 5 -> "出荷台帳と売上帳";
			case 6 -> "壁の小さな穴";
			case 7 -> "胸の傷口";
			default -> "？？？";
		};
	}

	/** 短い名前（カードの下の 1 行用。全角 5 文字ほど）。 */
	public static String shortName(int n) {
		return switch (n) {
			case 1 -> "料理";
			case 2 -> "毒キノコ";
			case 3 -> "足あと";
			case 4 -> "扉の記録";
			case 5 -> "台帳";
			case 6 -> "小さな穴";
			case 7 -> "傷口";
			default -> "？";
		};
	}

	/** 証拠の説明文（法廷の証拠ファイルにもそのまま出る）。 */
	public static String text(int n, String dish, int clones, int seen, String gateLog) {
		String d = dish(dish);
		int c = clones(clones);
		int s = seen(clones, seen);
		String log = gateLog(gateLog, clones);
		return switch (n) {
			case 1 -> "主人公が作った「" + d + "」。ひと口かじった跡があり、紫色のキノコのかけらが混ざっていた。でも、毒の量はごくわずからしい。";
			case 2 -> "毒キノコ。牧場の畑の裏の暗がりにしか生えていない。外では見かけない。";
			case 3 -> "台所にこぼれた小麦粉の上に残っていた足あと。とても小さい。人間の大人の足ではない。";
			case 4 -> "数字の扉の記録「" + log + "」。扉の計算では分身は " + c + " 体のはずだが、この部屋に付いてきたのは " + s + " 体。"
				+ (c - s) + " 体足りない。";
			case 5 -> "ノーリの出荷台帳とガランの売上帳。事件のあった時刻はどちらも仕事中で、記録がびっしり残っている。";
			case 6 -> "最後の部屋の扉の横の壁にあいた、ごく小さな穴。人間の大人はもちろん、子どもでも通れない。部屋は密室のはずだったが…。";
			case 7 -> "倒れていた人の胸に、針で刺したような小さな傷。血は出ていない。死因は毒キノコではなく、小さな物での一突きのようだ。";
			default -> "";
		};
	}

	/** 拾った時のひとこと。 */
	public static String found(int n) {
		return switch (n) {
			case 1 -> "皿の上の食べかけ。何か混ざっている…";
			case 2 -> "紫色のキノコ。見覚えがある。";
			case 3 -> "小麦粉の上に、小さな足あと。";
			case 4 -> "扉の記録だ。数が合わない…？";
			case 5 -> "帳簿には、細かい記録がびっしり。";
			case 6 -> "壁に、とても小さな穴がある…？";
			case 7 -> "小さな刺し傷…毒ではなさそうだ。";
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
