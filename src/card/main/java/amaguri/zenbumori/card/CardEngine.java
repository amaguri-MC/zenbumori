package amaguri.zenbumori.card;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * 呪いのカードデュエルのルール（純粋 Java・MC 非依存・決定的）。
 * side 0 = あなた（旅の思い出）、side 1 = 相手（呪いのデッキ）。
 * 場は 5 枠（枠の位置は固定・詰めない）、罠は 2 枠。ソウルは毎ターン +1（最大 10）。
 */
public final class CardEngine {
	// ---- カードの種類 ----
	public static final int MON = 0, SPELL = 1, TRAP = 2;
	// レア度
	public static final int C = 0, R = 1, SR = 2, CR = 3;
	public static final String[] RARITY_NAME = {"コモン", "レア", "スーパーレア", "呪いレア"};
	// キーワード
	public static final int K_GUARD = 1, K_HASTE = 2;
	// 効果
	public static final int F_NONE = 0,
		F_SUM_FACE = 1, // 出たとき相手に n ダメージ
		F_SUM_HEAL = 2, // 出たとき自分のライフ +n
		F_SUM_AOE = 3, // 出たとき相手のモンスター全部に n ダメージ
		F_END_FACE = 4, // 自分のターンの終わりに相手に n ダメージ
		F_SUM_DRAW = 5, // 出たとき n 枚引く
		F_SUM_SELF = 6, // 出たとき自分に n ダメージ
		F_DEATH_FACE = 7, // やられたとき相手に n ダメージ
		S_HEAL = 20, S_DMG_ANY = 21, S_DOUBLE = 22, S_WEAKEN = 23, S_CURSE_ALL = 24, S_DRAIN = 25, S_BUFF_ALL = 26,
		S_AOE = 27, S_DMG_MON = 28,
		T_ATK_DMG = 40, T_ATK_NEGATE_HEAL = 41, T_ATK_NEGATE = 42, T_SPELL_COUNTER = 43, T_SUMMON_DMG = 44;
	// 対象の種類
	public static final int TG_NONE = 0, TG_ALLY_MON = 1, TG_ENEMY_MON = 2, TG_ENEMY_ANY = 3;

	public record Def(int id, String name, int kind, int cost, int atk, int hp, int kw, int fx, int n, int rarity, String text) {
		public int target() {
			return switch (fx) {
				case S_DMG_ANY -> TG_ENEMY_ANY;
				case S_DOUBLE -> TG_ALLY_MON;
				case S_WEAKEN, S_DMG_MON -> TG_ENEMY_MON;
				default -> TG_NONE;
			};
		}

		public boolean guard() {
			return (kw & K_GUARD) != 0;
		}

		public boolean haste() {
			return (kw & K_HASTE) != 0;
		}
	}

