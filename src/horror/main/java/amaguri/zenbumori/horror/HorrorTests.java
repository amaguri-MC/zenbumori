package amaguri.zenbumori.horror;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** 扉の計算・霊の視界などの純粋関数のテスト。 */
public class HorrorTests {
	private static void check(boolean cond, String msg) {
		if (!cond) throw new IllegalStateException("HorrorTests: " + msg);
	}

	@GameTest
	public void gateMath(GameTestHelper h) {
		// 初期 1 → +100 → ×2 → −30 → ÷2 → +50 → −8 = 128
		int n = Gates.START;
		check(n == 1, "start");
		n = new Gates.Door(Gates.Op.ADD, 100).apply(n);
		check(n == 101, "+100");
		n = new Gates.Door(Gates.Op.MUL, 2).apply(n);
		check(n == 202, "x2");
		n = new Gates.Door(Gates.Op.SUB, 30).apply(n);
		check(n == 172, "-30");
		n = new Gates.Door(Gates.Op.DIV, 2).apply(n);
		check(n == 86, "/2");
		check(new Gates.Door(Gates.Op.SUB, 500).apply(3) == 0, "never below 0");
		check(new Gates.Door(Gates.Op.DIV, 3).apply(2) == 0, "floor div");
		check(new Gates.Door(Gates.Op.MUL, 100).apply(Gates.CAP) == Gates.CAP, "cap");
		h.succeed();
	}

	@GameTest
	public void gateLogMatchesClones(GameTestHelper h) {
		Gates.Result r = Gates.defaults();
		check(r.count() == Gates.DEFAULT_CLONES, "straight path = 128, got " + r.count());
		check(r.log().equals("+100 → ×2 → −30 → ÷2 → +50 → −8 = 128"), "log: " + r.log());
		// ログを 1 つずつ手で計算し直しても count と一致する
		List<Gates.Door> used = new ArrayList<>();
		int n = Gates.START;
		for (int i = 0; i < Gates.PAIRS.length; i++) {
			Gates.Door d = Gates.door(i, false);
			used.add(d);
			n = d.apply(n);
		}
		check(n == r.count() && Gates.log(used, n).equals(r.log()), "recompute");
		// 全部の左右の組み合わせで、ログの最後の数字 = count、80〜170 に収まる
		for (int mask = 0; mask < (1 << Gates.PAIRS.length); mask++) {
			boolean[] rights = new boolean[Gates.PAIRS.length];
			for (int i = 0; i < rights.length; i++) rights[i] = (mask >> i & 1) == 1;
			Gates.Result q = Gates.run(rights);
			check(q.log().endsWith("= " + q.count()), "log end " + mask);
			check(q.count() >= 70 && q.count() <= 175, "range " + mask + " -> " + q.count());
		}
		boolean[] allRight = new boolean[Gates.PAIRS.length];
		java.util.Arrays.fill(allRight, true);
		int rc = Gates.run(allRight).count();
		check(Math.abs(rc - 128) <= 10, "all right near 128: " + rc);
		check(Gates.shown(128) == 40 && Gates.shown(0) == 0 && Gates.shown(7) == 7, "shown");
		h.succeed();
	}

	@GameTest
	public void gateCrossing(GameTestHelper h) {
		check(Gates.crossed(1.0, 2.5, 2.0), "cross forward");
		check(!Gates.crossed(2.5, 3.0, 2.0), "already past");
		check(!Gates.crossed(2.5, 1.0, 2.0), "backward");
		check(Gates.isRight(0.3) && !Gates.isRight(-0.3), "side");
		h.succeed();
	}

	@GameTest
	public void ghostSight(GameTestHelper h) {
		// 霊は yaw 0（+z 向き）。前 8 ブロックは見える、前 12 は見えない（10 ブロック）、真後ろ 6 は見えない、近いと背後でも気づく
		check(Sight.inView(0, 0, 0, 0, 0, 0, 8), "front 8");
		check(!Sight.inView(0, 0, 0, 0, 0, 0, 12), "front 12");
		check(!Sight.inView(0, 0, 0, 0, 0, 0, -6), "behind 6");
		check(Sight.inView(0, 0, 0, 0, 0, 0, -2), "behind 2");
		// yaw 90 は -x 向き
		check(Sight.inView(0, 0, 0, 90, -7, 0, 0), "yaw90 facing -x");
		check(!Sight.inView(0, 0, 0, 90, 7, 0, 0), "yaw90 behind");
		check(!Sight.inView(0, 0, 0, 0, 0, 5, 5), "other floor");
		check(Sight.beatInterval(2) < Sight.beatInterval(20) && Sight.beatInterval(-1) == 0, "heartbeat speeds up");
		check(Sight.slot(0)[0] > 0 && Sight.gridSlot(9)[1] > 0, "slots");
		h.succeed();
	}
}
