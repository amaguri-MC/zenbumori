package amaguri.zenbumori.race;

/**
 * カートの走り（MC に依存しない純粋な計算。1 tick ごとに step）。
 * 速さはブロック/tick。向き yaw は MC と同じ（前 = (-sin, cos)、yaw が増えると右へ曲がる）。
 * 進む向き（速度ベクトル vx,vz）は車体の向きへ grip の割合で寄る → ドリフト中は grip が小さく横に滑る。
 */
public final class KartPhysics {
	/** 最高速 1.1 ブロック/tick = 22 ブロック/秒。 */
	public static final double MAX = 1.1;
	public static final double ACCEL = 0.045;
	public static final double BRAKE = 0.08;
	public static final double REVERSE_MAX = 0.3;
	public static final double FRICTION = 0.975;
	/** 普通に曲がる速さ（度/tick、低速時）。高速では 25% 落ちる。 */
	public static final double TURN = 3.6;
	/** ドリフト中の曲がる速さ：外へ逃がす〜内へ切り込む（度/tick）。 */
	public static final double DRIFT_MIN = 2.4;
	public static final double DRIFT_MAX = 5.8;
	public static final double GRIP = 0.5;
	public static final double DRIFT_GRIP = 0.25;
	/** ミニターボの段階（ドリフトを続けた tick）：1=青, 2=橙, 3=紫。 */
	public static final int[] TURBO_CHARGE = {0, 25, 55, 95};
	public static final int[] TURBO_TICKS = {0, 18, 32, 48};
	public static final double TURBO_POWER = 1.4;
	public static final double MUSHROOM_POWER = 1.5;

	public double speed;
	public float yaw;
	public double vx, vz;
	/** ドリフトの向き（-1 左, 0 なし, 1 右）と続けた tick。 */
	public int driftDir, driftTicks;
	public int boostTicks;
	public double boostPower = TURBO_POWER;
	public int spinTicks;
	/** 直前の step でミニターボが出た段階（0=なし）。効果音用。 */
	public int firedTurbo;
	/** 直前の step でドリフトを始めた。 */
	public boolean startedDrift;

	public static int turboLevel(int driftTicks) {
		int lv = 0;
		for (int i = 1; i < TURBO_CHARGE.length; i++) if (driftTicks >= TURBO_CHARGE[i]) lv = i;
		return lv;
	}

	public int driftLevel() {
		return driftDir == 0 ? 0 : turboLevel(driftTicks);
	}

	public void boost(int ticks, double power) {
		boostTicks = Math.max(boostTicks, ticks);
		boostPower = Math.max(power, boostTicks > ticks ? boostPower : power);
	}

	public void spin(int ticks) {
		spinTicks = Math.max(spinTicks, ticks);
		driftDir = 0;
		driftTicks = 0;
		boostTicks = 0;
	}

	/**
	 * 1 tick 進める。steer は -1（左）〜 1（右）。maxFactor は路面（芝 0.55 等）。
	 * 戻り値なし。動く量は (vx, vz)。
	 */
	public void step(boolean gas, boolean brake, double steer, boolean drift, double maxFactor) {
		firedTurbo = 0;
		startedDrift = false;
		steer = Math.max(-1, Math.min(1, steer));
		if (spinTicks > 0) {
			spinTicks--;
			speed *= 0.9;
			yaw += 26f;
			follow(0.2);
			return;
		}
		double max = MAX * maxFactor;
		if (boostTicks > 0) {
			boostTicks--;
			max = MAX * boostPower;
			speed = Math.min(max, Math.max(speed, MAX * 0.8) + 0.09);
		} else if (gas) {
			if (speed < max) speed = Math.min(max, speed + ACCEL * (1 - 0.5 * Math.max(0, speed) / max));
			else speed = Math.max(max, speed * 0.97);
		} else if (brake) {
			if (speed > 0.05) speed = Math.max(0, speed - BRAKE);
			else speed = Math.max(-REVERSE_MAX, speed - 0.03);
		} else {
			speed *= FRICTION;
			if (speed > max) speed = Math.max(max, speed * 0.96);
		}
		if (Math.abs(speed) < 0.004) speed = 0;

		// ドリフト
		if (driftDir == 0 && drift && Math.abs(steer) > 0.1 && speed > 0.55) {
			driftDir = steer > 0 ? 1 : -1;
			driftTicks = 0;
			startedDrift = true;
		}
		double turn;
		if (driftDir != 0) {
			if (!drift || speed < 0.4) {
				int lv = turboLevel(driftTicks);
				if (lv > 0 && speed > 0.3) {
					boost(TURBO_TICKS[lv], TURBO_POWER);
					firedTurbo = lv;
				}
				driftDir = 0;
				driftTicks = 0;
				turn = steer * TURN * (1 - 0.25 * speed / MAX);
			} else {
				driftTicks++;
				// 同じ向きに切ると内へ、逆に切ると外へ
				double k = (steer * driftDir + 1) / 2;
				turn = driftDir * (DRIFT_MIN + (DRIFT_MAX - DRIFT_MIN) * k);
				speed *= 0.998;
			}
		} else {
			double authority = Math.min(1, Math.abs(speed) / 0.35);
			turn = steer * TURN * authority * (1 - 0.25 * Math.abs(speed) / MAX);
			if (speed < 0) turn = -turn;
			if (Math.abs(steer) > 0.5 && speed > 0.8) speed -= 0.004;
		}
		yaw += (float) turn;
		follow(driftDir != 0 ? DRIFT_GRIP : GRIP);
	}

	private void follow(double grip) {
		double r = Math.toRadians(yaw);
		double tx = -Math.sin(r) * speed, tz = Math.cos(r) * speed;
		vx += (tx - vx) * grip;
		vz += (tz - vz) * grip;
	}

	/**
	 * 壁に当たった：ぶつかった軸の速度を反転して弱め、全体の速さを落とす。
	 * hitX/hitZ はその軸が止められたか。
	 */
	public void bump(boolean hitX, boolean hitZ) {
		if (hitX) vx = -vx * 0.4;
		if (hitZ) vz = -vz * 0.4;
		speed *= 0.45;
		driftDir = 0;
		driftTicks = 0;
		boostTicks = 0;
	}

	/** 今の速さ（ブロック/秒）。 */
	public double speedPerSecond() {
		return Math.hypot(vx, vz) * 20;
	}
}
