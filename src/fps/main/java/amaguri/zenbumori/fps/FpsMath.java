package amaguri.zenbumori.fps;

/**
 * FPS 章の純粋な計算（MC に依存しない）。数値の根拠はここに集める。
 *
 * 一人で倒すのにかかる時間：
 *   連射 4 tick・12 発・リロード 30 tick → 12 発を撃つのに 11×4=44 tick、リロードが 30 tick で 1 周 74 tick → 3.24 発/秒
 *   ボス HP 300・1 発 1 ダメージ（頭は 2）・命中率 0.6・撃てている時間の割合 0.75・頭に当たる割合 0.1
 *   → 3.24×0.6×0.75×1.1 ≒ 1.6 ダメージ/秒 → 300÷1.6 ≒ 187 秒（約 3 分）。外れが多い人でも 5 分以内。
 */
public final class FpsMath {
	private FpsMath() {}

	public static final int PLAYER_MAX_HP = 100;
	public static final int MAG = 12;
	public static final int FIRE_INTERVAL = 4;
	public static final int RELOAD_TICKS = 30;
	public static final int BASE_BOSS_HP = 300;
	/** ダウンから復活までの tick（5 秒）。 */
	public static final int DOWN_TICKS = 100;
	/** 復活直後の無敵 tick。 */
	public static final int REVIVE_GRACE = 60;
	/** 被弾の後の無敵（連続ヒット防止）tick。 */
	public static final int HIT_GRACE = 10;

	public static final int HEART_DAMAGE = 8;
	public static final int DASH_DAMAGE = 18;
	public static final int CLONE_DAMAGE = 10;
	public static final int CLONE_HP = 4;
	public static final int CLONES_PER_ATTACK = 3;

	/** ボスの当たり判定（スケール 4 の体）：半幅・高さ。 */
	public static final double BOSS_HALF_WIDTH = 1.5;
	public static final double BOSS_HEIGHT = 7.4;

	/** 人数補正：基礎 300 × (1 + 0.5(n−1))。 */
	public static int bossMaxHp(int players) {
		int n = Math.max(1, players);
		return (int) Math.round(BASE_BOSS_HP * (1 + 0.5 * (n - 1)));
	}

	/** フェーズ（1〜3）。HP が 1/3 減るごとに上がる。整数だけで比べる。 */
	public static int phase(int hp, int max) {
		if (max <= 0) return 3;
		if (hp * 3L > max * 2L) return 1;
		if (hp * 3L > max) return 2;
		return 3;
	}

	/** 攻撃の間隔（tick）。 */
	public static int attackInterval(int phase) {
		return switch (clampPhase(phase)) {
			case 1 -> 90;
			case 2 -> 66;
			default -> 48;
		};
	}

	/** ハート弾の本数（扇状）。 */
	public static int heartCount(int phase) {
		return clampPhase(phase);
	}

	/** ハート弾の速さ（ブロック/tick。ゆっくり）。 */
	public static double heartSpeed(int phase) {
		return 0.42 + 0.06 * (clampPhase(phase) - 1);
	}

	/** ボスの移動の速さ（ブロック/tick）。 */
	public static double bossSpeed(int phase) {
		return 0.20 + 0.08 * (clampPhase(phase) - 1);
	}

	public static int clampPhase(int p) {
		return Math.max(1, Math.min(3, p));
	}

	/** レイと箱の交差。当たれば原点からの距離（dir は単位ベクトル）、外れなら -1。原点が箱の中なら 0。 */
	public static double rayBox(double ox, double oy, double oz, double dx, double dy, double dz,
		double x0, double y0, double z0, double x1, double y1, double z1, double maxDist) {
		double[] o = {ox, oy, oz};
		double[] d = {dx, dy, dz};
		double[] lo = {Math.min(x0, x1), Math.min(y0, y1), Math.min(z0, z1)};
		double[] hi = {Math.max(x0, x1), Math.max(y0, y1), Math.max(z0, z1)};
		double tmin = 0;
		double tmax = maxDist;
		for (int i = 0; i < 3; i++) {
			if (Math.abs(d[i]) < 1e-9) {
				if (o[i] < lo[i] || o[i] > hi[i]) return -1;
			} else {
				double t1 = (lo[i] - o[i]) / d[i];
				double t2 = (hi[i] - o[i]) / d[i];
				if (t1 > t2) {
					double tmp = t1;
					t1 = t2;
					t2 = tmp;
				}
				tmin = Math.max(tmin, t1);
				tmax = Math.min(tmax, t2);
				if (tmin > tmax) return -1;
			}
		}
		return tmin;
	}

	/** 体の上 22% が頭。 */
	public static boolean isHead(double hitY, double yMin, double yMax) {
		return hitY >= yMin + (yMax - yMin) * 0.78;
	}

	public static int shotDamage(boolean head) {
		return head ? 2 : 1;
	}

	/** 1 周（12 発 + リロード）の tick。 */
	public static int cycleTicks() {
		return (MAG - 1) * FIRE_INTERVAL + RELOAD_TICKS;
	}

	public static double shotsPerSecond() {
		return MAG * 20.0 / cycleTicks();
	}

	/** 一人でボスを倒すのにかかる秒数の見積り。 */
	public static double expectedKillSeconds(int bossHp, double accuracy, double uptime, double headRate) {
		double dps = shotsPerSecond() * accuracy * uptime * (1 + headRate);
		return bossHp / dps;
	}

	/** 1 回の攻撃で受けるダメージの期待値（フェーズ別・一人あたり）。 */
	public static double expectedDamagePerAttack(int phase) {
		int p = clampPhase(phase);
		double[] heartHit = {0.30, 0.20, 0.17};
		double heart = HEART_DAMAGE * heartCount(p) * heartHit[p - 1];
		double dash = DASH_DAMAGE * 0.15;
		double clones = CLONE_DAMAGE * CLONES_PER_ATTACK * 0.20 * 0.5; // 撃ち落とされる分を半分と見る
		// 攻撃の順番は ハート → 突進 → ハート → 分身
		return (heart + dash + heart + clones) / 4.0;
	}

	/** 一人あたりが 1 秒に受けるダメージの期待値。 */
	public static double expectedDamagePerSecond(int phase) {
		return expectedDamagePerAttack(phase) / (attackInterval(phase) / 20.0);
	}

	/** (dx, dz) の方向を向く yaw（度。MC と同じ向き：0 = +z、90 = −x）。 */
	public static float yawTo(double dx, double dz) {
		return (float) Math.toDegrees(Math.atan2(-dx, dz));
	}

	/** ボスの浮遊高さ：地面の 2.5〜8 ブロック上に収める。 */
	public static double hoverY(double bossPointY, double groundY) {
		return Math.max(groundY + 2.5, Math.min(groundY + 8.0, bossPointY));
	}

	/** 中心 (cx,cz)・半径 r の四角の中で、点 (px,pz) から向き (dx,dz)（単位）に進める最大距離。 */
	public static double maxTravel(double px, double pz, double dx, double dz, double cx, double cz, double r) {
		double t = Double.MAX_VALUE;
		if (dx > 1e-9) t = Math.min(t, (cx + r - px) / dx);
		else if (dx < -1e-9) t = Math.min(t, (cx - r - px) / dx);
		if (dz > 1e-9) t = Math.min(t, (cz + r - pz) / dz);
		else if (dz < -1e-9) t = Math.min(t, (cz - r - pz) / dz);
		return Math.max(0, t);
	}
}