	/** 全カード（id = 添字。絵は card/art.png の同じ番号）。{NAME} はヒロインの名前に置き換えて表示。 */
	public static final Def[] DEFS = {
		// ---- 旅の思い出（あなた）----
		new Def(0, "カブ兵", MON, 1, 2, 1, 0, F_NONE, 0, C, "畑で育った勇ましい兵隊。"),
		new Def(1, "ナスの盾", MON, 2, 1, 4, K_GUARD, F_NONE, 0, C, "守護（守備表示で出る）"),
		new Def(2, "ぷにまる", MON, 2, 2, 3, 0, F_NONE, 0, C, "ぷにぷにの丸いスライム。"),
		new Def(3, "トマト砲台", MON, 2, 1, 3, 0, F_SUM_FACE, 1, C, "召喚したとき、相手に200ダメージ。"),
		new Def(4, "特製オムライス", SPELL, 2, 0, 0, 0, S_HEAL, 5, C, "自分のライフを1000回復。"),
		new Def(5, "ことわる", TRAP, 1, 0, 0, 0, T_ATK_DMG, 3, C, "罠：相手が攻撃したとき、そのモンスターに600ダメージ。"),
		new Def(6, "ニワトリ隊長", MON, 3, 3, 3, 0, F_NONE, 0, C, "小屋の見張り番。"),
		new Def(7, "ぴよもち", MON, 3, 3, 2, K_HASTE, F_NONE, 0, R, "速攻"),
		new Def(8, "ふわりん", MON, 4, 4, 5, 0, F_SUM_HEAL, 3, R, "召喚したとき、自分のライフを600回復。"),
		new Def(9, "ラブブラスター", SPELL, 3, 0, 0, 0, S_DMG_ANY, 4, R, "相手のモンスターか相手に800ダメージ。"),
		new Def(10, "数字の扉「×2」", SPELL, 2, 0, 0, 0, S_DOUBLE, 2, R, "味方のモンスター1体の攻撃力を2倍。"),
		new Def(11, "数字の扉「−30」", SPELL, 2, 0, 0, 0, S_WEAKEN, 3, R, "相手のモンスター1体の攻撃力と守備力を−600。"),
		new Def(12, "ねむる", TRAP, 2, 0, 0, 0, T_ATK_NEGATE_HEAL, 2, R, "罠：相手の攻撃を無効にし、ライフを400回復。"),
		new Def(13, "黄金スイカ", MON, 6, 6, 7, K_GUARD, F_NONE, 0, SR, "守護（守備表示で出る）"),
		new Def(14, "数字の扉「+100」", SPELL, 4, 0, 0, 0, S_BUFF_ALL, 2, SR, "味方のモンスター全部の攻撃力・守備力+400。"),
		new Def(15, "ガランの荷車", MON, 5, 4, 5, 0, F_SUM_DRAW, 2, SR, "召喚したとき、カードを2枚ドロー。"),
		new Def(16, "ジゲンシンカ", SPELL, 5, 0, 0, 0, S_DMG_ANY, 8, SR, "相手のモンスターか相手に1600ダメージ。"),
		new Def(17, "呪いのたまご", MON, 4, 6, 7, K_GUARD, F_SUM_SELF, 2, CR, "守護。召喚したとき、自分に400ダメージ。"),
		new Def(18, "告白の手紙", SPELL, 5, 0, 0, 0, S_AOE, 4, CR, "相手のモンスター全部に800ダメージ。"),
		// ---- 呪いのデッキ（相手）----
		new Def(19, "ヒトダマ", MON, 1, 2, 1, 0, F_NONE, 0, C, "ゆらゆら燃える青い火。"),
		new Def(20, "幽霊", MON, 2, 2, 3, 0, F_NONE, 0, C, "うらめしや…"),
		new Def(21, "呪いの人形", MON, 3, 2, 4, K_GUARD, F_END_FACE, 1, C, "守護。ターンの終わりに相手に200ダメージ。"),
		new Def(22, "ポルターガイスト", MON, 3, 3, 2, 0, F_SUM_AOE, 1, C, "召喚したとき、相手のモンスター全部に200ダメージ。"),
		new Def(23, "生気を吸う", SPELL, 3, 0, 0, 0, S_DRAIN, 3, C, "相手に600ダメージ、自分のライフを600回復。"),
		new Def(24, "金縛り", TRAP, 2, 0, 0, 0, T_ATK_NEGATE, 0, C, "罠：相手の攻撃を無効にする。"),
		new Def(25, "かごめかごめ", TRAP, 2, 0, 0, 0, T_SUMMON_DMG, 3, C, "罠：相手がモンスターを召喚したとき、それに600ダメージ。"),
		new Def(26, "呪いの鏡", TRAP, 3, 0, 0, 0, T_SPELL_COUNTER, 0, R, "罠：相手の魔法を無効にする。"),
		new Def(27, "呪ってやる", SPELL, 4, 0, 0, 0, S_CURSE_ALL, 2, R, "相手のモンスター全部と相手に400ダメージ。"),
		new Def(28, "首なし武者", MON, 5, 5, 4, K_HASTE, F_NONE, 0, SR, "速攻"),
		new Def(29, "がしゃどくろ", MON, 6, 6, 7, K_GUARD, F_NONE, 0, SR, "守護（守備表示で出る）"),
		new Def(30, "亡霊の怨念", MON, 7, 7, 7, 0, F_SUM_AOE, 2, CR, "召喚したとき、相手のモンスター全部に400ダメージ。"),
		new Def(31, "さまよう手", MON, 2, 3, 2, 0, F_DEATH_FACE, 1, C, "破壊されたとき、相手に200ダメージ。"),
		new Def(32, "魂の刈り取り", SPELL, 3, 0, 0, 0, S_DMG_MON, 5, R, "相手のモンスター1体に1000ダメージ。"),
	};

	public static Def def(int id) {
		return DEFS[id];
	}

	// ---- 開封 ----
	/** 基本デッキ（少なめ・弱め、15 枚）。 */
	public static final int[] BASE_DECK = {0, 0, 0, 0, 1, 1, 1, 2, 2, 2, 3, 3, 4, 4, 5};
	static final int[] POOL_C = {0, 1, 2, 3, 4, 5, 6};
	static final int[] POOL_R = {7, 8, 9, 10, 11, 12};
	static final int[] POOL_SR = {13, 14, 15, 16};
	static final int[] POOL_CR = {17, 18};
	public static final int PACK_SIZE = 5, DECK_SIZE = 20;

	/** 箱の数の決まり（0・未設定は 6、最大 10）。 */
	public static int packsFor(int boxes) {
		if (boxes <= 0) return 6;
		return Math.min(10, boxes);
	}

