package amaguri.zenbumori.horror.client;

/** ジャンプスケアの顔のドット絵（コードで生成。MC に依存しない）。 */
public final class HorrorFace {
	public static final int W = 44;
	public static final int H = 56;
	/** ARGB。0 は透明。 */
	public static final int[] PIXELS = build();

	private HorrorFace() {}

	private static double ell(double u, double v, double cu, double cv, double ru, double rv) {
		double a = (u - cu) / ru, b = (v - cv) / rv;
		return a * a + b * b;
	}

	private static int build()[] {
		int[] px = new int[W * H];
		for (int y = 0; y < H; y++) {
			for (int x = 0; x < W; x++) {
				double u = (x + 0.5) / W * 2 - 1;
				double v = (y + 0.5) / H * 2 - 1;
				double au = Math.abs(u);
				int c = 0;
				// 長い黒髪（顔の外側。毛先はぎざぎざ）
				boolean hairBlob = ell(u, v, 0, -0.05, 0.98, 1.0) < 1;
				boolean strands = au > 0.5 && v > 0.1 && v < 0.98 - ((x * 7 + y * 3) % 5) * 0.03 && au < 0.97;
				if (hairBlob || strands) c = (x + y) % 7 == 0 ? 0xFF1C1626 : 0xFF0C0912;
				// 顔
				double f = ell(u, v, 0, 0.1, 0.56, 0.78);
				boolean hairFront = v < -0.50 + 0.30 * au + ((x % 4) == 0 ? 0.04 : 0.0);
				if (f < 1 && !hairFront) {
					double t = Math.sqrt(f);
					c = t > 0.88 ? 0xFFBEC3D2 : t > 0.72 ? 0xFFD6DAE5 : 0xFFEBEEF4;
					// ほほのこけ
					if (ell(au, v, 0.33, 0.30, 0.10, 0.20) < 1) c = 0xFFC9CDDA;
					// 鼻の影
					if (au < 0.035 && v > 0.08 && v < 0.30) c = 0xFFB4B9CA;
				}
				if (f < 1.0) {
					// 目の下のくま → 眼窩
					if (ell(au, v, 0.27, -0.12, 0.21, 0.27) < 1) c = 0xFF7F849C;
					if (ell(au, v, 0.27, -0.14, 0.15, 0.20) < 1) c = 0xFF040408;
					if (ell(au, v, 0.27, -0.12, 0.04, 0.06) < 1) c = 0xFFE02020;
					// 口：大きく裂けたように開く
					double m = ell(u, v, 0, 0.52, 0.25, 0.30);
					if (m < 1) {
						c = 0xFF000000;
						if (v < 0.36 && (x % 4) != 0 && v > 0.28) c = 0xFFF3F3F3; // 上の歯
						if (v > 0.80 - 0.1 && (x % 4) != 1 && v < 0.78) c = 0xFFEAEAEA; // 下の歯
						if (ell(u, v, 0, 0.66, 0.11, 0.10) < 1) c = 0xFF8C1018; // 舌
					}
					if (m >= 1 && m < 1.18) c = 0xFF5A0A12; // 口の縁
				}
				px[y * W + x] = c;
			}
		}
		return px;
	}
}
