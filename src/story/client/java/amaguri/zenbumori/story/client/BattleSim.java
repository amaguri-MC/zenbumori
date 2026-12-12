package amaguri.zenbumori.story.client;

import amaguri.zenbumori.client.game.GameArgs;
import amaguri.zenbumori.client.game.GameSim;
import amaguri.zenbumori.client.game.In;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * ターン制バトル（携帯モンスター RPG 風）。MC 非依存・決定的。
 * 勝ち（{NAME} の HP が 20% 以下）→ 「ジゲンシンカ！」の演出 → result "jigen"。負け → result "lose"。
 */
public final class BattleSim implements GameSim {
	public static final int PLAYER_MAX = 100;
	public static final int ENEMY_MAX = 120;
	public static final int ENEMY_LV = 30;
	public static final int PLAYER_LV = 12;
	/** 登場演出の長さ。 */
	public static final int INTRO_TICKS = 56;
	/** ジゲンシンカ演出の長さ（7 秒）：止まる 0-30 → はがれる 30-85 → 文字が迫る 65-105 → 飛び散る 105-140。 */
	public static final int JIGEN_TICKS = 200;
	/** 最後の台詞のあと、何も起きない間（ツッコミ時間 3 秒）。 */
	public static final int JIGEN_PAUSE = 60;

	public static final int PH_INTRO = 0, PH_EVENTS = 1, PH_MENU = 2, PH_MOVES = 3, PH_ITEMS = 4, PH_JIGEN = 5, PH_END = 6, PH_HOWTO = 7;

	public static final String[] CMDS = {"たたかう", "もちもの", "なかま", "にげる"};
	public static final String[] MOVES = {"やさしくする", "ことわる", "おだてる", "ねむる"};
	public static final String[] MOVE_TYPE = {"ノーマル", "ざんこく", "へんか", "かいふく"};
	public static final int[] PP_MAX = {20, 10, 10, 5};
	private static final int[] POWER = {16, 24, 0, 0};
	private static final int[] ACC = {100, 90, 100, 100};

	private static final int E_MSG = 0, E_SET_ENEMY = 1, E_SET_PLAYER = 2, E_JIGEN = 3, E_FAINT = 4, E_LOSE = 5, E_ATKDOWN = 6, E_SOUND = 7, E_HEAL = 8;

	private static final int MANUAL = -1;

	private record Ev(int kind, String text, int a) {}

	private Map<String, String> args;
	private String name = "タマコ";
	private SplittableRandom rng = new SplittableRandom(0);
	private long tick;
	private int prevIn;
	private int phase = PH_INTRO;
	private int phaseT;
	private boolean done;
	private String result = "lose";

	// 状態
	private int playerHp = PLAYER_MAX;
	private int enemyHp = ENEMY_MAX;
	private int tgtPlayer = PLAYER_MAX;
	private int tgtEnemy = ENEMY_MAX;
	private float dispPlayer = PLAYER_MAX;
	private float dispEnemy = ENEMY_MAX;
	private float prevDispPlayer = PLAYER_MAX;
	private float prevDispEnemy = ENEMY_MAX;
	private final int[] pp = PP_MAX.clone();
	private int onigiri = 2;
	private int letter = 1;
	private int enemyAtkStage;
	private int sleep;
	private boolean retry;
	private int turns;
	private int rage;
	private boolean howtoDone;
	private boolean tipSuper, tipAtk;

	// メッセージ
	private final ArrayDeque<Ev> queue = new ArrayDeque<>();
	private Ev cur;
	private String msg = "";
	private int msgLen;
	private int shown;
	private int holdT;
	private int acc;
	// 画面
	private int cmd;
	private int moveCur;
	private int itemCur;
	private int enemyHitT;
	private int playerHitT;
	private int playerFaintT;
	private int flashT;
	private int shakeT;
	private String hint = "";
	private final List<String> sfx = new ArrayList<>();

	@Override
	public void init(long seed, Map<String, String> args) {
		this.args = args;
		rng = new SplittableRandom(seed);
		String n = GameArgs.s(args, "name", "");
		name = n.isBlank() ? "タマコ" : n;
		retry = GameArgs.i(args, "retry", 0) == 1;
		ev(E_MSG, "やせいの " + name + " が\nしょうぶを しかけてきた！", MANUAL);
		if (retry) ev(E_MSG, name + "「まだまだ！ もういっかい しょうぶよ！」", MANUAL);
		msg("ゆけっ！ あなた！");
		phase = PH_INTRO;
	}

