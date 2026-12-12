package amaguri.zenbumori.fps;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** FPS 章のゲームテスト：レイと箱の交差・ボス HP の人数補正・フェーズ計算・数値の妥当性（純粋関数）。 */
public class FpsTests {
	private static void check(boolean cond, String msg) {
		if (!cond) throw new IllegalStateException("FpsTests: " + msg);
	}

	@GameTest
	public void rayBoxHitMiss(GameTestHelper h) {
		// 原点から +x に撃つ。箱は x=5..7, y=-1..1, z=-1..1
		double t = FpsMath.rayBox(0, 0, 0, 1, 0, 0, 5, -1, -1, 7, 1, 1, 70);
		check(Math.abs(t - 5.0) < 1e-9, "hit distance " + t);
		// 少し上にそれても当たる（x=5 で y=0.75）／それすぎると外れる（x=5 で y=1.5）
		check(FpsMath.rayBox(0, 0, 0, 1, 0.15, 0, 5, -1, -1, 7, 1, 1, 70) >= 0, "slightly up still hits");
		check(FpsMath.rayBox(0, 0, 0, 1, 0.3, 0, 5, -1, -1, 7, 1, 1, 70) < 0, "too far up misses");
		check(FpsMath.rayBox(0, 0, 0, 1, 1, 0, 5, -1, -1, 7, 1, 1, 70) < 0, "45 deg up misses");
		// 後ろ向きは外れ
		check(FpsMath.rayBox(0, 0, 0, -1, 0, 0, 5, -1, -1, 7, 1, 1, 70) < 0, "behind misses");
		// 射程外
		check(FpsMath.rayBox(0, 0, 0, 1, 0, 0, 5, -1, -1, 7, 1, 1, 4.5) < 0, "out of range misses");
		// 箱の中から
		check(FpsMath.rayBox(6, 0, 0, 1, 0, 0, 5, -1, -1, 7, 1, 1, 70) == 0.0, "inside gives 0");
		// 軸に平行で箱の外
		check(FpsMath.rayBox(0, 3, 0, 1, 0, 0, 5, -1, -1, 7, 1, 1, 70) < 0, "parallel outside misses");
		// 斜め（xz）
		double d = Math.sqrt(0.5);
		check(FpsMath.rayBox(0, 0, 0, d, 0, d, 5, -1, 4, 7, 1, 8, 70) >= 0, "diagonal hit");
		h.succeed();
	}

	@GameTest
	public void headshot(GameTestHelper h) {
		check(FpsMath.isHead(7.0, 0, 7.4), "top is head");
		check(!FpsMath.isHead(3.0, 0, 7.4), "middle is body");
		check(FpsMath.shotDamage(true) == 2 && FpsMath.shotDamage(false) == 1, "damage");
		h.succeed();
	}

	@GameTest
	public void bossHpScalesWithPlayers(GameTestHelper h) {
		check(FpsMath.bossMaxHp(1) == 267, "n=1");
		check(FpsMath.bossMaxHp(2) == 401, "n=2");
		check(FpsMath.bossMaxHp(3) == 534, "n=3");
		check(FpsMath.bossMaxHp(0) == 267, "n=0 is treated as 1");
		h.succeed();
	}

	@GameTest
	public void phaseBoundaries(GameTestHelper h) {
		check(FpsMath.phase(800, 800) == 1, "full");
		check(FpsMath.phase(534, 800) == 1, "534");
		check(FpsMath.phase(533, 800) == 2, "533 is phase 2");
		check(FpsMath.phase(267, 800) == 2, "267");
		check(FpsMath.phase(266, 800) == 3, "266 is phase 3");
		check(FpsMath.phase(1, 800) == 3, "1");
		check(FpsMath.phase(1200, 1200) == 1 && FpsMath.phase(800, 1200) == 2 && FpsMath.phase(400, 1200) == 3, "n=2");
		check(FpsMath.attackInterval(1) > FpsMath.attackInterval(2) && FpsMath.attackInterval(2) > FpsMath.attackInterval(3), "faster");
		check(FpsMath.attackPattern(1).length < FpsMath.attackPattern(3).length, "more variety");
		h.succeed();
	}

