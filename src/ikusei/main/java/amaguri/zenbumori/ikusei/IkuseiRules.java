package amaguri.zenbumori.ikusei;

/**
 * 育成の数字の決まり（MC に依存しない純粋な計算。クライアントの GameSim とサーバーのテストの両方が使う）。
 * 時間は tick（1/20 秒）。進行度 prog は「1 倍速の tick × 100」で持つ（きずなで速くなる分を整数で扱うため）。
 * きずなは内部では 0〜1000（表示は 1/10 して 0〜100）。
 */
public final class IkuseiRules {
	private IkuseiRules() {}

	/** 1 倍速で最終進化までに要る tick（8 分）。 */
	public static final int TOTAL = 9600;
	/** 段階の始まり（1 倍速 tick）。0 ぷにまる / 1 ぴよもち / 2 ふわりん / 3 ??? / 4 大人。 */
	public static final int[] STAGE_FROM = {0, 2000, 4300, 7000, 9600};
	public static final String[] STAGE_NAME = {"ぷにまる", "ぴよもち", "ふわりん", "???", ""};
	public static final int MAX_STAGE = 4;

	/** きずな 100 のときの速さの上乗せ（%）。 */
	public static final int BOND_SPEED_PERCENT = 50;

	public static final int HEARTS = 4;
	public static final int STAT_MAX = HEARTS * 100;
	/** おなかがこれ以上だと、ごはんを いやがる。 */
	public static final int FULL_LIMIT = 300;

	public static final String SPECIAL_DISH = "特製オムライス";
	public static final String[] DISHES = {"オムライス", "カレー", "パンケーキ", "ハンバーグ"};

	/** きずな（0〜1000）→ 1 tick に進む量（100 = 等倍）。 */
	public static int rate100(int bondT) {
		int b = Math.max(0, Math.min(1000, bondT));
		return 100 + b * BOND_SPEED_PERCENT / 1000;
	}

	/** 進行度から段階（0〜4）。 */
	public static int stageOf(long prog100) {
		int s = 0;
		for (int i = 1; i <= MAX_STAGE; i++) if (prog100 >= (long) STAGE_FROM[i] * 100) s = i;
		return s;
	}

	/** そのきずなのまま放っておいたとき、最終進化まであと何 tick。 */
	public static long ticksLeft(long prog100, int bondT) {
		long need = (long) TOTAL * 100 - prog100;
		if (need <= 0) return 0;
		int r = rate100(bondT);
		return (need + r - 1) / r;
	}

	/** ハートの数（0〜4）。 */
	public static int hearts(int v) {
		return Math.max(0, Math.min(HEARTS, (v + 99) / 100));
	}

	public static int bond(int bondT) {
		return Math.max(0, Math.min(100, bondT / 10));
	}

	/** 音ゲーの点（0〜100）。パーフェクト 100%、グッド 60%。 */
	public static int score100(int perfect, int good, int total) {
		if (total <= 0) return 0;
		return (perfect * 100 + good * 60) / total;
	}

	/** ★1〜3。 */
	public static int stars(int score100) {
		return score100 >= 85 ? 3 : score100 >= 50 ? 2 : 1;
	}

	/** 料理でふえるきずな（内部値）。 */
	public static int cookBond(int stars, boolean special) {
		int base = stars == 3 ? 100 : stars == 2 ? 60 : 30;
		return special ? base * 3 / 2 : base;
	}

	/** 料理でふえるハラ。 */
	public static int cookHunger(int stars) {
		return 80 + 40 * stars;
	}

	/** 料理でふえるゴキゲン。 */
	public static int cookMood(int stars) {
		return 30 * stars;
	}

	/** 特製オムライスで進む進行度（100 倍値）。 */
	public static int specialProgress100(int stars) {
		return 100 * 100 * stars;
	}

	/** 表示用：あと何分くらい（切り上げ。最低 1）。 */
	public static int minutesLeft(long prog100, int bondT) {
		long t = ticksLeft(prog100, bondT);
		return (int) Math.max(1, (t + 1199) / 1200);
	}
}