	private void msg(String t) {
		queue.add(new Ev(E_MSG, t, 0));
	}

	private void ev(int kind, String t, int a) {
		queue.add(new Ev(kind, t, a));
	}

	@Override
	public void tick(int in) {
		int pressed = In.pressed(in, prevIn);
		prevIn = in;
		tick++;
		phaseT++;
		prevDispEnemy = dispEnemy;
		prevDispPlayer = dispPlayer;
		dispEnemy = approach(dispEnemy, tgtEnemy);
		dispPlayer = approach(dispPlayer, tgtPlayer);
		if (enemyHitT > 0) enemyHitT--;
		if (playerHitT > 0) playerHitT--;
		if (flashT > 0) flashT--;
		if (shakeT > 0) shakeT--;
		if (playerFaintT > 0 && playerFaintT < 40) playerFaintT++;
		if (done) return;
		switch (phase) {
			case PH_INTRO -> {
				if (phaseT >= INTRO_TICKS) {
					phase = PH_EVENTS;
					phaseT = 0;
					nextEvent();
				}
			}
			case PH_EVENTS -> tickEvent(pressed);
			case PH_HOWTO -> {
				if (phaseT >= 10 && In.has(pressed, In.OK)) {
					sfx("minecraft:ui.button.click", 1.3f);
					phase = PH_MENU;
					phaseT = 0;
					hint = "どうする？";
				}
			}
			case PH_MENU -> tickMenu(pressed);
			case PH_MOVES -> tickMoves(pressed);
			case PH_ITEMS -> tickItems(pressed);
			case PH_JIGEN -> {
				if (phaseT == JIGEN_PAUSE + 1) {
					sfx("minecraft:entity.lightning_bolt.thunder", 1.6f);
					flashT = 6;
				}
				if (phaseT == JIGEN_PAUSE + 32 || phaseT == JIGEN_PAUSE + 48 || phaseT == JIGEN_PAUSE + 64) sfx("minecraft:block.glass.break", 0.5f + (phaseT - JIGEN_PAUSE - 32) * 0.01f);
				if (phaseT == JIGEN_PAUSE + 70) sfx("minecraft:entity.ender_dragon.growl", 1.2f);
				if (phaseT == JIGEN_PAUSE + 90) sfx("minecraft:block.beacon.activate", 0.7f);
				if (phaseT == JIGEN_PAUSE + 105) {
					sfx("minecraft:entity.generic.explode", 0.6f);
					sfx("minecraft:entity.lightning_bolt.thunder", 0.8f);
				}
				if (phaseT == JIGEN_PAUSE + 118) sfx("minecraft:entity.firework_rocket.blast", 0.6f);
				if (phaseT >= JIGEN_TICKS) {
					result = "jigen";
					phase = PH_END;
					done = true;
				}
			}
			default -> {}
		}
	}

	private static float approach(float disp, int target) {
		float d = target - disp;
		if (Math.abs(d) <= 1.2f) return target;
		return disp + Math.signum(d) * 1.2f;
	}

	private boolean settled() {
		return dispEnemy == tgtEnemy && dispPlayer == tgtPlayer && (playerFaintT == 0 || playerFaintT >= 40);
	}

	private void nextEvent() {
		Ev e = queue.poll();
		if (e == null) {
			cur = null;
			if (!howtoDone && !retry) {
				howtoDone = true;
				phase = PH_HOWTO;
				phaseT = 0;
				return;
			}
			phase = PH_MENU;
			phaseT = 0;
			hint = "どうする？";
			cmd = Math.min(cmd, 3);
			return;
		}
		cur = e;
		if (!e.text.isEmpty()) {
			msg = e.text;
			msgLen = countChars(msg);
			shown = 0;
			acc = 0;
		}
		holdT = 0;
		switch (e.kind) {
			case E_SET_ENEMY -> {
				tgtEnemy = e.a;
				enemyHitT = 18;
				shakeT = 6;
			}
			case E_SET_PLAYER -> {
				tgtPlayer = e.a;
				playerHitT = 18;
				shakeT = 6;
			}
			case E_FAINT -> playerFaintT = 1;
			case E_HEAL -> {
				tgtPlayer = e.a;
				sfx("minecraft:entity.player.levelup", 1.6f);
			}
			case E_ATKDOWN -> sfx("minecraft:block.note_block.bass", 0.6f);
			default -> {}
		}
		if (e.kind == E_SET_ENEMY || e.kind == E_SET_PLAYER) sfx("minecraft:entity.player.attack.strong", 1.0f);
	}