	/** パック n 個分のカード（packs[i][j]、1 パック 5 枚。めくる順＝レア度の低い順）。pack_seed で決まる。 */
	public static int[][] openPacks(long packSeed, int packs) {
		SplittableRandom r = new SplittableRandom(packSeed);
		int[][] out = new int[packs][PACK_SIZE];
		for (int p = 0; p < packs; p++) {
			for (int j = 0; j < PACK_SIZE; j++) {
				double x = r.nextDouble();
				int rar;
				if (j < PACK_SIZE - 1) rar = x < 0.04 ? CR : x < 0.14 ? SR : x < 0.42 ? R : C;
				else rar = x < 0.10 ? CR : x < 0.36 ? SR : R; // 最後の 1 枚はレア以上
				int[] pool = rar == CR ? POOL_CR : rar == SR ? POOL_SR : rar == R ? POOL_R : POOL_C;
				out[p][j] = pool[r.nextInt(pool.length)];
			}
			// めくる順はレア度の低い順（同じなら id 順）
			int[] a = out[p];
			for (int i = 1; i < a.length; i++)
				for (int k = i; k > 0 && order(a[k]) < order(a[k - 1]); k--) {
					int t = a[k];
					a[k] = a[k - 1];
					a[k - 1] = t;
				}
		}
		return out;
	}

	private static int order(int id) {
		return DEFS[id].rarity() * 100 + id;
	}

	/** デッキ作りでの強さ（強い順に 20 枚選ぶ）。 */
	public static double power(int id) {
		return switch (id) {
			case 0 -> 1.0;
			case 1, 2, 3 -> 2.0;
			case 4 -> 1.5;
			case 5 -> 2.2;
			case 6 -> 3.0;
			case 7 -> 4.0;
			case 8 -> 5.0;
			case 9 -> 4.6;
			case 10 -> 3.8;
			case 11 -> 4.2;
			case 12 -> 3.6;
			case 13 -> 7.0;
			case 14 -> 6.2;
			case 15 -> 6.6;
			case 16 -> 7.2;
			case 17 -> 8.0;
			case 18 -> 8.2;
			default -> 0;
		};
	}

	/** 基本デッキ＋開けたカードから 20 枚（強い順・同じカードは 3 枚まで。足りなければ残りから）。 */
	public static int[] buildDeck(int[][] packs) {
		List<Integer> all = new ArrayList<>();
		for (int id : BASE_DECK) all.add(id);
		for (int[] p : packs) for (int id : p) all.add(id);
		all.sort((a, b) -> {
			int c = Double.compare(power(b), power(a));
			return c != 0 ? c : Integer.compare(a, b);
		});
		int[] cnt = new int[DEFS.length];
		List<Integer> deck = new ArrayList<>();
		boolean[] used = new boolean[all.size()];
		for (int i = 0; i < all.size() && deck.size() < DECK_SIZE; i++) {
			int id = all.get(i);
			if (cnt[id] >= 3) continue;
			cnt[id]++;
			used[i] = true;
			deck.add(id);
		}
		for (int i = 0; i < all.size() && deck.size() < DECK_SIZE; i++) if (!used[i]) deck.add(all.get(i));
		int[] d = new int[deck.size()];
		for (int i = 0; i < d.length; i++) d[i] = deck.get(i);
		java.util.Arrays.sort(d);
		return d;
	}

	// ---- 相手の強さ（tries = 負けた回数）----
	public static int enemyLife(int tries) {
		return new int[] {35, 29, 24, 20, 16, 13, 10}[clampTries(tries)];
	}

	public static int strongCards(int tries) {
		return new int[] {7, 5, 3, 1, 0, 0, 0}[clampTries(tries)];
	}

	/** AI の読み（2 = 2 手先まで読む＋罠を警戒、1 = 1 手の損得、0 = ときどき雑）。 */
	public static int aiLevel(int tries) {
		return new int[] {2, 2, 1, 1, 0, 0, 0}[clampTries(tries)];
	}

	/** 相手の最初のソウルの上乗せ（初回は呪いの力で 1 多い）。 */
	public static int enemySoulBonus(int tries) {
		return clampTries(tries) == 0 ? 1 : 0;
	}

	/** tries に合わせた相手でデュエルを作る。 */
	public static CardEngine create(long seed, int[] myDeck, int tries) {
		CardEngine e = create(seed, myDeck, enemyDeck(tries), enemyLife(tries));
		e.sides[1].maxSoul = enemySoulBonus(tries);
		return e;
	}

	public static int clampTries(int t) {
		return Math.max(0, Math.min(6, t));
	}

