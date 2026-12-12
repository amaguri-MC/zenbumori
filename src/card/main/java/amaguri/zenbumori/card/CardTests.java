package amaguri.zenbumori.card;

import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** 呪いのカードデュエルのルールの純粋な部分。 */
public class CardTests {
	private static void check(boolean cond, String msg) {
		if (!cond) throw new IllegalStateException("CardTests: " + msg);
	}

	private static int[] deck6() {
		return CardEngine.buildDeck(CardEngine.openPacks(12345L, 6));
	}

	@GameTest
	public void damageMath(GameTestHelper h) {
		int[] r = CardEngine.combat(3, 2, 2, 4);
		check(r[0] == 0 && r[1] == 1, "combat " + r[0] + "," + r[1]);
		check(CardEngine.doubled(4) == 8 && CardEngine.doubled(15) == 20, "doubled");
		// 実際の攻撃：カブ兵(2/1) が 相手の場の幽霊(2/3) を攻撃 → カブ兵は倒れ、幽霊は体力 1
		CardEngine e = CardEngine.create(1L, new int[] {0, 0, 0, 0, 0, 0, 0, 0}, new int[] {20, 20, 20, 20, 20, 20, 20, 20}, 20);
		e.sides[1].field[2] = mon(20);
		e.sides[0].field[2] = mon(0);
		e.sides[0].field[2].sick = false;
		e.turn = 0;
		check(e.attack(0, 2, 2), "attack ok");
		check(e.sides[0].field[2] == null && e.sides[1].field[2].hp == 1, "after attack");
		h.succeed();
	}

	private static CardEngine.Mon mon(int id) {
		CardEngine.Mon m = new CardEngine.Mon();
		m.def = id;
		m.atk = CardEngine.def(id).atk();
		m.hp = m.maxHp = CardEngine.def(id).hp();
		return m;
	}

	@GameTest
	public void soulAndSlots(GameTestHelper h) {
		check(CardEngine.nextMaxSoul(0) == 1 && CardEngine.nextMaxSoul(9) == 10 && CardEngine.nextMaxSoul(10) == 10, "soul max");
		CardEngine e = CardEngine.create(7L, new int[] {0, 0, 0, 0, 0, 0, 0, 0, 0, 0}, new int[] {19, 19, 19, 19, 19, 19}, 20);
		e.startTurn();
		check(e.sides[0].soul == 1 && e.sides[0].hand.size() == 4, "first turn soul/hand");
		// 召喚したターンは攻撃できない
		check(e.play(0, 0, -2), "summon");
		int slot = 2;
		check(e.sides[0].field[slot] != null && !e.canAttack(0, slot), "summoning sickness");
		// 場は 5 枠まで
		e.sides[0].soul = 10;
		for (int i = 0; i < 4; i++) e.sides[0].hand.add(0);
		int put = 0;
		while (e.canPlay(0, 0)) {
			e.play(0, 0, -2);
			put++;
		}
		check(e.sides[0].monCount() == CardEngine.SLOTS && put == 4, "slots " + e.sides[0].monCount());
		h.succeed();
	}

	@GameTest
	public void triesMakeEasier(GameTestHelper h) {
		for (int t = 0; t < 4; t++) {
			check(CardEngine.enemyLife(t + 1) < CardEngine.enemyLife(t), "life " + t);
			check(CardEngine.strongCards(t + 1) <= CardEngine.strongCards(t), "strong " + t);
			check(CardEngine.aiLevel(t + 1) <= CardEngine.aiLevel(t), "ai " + t);
		}
		check(CardEngine.enemyDeck(0).length == 20 && CardEngine.enemyDeck(9).length == 20, "enemy deck size");
		check(CardEngine.packsFor(0) == 6 && CardEngine.packsFor(3) == 3 && CardEngine.packsFor(40) == 10, "packs");
		// 開封は pack_seed で決まり、デッキは 20 枚
		int[] a = deck6(), b = deck6();
		check(java.util.Arrays.equals(a, b) && a.length == 20, "deck deterministic");
		Map<String, String> m = CardDuel.args(2, 0, 99, true, "タマコ");
		check("2".equals(m.get("tries")) && "6".equals(m.get("boxes")) && "1".equals(m.get("opened")), "args");
		check(CardDuel.isWin("win") && CardDuel.isWin("skip") && !CardDuel.isWin("lose"), "result");
		h.succeed();
	}
}
