package amaguri.zenbumori.fight;

/**
 * 格闘ゲームの判定の純粋関数（MC に依存しない。sim と FightTests の両方が使う）。
 * 方向は「テンキー表記・向き相対」：前=6、後ろ=4、下=2、斜め前下=3、…、ニュートラル=5。
 * 入力ビットは中核の In と同じ値（UP=1, DOWN=2, LEFT=4, RIGHT=8）。
 */
public final class FightRules {
	public static final int UP = 1, DOWN = 2, LEFT = 4, RIGHT = 8;
	/** 技の高さ：中段（立ちでもしゃがみでもガードできる）、下段（しゃがみガードだけ）、上段（立ちガードだけ）。 */
	public static final int LVL_MID = 0, LVL_LOW = 1, LVL_OVERHEAD = 2;
	/** コマンドを見る入力の長さ（tick）。 */
	public static final int WINDOW = 18;

	private FightRules() {}

	/** 入力ビット → 向き相対のテンキー方向。facing は右向き=+1、左向き=-1。 */
	public static int dir(int input, int facing) {
		boolean f = (input & (facing > 0 ? RIGHT : LEFT)) != 0;
		boolean b = (input & (facing > 0 ? LEFT : RIGHT)) != 0;
		if (f && b) {
			f = false;
			b = false;
		}
		boolean u = (input & UP) != 0, d = (input & DOWN) != 0;
		if (u && d) u = false;
		if (d) return f ? 3 : b ? 1 : 2;
		if (u) return f ? 9 : b ? 7 : 8;
		return f ? 6 : b ? 4 : 5;
	}

	/** 履歴（古い→新しい、n 個）から、ニュートラルと連続を除いた方向の並び（直近 WINDOW 個から）。 */
	public static int[] tokens(int[] hist, int n) {
		int[] out = new int[WINDOW];
		int m = 0;
		int from = Math.max(0, n - WINDOW);
		int last = -1;
		for (int i = from; i < n; i++) {
			int d = hist[i];
			if (d == 5 || d == last) continue;
			out[m++] = d;
			last = d;
		}
		int[] r = new int[m];
		System.arraycopy(out, 0, r, 0, m);
		return r;
	}

	private static boolean isDown(int d) {
		return d == 1 || d == 2;
	}

	/** 昇龍コマンド（→↓↘）：6 → 2 → 3 の順で、最後が 3。 */
	public static boolean uppercut(int[] hist, int n) {
		int[] t = tokens(hist, n);
		if (t.length == 0 || t[t.length - 1] != 3) return false;
		int stage = 0;
		for (int d : t) {
			if (stage == 0 && d == 6) stage = 1;
			else if (stage == 1 && d == 2) stage = 2;
			else if (stage == 2 && d == 3) stage = 3;
		}
		return stage == 3;
	}

	/** 波動コマンド（↓↘→）：下 → 斜め前下 → 前、最後が 6。やさしく、「↓↘ だけ（前を経由していない）」も可。 */
	public static boolean fireball(int[] hist, int n) {
		int[] t = tokens(hist, n);
		int len = t.length;
		if (len < 2) return false;
		int last = t[len - 1];
		if (last == 6) {
			int stage = 0;
			for (int d : t) {
				if (stage == 0 && isDown(d)) stage = 1;
				else if (stage == 1 && d == 3) stage = 2;
				else if (stage == 2 && d == 6) stage = 3;
			}
			if (stage == 3) return true;
			// ↓→（斜めを通らず）も許す
			boolean sawDown = false;
			for (int i = 0; i < len - 1; i++) if (isDown(t[i])) sawDown = true;
			return sawDown && len >= 2 && (isDown(t[len - 2]) || t[len - 2] == 3);
		}
		if (last == 3) {
			// ↓↘ で止めてボタン：前から来ていない（6 → 2 → 3 は昇龍）ときだけ
			if (!isDown(t[len - 2])) return false;
			for (int i = 0; i < len - 2; i++) if (t[i] == 6) return false;
			return true;
		}
		return false;
	}

	/** 矩形の重なり。 */
	public static boolean overlap(double ax0, double ay0, double ax1, double ay1, double bx0, double by0, double bx1, double by1) {
		return ax0 < bx1 && bx0 < ax1 && ay0 < by1 && by0 < ay1;
	}

	/** 攻撃の当たり枠の x 範囲 [min, max]（x は攻撃者の位置、facing は向き、off0..off1 は前方へのずれ）。 */
	public static double[] boxX(double x, int facing, double off0, double off1) {
		return facing > 0 ? new double[] {x + off0, x + off1} : new double[] {x - off1, x - off0};
	}

	/** コンボ補正：2 発目以降は 1 発ごとに 12% 減って、最低 40%。 */
	public static int scaledDamage(int base, int hitNo) {
		double k = 1.0 - 0.12 * Math.max(0, hitNo - 1);
		if (k < 0.4) k = 0.4;
		return Math.max(1, (int) Math.round(base * k));
	}

	/** ガードできるか。holdingBack=後ろを入れている、crouching=しゃがみ。 */
	public static boolean blocks(int level, boolean holdingBack, boolean crouching) {
		if (!holdingBack) return false;
		return switch (level) {
			case LVL_LOW -> crouching;
			case LVL_OVERHEAD -> !crouching;
			default -> true;
		};
	}
}
