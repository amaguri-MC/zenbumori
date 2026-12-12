package amaguri.zenbumori.horror;

import java.util.ArrayList;
import java.util.List;

/** 数字の扉の計算（純粋関数。MC に依存しない）。 */
public final class Gates {
	public static final int CAP = 99999;
	/** 実体で出す分身の上限（1 人あたり）。 */
	public static final int MAX_SHOWN = 40;
	/** /zenbu goto で直接来たときの既定。 */
	public static final int DEFAULT_CLONES = 128;

	public enum Op {
		ADD("+"), MUL("×"), SUB("−"), DIV("÷");

		public final String sign;

		Op(String sign) {
			this.sign = sign;
		}
	}

	public record Door(Op op, int v) {
		public int apply(int n) {
			return switch (op) {
				case ADD -> (int) Math.min(CAP, (long) n + v);
				case MUL -> (int) Math.min(CAP, (long) n * v);
				case SUB -> Math.max(0, n - v);
				case DIV -> v == 0 ? n : n / v;
			};
		}

		public String label() {
			return op.sign + v;
		}

		/** 広告ゲームの色分け（青＝増える、赤＝減る）。 */
		public boolean good() {
			return op == Op.ADD || op == Op.MUL;
		}
	}

	public record Result(int count, String log) {}

	private static Door a(int v) {
		return new Door(Op.ADD, v);
	}

	private static Door m(int v) {
		return new Door(Op.MUL, v);
	}

	private static Door s(int v) {
		return new Door(Op.SUB, v);
	}

	private static Door d(int v) {
		return new Door(Op.DIV, v);
	}

	/**
	 * 扉の並び（固定）。各行が [左, 右]。左だけ通ると 1→101→202→172→86→136→128、
	 * 右だけ通ると 1→81→181→141→47→117→127。どの組み合わせでも 80〜170 に収まる。
	 */
	public static final Door[][] PAIRS = {
		{a(100), a(80)},
		{m(2), a(100)},
		{s(30), s(40)},
		{d(2), d(3)},
		{a(50), a(70)},
		{s(8), a(10)},
	};

	/** 初期値。 */
	public static final int START = 1;

	/** 扉を 1 つくぐる。 */
	public static int apply(int n, Door d) {
		return d.apply(n);
	}

	/** 対 i の左右どちらか。 */
	public static Door door(int pair, boolean right) {
		Door[] p = PAIRS[Math.floorMod(pair, PAIRS.length)];
		return right ? p[1] : p[0];
	}

	/** 全部の対を通ったときの結果（rights[i] = i 番目で右を選んだか）。 */
	public static Result run(boolean[] rights) {
		int n = START;
		List<Door> used = new ArrayList<>();
		for (int i = 0; i < PAIRS.length; i++) {
			Door d = door(i, i < rights.length && rights[i]);
			n = d.apply(n);
			used.add(d);
		}
		return new Result(n, log(used, n));
	}

	/** 「+100 → ×2 → −30 … = 128」。 */
	public static String log(List<Door> used, int result) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < used.size(); i++) {
			if (i > 0) sb.append(" → ");
			sb.append(used.get(i).label());
		}
		return sb.append(" = ").append(result).toString();
	}

	/** 左だけ通った場合（= 既定の記録）。 */
	public static Result defaults() {
		return run(new boolean[PAIRS.length]);
	}

	/** 進行方向の座標 a が、扉の座標 ga を前向きに越えたか。 */
	public static boolean crossed(double prevA, double nowA, double gateA) {
		return prevA < gateA && nowA >= gateA;
	}

	/** 横方向の位置（右が正）から、右の扉か。 */
	public static boolean isRight(double lateral) {
		return lateral >= 0;
	}

	/** 実体で出す分身の数。 */
	public static int shown(int count) {
		return Math.max(0, Math.min(MAX_SHOWN, count));
	}
}
