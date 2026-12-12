package amaguri.zenbumori.farm;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.state.BlockState;

/** FARM のゲームテスト：出荷額の計算・目標の人数補正・作物の成長段階の進み方。 */
public class FarmTests {
	private static void check(boolean cond, String msg) {
		if (!cond) throw new IllegalStateException("FarmTests: " + msg);
	}

	@GameTest
	public void shipValue(GameTestHelper h) {
		check(FarmRules.shipValue(new int[] {0, 0, 0, 0}) == 0, "empty");
		check(FarmRules.shipValue(new int[] {1, 0, 0, 0}) == 20, "turnip 20");
		check(FarmRules.shipValue(new int[] {0, 1, 0, 0}) == 35, "tomato 35");
		check(FarmRules.shipValue(new int[] {0, 0, 1, 0}) == 35, "eggplant 35");
		check(FarmRules.shipValue(new int[] {0, 0, 0, 1}) == 80, "melon 80");
		check(FarmRules.shipValue(new int[] {5, 2, 2, 1}) == 100 + 70 + 70 + 80, "mixed");
		check(FarmRules.shipValue(new int[] {-3, 0, 0, 0}) == 0, "negative ignored");
		check(FarmRules.shipValue(new int[] {0, 0, 0, 0, 1, 1, 1, 2}) == 100 + 150 + 200 + 100, "milk and eggs");
		check(FarmRules.milkSize(0) == 0 && FarmRules.milkSize(30) == 1 && FarmRules.milkSize(70) == 2, "milk size");
		check(FarmRules.dayOf(0) == 1 && FarmRules.dayOf(2399) == 1 && FarmRules.dayOf(2400) == 2, "day");
		check(FarmRules.plusText(80).equals("+80G"), "plus text");
		h.succeed();
	}

	@GameTest
	public void goalScalesWithPlayers(GameTestHelper h) {
		check(FarmRules.goal(0) == 10000, "0 players = 1 player");
		check(FarmRules.goal(1) == 10000, "1 player");
		check(FarmRules.goal(2) == 15000, "2 players");
		check(FarmRules.goal(3) == 20000, "3 players");
		check(FarmRules.goal(4) == 25000, "4 players");
		check(FarmRules.reached(10000, 1) && !FarmRules.reached(9999, 1), "reached 1p");
		check(!FarmRules.reached(10000, 2) && FarmRules.reached(15000, 2), "reached 2p");
		h.succeed();
	}

	@GameTest
	public void cropGrowthStages(GameTestHelper h) {
		// 水やりしていなければ育たない
		check(FarmRules.nextAge(0, false) == 0 && FarmRules.nextAge(2, false) == 2, "dry stays");
		// 水やり済みなら 1 段階ずつ、3 で止まる
		int age = 0, steps = 0;
		while (age < FarmRules.MAX_AGE && steps < 10) {
			age = FarmRules.nextAge(age, true);
			steps++;
		}
		check(age == 3 && steps == 3, "3 steps to ripe, got " + steps);
		check(FarmRules.nextAge(3, true) == 3, "ripe stays");
		// 約 40 秒（800 tick 前後）
		int total = FarmRules.totalGrowTicks(0);
		check(total >= 760 && total <= 840, "about 40s: " + total);
		check(FarmRules.totalGrowTicks(3) == 0 && FarmRules.totalGrowTicks(2) == FarmRules.STAGE_TICKS, "partial");
		// ブロックの状態
		BlockState st = FarmCropBlock.make(3, 2, true);
		check(st.getValue(FarmCropBlock.KIND) == FarmCropBlock.Kind.MELON, "kind");
		check(st.getValue(FarmCropBlock.AGE) == 2 && st.getValue(FarmCropBlock.WET), "age/wet");
		check(FarmBlocks.SOIL.defaultBlockState().getValue(FarmSoilBlock.WET) == false, "soil dry by default");
		h.succeed();
	}

	@GameTest
	public void suikaResultParse(GameTestHelper h) {
		check(FarmRules.isGoldResult("gold;score=1234"), "gold");
		check(FarmRules.isGoldResult("skip"), "skip counts as gold");
		check(!FarmRules.isGoldResult("over;score=10"), "over");
		check(FarmRules.scoreOf("over;score=480") == 480, "score");
		check(FarmRules.scoreOf("skip") == 0, "no score");
		check(FarmRules.consolation(480) == 24 && FarmRules.consolation(100000) == 60, "consolation");
		h.succeed();
	}
}