	static final int[] ENEMY_WEAK = {19, 19, 19, 20, 20, 20, 31, 31, 21, 21, 22, 22, 23, 23, 24, 25, 26, 27, 20, 19};
	/** 強いカードに入れ替える順（入れ替え先は弱いカードの末尾から）。 */
	static final int[] ENEMY_STRONG = {29, 30, 28, 27, 32, 28, 29};

	public static int[] enemyDeck(int tries) {
		int[] d = ENEMY_WEAK.clone();
		int n = strongCards(tries);
		for (int i = 0; i < n; i++) d[d.length - 1 - i] = ENEMY_STRONG[i];
		java.util.Arrays.sort(d);
		return d;
	}

	// ---- 状態 ----
	/** 画面に出す時の倍率（ライフ 20 → 4000、攻撃力 3 → 600）。ルールの計算は小さい数のまま。 */
	public static final int DISP = 200;

	public static final int SLOTS = 5, TRAPS = 2, HAND_MAX = 9, SOUL_MAX = 10;

	public static final class Mon {
		public int def, atk, hp, maxHp, uid;
		public boolean sick, attacked;

		Mon copy() {
			Mon m = new Mon();
			m.def = def;
			m.atk = atk;
			m.hp = hp;
			m.maxHp = maxHp;
			m.uid = uid;
			m.sick = sick;
			m.attacked = attacked;
			return m;
		}

		public boolean guard() {
			return DEFS[def].guard();
		}
	}

	public static final class Side {
		public int life, maxLife, soul, maxSoul, fatigue;
		public final ArrayList<Integer> deck = new ArrayList<>();
		public final ArrayList<Integer> hand = new ArrayList<>();
		public final Mon[] field = new Mon[SLOTS];
		public final int[] traps = {-1, -1};

		Side copy() {
			Side s = new Side();
			s.life = life;
			s.maxLife = maxLife;
			s.soul = soul;
			s.maxSoul = maxSoul;
			s.fatigue = fatigue;
			s.deck.addAll(deck);
			s.hand.addAll(hand);
			for (int i = 0; i < SLOTS; i++) s.field[i] = field[i] == null ? null : field[i].copy();
			s.traps[0] = traps[0];
			s.traps[1] = traps[1];
			return s;
		}

		public int monCount() {
			int n = 0;
			for (Mon m : field) if (m != null) n++;
			return n;
		}

		public int freeSlot() {
			int[] order = {2, 1, 3, 0, 4};
			for (int i : order) if (field[i] == null) return i;
			return -1;
		}

		public int freeTrap() {
			for (int i = 0; i < TRAPS; i++) if (traps[i] < 0) return i;
			return -1;
		}

		public boolean hasGuard() {
			for (Mon m : field) if (m != null && m.guard()) return true;
			return false;
		}
	}

	/** 出来事（画面の演出用）。 */
	public static final int EV_DRAW = 1, EV_SUMMON = 2, EV_CAST = 3, EV_TRAP_SET = 4, EV_TRAP_FIRE = 5, EV_DMG_MON = 6,
		EV_DMG_HERO = 7, EV_HEAL = 8, EV_DEATH = 9, EV_BUFF = 10, EV_BURN = 11, EV_FATIGUE = 12, EV_NEGATE = 13, EV_TURN = 14, EV_WIN = 15;

	public record Ev(int kind, int side, int slot, int amount, int def) {}

	public final Side[] sides = new Side[2];
	public int turn; // いま動いている側
	public int turnNo; // 1 から
	public int winner = -1;
	public SplittableRandom rng;
	public int uidSeq;
	public final ArrayList<Ev> events = new ArrayList<>();
	public boolean recordEvents = true;

	private CardEngine() {}

	/** 新しいデュエル（あなたが先攻：最初の手札 3 枚、相手 4 枚）。 */
	public static CardEngine create(long seed, int[] myDeck, int[] enemyDeck, int enemyLife) {
		CardEngine e = new CardEngine();
		e.rng = new SplittableRandom(seed);
		for (int i = 0; i < 2; i++) {
			Side s = new Side();
			int[] d = i == 0 ? myDeck : enemyDeck;
			for (int id : d) s.deck.add(id);
			// 決定的なシャッフル（Fisher-Yates）
			for (int k = s.deck.size() - 1; k > 0; k--) {
				int j = e.rng.nextInt(k + 1);
				int t = s.deck.get(k);
				s.deck.set(k, s.deck.get(j));
				s.deck.set(j, t);
			}
			s.life = s.maxLife = i == 0 ? 20 : enemyLife;
			e.sides[i] = s;
		}
		for (int k = 0; k < 3; k++) e.draw(0);
		for (int k = 0; k < 4; k++) e.draw(1);
		e.turn = 0;
		e.turnNo = 0;
		e.events.clear();
		return e;
	}