	private void tickEvent(int pressed) {
		if (cur == null) {
			nextEvent();
			return;
		}
		if (shown < msgLen) {
			if (In.has(pressed, In.OK)) {
				shown = msgLen;
				return;
			}
			acc += 3;
			shown = Math.min(msgLen, shown + acc / 2);
			acc %= 2;
			return;
		}
		holdT++;
		boolean ok = In.has(pressed, In.OK);
		boolean manual = cur.a == MANUAL && (cur.kind == E_MSG || cur.kind == E_JIGEN);
		// 手動の台詞は Z で送る（自動では送らない）。最低 2 秒は読む間を残す
		boolean go = manual ? ok && holdT >= 40 : holdT >= (cur.text.isEmpty() ? 2 : 22) || ok && holdT >= 4;
		if (settled() && go) {
			Ev e = cur;
			cur = null;
			if (e.kind == E_JIGEN) {
				phase = PH_JIGEN;
				phaseT = 0;
				queue.clear();
				return;
			}
			if (e.kind == E_LOSE) {
				result = "lose";
				phase = PH_END;
				done = true;
				return;
			}
			nextEvent();
		}
	}

	private void tickMenu(int pressed) {
		cmd = grid(cmd, pressed);
		if (!In.has(pressed, In.OK)) return;
		sfx("minecraft:ui.button.click", 1.3f);
		switch (cmd) {
			case 0 -> {
				phase = PH_MOVES;
				phaseT = 0;
				moveCur = Math.min(moveCur, 3);
				hint = "";
			}
			case 1 -> {
				phase = PH_ITEMS;
				phaseT = 0;
				itemCur = 0;
			}
			case 2 -> {
				msg("あなたには いっしょに たたかう\nなかまが いない…");
				startQueue();
			}
			default -> {
				msg("あなたは にげだそうとした！");
				msg("しかし " + name + " の しょうぶからは\nにげられない！");
				enemyTurn();
				startQueue();
			}
		}
	}

	private void tickMoves(int pressed) {
		int before = moveCur;
		moveCur = grid(moveCur, pressed);
		if (moveCur != before) hint = "";
		if (In.has(pressed, In.BACK)) {
			hint = "";
			phase = PH_MENU;
			phaseT = 0;
			return;
		}
		if (!In.has(pressed, In.OK)) return;
		boolean any = pp[0] + pp[1] + pp[2] + pp[3] > 0;
		if (any && pp[moveCur] <= 0) {
			sfx("minecraft:block.note_block.bass", 0.5f);
			hint = "PPが たりない！";
			return;
		}
		sfx("minecraft:ui.button.click", 1.3f);
		turns++;
		if (!any) {
			playerStruggle();
		} else {
			pp[moveCur]--;
			playerMove(moveCur);
		}
		afterPlayerAction();
		startQueue();
	}

	private void tickItems(int pressed) {
		if (In.has(pressed, In.UP)) itemCur = (itemCur + 2) % 3;
		if (In.has(pressed, In.DOWN)) itemCur = (itemCur + 1) % 3;
		if (In.has(pressed, In.BACK) || In.has(pressed, In.OK) && itemCur == 2) {
			phase = PH_MENU;
			phaseT = 0;
			return;
		}
		if (!In.has(pressed, In.OK)) return;
		if (itemCur == 0) {
			if (onigiri <= 0) {
				hint = "もう ない！";
				sfx("minecraft:block.note_block.bass", 0.5f);
				return;
			}
			onigiri--;
			turns++;
			msg("あなたは おにぎりを たべた！");
			int heal = Math.min(35, PLAYER_MAX - playerHp);
			playerHp += heal;
			ev(E_HEAL, "", playerHp);
			msg(heal > 0 ? "HPが かいふくした！" : "しかし HPは まんたんだった！");
		} else {
			if (letter <= 0) {
				hint = "もう ない！";
				sfx("minecraft:block.note_block.bass", 0.5f);
				return;
			}
			letter--;
			turns++;
			msg("あなたは ラブレターを わたした！");
			msg(name + "「……そんなもの、うけとれるわけ\nないでしょ！」");
		}
		afterPlayerAction();
		startQueue();
	}

