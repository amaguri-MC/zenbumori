package amaguri.zenbumori.card.client;

import amaguri.zenbumori.card.CardEngine;
import amaguri.zenbumori.card.CardEngine.Def;
import amaguri.zenbumori.client.game.GameArgs;
import amaguri.zenbumori.client.game.GameSim;
import amaguri.zenbumori.client.game.In;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * 呪いのカードデュエル（画面ゲーム "card"）の中身。MC 非依存・決定的。
 * 流れ：箱がパックに変わる → パック開封 → デッキ完成 → デュエル → 決着。
 * args: tries=N（負けた回数）, boxes=N（拾った箱）, pack_seed=N, opened=1（再挑戦：開封をとばす）, name=（未使用・互換のため）
 */
public final class CardSim implements GameSim {
	public static final int PH_BOXES = 0, PH_PACKS = 1, PH_DECK = 2, PH_INTRO = 3, PH_DUEL = 4, PH_END = 5, PH_CHALLENGE = 6, PH_HOWTO = 7;
	public static final int BOXES_T = 120, INTRO_T = 70, END_T = 110, CHALLENGE_T = 90, CHALLENGE_HOLD = 60, DECK_HOLD = 60, HOWTO_MIN = 20, HOWTO_SAFETY = 1200;
	public static final int TURN_LIMIT_T = 900; // 1 ターン 45 秒
	public static final int DUEL_LIMIT_T = 12000; // デュエル全体 10 分
	public static final int MAX_TURNS = 50;
	public static final int TEAR_T = 26, SPREAD_T = 16, FLIP_AUTO_T = 18, PACK_IDLE_T = 60, PACK_DONE_T = 70, DECK_T = 260;

	// 演出（sim が出した出来事。kind は CardEngine.EV_* か下の FX_*）
	public static final int FX_LUNGE = 100, FX_PLAY = 101, FX_DENY = 102, FX_FLIP = 103, FX_TEAR = 104, FX_TIMEOUT = 105;

	public record Fx(int kind, int tick, int side, int slot, int amount, int def) {}

	// ---- 引数 ----
	public int tries, boxes, packCount;
	public long packSeed;
	public boolean opened;
	public String name = "タマコ";

	// ---- 進行 ----
	public int time, phase, phaseT;
	public int[][] packs;
	public int packIdx, packState, packT, flipped, lastFlipT;
	public int[] deck;
	public boolean[] deckNew;
	public CardEngine e;
	private SplittableRandom aiRng;
	public int aiLevel;

	// ---- 操作（観戦者にも同じ画面を出すので sim に持つ）----
	public static final int Z_HAND = 0, Z_FIELD = 1, Z_ENEMY = 2;
	public int zone, idx;
	public boolean targeting;
	public int srcKind; // 1 = 手札の魔法, 2 = 攻撃
	public int srcIdx;
	public final ArrayList<Integer> targets = new ArrayList<>(); // slot（-1 = 本人）
	public int tgtIdx;

	// ---- 予約した行動（演出の途中で効く）----
	public int lock;
	public int botTarget; // 検査用ボットのメモ（状態には含めない）
	public int[] pending;
	public int pendingSide, pendingAt;
	public int enemyWait;
	public int turnT; // このターンの残り
	public int duelT;

	public final ArrayList<Fx> fx = new ArrayList<>();
	public String msg = "";
	public int msgTick = -999;

	// 遊び方の画面（0 = パック開封, 1 = デュエル）とその後のフェーズ
	public int howtoKind, howtoNext;
	// 初めての時だけ出すヒント（再挑戦では出さない）
	public static final String[] HINTS = {
		"手札のカードを選んで Z で出す。右下のソウル（宝石）を、カードの星の数だけ使う",
		"召喚したターンは攻撃できない（Zz）。次のターンから攻撃できる",
		"↑ で自分の場へ。緑の枠のモンスターを Z → 狙う相手を ←→ で選んで Z",
		"罠は伏せておくと、相手が攻撃・召喚・魔法をした時に自動で発動する",
		"「守護」のモンスターがいる間は、それを先に倒さないと他を狙えない",
		"できることが無くなったら V でターン終了",
		"相手の罠が発動！ 裏向きの伏せカードには気をつけよう",
	};
	public final boolean[] hintShown = new boolean[HINTS.length];
	public int hintId = -1, hintTick = -999;

	public String result = "";
	public String endReason = "";
	public boolean won;
	private int prevInput;
	private boolean done;