	public CardEngine copy() {
		CardEngine e = new CardEngine();
		e.sides[0] = sides[0].copy();
		e.sides[1] = sides[1].copy();
		e.turn = turn;
		e.turnNo = turnNo;
		e.winner = winner;
		e.rng = new SplittableRandom(turnNo);
		e.uidSeq = uidSeq;
		e.recordEvents = false;
		return e;
	}

	private void ev(int kind, int side, int slot, int amount, int def) {
		if (recordEvents) events.add(new Ev(kind, side, slot, amount, def));
	}

	public Side me(int side) {
		return sides[side];
	}

	public Side opp(int side) {
		return sides[1 - side];
	}

	// ---- 純粋な計算（テスト用にも公開）----
	/** 次のターンのソウルの上限。 */
	public static int nextMaxSoul(int maxSoul) {
		return Math.min(SOUL_MAX, maxSoul + 1);
	}

	/** 戦闘：攻撃側と守備側が互いの攻撃力ぶん受けた後の体力 {攻撃側, 守備側}。 */
	public static int[] combat(int atkA, int hpA, int atkB, int hpB) {
		return new int[] {hpA - atkB, hpB - atkA};
	}

	/** 数字の扉「×2」の後の攻撃力（上限 20）。 */
	public static int doubled(int atk) {
		return Math.min(20, atk * 2);
	}

	// ---- ターン ----
	public void startTurn() {
		turnNo++;
		Side s = sides[turn];
		s.maxSoul = nextMaxSoul(s.maxSoul);
		s.soul = s.maxSoul;
		for (Mon m : s.field) if (m != null) {
			m.sick = false;
			m.attacked = false;
		}
		ev(EV_TURN, turn, -1, turnNo, -1);
		draw(turn);
		checkWin();
	}

	public void endTurn() {
		if (winner >= 0) return;
		Side s = sides[turn];
		for (int i = 0; i < SLOTS; i++) {
			Mon m = s.field[i];
			if (m != null && DEFS[m.def].fx() == F_END_FACE) damageHero(1 - turn, DEFS[m.def].n(), i);
		}
		checkWin();
		if (winner >= 0) return;
		turn = 1 - turn;
		startTurn();
	}

	public void draw(int side) {
		Side s = sides[side];
		if (s.deck.isEmpty()) {
			s.fatigue++;
			s.life -= s.fatigue;
			ev(EV_FATIGUE, side, -1, s.fatigue, -1);
			return;
		}
		int id = s.deck.remove(s.deck.size() - 1);
		if (s.hand.size() >= HAND_MAX) {
			ev(EV_BURN, side, -1, 0, id);
			return;
		}
		s.hand.add(id);
		ev(EV_DRAW, side, s.hand.size() - 1, 0, id);
	}

	// ---- 出せるか ----
	public boolean canPlay(int side, int handIdx) {
		if (winner >= 0 || side != turn) return false;
		Side s = sides[side];
		if (handIdx < 0 || handIdx >= s.hand.size()) return false;
		Def d = DEFS[s.hand.get(handIdx)];
		if (d.cost() > s.soul) return false;
		if (d.kind() == MON) return s.freeSlot() >= 0;
		if (d.kind() == TRAP) return s.freeTrap() >= 0;
		return switch (d.target()) {
			case TG_ALLY_MON -> s.monCount() > 0;
			case TG_ENEMY_MON -> opp(side).monCount() > 0;
			default -> true;
		};
	}

	/** 魔法の対象として選べるか（tSlot -1 = 本人）。 */
	public boolean validSpellTarget(int side, int defId, int tSlot) {
		Def d = DEFS[defId];
		switch (d.target()) {
			case TG_ALLY_MON:
				return tSlot >= 0 && tSlot < SLOTS && sides[side].field[tSlot] != null;
			case TG_ENEMY_MON:
				return tSlot >= 0 && tSlot < SLOTS && opp(side).field[tSlot] != null;
			case TG_ENEMY_ANY:
				return tSlot == -1 || (tSlot >= 0 && tSlot < SLOTS && opp(side).field[tSlot] != null);
			default:
				return true;
		}
	}

	public boolean canAttack(int side, int slot) {
		if (winner >= 0 || side != turn || slot < 0 || slot >= SLOTS) return false;
		Mon m = sides[side].field[slot];
		return m != null && !m.attacked && m.atk > 0 && (!m.sick || DEFS[m.def].haste());
	}

	/** 攻撃の対象（tSlot -1 = 本人）。守護がいれば守護しか狙えない。 */
	public boolean validAttackTarget(int side, int tSlot) {
		Side o = opp(side);
		boolean g = o.hasGuard();
		if (tSlot == -1) return !g;
		if (tSlot < 0 || tSlot >= SLOTS || o.field[tSlot] == null) return false;
		return !g || o.field[tSlot].guard();
	}

