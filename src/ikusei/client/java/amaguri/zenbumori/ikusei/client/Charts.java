package amaguri.zenbumori.ikusei.client;

import java.util.SplittableRandom;

/** 料理の音ゲーの譜面（固定の型＋seed の少しの揺らぎ）。MC に依存しない。 */
public final class Charts {
	private Charts() {}

	/** 1 つの譜面。bars の 1 文字 = 1 スロット（8 スロット = 1 小節）。L D U R = 左 下 上 右、. = 休み。 */
	public record Chart(String title, int tps, String[] bars, int[] roots) {
		public int slots() {
			return bars.length * 8;
		}
	}

	/** 0〜3 = DISHES、4 = 特製オムライス。 */
	public static final Chart[] ALL = {
		new Chart("オムライス", 6, new String[] {
			"L...D...", "U...R...", "L.D.U.R.", "R...L...",
			"D.U.D.U.", "L...R...", "L.D.U.R.", "R.U.D.L.",
			"LD..UR..", "L.R.D.U.", "L.D.U.R.", "L...R..."}, new int[] {0, 5, 7, 3}),
		new Chart("カレー", 5, new String[] {
			"L.D.U.R.", "LD..UR..", "R.U.D.L.", "L.L.R.R.",
			"D.U.D.U.", "LDUR....", "RULD....", "L.D.U.R.",
			"LD.RUD.L", "R.R.L.L.", "D.UDU.R.", "L.D.U.R."}, new int[] {0, 3, 7, 5}),
		new Chart("パンケーキ", 6, new String[] {
			"L.D..U.R", "L..D.U..", "R.U..D.L", "L.R.D.U.",
			"D..U.R.L", "LD.UR.D.", "L.R.L.R.", "U.D.U.D.",
			"L.DR.UL.", "R.D.L.U.", "LDU.RUD.", "L.D.U.R."}, new int[] {0, 7, 5, 2}),
		new Chart("ハンバーグ", 5, new String[] {
			"LDUR.LDU", "R.LD.URL", "D.U.D.U.", "LRLR.UDU",
			"DUDU.LRL", "LDUR.DUD", "R.L.R.L.", "UDLR.RLD",
			"LD.DU.UR", "LRUD.LRD", "L.D.UDUR", "LDURRUDL"}, new int[] {0, 5, 3, 7}),
		new Chart("特製オムライス", 5, new String[] {
			"L.D.U.R.", "L.D.U.R.", "LD.RUD.L", "R.U.D.L.",
			"D.U.LRLR", "LDUR.RUD", "L.LRR.D.", "U.UDD.L.",
			"LD.UR.DU", "RL.LR.UD", "LDUR.DUL", "RULD.LDR",
			"L.D.U.R.", "LDUR.LDU", "RULDRULD", "L.D.U.R."}, new int[] {0, 5, 7, 3}),
	};

	/** 準備のカウントダウン（tick）。譜面の時間 0 より前。 */
	public static final int LEAD = 72;

	public static final class Notes {
		public int n;
		public int[] time = new int[200];
		public int[] lane = new int[200];
		public int[] bar = new int[200];
		public int lastTime;
	}

	/** seed の揺らぎで一部のレーンを入れ替えて音符の列を作る。 */
	public static Notes build(Chart c, SplittableRandom rng) {
		Notes o = new Notes();
		for (int b = 0; b < c.bars.length; b++) {
			String bar = c.bars[b];
			for (int s = 0; s < 8; s++) {
				char ch = bar.charAt(s);
				if (ch == '.') continue;
				int lane = ch == 'L' ? 0 : ch == 'D' ? 1 : ch == 'U' ? 2 : 3;
				if (rng.nextInt(14) == 0) lane = 3 - lane;
				if (o.n == o.time.length) break;
				o.time[o.n] = (b * 8 + s) * c.tps;
				o.lane[o.n] = lane;
				o.bar[o.n] = b;
				o.n++;
				o.lastTime = (b * 8 + s) * c.tps;
			}
		}
		return o;
	}
}
