package amaguri.zenbumori.chameleon;

/** 色の計算（sRGB ⇔ リニア ⇔ Lab、色差）。MC に依存しない。 */
public final class ColorMath {
	private static final double[] LIN = new double[256];

	static {
		for (int i = 0; i < 256; i++) {
			double c = i / 255.0;
			LIN[i] = c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
		}
	}

	private ColorMath() {}

	public static double toLinear(int c8) {
		return LIN[c8 & 255];
	}

	public static int toSrgb8(double lin) {
		double c = Math.max(0, Math.min(1, lin));
		double v = c <= 0.0031308 ? c * 12.92 : 1.055 * Math.pow(c, 1 / 2.4) - 0.055;
		return (int) Math.round(v * 255);
	}

	public static double[] linear(int rgb) {
		return new double[] {toLinear(rgb >> 16), toLinear(rgb >> 8), toLinear(rgb)};
	}

	public static int fromLinear(double[] lin) {
		return (toSrgb8(lin[0]) << 16) | (toSrgb8(lin[1]) << 8) | toSrgb8(lin[2]);
	}

	/** リニア RGB → CIE Lab（D65）。 */
	public static double[] labFromLinear(double[] lin) {
		double r = lin[0], g = lin[1], b = lin[2];
		double x = (0.4124 * r + 0.3576 * g + 0.1805 * b) / 0.95047;
		double y = (0.2126 * r + 0.7152 * g + 0.0722 * b);
		double z = (0.0193 * r + 0.1192 * g + 0.9505 * b) / 1.08883;
		double fx = f(x), fy = f(y), fz = f(z);
		return new double[] {116 * fy - 16, 500 * (fx - fy), 200 * (fy - fz)};
	}

	public static double[] lab(int rgb) {
		return labFromLinear(linear(rgb));
	}

	private static double f(double t) {
		return t > 216.0 / 24389 ? Math.cbrt(t) : (24389.0 / 27 * t + 16) / 116;
	}

	/** CIE76 の色差（Lab のユークリッド距離）。 */
	public static double deltaE(double[] lab1, double[] lab2) {
		double dl = lab1[0] - lab2[0], da = lab1[1] - lab2[1], db = lab1[2] - lab2[2];
		return Math.sqrt(dl * dl + da * da + db * db);
	}

	public static double deltaE(int rgb1, int rgb2) {
		return deltaE(lab(rgb1), lab(rgb2));
	}
}