	@Override
	public void init(long seed, Map<String, String> args) {
		tries = Math.max(0, GameArgs.i(args, "tries", 0));
		boxes = GameArgs.i(args, "boxes", 6);
		packCount = CardEngine.packsFor(boxes);
		long ps;
		try {
			ps = Long.parseLong(GameArgs.s(args, "pack_seed", "").trim());
		} catch (NumberFormatException ex) {
			ps = seed ^ 0x5DEECE66DL;
		}
		packSeed = ps;
		opened = GameArgs.i(args, "opened", 0) == 1;
		String n = GameArgs.s(args, "name", "").trim();
		if (!n.isEmpty()) name = n;
		packs = CardEngine.openPacks(packSeed, packCount);
		deck = CardEngine.buildDeck(packs);
		deckNew = new boolean[deck.length];
		markNew();
		e = CardEngine.create(seed, deck, tries);
		aiRng = new SplittableRandom(seed * 31 + 7);
		aiLevel = CardEngine.aiLevel(tries);
		setPhase(PH_CHALLENGE);
	}

	/** 基本デッキに無かったカード（開封で増えたもの）に印。 */
	private void markNew() {
		int[] base = CardEngine.BASE_DECK.clone();
		boolean[] usedBase = new boolean[base.length];
		for (int i = 0; i < deck.length; i++) {
			boolean fromBase = false;
			for (int k = 0; k < base.length; k++) {
				if (!usedBase[k] && base[k] == deck[i]) {
					usedBase[k] = true;
					fromBase = true;
					break;
				}
			}
			deckNew[i] = !fromBase;
		}
	}

	private void howto(int kind, int next) {
		howtoKind = kind;
		howtoNext = next;
		setPhase(PH_HOWTO);
	}

	private void hint(int id) {
		if (opened || hintShown[id] || time - hintTick < 110) return;
		hintShown[id] = true;
		hintId = id;
		hintTick = time;
	}

	/** 初めての場面でヒント（状態だけで決まるので観戦者も同じ）。 */
	private void checkHints() {
		CardEngine.Side me = e.sides[0];
		if (e.turn == 0 && lock == 0 && pending == null) {
			hint(0);
			for (int i = 0; i < CardEngine.SLOTS; i++) if (e.canAttack(0, i)) hint(2);
			for (int id : me.hand) if (CardEngine.def(id).kind() == CardEngine.TRAP) hint(3);
			if (e.sides[1].hasGuard()) hint(4);
			if (TURN_LIMIT_T - turnT > 80 && e.legalActions(0).isEmpty()) hint(5);
		}
	}

	private void setPhase(int p) {
		phase = p;
		phaseT = 0;
	}

	public String cardName(int id) {
		return CardEngine.def(id).name().replace("{NAME}", name);
	}

	public String cardText(int id) {
		return CardEngine.def(id).text().replace("{NAME}", name);
	}

	private void say(String s) {
		msg = s;
		msgTick = time;
	}

	private void addFx(int kind, int side, int slot, int amount, int def) {
		fx.add(new Fx(kind, time, side, slot, amount, def));
	}

	@Override
	public void tick(int input) {
		if (done) return;
		int p = In.pressed(input, prevInput);
		prevInput = input;
		time++;
		phaseT++;
		while (!fx.isEmpty() && time - fx.get(0).tick() > 90) fx.remove(0);
		switch (phase) {
			case PH_CHALLENGE -> {
				// 館の亡霊の登場：3 秒は何も進まない（ツッコミしろ）
				if (phaseT >= CHALLENGE_T || (phaseT >= CHALLENGE_HOLD && In.has(p, In.OK))) {
					if (opened) howto(1, PH_INTRO);
					else setPhase(PH_BOXES);
				}
			}
			case PH_HOWTO -> {
				// キーで閉じる（自動では閉じない。誰も押さない時だけの安全装置で 1 分）
				if ((phaseT >= HOWTO_MIN && (In.has(p, In.OK) || In.has(p, In.SPECIAL))) || phaseT >= HOWTO_SAFETY) {
					setPhase(howtoNext);
					packIdx = 0;
					packState = 0;
					packT = 0;
				}
			}
			case PH_BOXES -> {
				if (phaseT >= BOXES_T || In.has(p, In.SPECIAL)) howto(0, PH_PACKS);
			}
			case PH_PACKS -> tickPacks(p);
			case PH_DECK -> {
				if (phaseT > DECK_HOLD && (In.has(p, In.OK) || In.has(p, In.SPECIAL)) || phaseT >= DECK_T) howto(1, PH_INTRO);
			}
			case PH_INTRO -> {
				if (phaseT >= INTRO_T) {
					setPhase(PH_DUEL);
					e.events.clear();
					e.startTurn();
					drainEvents();
					turnT = TURN_LIMIT_T;
					lock = 40;
				}
			}
			case PH_DUEL -> tickDuel(p);
			case PH_END -> {
				if (phaseT >= END_T) done = true;
			}
			default -> {}
		}
	}

