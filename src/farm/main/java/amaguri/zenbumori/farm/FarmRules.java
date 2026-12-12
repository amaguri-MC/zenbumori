package amaguri.zenbumori.farm;

/** FARM の数字のルール（MC に依存しない純粋な計算。FarmTests で確かめる）。 */
public final class FarmRules {
	/** 作物の種類（0=カブ 1=トマト 2=ナス 3=スイカ）。 */
	public static final String[] KIND_IDS = {"turnip", "tomato", "eggplant", "melon"};
	public static final String[] KIND_NAMES = {"カブ", "トマト", "ナス", "スイカ"};
	/** 1 個あたりの出荷単価（G）。 */
	public static final int[] PRICE = {20, 35, 35, 80, 100, 150, 200, 50};
	/** 出荷品の名前（0〜3 作物 / 4〜6 ミルク S・M・L / 7 たまご）。 */
	public static final String[] PRODUCT_NAMES = {"カブ", "トマト", "ナス", "スイカ", "ミルクS", "ミルクM", "ミルクL", "たまご"};
	/** 牧場の 1 日（朝から次の朝まで）の tick。約 2 分。 */
	public static final int DAY_TICKS = 2400;
	public static final int MAX_FRIEND = 100;

	/** 基本の目標額（G）。約 6〜8 分で届く想定（見積もりは返答参照）。 */
	public static final int BASE_GOAL = 10000;
	/** 黄金スイカのボーナス（G）。 */
	public static final int GOLD_BONUS = 3000;

	/** 育ち切るまでの段階数（0〜3）。 */
	public static final int MAX_AGE = 3;
	/** 水やり済みで 1 段階進むのに要る tick（3 段階 × 267 = 801 tick ≒ 40 秒）。 */
	public static final int STAGE_TICKS = 267;

	private FarmRules() {}

	/** 目標額：n = max(1, 人数)、BASE × (1 + 0.5 × (n−1))。 */
	public static int goal(int players) {
		int n = Math.max(1, players);
		return BASE_GOAL * (2 + (n - 1)) / 2;
	}

	/** 出荷額：counts[kind] 個ずつ。 */
	public static int shipValue(int[] counts) {
		int sum = 0;
		for (int i = 0; i < PRICE.length && i < counts.length; i++) sum += PRICE[i] * Math.max(0, counts[i]);
		return sum;
	}

	/** 育つ 1 回分の結果。水やりしていない（wet=false）か育ち切っていれば変わらない。 */
	public static int nextAge(int age, boolean wet) {
		if (!wet || age >= MAX_AGE) return Math.min(age, MAX_AGE);
		return age + 1;
	}

	/** 種をまいてから（水やり済みで）育ち切るまでの tick。 */
	public static int totalGrowTicks(int fromAge) {
		return Math.max(0, MAX_AGE - fromAge) * STAGE_TICKS;
	}

	/** 目標に届いたか。 */
	public static boolean reached(int gold, int players) {
		return gold >= goal(players);
	}

	/** なかよし度からミルクの大きさ（0=S 1=M 2=L）。 */
	public static int milkSize(int friend) {
		return friend < 30 ? 0 : friend < 70 ? 1 : 2;
	}

	/** 章に入ってからの tick から 日付（1 始まり）。 */
	public static int dayOf(long chapterTicks) {
		return 1 + (int) (chapterTicks / DAY_TICKS);
	}

	/** 「+80G」の文字。 */
	public static String plusText(int amount) {
		return "+" + amount + "G";
	}

	/** 選果台で遊び終えた結果（"gold;score=N" / "over;score=N" / "skip"）が黄金スイカか（skip も成功扱い）。 */
	public static boolean isGoldResult(String result) {
		return result != null && (result.equals("skip") || result.startsWith("gold"));
	}

	/** 結果の score=N を読む（無ければ 0）。 */
	public static int scoreOf(String result) {
		if (result == null) return 0;
		int i = result.indexOf("score=");
		if (i < 0) return 0;
		int j = i + 6, k = j;
		while (k < result.length() && Character.isDigit(result.charAt(k))) k++;
		try {
			return k > j ? Integer.parseInt(result.substring(j, k)) : 0;
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/** 黄金スイカに届かなかった時のなぐさめの出荷額（スコア 20 点につき 1G、最大 60G）。 */
	public static int consolation(int score) {
		return Math.max(0, Math.min(60, score / 20));
	}
}
