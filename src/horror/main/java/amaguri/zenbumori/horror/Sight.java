package amaguri.zenbumori.horror;

/** 霊の視界・音・分身の並び（純粋関数。MC に依存しない）。 */
public final class Sight {
	public static final double RANGE = 10.0;
	public static final double HALF_FOV = 100.0;

	private Sight() {}

	/**
	 * 視界に入っているか（遮蔽は別に判定する）。yaw は Minecraft の向き（0 = +z、度）。
	 * range 以内で、前方 halfFov 度以内、または 2.5 ブロック以内（背後でも気配で気づく）。
	 */
	public static boolean inView(double gx, double gy, double gz, double gyawDeg, double tx, double ty, double tz, double range, double halfFovDeg) {
		double dx = tx - gx, dy = ty - gy, dz = tz - gz;
		if (Math.abs(dy) > 3.5) return false;
		double d2 = dx * dx + dy * dy + dz * dz;
		if (d2 > range * range) return false;
		if (d2 <= 2.5 * 2.5) return true;
		double hl = Math.sqrt(dx * dx + dz * dz);
		if (hl < 1.0e-6) return true;
		double yaw = Math.toRadians(gyawDeg);
		double fx = -Math.sin(yaw), fz = Math.cos(yaw);
		double cos = (dx * fx + dz * fz) / hl;
		return cos >= Math.cos(Math.toRadians(halfFovDeg));
	}

	/** 既定の視界（10 ブロック）。 */
	public static boolean inView(double gx, double gy, double gz, double gyawDeg, double tx, double ty, double tz) {
		return inView(gx, gy, gz, gyawDeg, tx, ty, tz, RANGE, HALF_FOV);
	}

	/** 心音の間隔（tick）。霊が近いほど速い。dist < 0 は鳴らさない（0 を返す）。 */
	public static int beatInterval(double dist) {
		if (dist < 0) return 0;
		return (int) Math.max(8, Math.min(46, 8 + dist * 2.6));
	}

	/** 分身の隊列の i 番目：{後ろへ, 横へ}。 */
	public static double[] slot(int i) {
		int row = i / 6, col = i % 6;
		return new double[] {1.4 + row * 0.8, (col - 2.5) * 0.6};
	}

	/** 最後の部屋の整列：{横へ, 奥へ}（8 列）。 */
	public static double[] gridSlot(int i) {
		int row = i / 8, col = i % 8;
		return new double[] {(col - 3.5) * 0.7, row * 0.7};
	}
}