	// ---------------- 開封 ----------------
	private void tickPacks(int p) {
		packT++;
		if (In.has(p, In.SPECIAL)) { // 全部まとめて開ける
			setPhase(PH_DECK);
			return;
		}
		if (packState == 0) {
			if ((packT > 8 && In.has(p, In.OK)) || packT >= PACK_IDLE_T) {
				packState = 1;
				packT = 0;
				flipped = 0;
				lastFlipT = 0;
				addFx(FX_TEAR, 0, packIdx, 0, -1);
			}
			return;
		}
		if (packT < TEAR_T + SPREAD_T) return;
		if (flipped < CardEngine.PACK_SIZE) {
			if ((In.has(p, In.OK) && packT - lastFlipT >= 5) || packT - lastFlipT >= FLIP_AUTO_T) {
				int id = packs[packIdx][flipped];
				addFx(FX_FLIP, 0, flipped, CardEngine.def(id).rarity(), id);
				flipped++;
				lastFlipT = packT;
			}
			return;
		}
		if ((In.has(p, In.OK) && packT - lastFlipT >= 10) || packT - lastFlipT >= PACK_DONE_T) {
			packIdx++;
			packState = 0;
			packT = 0;
			if (packIdx >= packCount) setPhase(PH_DECK);
		}
	}

	// ---------------- デュエル ----------------
	private void tickDuel(int p) {
		duelT++;
		if (lock > 0) lock--;
		if (pending != null && time >= pendingAt) {
			int[] a = pending;
			pending = null;
			e.apply(pendingSide, a);
			drainEvents();
			fixCursor();
		}
		if (checkEnd()) return;
		if (duelT >= DUEL_LIMIT_T || e.turnNo > MAX_TURNS) {
			finish(false, "時間切れ…亡霊に飲まれた");
			return;
		}
		checkHints();
		if (lock > 0 || pending != null) return;
		if (e.turn == 0) {
			turnT--;
			if (turnT == 200) say("のこり 10 秒！");
			if (turnT <= 0) {
				addFx(FX_TIMEOUT, 0, -1, 0, -1);
				say("時間切れ！ ターン終了");
				doEndTurn();
				return;
			}
			playerInput(p);
		} else {
			if (enemyWait > 0) {
				enemyWait--;
				return;
			}
			int[] a = e.aiChoose(1, aiLevel, aiRng);
			if (a[0] == 0) {
				doEndTurn();
				return;
			}
			schedule(1, a);
			enemyWait = 14;
		}
	}

	private boolean checkEnd() {
		if (e.winner < 0) return false;
		if (pending != null) return false;
		if (lock > 20) return false; // 最後の一撃の演出を見せる
		finish(e.winner == 0, e.winner == 0 ? "呪いのデッキを打ち破った！" : "ライフが尽きた…");
		return true;
	}

	private void finish(boolean win, String reason) {
		won = win;
		result = win ? "win" : "lose";
		endReason = reason;
		setPhase(PH_END);
	}

	private void doEndTurn() {
		targeting = false;
		e.endTurn();
		drainEvents();
		turnT = TURN_LIMIT_T;
		enemyWait = 20;
		lock = Math.max(lock, 44);
		zone = Z_HAND;
		idx = Math.min(idx, Math.max(0, e.sides[0].hand.size() - 1));
	}

	/** 行動を予約（カードが飛ぶ／体当たりの途中で効く）。 */
	private void schedule(int side, int[] a) {
		pending = a;
		pendingSide = side;
		if (a[0] == 1) {
			int id = e.sides[side].hand.get(a[1]);
			Def d = CardEngine.def(id);
			int delay = side == 0 ? 10 : 30;
			addFx(FX_PLAY, side, a[1], a[2], id);
			pendingAt = time + delay;
			lock = delay + 4;
			if (side == 1) say(d.kind() == CardEngine.TRAP ? "館の亡霊はカードを1枚伏せた" : "館の亡霊は「" + cardName(id) + "」を使った！");
		} else {
			addFx(FX_LUNGE, side, a[1], a[2], e.sides[side].field[a[1]].def);
			pendingAt = time + 8;
			lock = 18;
		}
	}

