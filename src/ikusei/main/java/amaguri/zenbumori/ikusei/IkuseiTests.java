package amaguri.zenbumori.ikusei;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** 育成の数字の決まり（きずな・進化の時間計算）の確認。 */
public class IkuseiTests {
	private static void check(boolean cond, String msg) {
		if (!cond) throw new IllegalStateException("IkuseiTests: " + msg);
	}

	@GameTest
	public void evolutionTime(GameTestHelper h) {
		check(IkuseiRules.stageOf(0) == 0, "start stage");
		check(IkuseiRules.stageOf(2000L * 100) == 1, "stage 1");
		check(IkuseiRules.stageOf(4300L * 100) == 2, "stage 2");
		check(IkuseiRules.stageOf(7000L * 100) == 3, "cocoon");
		check(IkuseiRules.stageOf((long) IkuseiRules.TOTAL * 100 - 1) == 3, "just before adult");
		check(IkuseiRules.stageOf((long) IkuseiRules.TOTAL * 100) == IkuseiRules.MAX_STAGE, "adult");
		// きずな 0 は等倍で 8 分、きずな 100 は 1.5 倍
		check(IkuseiRules.rate100(0) == 100, "rate 0");
		check(IkuseiRules.rate100(1000) == 100 + IkuseiRules.BOND_SPEED_PERCENT, "rate 100");
		check(IkuseiRules.ticksLeft(0, 0) == IkuseiRules.TOTAL, "idle 8 min");
		long fast = IkuseiRules.ticksLeft(0, 1000);
		check(fast < IkuseiRules.TOTAL && fast > IkuseiRules.TOTAL / 2, "max bond is faster but not absurd: " + fast);
		check(IkuseiRules.ticksLeft((long) IkuseiRules.TOTAL * 100, 0) == 0, "already grown");
		check(IkuseiRules.minutesLeft(0, 0) == 8, "minutes " + IkuseiRules.minutesLeft(0, 0));
		h.succeed();
	}

	@GameTest
	public void bondAndDishes(GameTestHelper h) {
		check(IkuseiRules.stars(IkuseiRules.score100(10, 0, 10)) == 3, "perfect = 3 stars");
		check(IkuseiRules.stars(IkuseiRules.score100(0, 10, 10)) == 2, "all good = 2 stars");
		check(IkuseiRules.stars(IkuseiRules.score100(0, 0, 10)) == 1, "all miss = 1 star");
		check(IkuseiRules.stars(IkuseiRules.score100(0, 0, 0)) == 1, "empty chart");
		check(IkuseiRules.cookBond(3, false) > IkuseiRules.cookBond(1, false), "bond grows with stars");
		check(IkuseiRules.cookBond(3, true) > IkuseiRules.cookBond(3, false), "special dish bonus");
		check(IkuseiRules.bond(5000) == 100 && IkuseiRules.bond(-5) == 0 && IkuseiRules.bond(873) == 87, "bond clamp");
		check(IkuseiRules.hearts(0) == 0 && IkuseiRules.hearts(1) == 1 && IkuseiRules.hearts(400) == 4 && IkuseiRules.hearts(999) == 4, "hearts");
		check(IkuseiRules.DISHES.length == 4, "four dishes");
		h.succeed();
	}

	@GameTest
	public void resultParsing(GameTestHelper h) {
		IkuseiLogic.Grown g = IkuseiLogic.parse("grown;dish=カレー;bond=87");
		check(g.dish().equals("カレー") && g.bond() == 87, "parse ok");
		g = IkuseiLogic.parse("skip");
		check(g.dish().equals("特製オムライス") && g.bond() == 80, "skip defaults");
		g = IkuseiLogic.parse("grown;dish=;bond=abc");
		check(g.dish().equals("特製オムライス") && g.bond() == 80, "broken value");
		g = IkuseiLogic.parse("grown;dish=特製オムライス;bond=500");
		check(g.bond() == 100, "clamped");
		check(IkuseiLogic.cleanName("  たま こ ").equals("たまこ"), "spaces");
		check(IkuseiLogic.cleanName("").equals("タマコ"), "empty name");
		check(IkuseiLogic.cleanName("あいうえおかきくけこ").equals("あいうえおかきく"), "8 chars");
		h.succeed();
	}
}
