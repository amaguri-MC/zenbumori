package amaguri.zenbumori.race;

import java.util.ArrayList;
import java.util.List;

/** レースの計算（MC に依存しない。RaceTests で確かめる）。 */
public final class RaceMath {
	private RaceMath() {}

	public static final int LAPS = 3;
	/** 中心線からこれより離れたら「コース外」（周回を数えない）。 */
	public static final double OFF_TRACK = 14.0;
	/** 1 tick に進んでよい中心線の番号の幅（後ろ・前）。 */
	public static final int WINDOW_BACK = 3, WINDOW_FWD = 6;

	/** 閉じた折れ線を spacing ブロックごとに打ち直す。pts は {x, y, z}。 */
	public static List<double[]> densify(List<double[]> pts, double spacing) {
		List<double[]> out = new ArrayList<>();
		int n = pts.size();
		if (n < 2) return new ArrayList<>(pts);
		for (int i = 0; i < n; i++) {
			double[] a = pts.get(i), b = pts.get((i + 1) % n);
			double len = Math.hypot(b[0] - a[0], b[2] - a[2]);
			int k = Math.max(1, (int) Math.round(len / spacing));
			for (int j = 0; j < k; j++) {
				double t = (double) j / k;
				out.add(new double[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t});
			}
		}
		return out;
	}

	public static int nearestGlobal(double[] xs, double[] zs, double x, double z) {
		int best = 0;
		double bd = Double.MAX_VALUE;
		for (int i = 0; i < xs.length; i++) {
			double d = sq(xs[i] - x) + sq(zs[i] - z);
			if (d < bd) {
				bd = d;
				best = i;
			}
		}
		return best;
	}

	static double sq(double v) {
		return v * v;
	}

	/** -n/2 < r <= n/2 に折り返した差。 */
	public static int wrapDelta(int to, int from, int n) {
		int d = Math.floorMod(to - from, n);
		if (d > n / 2) d -= n;
		return d;
	}

	/** 周回の進み具合。prog は中心線の番号の通算（0 がスタートライン、N で 1 周）。 */
	public static final class Progress {
		public int idx;
		public int prog;
		public int lostTicks;
		public int finishedTick = -1;

		public Progress() {}

		/** スタート位置で初期化（ラインの後ろなら負の値から）。 */
		public void init(double[] xs, double[] zs, double x, double z) {
			int n = xs.length;
			idx = nearestGlobal(xs, zs, x, z);
			prog = idx > n / 2 ? idx - n : idx;
			lostTicks = 0;
			finishedTick = -1;
		}

		/**
		 * 今の位置で更新。直前の番号の近く（窓）だけを見るので、逆走は減り・ショートカットは数えない。
		 * 戻り値：コース上にいれば true。
		 */
		public boolean update(double[] xs, double[] zs, double x, double z) {
			int n = xs.length;
			int best = idx;
			double bd = Double.MAX_VALUE;
			for (int k = -WINDOW_BACK; k <= WINDOW_FWD; k++) {
				int i = Math.floorMod(idx + k, n);
				double d = sq(xs[i] - x) + sq(zs[i] - z);
				if (d < bd) {
					bd = d;
					best = i;
				}
			}
			if (bd > OFF_TRACK * OFF_TRACK) {
				lostTicks++;
				return false;
			}
			lostTicks = 0;
			prog += wrapDelta(best, idx, n);
			idx = best;
			return true;
		}

		/** 終えた周回数。 */
		public int lapsDone(int n) {
			return Math.floorDiv(prog, n);
		}

		/** 表示する周回（1〜LAPS）。 */
		public int lapShown(int n) {
			return Math.max(1, Math.min(LAPS, lapsDone(n) + 1));
		}

		public boolean finished(int n) {
			return prog >= LAPS * n;
		}
	}

	// ---------- チビの速さ ----------

	/** 挑戦回数（負けた回数）ごとの直線の速さ（最高速に対する倍率）。負けるたび 4.5% 遅くなる。 */
	public static double chibiSpeedFactor(int tries) {
		return Math.max(0.80, 1.06 - 0.045 * Math.max(0, tries));
	}

	/** 挑戦回数ごとの曲がる速さ（度/tick）。 */
	public static double chibiTurnRate(int tries) {
		return Math.max(4.2, 5.2 - 0.25 * Math.max(0, tries));
	}

	/**
	 * ラバーバンド：gap = チビの進み − 先頭プレイヤーの進み（ブロック。正ならチビが前）。
	 * チビが 30 ブロックより前に出すぎたら少し緩め（最大 −10%）、プレイヤーに抜かれたら少し追い上げる（最大 +6%）。
	 */
	public static double rubberBand(double gap) {
		if (gap > 30) return 1 - Math.min(0.10, (gap - 30) * 0.002);
		if (gap < 0) return 1 + Math.min(0.06, -gap * 0.003);
		return 1;
	}

	/** カーブで出せる速さ：半径 R を曲がれる最大（v = R × 角速度）。 */
	public static double cornerSpeed(double radius, double turnDegPerTick) {
		return radius * Math.toRadians(turnDegPerTick);
	}

	/** 3 点を通る円の半径（直線なら大きな値）。 */
	public static double radius(double ax, double az, double bx, double bz, double cx, double cz) {
		double a = Math.hypot(bx - cx, bz - cz), b = Math.hypot(ax - cx, az - cz), c = Math.hypot(ax - bx, az - bz);
		double cross = Math.abs((bx - ax) * (cz - az) - (bz - az) * (cx - ax));
		if (cross < 1e-6) return 1e6;
		return a * b * c / (2 * cross);
	}

	// ---------- アイテム ----------

	public static final int ITEM_NONE = 0, ITEM_MUSHROOM = 1, ITEM_BANANA = 2, ITEM_SPIKE = 3;

	/** アイテムの抽選（r は 0..1 の乱数）。チビより後ろならダッシュとトゲボールが出やすい。 */
	public static int rollItem(boolean behindChibi, double r) {
		if (behindChibi) return r < 0.45 ? ITEM_MUSHROOM : r < 0.85 ? ITEM_SPIKE : ITEM_BANANA;
		return r < 0.30 ? ITEM_MUSHROOM : r < 0.50 ? ITEM_SPIKE : ITEM_BANANA;
	}

	public static String rankName(int rank) {
		return switch (rank) {
			case 1 -> "1st";
			case 2 -> "2nd";
			case 3 -> "3rd";
			default -> rank + "th";
		};
	}

	/** 時間（tick）を「1:23.45」に。 */
	public static String time(long ticks) {
		long ms = ticks * 50;
		return String.format("%d:%02d.%02d", ms / 60000, (ms / 1000) % 60, (ms % 1000) / 10);
	}
}
