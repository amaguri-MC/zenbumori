package amaguri.zenbumori.chameleon;

/**
 * 体（64×64 のプレイヤースキン形式・内側の層だけ）の展開図。MC に依存しない（javac 単体で検査できる）。
 * 部位：0 頭・1 胴・2 右腕・3 左腕・4 右脚・5 左脚（右＝本人の右）。
 * 面：0 上・1 下・2 右・3 前・4 左・5 後（スキンの箱の並びどおり）。
 * 体の向きの座標（ローカル）：f = 前、r = 本人の右、u = 上。
 */
public final class BodyNet {
	public static final int W = 64, H = 64, N = W * H;
	public static final int PARTS = 6, FACES = 6;
	public static final String[] PART_NAMES = {"あたま", "からだ", "みぎうで", "ひだりうで", "みぎあし", "ひだりあし"};
	public static final String[] FACE_NAMES = {"うえ", "した", "みぎ", "まえ", "ひだり", "うしろ"};
	/** 部位の箱：スキン上の左上 (u,v) と大きさ (w=横, h=高さ, d=奥行き)。 */
	public static final int[][] BOX = {
		{0, 0, 8, 8, 8},
		{16, 16, 8, 12, 4},
		{40, 16, 4, 12, 4},
		{32, 48, 4, 12, 4},
		{0, 16, 4, 12, 4},
		{16, 48, 4, 12, 4}};
	/** 部位 → 帯（霊から見た背景の比べ方を分ける）。0 頭・1 胴と腕・2 脚。 */
	public static final int[] BAND = {0, 1, 1, 1, 2, 2};
	public static final int BANDS = 3;
	/** 真っ白なマネキンの色。 */
	public static final int WHITE = 0xFFFFFFFF;

	/** 面の番号（part*6+face）。塗れない所は -1。 */
	private static final int[] FACE_OF = new int[N];
	private static final int[] FACE_AREA = new int[PARTS * FACES];

	static {
		java.util.Arrays.fill(FACE_OF, -1);
		for (int p = 0; p < PARTS; p++) {
			for (int f = 0; f < FACES; f++) {
				int[] r = rect(p, f);
				for (int y = r[1]; y < r[1] + r[3]; y++) for (int x = r[0]; x < r[0] + r[2]; x++) FACE_OF[y * W + x] = p * FACES + f;
				FACE_AREA[p * FACES + f] = r[2] * r[3];
			}
		}
	}

	private BodyNet() {}

	/** 面の矩形 {x, y, w, h}（スキン上）。 */
	public static int[] rect(int part, int face) {
		int u = BOX[part][0], v = BOX[part][1], w = BOX[part][2], h = BOX[part][3], d = BOX[part][4];
		return switch (face) {
			case 0 -> new int[] {u + d, v, w, d};
			case 1 -> new int[] {u + d + w, v, w, d};
			case 2 -> new int[] {u, v + d, d, h};
			case 3 -> new int[] {u + d, v + d, w, h};
			case 4 -> new int[] {u + d + w, v + d, d, h};
			default -> new int[] {u + d + w + d, v + d, w, h};
		};
	}

	/** 部位の展開図全体の矩形 {x, y, w, h}。 */
	public static int[] netRect(int part) {
		int u = BOX[part][0], v = BOX[part][1], w = BOX[part][2], h = BOX[part][3], d = BOX[part][4];
		return new int[] {u, v, 2 * (w + d), d + h};
	}

	public static int faceAt(int x, int y) {
		if (x < 0 || y < 0 || x >= W || y >= H) return -1;
		return FACE_OF[y * W + x];
	}

	public static boolean paintable(int i) {
		return i >= 0 && i < N && FACE_OF[i] >= 0;
	}

	public static int faceArea(int faceIndex) {
		return FACE_AREA[faceIndex];
	}

	/** 真っ白なマネキン（塗れる所は白・それ以外は透明）。 */
	public static int[] blank() {
		int[] px = new int[N];
		for (int i = 0; i < N; i++) px[i] = FACE_OF[i] >= 0 ? WHITE : 0;
		return px;
	}

	/** 塗れない所を透明・塗れる所を不透明にそろえる（届いた絵の後始末）。 */
	public static void sanitize(int[] px) {
		for (int i = 0; i < N; i++) px[i] = FACE_OF[i] >= 0 ? (0xFF000000 | (px[i] & 0xFFFFFF)) : 0;
	}

	/**
	 * 各面の平均色（リニア RGB）と見える画素数。[part*6+face][4]（[3] = 見える画素数）。
	 * 他の部位に埋もれた画素（腕・脚の内側など。BodyGeom.exposed）は外から見えないので数えない。
	 */
	public static double[][] faceAverages(int[] px) {
		double[][] sum = new double[PARTS * FACES][4];
		for (int i = 0; i < N; i++) {
			int f = FACE_OF[i];
			if (f < 0 || !BodyGeom.exposed(i)) continue;
			int c = px[i];
			sum[f][0] += ColorMath.toLinear((c >> 16) & 255);
			sum[f][1] += ColorMath.toLinear((c >> 8) & 255);
			sum[f][2] += ColorMath.toLinear(c & 255);
			sum[f][3] += 1;
		}
		for (int f = 0; f < sum.length; f++) if (sum[f][3] > 0) for (int k = 0; k < 3; k++) sum[f][k] /= sum[f][3];
		return sum;
	}

	/** 面の外向きの向き（ローカル f, r, u）。 */
	public static double faceDot(int face, double f, double r, double u) {
		return switch (face) {
			case 0 -> u;
			case 1 -> -u;
			case 2 -> r;
			case 3 -> f;
			case 4 -> -r;
			default -> -f;
		};
	}

	/**
	 * 帯 band を (f, r, u) の向き（体から見た霊の方向・単位ベクトル）から見たときの見えている色（リニア RGB）。
	 * 各面の平均色を「見える面積 × 向きの cos」で重み付けして混ぜる。見える面が無ければ null。
	 */
	public static double[] visibleColor(double[][] faceAvg, int band, double f, double r, double u) {
		double[] c = new double[3];
		double wsum = 0;
		for (int p = 0; p < PARTS; p++) {
			if (BAND[p] != band) continue;
			for (int face = 0; face < FACES; face++) {
				double dot = faceDot(face, f, r, u);
				if (dot <= 0) continue;
				double[] a = faceAvg[p * FACES + face];
				double w = dot * a[3];
				if (w <= 0) continue;
				c[0] += a[0] * w;
				c[1] += a[1] * w;
				c[2] += a[2] * w;
				wsum += w;
			}
		}
		if (wsum <= 1e-9) return null;
		c[0] /= wsum;
		c[1] /= wsum;
		c[2] /= wsum;
		return c;
	}
}