	// ---- 行動 ----
	/** カードを使う（魔法の対象は tSlot。-1 = 相手本人）。成功で true。 */
	public boolean play(int side, int handIdx, int tSlot) {
		if (!canPlay(side, handIdx)) return false;
		Side s = sides[side];
		int id = s.hand.get(handIdx);
		Def d = DEFS[id];
		if (d.kind() == SPELL && d.target() != TG_NONE && !validSpellTarget(side, id, tSlot)) return false;
		s.hand.remove(handIdx);
		s.soul -= d.cost();
		if (d.kind() == MON) {
			int slot = s.freeSlot();
			Mon m = new Mon();
			m.def = id;
			m.atk = d.atk();
			m.hp = m.maxHp = d.hp();
			m.sick = true;
			m.uid = ++uidSeq;
			s.field[slot] = m;
			ev(EV_SUMMON, side, slot, 0, id);
			switch (d.fx()) {
				case F_SUM_FACE -> damageHero(1 - side, d.n(), slot);
				case F_SUM_HEAL -> heal(side, d.n());
				case F_SUM_AOE -> {
					for (int i = 0; i < SLOTS; i++) damageMon(1 - side, i, d.n());
				}
				case F_SUM_DRAW -> {
					for (int i = 0; i < d.n(); i++) draw(side);
				}
				case F_SUM_SELF -> damageHero(side, d.n(), -1);
				default -> {}
			}
			cleanup();
			// 相手の罠：モンスターを出したとき
			int ti = findTrap(1 - side, T_SUMMON_DMG);
			if (ti >= 0 && s.field[slot] != null && s.field[slot].uid == m.uid) {
				int tid = fireTrap(1 - side, ti);
				damageMon(side, slot, DEFS[tid].n());
				cleanup();
			}
		} else if (d.kind() == TRAP) {
			int t = s.freeTrap();
			s.traps[t] = id;
			ev(EV_TRAP_SET, side, t, 0, id);
		} else {
			ev(EV_CAST, side, tSlot, 0, id);
			int ti = findTrap(1 - side, T_SPELL_COUNTER);
			if (ti >= 0) {
				fireTrap(1 - side, ti);
				ev(EV_NEGATE, side, -1, 0, id);
			} else {
				castSpell(side, d, tSlot);
			}
			cleanup();
		}
		checkWin();
		return true;
	}

	private void castSpell(int side, Def d, int tSlot) {
		int o = 1 - side;
		switch (d.fx()) {
			case S_HEAL -> heal(side, d.n());
			case S_DMG_ANY -> {
				if (tSlot < 0) damageHero(o, d.n(), -1);
				else damageMon(o, tSlot, d.n());
			}
			case S_DMG_MON -> damageMon(o, tSlot, d.n());
			case S_DOUBLE -> {
				Mon m = sides[side].field[tSlot];
				m.atk = doubled(m.atk);
				ev(EV_BUFF, side, tSlot, m.atk, m.def);
			}
			case S_WEAKEN -> {
				Mon m = sides[o].field[tSlot];
				m.atk = Math.max(0, m.atk - d.n());
				m.maxHp = Math.max(1, m.maxHp - d.n());
				damageMon(o, tSlot, d.n());
			}
			case S_CURSE_ALL -> {
				for (int i = 0; i < SLOTS; i++) damageMon(o, i, d.n());
				damageHero(o, d.n(), -1);
			}
			case S_AOE -> {
				for (int i = 0; i < SLOTS; i++) damageMon(o, i, d.n());
			}
			case S_DRAIN -> {
				damageHero(o, d.n(), -1);
				heal(side, d.n());
			}
			case S_BUFF_ALL -> {
				for (int i = 0; i < SLOTS; i++) {
					Mon m = sides[side].field[i];
					if (m == null) continue;
					m.atk += d.n();
					m.hp += d.n();
					m.maxHp += d.n();
					ev(EV_BUFF, side, i, m.atk, m.def);
				}
			}
			default -> {}
		}
	}