	@GameTest
	public void inkAndDamageNumbers(GameTestHelper h) {
		check(Math.abs(FpsMath.fireSeconds() - 10.0) < 1e-9, "10 s of fire per tank");
		check(Math.abs(FpsMath.inkUptime(FpsMath.INK_REGEN) - 10.0 / 15.0) < 1e-9, "uptime without squid");
		check(FpsMath.inkUptime(FpsMath.INK_REGEN_SQUID) > 0.8, "squid refills fast");
		check(Math.abs(FpsMath.damageMul(0) - 0.6) < 1e-9 && Math.abs(FpsMath.damageMul(1) - 1.8) < 1e-9, "damage mul");
		check(Math.abs(FpsMath.ratio(50, 200) - 0.25) < 1e-9 && FpsMath.ratio(1, 0) == 0, "ratio");
		h.succeed();
	}

	@GameTest
	public void soloKillTimeIsFourToSixMinutes(GameTestHelper h) {
		int hp = FpsMath.bossMaxHp(1);
		// 普通の人：命中 5.5 割・撃てている割合 0.75・ピンク 4 割・ラブボム 50 秒に 1 回 → 約 4.7 分
		double normal = FpsMath.expectedKillSeconds(hp, 0.55, 0.75, 0.4, 50);
		check(normal >= 80 && normal <= 130, "normal " + normal); // HP 1/3 で約 1.8 分
		// 上手い人：命中 8 割・0.85・ピンク 6 割・40 秒に 1 回 → 3 分は切る（でも 2 分は超える）
		double great = FpsMath.expectedKillSeconds(hp, 0.80, 0.85, 0.6, 40);
		check(great >= 30 && great <= 80, "great " + great);
		// 下手な人：命中 4 割・0.67・ピンク 2 割・80 秒に 1 回 → 10 分以内
		double poor = FpsMath.expectedKillSeconds(hp, 0.40, 0.67, 0.2, 80);
		check(poor <= 220, "poor " + poor);
		h.succeed();
	}

	@GameTest
	public void incomingDamageIsFair(GameTestHelper h) {
		double prev = 0;
		for (int ph = 1; ph <= 3; ph++) {
			double dps = FpsMath.expectedDamagePerSecond(ph);
			check(dps > prev, "phase " + ph + " is harder than the last");
			check(dps < 2.5, "phase " + ph + " dps " + dps);
			prev = dps;
		}
		// 4〜5 分戦って受けるダメージの合計（再生なし）：HP の数周分に収まる（倒れても 5 秒で復活・自然回復あり）
		double total = 0;
		for (int ph = 1; ph <= 3; ph++) total += FpsMath.expectedDamagePerSecond(ph) * 90;
		check(total > 60 && total < 400, "total damage " + total);
		h.succeed();
	}

	@GameTest
	public void geometryHelpers(GameTestHelper h) {
		check(Math.abs(FpsMath.yawTo(0, 1)) < 1e-3, "south is 0");
		check(Math.abs(FpsMath.yawTo(-1, 0) - 90) < 1e-3, "west is 90");
		check(FpsMath.hoverY(100, 64) == 72, "hover clamps high");
		check(FpsMath.hoverY(60, 64) == 66.5, "hover clamps low");
		check(FpsMath.hoverY(70, 64) == 70, "hover keeps");
		check(Math.abs(FpsMath.maxTravel(0, 0, 1, 0, 0, 0, 26) - 26) < 1e-9, "travel to wall");
		check(Math.abs(FpsMath.maxTravel(10, 0, -1, 0, 0, 0, 26) - 36) < 1e-9, "travel across");
		check(FpsMath.maxTravel(30, 0, 1, 0, 0, 0, 26) == 0, "outside is 0");
		h.succeed();
	}
}
