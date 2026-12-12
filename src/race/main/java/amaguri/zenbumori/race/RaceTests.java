package amaguri.zenbumori.race;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** race のゲームテスト：周回判定（中心線の番号の進み・逆走・ショートカット）とラバーバンド。 */
public class RaceTests {
	private static void check(boolean cond, String msg) {
		if (!cond) throw new IllegalStateException("RaceTests: " + msg);
	}

	/** 半径 30 の円（2 ブロックおき）。 */
	static double[][] circle() {
		List<double[]> pts = new ArrayList<>();
		for (int i = 0; i < 24; i++) {
			double a = Math.PI * 2 * i / 24;
			pts.add(new double[] {30 * Math.cos(a), 0, 30 * Math.sin(a)});
		}
		List<double[]> d = RaceMath.densify(pts, 2.0);
		double[] xs = new double[d.size()], zs = new double[d.size()];
		for (int i = 0; i < d.size(); i++) {
			xs[i] = d.get(i)[0];
			zs[i] = d.get(i)[2];
		}
		return new double[][] {xs, zs};
	}

	/** 角度 a（ラジアン）の位置で更新。 */
	private static boolean at(RaceMath.Progress p, double[][] c, double a, double r) {
		return p.update(c[0], c[1], r * Math.cos(a), r * Math.sin(a));
	}

	@GameTest
	public void lapCounting(GameTestHelper h) {
		double[][] c = circle();
		int n = c[0].length;
		check(n > 80 && n < 110, "densify n=" + n);
		RaceMath.Progress p = new RaceMath.Progress();
		// スタートラインの少し後ろから
		p.init(c[0], c[1], 30 * Math.cos(-0.1), 30 * Math.sin(-0.1));
		check(p.prog < 0, "starts behind the line: " + p.prog);
		// 前へ 3 周（1 tick に 0.01 rad ≒ 0.3 ブロック）
		double a = -0.1;
		int laps0 = p.lapsDone(n);
		while (a < Math.PI * 2 * 3 + 0.05) {
			a += 0.01;
			at(p, c, a, 30 + Math.sin(a * 7) * 4); // 道幅の中で蛇行
		}
		check(p.finished(n), "3 laps finished, prog=" + p.prog);
		check(laps0 < 0 || laps0 == 0, "laps before start");
		// 逆走は減る
		RaceMath.Progress q = new RaceMath.Progress();
		q.init(c[0], c[1], 30, 0);
		int start = q.prog;
		for (double b = 0; b > -Math.PI; b -= 0.01) at(q, c, b, 30);
		check(q.prog < start - n / 3, "reverse decreases: " + q.prog);
		check(!q.finished(n) && q.lapsDone(n) < 0, "reverse never completes a lap");
		h.succeed();
	}

	@GameTest
	public void shortcutNotCounted(GameTestHelper h) {
		double[][] c = circle();
		int n = c[0].length;
		RaceMath.Progress p = new RaceMath.Progress();
		p.init(c[0], c[1], 30, 0);
		int before = p.prog;
		// 円の中を突っ切って反対側へ（中心線から 14 ブロック以上離れる）
		for (double x = 30; x >= -30; x -= 0.5) p.update(c[0], c[1], x, 0);
		check(p.prog - before < n / 4, "shortcut gained " + (p.prog - before));
		check(p.lostTicks > 0, "lost while off track");
		// 戻る道が無い：反対側にいても窓の外なので進まない
		for (int i = 0; i < 20; i++) p.update(c[0], c[1], -30, 0);
		check(p.prog - before < n / 4, "still no gain " + (p.prog - before));
		h.succeed();
	}

	@GameTest
	public void rubberBandAndDifficulty(GameTestHelper h) {
		check(RaceMath.rubberBand(0) == 1.0 && RaceMath.rubberBand(20) == 1.0, "neutral band");
		check(RaceMath.rubberBand(200) >= 0.899 && RaceMath.rubberBand(200) < 0.95, "far ahead eases: " + RaceMath.rubberBand(200));
		check(RaceMath.rubberBand(-10) > 1.0 && RaceMath.rubberBand(-1000) <= 1.0601, "behind catches up a little");
		check(RaceMath.chibiSpeedFactor(0) > 1.0, "first try: chibi faster than max straight speed");
		double prev = 9;
		for (int t = 0; t < 8; t++) {
			double f = RaceMath.chibiSpeedFactor(t);
			check(f <= prev && f >= 0.8, "monotonic " + t);
			prev = f;
		}
		check(RaceMath.chibiSpeedFactor(3) < 0.95, "4th try slower");
		check(RaceMath.chibiTurnRate(4) < RaceMath.chibiTurnRate(0), "turn slows");
		check(Math.abs(RaceMath.radius(0, 0, 10, 10, 20, 0) - 10) < 1e-6, "radius");
		// ドリフトの段階
		check(KartPhysics.turboLevel(10) == 0 && KartPhysics.turboLevel(30) == 1 && KartPhysics.turboLevel(60) == 2 && KartPhysics.turboLevel(200) == 3, "turbo");
		h.succeed();
	}

	@GameTest
	public void physicsBasics(GameTestHelper h) {
		KartPhysics k = new KartPhysics();
		for (int i = 0; i < 200; i++) k.step(true, false, 0, false, 1);
		check(Math.abs(k.speed - KartPhysics.MAX) < 1e-6, "top speed " + k.speed);
		check(Math.abs(k.speedPerSecond() - 22) < 0.1, "22 b/s " + k.speedPerSecond());
		// ドリフトを 60 tick → 離すとミニターボ（橙）
		for (int i = 0; i < 60; i++) k.step(true, false, 1, true, 1);
		check(k.driftDir == 1, "drifting");
		k.step(true, false, 0, false, 1);
		check(k.firedTurbo == 2 && k.boostTicks > 0, "turbo fired " + k.firedTurbo);
		for (int i = 0; i < 5; i++) k.step(true, false, 0, false, 1);
		check(k.speed > KartPhysics.MAX * 1.1, "boosting " + k.speed);
		k.spin(30);
		for (int i = 0; i < 30; i++) k.step(true, false, 0, false, 1);
		check(k.speed < 0.2, "spin slows " + k.speed);
		h.succeed();
	}
}