	/** 攻撃（tSlot -1 = 相手本人）。成功で true。 */
	public boolean attack(int side, int slot, int tSlot) {
		if (!canAttack(side, slot) || !validAttackTarget(side, tSlot)) return false;
		int o = 1 - side;
		Mon a = sides[side].field[slot];
		a.attacked = true;
		// 相手の罠：攻撃されたとき（1 回の攻撃で 1 枚）
		int ti = -1;
		for (int i = 0; i < TRAPS && ti < 0; i++) {
			int t = sides[o].traps[i];
			if (t >= 0 && (DEFS[t].fx() == T_ATK_DMG || DEFS[t].fx() == T_ATK_NEGATE || DEFS[t].fx() == T_ATK_NEGATE_HEAL)) ti = i;
		}
		if (ti >= 0) {
			int tid = fireTrap(o, ti);
			Def td = DEFS[tid];
			if (td.fx() == T_ATK_DMG) {
				damageMon(side, slot, td.n());
				if (a.hp <= 0) {
					cleanup();
					checkWin();
					return true;
				}
			} else {
				if (td.fx() == T_ATK_NEGATE_HEAL) heal(o, td.n());
				ev(EV_NEGATE, side, slot, 0, a.def);
				cleanup();
				checkWin();
				return true;
			}
		}
		if (tSlot < 0) {
			damageHero(o, a.atk, slot);
		} else {
			Mon b = sides[o].field[tSlot];
			int aAtk = a.atk, bAtk = b.atk;
			damageMon(o, tSlot, aAtk);
			damageMon(side, slot, bAtk);
		}
		cleanup();
		checkWin();
		return true;
	}

	private int findTrap(int side, int fx) {
		for (int i = 0; i < TRAPS; i++) {
			int t = sides[side].traps[i];
			if (t >= 0 && DEFS[t].fx() == fx) return i;
		}
		return -1;
	}

	private int fireTrap(int side, int idx) {
		int id = sides[side].traps[idx];
		sides[side].traps[idx] = -1;
		ev(EV_TRAP_FIRE, side, idx, 0, id);
		return id;
	}

	private void damageMon(int side, int slot, int n) {
		Mon m = sides[side].field[slot];
		if (m == null || n <= 0 || m.hp <= 0) return;
		m.hp -= n;
		ev(EV_DMG_MON, side, slot, n, m.def);
	}

	private void damageHero(int side, int n, int fromSlot) {
		if (n <= 0) return;
		sides[side].life -= n;
		ev(EV_DMG_HERO, side, fromSlot, n, -1);
	}

	private void heal(int side, int n) {
		Side s = sides[side];
		int before = s.life;
		s.life = Math.min(s.maxLife, s.life + n);
		ev(EV_HEAL, side, -1, s.life - before, -1);
	}

	/** やられたモンスターを場から取り除く（やられたときの効果も）。 */
	private void cleanup() {
		for (int pass = 0; pass < 4; pass++) {
			boolean any = false;
			for (int sd = 0; sd < 2; sd++) {
				for (int i = 0; i < SLOTS; i++) {
					Mon m = sides[sd].field[i];
					if (m != null && m.hp <= 0) {
						sides[sd].field[i] = null;
						ev(EV_DEATH, sd, i, 0, m.def);
						if (DEFS[m.def].fx() == F_DEATH_FACE) damageHero(1 - sd, DEFS[m.def].n(), -1);
						any = true;
					}
				}
			}
			if (!any) break;
		}
	}

	private void checkWin() {
		if (winner >= 0) return;
		if (sides[1].life <= 0) winner = 0;
		else if (sides[0].life <= 0) winner = 1;
		if (winner >= 0) ev(EV_WIN, winner, -1, 0, -1);
	}

	// ---- AI ----
	/** 行動 {種類, a, b}：種類 0 = ターン終了、1 = カード（手札の番号 a、対象 b）、2 = 攻撃（枠 a → 対象 b）。 */
	public List<int[]> legalActions(int side) {
		List<int[]> out = new ArrayList<>();
		if (winner >= 0 || side != turn) return out;
		Side s = sides[side];
		Side o = opp(side);
		for (int h = 0; h < s.hand.size(); h++) {
			if (!canPlay(side, h)) continue;
			// 同じカードが手札に複数あるときは最初の 1 枚だけ
			boolean dup = false;
			for (int k = 0; k < h; k++) if (s.hand.get(k).equals(s.hand.get(h))) dup = true;
			if (dup) continue;
			Def d = DEFS[s.hand.get(h)];
			if (d.kind() == SPELL && d.target() != TG_NONE) {
				if (d.target() == TG_ENEMY_ANY) out.add(new int[] {1, h, -1});
				for (int i = 0; i < SLOTS; i++) if (validSpellTarget(side, s.hand.get(h), i)) out.add(new int[] {1, h, i});
			} else {
				out.add(new int[] {1, h, -2});
			}
		}
		for (int i = 0; i < SLOTS; i++) {
			if (!canAttack(side, i)) continue;
			if (validAttackTarget(side, -1)) out.add(new int[] {2, i, -1});
			for (int t = 0; t < SLOTS; t++) if (o.field[t] != null && validAttackTarget(side, t)) out.add(new int[] {2, i, t});
		}
		return out;
	}

	public boolean apply(int side, int[] act) {
		return switch (act[0]) {
			case 1 -> play(side, act[1], act[2]);
			case 2 -> attack(side, act[1], act[2]);
			default -> false;
		};
	}