	private void drainEvents() {
		for (CardEngine.Ev v : e.events) {
			addFx(v.kind(), v.side(), v.slot(), v.amount(), v.def());
			switch (v.kind()) {
				case CardEngine.EV_TRAP_FIRE -> {
					lock = Math.max(lock, 34);
					if (v.side() == 1) hint(6);
					say((v.side() == 0 ? "罠発動！「" : "相手の罠！「") + cardName(v.def()) + "」");
				}
				case CardEngine.EV_DEATH -> lock = Math.max(lock, 16);
				case CardEngine.EV_SUMMON -> {
					if (v.side() == 0 && !CardEngine.def(v.def()).haste()) hint(1);
				}
				case CardEngine.EV_TURN -> lock = Math.max(lock, 44);
				case CardEngine.EV_NEGATE -> lock = Math.max(lock, 20);
				case CardEngine.EV_BURN -> say("手札がいっぱい！「" + cardName(v.def()) + "」が燃えた");
				case CardEngine.EV_FATIGUE -> say((v.side() == 0 ? "山札が空！ " : "相手の山札が空！ ") + v.amount() + " ダメージ");
				default -> {}
			}
		}
		e.events.clear();
	}

	// ---------------- 代表者の操作 ----------------
	private void playerInput(int p) {
		if (In.has(p, In.SPECIAL)) {
			say("ターン終了");
			doEndTurn();
			return;
		}
		if (targeting) {
			int n = targets.size();
			if (n == 0) {
				targeting = false;
				return;
			}
			if (In.has(p, In.LEFT) || In.has(p, In.DOWN)) tgtIdx = (tgtIdx + n - 1) % n;
			if (In.has(p, In.RIGHT) || In.has(p, In.UP)) tgtIdx = (tgtIdx + 1) % n;
			if (In.has(p, In.BACK)) {
				targeting = false;
				return;
			}
			if (In.has(p, In.OK)) {
				int t = targets.get(tgtIdx);
				targeting = false;
				schedule(0, new int[] {srcKind == 1 ? 1 : 2, srcIdx, t});
				zone = srcKind == 1 ? Z_HAND : Z_FIELD;
			}
			return;
		}
		if (In.has(p, In.UP) && zone < Z_ENEMY) {
			zone++;
			idx = nearest(zone);
		}
		if (In.has(p, In.DOWN) && zone > Z_HAND) {
			zone--;
			idx = nearest(zone);
		}
		int n = zoneSize(zone);
		if (n > 0) {
			if (In.has(p, In.LEFT)) idx = (idx + n - 1) % n;
			if (In.has(p, In.RIGHT)) idx = (idx + 1) % n;
		}
		idx = n == 0 ? 0 : Math.min(idx, n - 1);
		if (!In.has(p, In.OK) || n == 0) return;
		CardEngine.Side me = e.sides[0];
		if (zone == Z_HAND) {
			int id = me.hand.get(idx);
			Def d = CardEngine.def(id);
			if (!e.canPlay(0, idx)) {
				addFx(FX_DENY, 0, idx, 0, id);
				if (d.cost() > me.soul) say("ソウルが足りない（" + d.cost() + " 必要）");
				else if (d.kind() == CardEngine.MON) say("場がいっぱい（5 体まで）");
				else if (d.kind() == CardEngine.TRAP) say("罠はもう伏せられない（2 枚まで）");
				else say("対象がいない");
				return;
			}
			if (d.kind() == CardEngine.SPELL && d.target() != CardEngine.TG_NONE) {
				targets.clear();
				if (d.target() == CardEngine.TG_ENEMY_ANY) targets.add(-1);
				for (int i = 0; i < CardEngine.SLOTS; i++) if (e.validSpellTarget(0, id, i)) targets.add(i);
				srcKind = 1;
				srcIdx = idx;
				tgtIdx = 0;
				targeting = true;
				say("対象を選ぶ");
				return;
			}
			schedule(0, new int[] {1, idx, -2});
			return;
		}
		if (zone == Z_FIELD) {
			int slot = fieldSlots(0).get(idx);
			CardEngine.Mon m = me.field[slot];
			if (!e.canAttack(0, slot)) {
				addFx(FX_DENY, 0, slot, 1, m.def);
				if (m.attacked) say("このターンはもう攻撃した");
				else if (m.atk <= 0) say("攻撃力が 0 では攻撃できない");
				else say("出したターンは攻撃できない");
				return;
			}
			targets.clear();
			if (e.validAttackTarget(0, -1)) targets.add(-1);
			for (int i = 0; i < CardEngine.SLOTS; i++) if (e.sides[1].field[i] != null && e.validAttackTarget(0, i)) targets.add(i);
			if (targets.isEmpty()) return;
			srcKind = 2;
			srcIdx = slot;
			tgtIdx = 0;
			// 守護がいるときは守護から
			targeting = true;
			say(e.sides[1].hasGuard() ? "守護のモンスターしか狙えない！" : "攻撃する相手を選ぶ");
		}
	}

