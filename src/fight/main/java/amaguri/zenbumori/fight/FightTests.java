package amaguri.zenbumori.fight;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** 格闘の判定（純粋関数）のテスト。 */
public class FightTests {
	private static void check(boolean cond, String msg) {
		if (!cond) throw new IllegalStateException("FightTests: " + msg);
	}

	private static int[] seq(int... d) {
		return d;
	}

	@GameTest
	public void commandInput(GameTestHelper h) {
		// 右向きで ↓ ↘ → ＝ 2 3 6
		check(FightRules.fireball(seq(5, 2, 3, 6), 4), "236");
		check(FightRules.fireball(seq(5, 5, 2, 2, 3, 3, 6, 6), 8), "236 with holds");
		check(FightRules.fireball(seq(2, 5, 6), 3), "2 neutral 6 (lenient)");
		check(FightRules.fireball(seq(2, 3), 2), "23 (lenient)");
		check(!FightRules.fireball(seq(6, 5, 5), 3), "forward only");
		check(!FightRules.fireball(seq(6, 2, 3), 3), "623 is not a fireball");
		check(!FightRules.fireball(seq(4, 1, 2), 3), "back-down is not a fireball");
		// →↓↘ ＝ 6 2 3
		check(FightRules.uppercut(seq(6, 2, 3), 3), "623");
		check(FightRules.uppercut(seq(5, 6, 6, 5, 2, 2, 3, 3), 8), "623 with holds");
		check(!FightRules.uppercut(seq(2, 3, 6), 3), "236 is not an uppercut");
		check(!FightRules.uppercut(seq(2, 3), 2), "23 is not an uppercut");
		// 古い入力（ウィンドウの外）は無効
		int[] old = new int[30];
		java.util.Arrays.fill(old, 5);
		old[0] = 2;
		old[1] = 3;
		old[2] = 6;
		check(!FightRules.fireball(old, 30), "too old");
		h.succeed();
	}

	@GameTest
	public void directionRelative(GameTestHelper h) {
		check(FightRules.dir(FightRules.RIGHT, 1) == 6, "right facing right = forward");
		check(FightRules.dir(FightRules.LEFT, 1) == 4, "left facing right = back");
		check(FightRules.dir(FightRules.LEFT, -1) == 6, "left facing left = forward");
		check(FightRules.dir(FightRules.DOWN | FightRules.RIGHT, 1) == 3, "down-forward");
		check(FightRules.dir(FightRules.DOWN | FightRules.LEFT, -1) == 3, "down-forward (mirrored)");
		check(FightRules.dir(FightRules.UP, 1) == 8 && FightRules.dir(0, 1) == 5, "up / neutral");
		check(FightRules.dir(FightRules.LEFT | FightRules.RIGHT, 1) == 5, "both cancel");
		h.succeed();
	}

	@GameTest
	public void hitAndBlock(GameTestHelper h) {
		check(FightRules.overlap(0, 0, 10, 10, 9, 9, 20, 20), "overlap");
		check(!FightRules.overlap(0, 0, 10, 10, 10, 0, 20, 10), "touching edge is not a hit");
		double[] r = FightRules.boxX(100, 1, 8, 36);
		check(r[0] == 108 && r[1] == 136, "boxX right");
		double[] l = FightRules.boxX(100, -1, 8, 36);
		check(l[0] == 64 && l[1] == 92, "boxX left");
		check(FightRules.blocks(FightRules.LVL_MID, true, false) && FightRules.blocks(FightRules.LVL_MID, true, true), "mid blocks both");
		check(!FightRules.blocks(FightRules.LVL_LOW, true, false) && FightRules.blocks(FightRules.LVL_LOW, true, true), "low needs crouch");
		check(FightRules.blocks(FightRules.LVL_OVERHEAD, true, false) && !FightRules.blocks(FightRules.LVL_OVERHEAD, true, true), "overhead needs stand");
		check(!FightRules.blocks(FightRules.LVL_MID, false, false), "no block without holding back");
		check(FightRules.scaledDamage(100, 1) == 100 && FightRules.scaledDamage(100, 2) == 88 && FightRules.scaledDamage(100, 20) == 40, "combo scaling");
		h.succeed();
	}
}