	static double monValue(Mon m) {
		Def d = DEFS[m.def];
		double v = m.atk * 1.0 + m.hp * 0.75 + 0.5;
		if (d.guard()) v += 1.0 + m.hp * 0.15;
		if (d.fx() == F_END_FACE) v += 1.5;
		return v;
	}

	/** side から見た盤面の点数。 */
	public double eval(int side, int level) {
		if (winner == side) return 1e6;
		if (winner == 1 - side) return -1e6;
		Side s = sides[side], o = sides[1 - side];
		double v = 0;
		v += s.life * 0.9 - o.life * 1.1;
		for (Mon m : s.field) if (m != null) v += monValue(m);
		for (Mon m : o.field) if (m != null) v -= monValue(m) * 1.1;
		v += s.hand.size() * 0.6;
		for (int t : s.traps) if (t >= 0) v += 1.5;
		if (level >= 2) {
			// 次の相手のターンの脅威（相手の場の攻撃力の合計がライフに届くか）
			int threat = 0;
			for (Mon m : o.field) if (m != null) threat += m.atk;
			boolean myGuard = s.hasGuard();
			if (!myGuard && threat >= s.life) v -= 40;
			else if (!myGuard && threat >= s.life - 3) v -= 8;
			// 自分の場の攻撃力で相手のライフに届きそうか
			int mine = 0;
			for (Mon m : s.field) if (m != null) mine += m.atk;
			if (!o.hasGuard() && mine >= o.life) v += 15;
			v -= o.life <= 10 ? o.life * 0.6 : 0;
		}
		return v;
	}

	/** AI の次の一手（level 0〜2）。 */
	public int[] aiChoose(int side, int level, SplittableRandom r) {
		List<int[]> acts = legalActions(side);
		if (acts.isEmpty()) return new int[] {0, 0, 0};
		if (level <= 0 && r.nextDouble() < 0.30) {
			// 雑な手：たまに適当な行動（ターン終了も含む）
			int k = r.nextInt(acts.size() + 1);
			return k == acts.size() ? new int[] {0, 0, 0} : acts.get(k);
		}
		double base = hidden(side).eval(side, level);
		double best = base + 0.01;
		int[] bestAct = new int[] {0, 0, 0};
		double[] scores = new double[acts.size()];
		for (int k = 0; k < acts.size(); k++) {
			CardEngine c = hidden(side);
			c.apply(side, acts.get(k));
			scores[k] = c.eval(side, level);
			if (level >= 2 && c.winner < 0) scores[k] = Math.max(scores[k], c.bestFollow(side, level));
			// 罠の警戒（読み 2）：伏せた罠がある相手には、安いモンスターから攻撃する
			if (level >= 2 && acts.get(k)[0] == 2 && hasTraps(1 - side)) scores[k] -= monValue(sides[side].field[acts.get(k)[1]]) * 0.15;
			if (scores[k] > best) {
				best = scores[k];
				bestAct = acts.get(k);
			}
		}
		return bestAct;
	}

	private boolean hasTraps(int side) {
		return sides[side].traps[0] >= 0 || sides[side].traps[1] >= 0;
	}

	/** 2 手目の最善（1 手先読み）。 */
	private double bestFollow(int side, int level) {
		double best = eval(side, level);
		List<int[]> acts = legalActions(side);
		for (int[] a : acts) {
			CardEngine c = copy();
			c.apply(side, a);
			double v = c.eval(side, level);
			if (v > best) best = v;
		}
		return best;
	}

	/** AI の考え用の写し（相手の伏せた罠は見えないので消す）。 */
	private CardEngine hidden(int side) {
		CardEngine c = copy();
		c.sides[1 - side].traps[0] = -1;
		c.sides[1 - side].traps[1] = -1;
		return c;
	}

	/** 状態のハッシュ。 */
	public long hash() {
		long h = 1469598103934665603L;
		for (int sd = 0; sd < 2; sd++) {
			Side s = sides[sd];
			h = mix(h, s.life);
			h = mix(h, s.soul * 31 + s.maxSoul);
			h = mix(h, s.deck.size());
			for (int id : s.hand) h = mix(h, id);
			for (Mon m : s.field) h = mix(h, m == null ? -1 : m.def * 10007 + m.atk * 101 + m.hp);
			h = mix(h, s.traps[0] * 64 + s.traps[1]);
		}
		h = mix(h, turn * 1000 + turnNo);
		return mix(h, winner);
	}

	public static long mix(long h, long v) {
		h ^= v + 0x9E3779B97F4A7C15L;
		h *= 0x100000001B3L;
		return h ^ (h >>> 29);
	}
}