	/** 列ごとの並び（場は左から使われている枠、相手の列は場＋本人(-1) を最後に）。 */
	public List<Integer> fieldSlots(int side) {
		List<Integer> l = new ArrayList<>();
		for (int i = 0; i < CardEngine.SLOTS; i++) if (e.sides[side].field[i] != null) l.add(i);
		return l;
	}

	public List<Integer> enemyRow() {
		List<Integer> l = fieldSlots(1);
		l.add(-1);
		return l;
	}

	public int zoneSize(int z) {
		return switch (z) {
			case Z_HAND -> e.sides[0].hand.size();
			case Z_FIELD -> fieldSlots(0).size();
			default -> enemyRow().size();
		};
	}

	private int nearest(int z) {
		int n = zoneSize(z);
		return n == 0 ? 0 : Math.min(n - 1, n / 2);
	}

	private void fixCursor() {
		int n = zoneSize(zone);
		idx = n == 0 ? 0 : Math.min(idx, n - 1);
		if (targeting) {
			// 対象が消えたら取り消し
			java.util.ArrayList<Integer> hand = e.sides[0].hand;
			boolean ally = srcKind == 1 && srcIdx < hand.size() && CardEngine.def(hand.get(srcIdx)).target() == CardEngine.TG_ALLY_MON;
			int side = ally ? 0 : 1;
			if (srcKind == 1 && srcIdx >= hand.size()) targeting = false;
			if (srcKind == 2 && e.sides[0].field[srcIdx] == null) targeting = false;
			for (int t : targets) if (t >= 0 && e.sides[side].field[t] == null) targeting = false;
		}
	}

	/** いま大きく見せるカード（なし = -1）。 */
	public int focusCard() {
		if (phase != PH_DUEL) return -1;
		if (targeting) {
			if (srcKind == 1 && srcIdx < e.sides[0].hand.size()) return e.sides[0].hand.get(srcIdx);
			CardEngine.Mon m = e.sides[0].field[srcIdx];
			return m == null ? -1 : m.def;
		}
		if (e.turn != 0) return -1;
		switch (zone) {
			case Z_HAND:
				return idx < e.sides[0].hand.size() ? e.sides[0].hand.get(idx) : -1;
			case Z_FIELD: {
				List<Integer> l = fieldSlots(0);
				return idx < l.size() ? e.sides[0].field[l.get(idx)].def : -1;
			}
			default: {
				List<Integer> l = enemyRow();
				if (idx >= l.size() || l.get(idx) < 0) return -1;
				return e.sides[1].field[l.get(idx)].def;
			}
		}
	}

	@Override
	public boolean finished() {
		return done;
	}

	@Override
	public String result() {
		return result.isEmpty() ? "lose" : result;
	}

	@Override
	public long stateHash() {
		long h = e.hash();
		h = CardEngine.mix(h, phase * 100000L + phaseT);
		h = CardEngine.mix(h, time);
		h = CardEngine.mix(h, packIdx * 1000 + packState * 100 + flipped);
		h = CardEngine.mix(h, zone * 100 + idx);
		h = CardEngine.mix(h, (targeting ? 1 : 0) * 1000 + tgtIdx * 10 + srcIdx);
		h = CardEngine.mix(h, lock * 10000L + turnT);
		h = CardEngine.mix(h, result.hashCode());
		h = CardEngine.mix(h, hintId * 100000L + hintTick);
		return h;
	}
}