	private int grid(int c, int pressed) {
		int x = c % 2, y = c / 2;
		if (In.has(pressed, In.LEFT)) x = 0;
		if (In.has(pressed, In.RIGHT)) x = 1;
		if (In.has(pressed, In.UP)) y = 0;
		if (In.has(pressed, In.DOWN)) y = 1;
		int n = y * 2 + x;
		if (n != c) sfx("minecraft:block.note_block.pling", 1.5f);
		return n;
	}

	private void startQueue() {
		hint = "";
		phase = PH_EVENTS;
		phaseT = 0;
		nextEvent();
	}

	// ---------- ターンの組み立て（乱数はここだけ） ----------

	private void playerMove(int m) {
		switch (m) {
			case 0, 1 -> {
				msg("あなたの " + MOVES[m] + "！");
				if (rng.nextInt(100) >= ACC[m]) {
					msg("しかし こうげきは はずれた！");
					return;
				}
				int dmg = POWER[m] + rng.nextInt(7);
				boolean crit = rng.nextInt(10) == 0;
				if (m == 1) dmg = dmg * 3 / 2;
				if (crit) dmg = dmg * 3 / 2;
				hitEnemy(dmg);
				if (crit) msg("きゅうしょに あたった！");
				if (m == 1) {
					msg("こうかは ばつぐんだ！");
					if (!tipSuper) {
						tipSuper = true;
						msg("ヒント：「ことわる」は こうかばつぐん！\nでも ときどき はずれるよ。");
					}
				}
				else if (rng.nextInt(3) == 0) msg(name + " は ちょっと きゅんと した！");
			}
			case 2 -> {
				msg("あなたの おだてる！");
				if (enemyAtkStage <= -3) {
					msg(name + " の こうげきは\nこれいじょう さがらない！");
				} else {
					enemyAtkStage--;
					ev(E_ATKDOWN, name + " は ちょうしに のって\nこうげきが さがった！", 0);
					if (!tipAtk) {
						tipAtk = true;
						msg("ヒント：こうげきが さがると\nうけるダメージが へるよ。");
					}
				}
			}
			default -> {
				msg("あなたは ぐっすり ねむった！");
				int heal = Math.min(40, PLAYER_MAX - playerHp);
				playerHp += heal;
				sleep = 1;
				ev(E_HEAL, "", playerHp);
				msg(heal > 0 ? "HPが かいふくした！" : "しかし HPは まんたんだった！");
			}
		}
	}

	private void playerStruggle() {
		msg("あなたは もう わざが だせない！\nあなたの わるあがき！");
		hitEnemy(8 + rng.nextInt(4));
	}

	private void hitEnemy(int dmg) {
		enemyHp = Math.max(1, enemyHp - dmg);
		ev(E_SET_ENEMY, "", enemyHp);
	}

	/** プレイヤーの行動の後：{NAME} の HP が 20% 以下ならジゲンシンカ、そうでなければ {NAME} の番。 */
	private void afterPlayerAction() {
		if (enemyHp * 5 <= ENEMY_MAX) {
			// Z で送る（自動送りはしない）
			ev(E_MSG, name + "「こうなったら奥の手よ...!!進化には、メガシンカをも超える上位の進化があるの！」", MANUAL);
			ev(E_MSG, name + "「その名も、「ジゲンシンカ」」", MANUAL);
			ev(E_JIGEN, name + "「二次元から飛び出してあたしの愛をぶつけてやる！！！」", MANUAL);
			return;
		}
		enemyTurn();
	}

