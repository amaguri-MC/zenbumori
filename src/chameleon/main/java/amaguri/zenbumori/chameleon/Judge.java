package amaguri.zenbumori.chameleon;

/**
 * 霊の発見判定の計算（MC に依存しない）。調整の根拠は agent/tasks/chameleon/tune.py（同じ式で 60 秒を模擬）。
 *
 * 霊が CHECK 間隔（10 tick = 0.5 秒）ごとに、視界（前方 70°＝左右 35°・12 ブロック・遮蔽なし）に入ったマネキンの
 * 「目立ち度」を足していき、合計が FOUND（1.0）に届いたら「みーつけた！」。視界から外れると 0.8 倍ずつ冷める。
 *   目立ち度 = 色の項 × 距離の項 ＋ 動きの項 ＋ 至近の項
 *   色の項   = (ΔE / 30)^2     ΔE は見えている面の平均色と背後のブロックの色の Lab 色差（CIE76）
 *   距離の項 = 1.25 − d/12 を 0.25〜1 に収める（3 ブロック以内 1.0、6 で 0.75、9 で 0.5、12 で 0.25）
 *   動きの項 = 0.5 × 動いたブロック数 ＋ 0.25 × (首を回した角度 / 30°) ＋ ポーズを変えたら 0.8
 *   至近の項 = 1.2 ブロック未満なら 0.3（ぶつかる距離ではさすがに気づく）
 * 例（距離 6）：真っ白（濃い木の壁の前で ΔE≈82、石レンガでも 48）→ 1 回で 5.3 / 1.7 → 即発見。
 *               背景に合わせた塗り（ΔE≈10）→ 1 回 0.083 → 12 回（6 秒見つめ続けて）やっと発見。
 * 60 秒の模擬（遮蔽なし・400 人）：ΔE 30 以上は 100% 発見、ΔE 15 で 58%、ΔE 10 で 21%、ΔE 5 で 10%。
 */
public final class Judge {
	public static final int CHECK = 10;
	public static final double RANGE = 12.0;
	public static final double HALF_ANGLE_DEG = 35.0;
	public static final double VERT_ANGLE_DEG = 50.0;
	public static final double DE_SCALE = 30.0;
	public static final double FOUND = 1.0;
	public static final double DECAY = 0.8;

	private Judge() {}

	public static double colorTerm(double deltaE) {
		double x = deltaE / DE_SCALE;
		return x * x;
	}

	public static double distTerm(double dist) {
		return Math.max(0.25, Math.min(1.0, 1.25 - dist / 12.0));
	}

	public static double motionTerm(double movedBlocks, double headTurnDeg, boolean poseChanged) {
		return 0.5 * movedBlocks + 0.25 * (Math.abs(headTurnDeg) / 30.0) + (poseChanged ? 0.8 : 0.0);
	}

	/** 1 回の確認で足す目立ち度。 */
	public static double conspicuity(double deltaE, double dist, double motion) {
		return colorTerm(deltaE) * distTerm(dist) + motion + (dist < 1.2 ? 0.3 : 0.0);
	}

	/** 霊の視界に入っているか（水平の角度・上下の角度・距離）。dx,dy,dz は霊の目からマネキンへ、lookX/lookZ は霊の水平の向き（単位）。 */
	public static boolean inCone(double dx, double dy, double dz, double lookX, double lookZ) {
		double h = Math.sqrt(dx * dx + dz * dz);
		double d = Math.sqrt(h * h + dy * dy);
		if (d > RANGE) return false;
		if (d < 1.0) return true;
		if (h < 1e-6) return false;
		double cos = (dx * lookX + dz * lookZ) / h;
		if (cos < Math.cos(Math.toRadians(HALF_ANGLE_DEG))) return false;
		return Math.abs(Math.toDegrees(Math.atan2(dy, h))) <= VERT_ANGLE_DEG;
	}

	/** 角度の差（-180..180）。 */
	public static double angleDiff(double a, double b) {
		double d = (a - b) % 360.0;
		if (d > 180) d -= 360;
		if (d < -180) d += 360;
		return d;
	}
}
