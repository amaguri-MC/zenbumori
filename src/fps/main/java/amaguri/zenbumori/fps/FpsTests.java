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
		check(FpsMath.bossMaxHp(1) == 300, "n=1");
		check(FpsMath.bossMaxHp(2) == 450, "n=2");
		check(FpsMath.bossMaxHp(3) == 600, "n=3");
		check(FpsMath.bossMaxHp(4) == 750, "n=4");
		check(FpsMath.bossMaxHp(0) == 300, "n=0 is treated as 1");
		h.succeed();
	}

	@GameTest
	public void phaseBoundaries(GameTestHelper h) {
		check(FpsMath.phase(300, 300) == 1, "full");
		check(FpsMath.phase(201, 300) == 1, "201");
		check(FpsMath.phase(200, 300) == 2, "200 is phase 2");
		check(FpsMath.phase(101, 300) == 2, "101");
		check(FpsMath.phase(100, 300) == 3, "100 is phase 3");
		check(FpsMath.phase(1, 300) == 3, "1");
		check(FpsMath.phase(450, 450) == 1 && FpsMath.phase(300, 450) == 2 && FpsMath.phase(150, 450) == 3, "n=2");
		// フェーズが上がるほど攻撃が速い
		check(FpsMath.attackInterval(1) > FpsMath.attackInterval(2) && FpsMath.attackInterval(2) > FpsMath.attackInterval(3), "faster");
		check(FpsMath.heartCount(1) < FpsMath.heartCount(3), "more hearts");
		h.succeed();
	}

	@GameTest
	public void soloKillTimeIsThreeToFiveMinutes(GameTestHelper h) {
		// 連射 4 tick・12 発・リロード 30 tick → 74 tick で 12 発
		check(FpsMath.cycleTicks() == 74, "cycle " + FpsMath.cycleTicks());
		double sps = FpsMath.shotsPerSecond();
		check(sps > 3.2 && sps < 3.3, "shots per second " + sps);
		// 普通の人：命中 6 割・撃てている時間 75%・頭 1 割 → 約 3 分
		double normal = FpsMath.expectedKillSeconds(FpsMath.bossMaxHp(1), 0.60, 0.75, 0.10);
		check(normal >= 170 && normal <= 210, "normal " + normal);
		// 下手な人：命中 5 割・撃てている時間 70%・頭なし → 5 分以内
		double poor = FpsMath.expectedKillSeconds(FpsMath.bossMaxHp(1), 0.50, 0.70, 0.0);
		check(poor <= 300, "poor " + poor);
		// 上手い人でも 1 分半は超える
		double great = FpsMath.expectedKillSeconds(FpsMath.bossMaxHp(1), 0.80, 0.85, 0.20);
		check(great >= 90, "great " + great);
		h.succeed();
	}

	@GameTest
	public void incomingDamageIsFair(GameTestHelper h) {
		double prev = 0;
		for (int ph = 1; ph <= 3; ph++) {
			double dps = FpsMath.expectedDamagePerSecond(ph);
			check(dps > prev, "phase " + ph + " is harder than the last");
			check(dps < 2.0, "phase " + ph + " dps " + dps);
			prev = dps;
		}
		// 3 分戦って受けるダメージの合計（再生なし）は HP の 1〜2 周分に収まる（倒れても 5 秒で復活）
		double total = 0;
		for (int ph = 1; ph <= 3; ph++) total += FpsMath.expectedDamagePerSecond(ph) * 60;
		check(total > 60 && total < 250, "total damage in 3 minutes " + total);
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