	private void enemyTurn() {
		// 長引いたら {NAME} が本気を出す（ランダム操作でも必ず決着がつくように）
		int want = Math.max(Math.max(0, (turns - 8) / 4), (int) (tick / 700) - 1);
		if (want > rage) {
			rage = want;
			msg(name + " は ほんきを だした！\nせいかくな ほうの いかりが みなぎる！");
		}
		int r = rng.nextInt(100);
		int m = r < 50 ? 0 : r < 80 ? 1 : 2;
		String[] mv = {"ハートビーム", "おしかけ", "なきおとし"};
		int[] power = {15, 12, 20};
		int[] acc = {95, 100, 80};
		msg(name + " の " + mv[m] + "！");
		if (rng.nextInt(100) >= acc[m]) {
			msg("しかし こうげきは はずれた！");
		} else {
			int dmg = power[m] + rng.nextInt(6);
			boolean crit = rng.nextInt(12) == 0;
			if (crit) dmg = dmg * 3 / 2;
			float mult = switch (enemyAtkStage) {
				case 0 -> 1f;
				case -1 -> 0.75f;
				case -2 -> 0.55f;
				default -> 0.4f;
			};
			dmg = Math.max(1, Math.round(dmg * mult * (1f + 0.3f * rage)));
			playerHp = Math.max(0, playerHp - dmg);
			ev(E_SET_PLAYER, "", playerHp);
			if (crit) msg("きゅうしょに あたった！");
			else if (m == 2 && rng.nextInt(2) == 0) msg("こうかは ばつぐんだ！");
			if (m == 1 && playerHp > 0 && rng.nextInt(3) == 0) msg("あなたは ちょっと こまった！");
		}
		if (playerHp <= 0) {
			ev(E_FAINT, "あなたは めのまえが まっくらに なった！", 0);
			ev(E_LOSE, name + "「まだまだ！ そんなものなの？」", 0);
			return;
		}
		if (sleep > 0) {
			sleep--;
			msg("あなたは ぐうぐう ねむっている…");
			enemyTurn();
		}
	}

	private void sfx(String id, float pitch) {
		sfx.add(id + "|" + pitch);
	}

	private static int countChars(String s) {
		int n = 0;
		for (int i = 0; i < s.length(); ) {
			int cp = s.codePointAt(i);
			i += Character.charCount(cp);
			if (cp != '\n') n++;
		}
		return n;
	}

	@Override
	public boolean finished() {
		return done;
	}

	@Override
	public String result() {
		return result;
	}

	@Override
	public long stateHash() {
		long h = 7;
		h = h * 31 + phase;
		h = h * 31 + tick;
		h = h * 31 + playerHp;
		h = h * 31 + enemyHp;
		h = h * 31 + shown;
		h = h * 31 + cmd * 7 + moveCur;
		h = h * 31 + pp[0] + pp[1] * 3 + pp[2] * 5 + pp[3] * 7;
		h = h * 31 + turns;
		return h;
	}

	// ---------- 見た目が読む ----------

	public String enemyName() { return name; }
	public int phase() { return phase; }
	public int phaseTicks() { return phaseT; }
	public long tickCount() { return tick; }
	public int playerHp() { return playerHp; }
	public int enemyHp() { return enemyHp; }
	public float dispPlayer(float partial) { return prevDispPlayer + (dispPlayer - prevDispPlayer) * partial; }
	public float dispEnemy(float partial) { return prevDispEnemy + (dispEnemy - prevDispEnemy) * partial; }
	public String message() { return msg; }
	public int shown() { return shown; }
	public int messageLen() { return msgLen; }
	public boolean messageFull() { return shown >= msgLen; }
	public int cmdCursor() { return cmd; }
	public int moveCursor() { return moveCur; }
	public int itemCursor() { return itemCur; }
	public int pp(int i) { return pp[i]; }
	public int onigiri() { return onigiri; }
	public int letter() { return letter; }
	public int enemyHitTicks() { return enemyHitT; }
	public int playerHitTicks() { return playerHitT; }
	public int playerFaint() { return playerFaintT; }
	public int flash() { return flashT; }
	public int shake() { return shakeT; }
	public String hint() { return hint; }
	public boolean retry() { return retry; }
	public int turns() { return turns; }
	public boolean jigenText() { return cur != null && cur.kind == E_JIGEN; }

	public List<String> drainSfx() {
		List<String> out = new ArrayList<>(sfx);
		sfx.clear();
		return out;
	}
}
