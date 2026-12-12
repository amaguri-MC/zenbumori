package amaguri.zenbumori.fps;

/**
 * FPS 章（インクを塗る TPS シューター）の純粋な計算（MC に依存しない）。数値の根拠はここに集める。
 *
 * 一人で倒すのにかかる時間（4〜6 分）：
 *   連射 4 tick（5 発/秒）・1 発 2 インク・タンク 100 → 続けて撃てるのは 10 秒、空になったら 1/tick で回復（5 秒）→ 撃てている割合 約 0.67
 *   （せんこうモードで潜ると 3/tick で回復するので 0.75〜0.85）
 *   ボス HP 800・1 発 1 ダメージ×（0.6 + 1.2×ピンクの割合）・命中 0.55・撃てている割合 0.75・ピンク 4 割 → 約 2.2 ダメージ/秒
 *   ラブボム（HP の 5%）が約 50 秒に 1 回 → 合計 約 2.8 ダメージ/秒 → 800÷2.8 ≒ 283 秒（約 4.7 分）
 */
public final class FpsMath {
	private FpsMath() {}

	public static final int PLAYER_MAX_HP = 100;
	public static final int FIRE_INTERVAL = 4;
	/** 肩越しカメラの横ずらし（ブロック）。カメラ（クライアント）と弾の出る位置（サーバー）で同じ値を使う。 */
	public static final double SHOULDER = 0.7;
	public static final int BASE_BOSS_HP = 267; // 2026-12-13 ユーザー指示で 800 の 3 分の 1
	/** インクタンク。 */
	public static final double TANK_MAX = 100.0;
	public static final double INK_COST = 2.0;
	public static final double INK_REGEN = 1.0;
	public static final double INK_REGEN_SQUID = 3.0;
	/** スペシャル（ラブボム）のゲージ：塗った 1 マスごとに増える。 */
	public static final double SPECIAL_MAX = 100.0;
	public static final double SPECIAL_PER_CELL = 0.12;
	/** ラブボムのダメージ（ボス最大 HP に対する割合）と塗る半径。 */
	public static final double BOMB_BOSS_RATE = 0.05;
	public static final double BOMB_RADIUS = 8.0;
	/** ダウンから復活までの tick（5 秒）。 */
	public static final int DOWN_TICKS = 100;
	/** 復活直後の無敵 tick。 */
	public static final int REVIVE_GRACE = 60;
	/** 被弾の後の無敵（連続ヒット防止）tick。 */
	public static final int HIT_GRACE = 10;

	public static final int INK_DAMAGE = 8;
	public static final int DASH_DAMAGE = 18;
	public static final int CLONE_DAMAGE = 10;
	public static final int SHOCK_DAMAGE = 15;
	public static final int CLONE_HP = 3;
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
			case 1 -> 100;
			case 2 -> 80;
			default -> 60;
		};
	}

	/** インク弾の本数（扇状）。 */
	public static int heartCount(int phase) {
		return clampPhase(phase);
	}

	/** ボスの移動の速さ（ブロック/tick）。 */
	public static double bossSpeed(int phase) {
		return 0.20 + 0.08 * (clampPhase(phase) - 1);
	}

	/** 段階ごとの攻撃の順番（0=インク弾 1=突進 2=インクの雨 3=分身 4=しょうげきは）。 */
	public static int[] attackPattern(int phase) {
		return switch (clampPhase(phase)) {
			case 1 -> new int[] {0, 0, 1};
			case 2 -> new int[] {0, 2, 3, 1};
			default -> new int[] {0, 4, 2, 3, 1};
		};
	}

	/** ピンクの割合に応じたボスへのダメージ倍率（0.6〜1.8）。 */
	public static double damageMul(double pinkRatio) {
		return 0.6 + 1.2 * Math.max(0, Math.min(1, pinkRatio));
	}

	/** 床を塗った割合（0〜1）。 */
	public static double ratio(int count, int total) {
		return total <= 0 ? 0 : Math.max(0, Math.min(1.0, count / (double) total));
	}

	/** タンクが空になるまで撃ち続けられる秒数。 */
	public static double fireSeconds() {
		return TANK_MAX / INK_COST / (20.0 / FIRE_INTERVAL);
	}

	/** 撃てている時間の割合（回復の速さ regenPerTick でタンクを満たす間は撃てないとする）。 */
	public static double inkUptime(double regenPerTick) {
		double fire = fireSeconds();
		double refill = TANK_MAX / regenPerTick / 20.0;
		return fire / (fire + refill);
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

	public static double shotsPerSecond() {
		return 20.0 / FIRE_INTERVAL;
	}

	/** 一人でボスを倒すのにかかる秒数の見積り。bombEverySec 秒に 1 回ラブボム（0 なら使わない）。 */
	public static double expectedKillSeconds(int bossHp, double accuracy, double uptime, double pinkRatio, double bombEverySec) {
		double dps = shotsPerSecond() * accuracy * uptime * damageMul(pinkRatio);
		if (bombEverySec > 0) dps += bossHp * BOMB_BOSS_RATE / bombEverySec;
		return bossHp / dps;
	}

	/** 1 回の攻撃で受けるダメージの期待値（フェーズ別・一人あたり。攻撃の順番の平均）。 */
	public static double expectedDamagePerAttack(int phase) {
		int p = clampPhase(phase);
		double[] blobHit = {0.30, 0.25, 0.22};
		double blob = INK_DAMAGE * heartCount(p) * blobHit[p - 1];
		double dash = DASH_DAMAGE * 0.15;
		double rain = 6 * 3 * 0.15;
		double clones = CLONE_DAMAGE * 3 * 0.20 * 0.5;
		double shock = SHOCK_DAMAGE * 0.25;
		double[] byKind = {blob, dash, rain, clones, shock};
		int[] pat = attackPattern(p);
		double sum = 0;
		for (int k : pat) sum += byKind[k];
		return sum / pat.length;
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
