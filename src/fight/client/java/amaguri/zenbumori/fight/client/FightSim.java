package amaguri.zenbumori.fight.client;

import amaguri.zenbumori.client.game.GameArgs;
import amaguri.zenbumori.client.game.GameSim;
import amaguri.zenbumori.client.game.In;
import amaguri.zenbumori.farm.client.HelpGate;
import amaguri.zenbumori.fight.FightRules;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * 2D 対戦格闘の中身（MC 非依存・決定的）。1 tick = 1/20 秒。
 * 座標は「世界の単位」：幅 400、地面 y=0（上が +）。自キャラの高さ 64、敵（巨大化したチビ）は 2 倍。
 * ポーズ（関節角度）は sim が数値で持ち、FightView がスキンの部位を貼って描く。
 * 難しさ：args の tries（負けた回数）が増えるほど敵が弱くなる。0 回目はほぼ負ける強さ。
 */
public final class FightSim implements GameSim {
	public static final int W = 400;
	public static final int MIN_X = 26, MAX_X = 374;
	/** 重力（1 tick あたり）。前は 0.5。ジャンプを短く素早くした。 */
	public static final double GRAV = 0.7;
	/** 先行入力（ボタンを覚えておく tick 数）。前は 6。 */
	public static final int BUF_TICKS = 4;
	/** 前・後ろ 2 度押しのダッシュの長さ（tick）。 */
	public static final int DASH_TICKS = 7;
	// フェーズ
	public static final int PH_INTRO = 0, PH_FIGHT = 1, PH_KO = 2, PH_WIN = 3, PH_END = 4, PH_CONTINUE = 5, PH_DONE = 6;
	// 状態
	public static final int S_IDLE = 0, S_WALK_F = 1, S_WALK_B = 2, S_CROUCH = 3, S_JUMP = 4, S_ATK = 5, S_HIT = 6, S_BLOCK = 7,
		S_CBLOCK = 8, S_KD = 9, S_LIE = 10, S_GETUP = 11, S_WIN = 12, S_LAND = 13;
	// 技
	public static final int M_PUNCH = 0, M_KICK = 1, M_CPUNCH = 2, M_SWEEP = 3, M_AIRP = 4, M_AIRK = 5, M_GRAB = 6, M_FIRE = 7,
		M_UPPER = 8, M_EPUNCH = 9, M_EKICK = 10, M_ESTOMP = 11, M_EANTI = 12, M_ETHROW = 13;
	// 効果音などのイベント
	public static final int EV_HIT = 1, EV_HEAVY = 2, EV_GUARD = 3, EV_SWING = 4, EV_FIRE = 5, EV_UPPER = 6, EV_THROW = 7, EV_KO = 8,
		EV_JUMP = 9, EV_LAND = 10, EV_ROUND = 11, EV_FIGHT = 12, EV_WINPOSE = 13, EV_ESWING = 14, EV_STOMP = 15, EV_COUNT = 16,
		EV_COMBO = 17, EV_TIMEUP = 18, EV_CONT_OK = 19, EV_HURT = 20, EV_WAVE_HIT = 21;

	public static final class Move {
		public final int su, ac, rc, dmg, hs, bs, lvl;
		public final double push, x0, x1, y0, y1;
		public final boolean kd, air;
		/** 0=なし 1=何にでも 2=必殺技だけ（当たったあとキャンセルできる）。 */
		public final int chain;
		public final float[] a, b;

		Move(int su, int ac, int rc, int dmg, int hs, int bs, int lvl, double push, boolean kd, boolean air, int chain,
			double x0, double x1, double y0, double y1, float[] a, float[] b) {
			this.su = su; this.ac = ac; this.rc = rc; this.dmg = dmg; this.hs = hs; this.bs = bs; this.lvl = lvl;
			this.push = push; this.kd = kd; this.air = air; this.chain = chain;
			this.x0 = x0; this.x1 = x1; this.y0 = y0; this.y1 = y1; this.a = a; this.b = b;
		}
	}

	// ポーズの並び：lean(胴の前傾), head, armN(手前の腕), armF(奥の腕), legN, legF, tilt(全身の倒れ)。角度は度、前が +。
	static float[] P(float lean, float head, float an, float af, float ln, float lf) {
		return new float[] {lean, head, an, af, ln, lf, 0};
	}

	public static final float[] POSE_IDLE = P(4, 0, 62, 38, 14, -14);
	public static final float[] POSE_CROUCH = P(22, -8, 78, 60, 58, -48);
	public static final float[] POSE_JUMP = P(0, 0, 120, 100, 50, -20);
	public static final float[] POSE_BLOCK = P(6, 6, 112, 100, 12, -16);
	public static final float[] POSE_CBLOCK = P(24, 4, 112, 104, 58, -48);
	public static final float[] POSE_HIT = P(-22, -14, 20, -10, 10, -26);
	public static final float[] POSE_WIN = P(-6, -4, 172, 40, 12, -12);

	public static final Move[] MOVES = new Move[14];
	static {
		MOVES[M_PUNCH] = new Move(1, 2, 2, 40, 7, 4, 0, 1.0, false, false, 1, 8, 36, 28, 52, P(0, 0, -50, 40, 14, -14), P(14, 0, 92, 30, 24, -20));
		MOVES[M_KICK] = new Move(2, 3, 4, 70, 9, 5, 0, 1.6, false, false, 2, 8, 44, 12, 42, P(-6, 0, 50, 40, 60, -30), P(-10, 0, 40, 60, 98, -14));
		MOVES[M_CPUNCH] = new Move(1, 2, 3, 30, 7, 4, 0, 0.8, false, false, 1, 8, 34, 8, 26, P(20, 0, -20, 60, 58, -48), P(26, 0, 95, 60, 58, -48));
		MOVES[M_SWEEP] = new Move(2, 3, 5, 60, 12, 6, FightRules.LVL_LOW, 2.0, true, false, 0, 6, 48, 0, 12, P(30, 0, 70, 70, 60, -50), P(38, -5, 70, 70, 100, -60));
		MOVES[M_AIRP] = new Move(1, 16, 0, 55, 8, 5, FightRules.LVL_OVERHEAD, 1.0, false, true, 0, 6, 30, 14, 40, P(0, 0, 100, 100, 50, -20), P(8, 0, 95, 40, 50, -20));
		MOVES[M_AIRK] = new Move(1, 16, 0, 75, 10, 6, FightRules.LVL_OVERHEAD, 1.4, false, true, 0, 4, 34, -4, 22, P(-4, 0, 110, 90, 60, -20), P(-8, 0, 110, 90, 100, -20));
		MOVES[M_GRAB] = new Move(2, 2, 7, 140, 0, 0, 0, 0, true, false, 0, 0, 34, 0, 50, P(4, 0, 60, 60, 14, -14), P(10, 0, 100, 100, 20, -20));
		MOVES[M_FIRE] = new Move(3, 1, 6, 0, 0, 0, 0, 0, false, false, 0, 0, 0, 0, 0, P(-10, 0, -60, -50, 20, -20), P(14, 0, 95, 95, 30, -30));
		MOVES[M_UPPER] = new Move(1, 6, 8, 130, 10, 6, 0, 1.0, true, true, 0, -2, 30, 4, 76, P(0, 0, 20, 0, 40, -40), P(-8, -10, 175, 60, 30, -10));
		// 敵（巨大化したチビ）：予備動作が長い代わりに重い
		MOVES[M_EPUNCH] = new Move(7, 3, 11, 150, 10, 6, 0, 2.0, false, false, 1, 14, 80, 56, 112, P(-10, 0, -80, 30, 14, -14), P(20, 0, 95, 30, 24, -20));
		MOVES[M_EKICK] = new Move(6, 4, 12, 130, 10, 6, 0, 2.0, false, false, 2, 10, 74, 8, 62, P(-8, 0, 60, 30, 70, -30), P(-12, 0, 50, 60, 100, -14));
		MOVES[M_ESTOMP] = new Move(10, 2, 16, 0, 0, 0, 0, 0, false, false, 0, 0, 0, 0, 0, P(-6, 0, 40, 40, 110, -10), P(10, 0, 60, 60, 0, 0));
		MOVES[M_EANTI] = new Move(4, 4, 14, 160, 11, 6, 0, 2.0, true, true, 0, -12, 54, 44, 150, P(4, 0, 40, 20, 14, -14), P(-6, -6, 170, 40, 20, -20));
		MOVES[M_ETHROW] = new Move(3, 2, 22, 180, 0, 0, 0, 0, true, false, 0, 0, 48, 0, 100, P(4, 0, 60, 60, 14, -14), P(12, 0, 100, 100, 20, -20));
	}

	public static final class Fighter {
		public double x, y, vx, vy, px, py;
		public int face = 1, hp = 1000, maxHp = 1000, hpTrail = 1000, trailWait;
		public int st, t, move = -1, stun, inv, landLag, flash, shake, combo, fireCd;
		public boolean hitDone, connected, guard, crouchHeld, giant;
		public int buf, bufTtl, dashT;
		public double hw = 10, h = 60;
		public final float[] pose = new float[7], prev = new float[7];
		// AI
		int aiT, aiPlan, aiGuardT, aiMove = -1, aiReactFor = -1;

		public boolean airborne() {
			return y > 0.01 || vy > 0;
		}

		public boolean isFree() {
			return st == S_IDLE || st == S_WALK_F || st == S_WALK_B || st == S_CROUCH;
		}

		public boolean canBlock() {
			return isFree() || st == S_BLOCK || st == S_CBLOCK;
		}

		public double hurtTop() {
			return y + (st == S_CROUCH || st == S_CBLOCK ? h * 0.62 : h);
		}
	}

	public static final class Proj {
		public double x, y, vx, px;
		public int owner, kind, life, age;
		public boolean dead;
	}

	public static final int FX_N = 16;
	public final double[] fxX = new double[FX_N], fxY = new double[FX_N];
	public final int[] fxK = new int[FX_N], fxT = new int[FX_N];
	public final int[] ev = new int[24];
	public int evN;

	public final Fighter p = new Fighter();
	public final Fighter e = new Fighter();
	public final java.util.List<Proj> projs = new java.util.ArrayList<>();

	public int phase = PH_INTRO, phaseT, round = 1, tickNo;
	/** 最初のラウンドの前に巨大チビの登場を見せる間（tick）。ツッコミしろ。 */
	public int introOff = 60;
	/** 必殺技の名前の叫び（1=ブンシンケン 2=ブンシンアッパー）と残り tick。 */
	public int callId, callT;
	public boolean perfect;
	public int[] wins = new int[2];
	public int timerTicks;
	public int hitstop;
	public int comboHits, comboTimer, comboDmg;
	public int tries, continues, contSec, retryBase;
	public boolean timeUp;
	public int winner = -1; // 0=自分 1=敵
	public String skin = "";
	private boolean finished;
	/** 開始時の「遊び方」画面（開いている間は sim を進めない）。 */
	public final HelpGate gate = new HelpGate();
	private String result = "lose";
	private SplittableRandom rng = new SplittableRandom(1);
	private int prevInput;
	private final int[] hist = new int[24];
	private int histN;
	private double diff = 1.0;

	@Override
	public void init(long seed, Map<String, String> args) {
		gate.init(args);
		rng = new SplittableRandom(seed);
		skin = GameArgs.s(args, "skin", "");
		retryBase = Math.max(0, GameArgs.i(args, "tries", 0));
		tries = retryBase;
		diff = difficulty(tries);
		e.giant = true;
		e.hw = 24;
		e.h = 124;
		introOff = tries > 0 ? 20 : 60;
		startRound(true);
	}

	/** 負けた回数 → 敵の強さ（1.0=初回の強さ、小さいほど弱い）。 */
	public static double difficulty(int tries) {
		return Math.max(0.0, tries == 0 ? 1.05 : tries == 1 ? 0.90 : tries == 2 ? 0.80 : Math.max(0.0, 0.68 - 0.1 * (tries - 3)));
	}

	public double diff() {
		return diff;
	}

	private void startRound(boolean first) {
		p.x = 130;
		e.x = 270;
		p.px = p.x;
		e.px = e.x;
		for (Fighter f : new Fighter[] {p, e}) {
			f.y = 0; f.py = 0; f.vx = 0; f.vy = 0; f.st = S_IDLE; f.t = 0; f.move = -1; f.stun = 0; f.inv = 0; f.landLag = 0;
			f.hp = f.maxHp; f.hpTrail = f.maxHp; f.trailWait = 0; f.combo = 0; f.fireCd = 0; f.buf = 0; f.bufTtl = 0; f.dashT = 0;
			f.aiT = 20; f.aiPlan = 0; f.aiGuardT = 0; f.aiMove = -1; f.aiReactFor = -1; f.flash = 0; f.shake = 0;
			f.hitDone = false; f.connected = false; f.guard = false;
			System.arraycopy(POSE_IDLE, 0, f.pose, 0, 7);
			System.arraycopy(POSE_IDLE, 0, f.prev, 0, 7);
		}
		p.face = 1;
		e.face = -1;
		projs.clear();
		for (int i = 0; i < FX_N; i++) fxT[i] = -1;
		comboHits = 0; comboTimer = 0; comboDmg = 0;
		timerTicks = 99 * 20;
		timeUp = false;
		winner = -1;
		phase = PH_INTRO;
		phaseT = 0;
		if (round > 1) introOff = 0;
		histN = 0;
		callT = 0;
		perfect = false;
		evN = 0;
	}

	private void ev(int code) {
		if (evN < ev.length) ev[evN++] = code;
	}

	public int timerSec() {
		return Math.max(0, (timerTicks + 19) / 20);
	}

	@Override
	public boolean finished() {
		return finished;
	}

	@Override
	public String result() {
		return result;
	}

	@Override
	public long stateHash() {
		long h = 1125899906842597L;
		h = h * 31 + gate.hash();
		h = h * 31 + phase * 1000L + phaseT;
		h = h * 31 + Math.round(p.x * 8) + Math.round(e.x * 8) * 7;
		h = h * 31 + p.hp * 3L + e.hp * 5L + p.st * 11L + e.st * 13L + wins[0] * 17L + wins[1] * 19L;
		h = h * 31 + Math.round(p.y * 8) + Math.round(e.y * 8) * 3 + timerTicks + round * 77L + projs.size();
		return h;
	}

	// ---------------------------------------------------------------- tick

	@Override
	public void tick(int input) {
		evN = 0;
		if (gate.open) {
			gate.tick(input);
			return;
		}
		input = gate.filter(input);
		tickNo++;
		// 描画の補間用：この tick の前の位置・ポーズ・飛び道具を必ず保存（ヒットストップ中などでも止まって見える）
		for (Fighter f : new Fighter[] {p, e}) {
			f.px = f.x;
			f.py = f.y;
			System.arraycopy(f.pose, 0, f.prev, 0, 7);
		}
		for (Proj pr : projs) pr.px = pr.x;
		trails();
		int pressed = In.pressed(input, prevInput);
		prevInput = input;
		for (int i = 0; i < FX_N; i++) {
			if (fxT[i] >= 0 && ++fxT[i] > 12) fxT[i] = -1;
		}
		if (callT > 0) callT--;
		if (comboTimer > 0 && --comboTimer == 0) comboHits = 0;
		if (finished) return;
		phaseT++;
		switch (phase) {
			case PH_INTRO -> {
				int pt = phaseT - introOff;
				if (pt <= 0 && phaseT % 20 == 10) ev(EV_STOMP);
				if (pt == 1) ev(EV_ROUND);
				if (pt == 46) ev(EV_FIGHT);
				idleBoth();
				if (pt >= 76) {
					phase = PH_FIGHT;
					phaseT = 0;
				}
			}
			case PH_FIGHT -> {
				record(input, pressed); // ヒットストップ中の入力も取りこぼさない
				if (hitstop > 0) {
					hitstop--;
					return;
				}
				fightStep(input);
			}
			case PH_KO -> {
				if (hitstop > 0) {
					hitstop--;
					return;
				}
				if (!timeUp && (phaseT & 1) == 1) return; // スローモーション（半分の速さ）
				physicsOnly();
				if (phaseT >= (timeUp ? 50 : 90)) {
					phase = PH_WIN;
					phaseT = 0;
					wins[winner]++;
					Fighter w = winner == 0 ? p : e;
					w.st = S_WIN;
					w.t = 0;
					ev(EV_WINPOSE);
				}
			}
			case PH_WIN -> {
				physicsOnly();
				if (phaseT >= 80) {
					if (wins[0] >= 2 || wins[1] >= 2) {
						phase = PH_END;
						phaseT = 0;
					} else {
						round++;
						startRound(false);
					}
				}
			}
			case PH_END -> {
				physicsOnly();
				if (phaseT >= 120) {
					if (wins[0] >= 2) {
						finished = true;
						result = "win";
						phase = PH_DONE;
					} else {
						phase = PH_CONTINUE;
						phaseT = 0;
						contSec = 9;
					}
				}
			}
			case PH_CONTINUE -> {
				if (phaseT % 20 == 0) {
					contSec--;
					ev(EV_COUNT);
					if (contSec < 0) {
						finished = true;
						result = "lose";
						phase = PH_DONE;
						return;
					}
				}
				if ((pressed & (In.OK | In.SPECIAL)) != 0 && phaseT > 10) {
					// 負けの回数はサーバー（flag fight.tries）が数える。"lose" で閉じると、
					// サーバーが +1 して次の fight を開き直す（章に入り直しても数は残る）。
					continues++;
					ev(EV_CONT_OK);
					finished = true;
					result = "lose";
					phase = PH_DONE;
				}
			}
			default -> {}
		}
		animate();
	}

	/** 体力バーの「減った分が遅れて消える」赤い部分。全フェーズで毎 tick 進める（KO 後に赤が残らないよう）。 */
	private void trails() {
		for (Fighter f : new Fighter[] {p, e}) {
			int hp = Math.max(0, f.hp);
			if (f.hpTrail > hp) {
				if (f.trailWait > 0 && phase == PH_FIGHT) f.trailWait--;
				else f.hpTrail = Math.max(hp, f.hpTrail - (phase == PH_FIGHT ? 6 : 14));
			} else f.hpTrail = hp;
		}
	}

	private void idleBoth() {
		for (Fighter f : new Fighter[] {p, e}) {
			f.st = S_IDLE;
			f.t++;
		}
		p.face = 1;
		e.face = -1;
	}

	private void physicsOnly() {
		for (Fighter f : new Fighter[] {p, e}) {
			f.px = f.x;
			f.py = f.y;
			f.t++;
			if (f.st == S_KD || f.st == S_HIT) {
				f.x += f.vx;
				f.vx *= 0.9;
				if (f.y > 0 || f.vy > 0) {
					f.y += f.vy;
					f.vy -= GRAV;
					if (f.y <= 0) {
						f.y = 0;
						f.vy = 0;
						f.st = S_LIE;
						f.t = 0;
						f.vx = 0;
						ev(EV_LAND);
					}
				} else if (f.st == S_HIT) {
					f.st = S_LIE;
				}
				f.x = Math.max(MIN_X, Math.min(MAX_X, f.x));
			}
			if (f.st == S_WALK_F || f.st == S_WALK_B) f.st = S_IDLE;
		}
		if (hpLow(p) && p.st != S_LIE && p.st != S_KD) p.st = S_IDLE;
		animate();
	}

	private boolean hpLow(Fighter f) {
		return false;
	}

	// ---------------------------------------------------------------- 戦闘

		/** 入力履歴と先行入力（BUF_TICKS tick）。ヒットストップ中も毎 tick 呼ぶ。 */
	private void record(int input, int pressed) {
		int d = FightRules.dir(input, p.face);
		if (histN == hist.length) {
			System.arraycopy(hist, 1, hist, 0, hist.length - 1);
			histN--;
		}
		hist[histN++] = d;
		if (pressed != 0) {
			p.buf = pressed & (In.OK | In.BACK | In.SUB | In.SPECIAL);
			p.bufTtl = BUF_TICKS;
		} else if (p.bufTtl > 0 && --p.bufTtl == 0) {
			p.buf = 0;
		}
	}

	private void fightStep(int input) {
		timerTicks--;
		p.crouchHeld = (input & In.DOWN) != 0;
		e.crouchHeld = false;
		for (Fighter f : new Fighter[] {p, e}) {
			if (f.inv > 0) f.inv--;
			if (f.fireCd > 0) f.fireCd--;
			if (f.flash > 0) f.flash--;
			if (f.shake > 0) f.shake--;
		}
		playerControl(input);
		aiControl();
		for (Fighter f : new Fighter[] {p, e}) stepFighter(f, f == p ? e : p);
		separate();
		stepProjs();
		// 当たり
		attackHit(p, e);
		attackHit(e, p);
		// 終了判定
		if (e.hp <= 0 || p.hp <= 0) {
			if (e.hp <= 0) {
				winner = 0;
				if (p.hp <= 0) p.hp = 1;
			} else winner = 1;
			Fighter loser = winner == 0 ? e : p;
			Fighter wf = winner == 0 ? p : e;
			perfect = wf.hp >= wf.maxHp;
			loser.st = S_KD;
			if (loser.vy <= 0 && loser.y <= 0) {
				loser.vy = 3.8;
				loser.vx = -loser.face * 2.6;
			}
			phase = PH_KO;
			phaseT = 0;
			timeUp = false;
			hitstop = 5;
			comboTimer = 30;
			ev(EV_KO);
			return;
		}
		if (timerTicks <= 0) {
			timerTicks = 0;
			double a = p.hp / (double) p.maxHp, b = e.hp / (double) e.maxHp;
			winner = a >= b ? 0 : 1;
			timeUp = true;
			phase = PH_KO;
			phaseT = 0;
			ev(EV_TIMEUP);
		}
	}

	// ---- 自分の操作

	private void playerControl(int input) {
		Fighter f = p;
		boolean left = (input & In.LEFT) != 0, right = (input & In.RIGHT) != 0, down = (input & In.DOWN) != 0;
		int fwdBit = f.face > 0 ? In.RIGHT : In.LEFT, backBit = f.face > 0 ? In.LEFT : In.RIGHT;
		boolean fwd = (input & fwdBit) != 0 && !((input & backBit) != 0), back = (input & backBit) != 0 && !((input & fwdBit) != 0);
		if (left && right) {
			fwd = false;
			back = false;
		}
		f.guard = back;
		switch (f.st) {
			case S_IDLE, S_WALK_F, S_WALK_B, S_CROUCH, S_BLOCK, S_CBLOCK -> {
				if (f.st == S_BLOCK || f.st == S_CBLOCK) {
					if (f.stun > 0) return; // ガード硬直
				}
				f.face = e.x >= f.x ? 1 : -1;
				backBit = f.face > 0 ? In.LEFT : In.RIGHT;
				if ((f.bufTtl > 0 && f.buf != 0) && startAttack(f, e, input)) return;
				if ((input & In.UP) != 0 && !down) {
					f.st = S_JUMP;
					f.t = 0;
					f.vy = 8.6;
					f.vx = fwd ? f.face * 3.6 : back ? -f.face * 3.0 : 0;
					ev(EV_JUMP);
					f.bufTtl = 0;
					return;
				}
				if (down) {
					f.st = S_CROUCH;
					f.vx = 0;
				} else if (fwd) {
					if (f.st != S_WALK_F) f.t = 0;
					if (f.dashT == 0 && doubleTap(6)) f.dashT = DASH_TICKS;
					f.st = S_WALK_F;
					f.vx = f.face * (f.dashT > 0 ? 6.0 : 3.2);
				} else if (back) {
					if (f.st != S_WALK_B) f.t = 0;
					if (f.dashT == 0 && doubleTap(4)) f.dashT = DASH_TICKS;
					f.st = S_WALK_B;
					f.vx = -f.face * (f.dashT > 0 ? 5.5 : 2.6);
				} else {
					if (f.st != S_IDLE) f.t = 0;
					f.st = S_IDLE;
					f.vx = 0;
				}
				if ((!fwd && !back) || down) f.dashT = 0;
				else if (f.dashT > 0) f.dashT--;
			}
			case S_ATK -> {
				Move m = MOVES[f.move];
				if (!m.air) f.vx = 0;
				// キャンセル（当たったあと、攻撃のあとで）
				if (f.connected && m.chain > 0 && f.t >= m.su + m.ac - 1 && f.bufTtl > 0 && f.buf != 0) {
					startAttack(f, e, input);
				}
			}
			case S_JUMP -> {
				if (f.bufTtl > 0 && f.buf != 0) startAttack(f, e, input);
			}
			default -> {}
		}
	}

	/** 今押している方向 code（6=前 4=後ろ）を、いったん離してもう一度入れた（2 度押し）か。 */
	private boolean doubleTap(int code) {
		int n = histN;
		if (n < 3 || hist[n - 1] != code || hist[n - 2] == code) return false;
		for (int i = n - 3, k = 0; i >= 0 && k < 6; i--, k++) if (hist[i] == code) return true;
		return false;
	}

	/** バッファのボタンから技を出す。出したら true。 */
	private boolean startAttack(Fighter f, Fighter o, int input) {
		int b = f.buf;
		boolean ok = (b & In.OK) != 0, bk = (b & In.BACK) != 0, sub = (b & In.SUB) != 0, spc = (b & In.SPECIAL) != 0;
		boolean down = (input & In.DOWN) != 0;
		boolean airborne = f.airborne();
		boolean chaining = f.st == S_ATK;
		int chain = chaining ? MOVES[f.move].chain : 3;
		int mv = -1;
		boolean canFire = f.fireCd == 0 && !hasProj(0);
		if (!airborne && (ok || spc)) {
			if (spc && down) mv = M_UPPER;
			else if (spc && canFire) mv = M_FIRE;
			else if (ok && FightRules.uppercut(hist, histN)) mv = M_UPPER;
			else if (ok && canFire && FightRules.fireball(hist, histN)) mv = M_FIRE;
		}
		if (mv == -1 && chain == 2 && !chaining) mv = -1;
		if (mv == -1 && chaining && chain == 2) {
			// キック系は必殺技だけにキャンセルできる
			f.bufTtl = Math.max(f.bufTtl, 1);
			return false;
		}
		if (mv == -1) {
			if (airborne) {
				if (ok) mv = M_AIRP;
				else if (bk) mv = M_AIRK;
			} else if (sub) mv = M_GRAB;
			else if (ok) mv = down ? M_CPUNCH : M_PUNCH;
			else if (bk) mv = down ? M_SWEEP : M_KICK;
		}
		if (mv == -1) return false;
		f.buf = 0;
		f.bufTtl = 0;
		beginMove(f, mv);
		return true;
	}

	private boolean hasProj(int owner) {
		for (Proj pr : projs) if (!pr.dead && pr.owner == owner) return true;
		return false;
	}

	private void beginMove(Fighter f, int mv) {
		f.st = S_ATK;
		f.move = mv;
		f.t = 0;
		f.hitDone = false;
		f.connected = false;
		Move m = MOVES[mv];
		if (f == p && (mv == M_FIRE || mv == M_UPPER)) {
			callId = mv == M_FIRE ? 1 : 2;
			callT = 36;
		}
		if (mv == M_UPPER) {
			f.vy = 6.6;
			f.vx = f.face * 0.9;
			f.inv = 7;
			ev(EV_UPPER);
		} else if (!m.air) {
			f.vx = 0;
		}
		if (f.giant) ev(EV_ESWING);
		else if (mv != M_FIRE && mv != M_GRAB && mv != M_UPPER) ev(EV_SWING);
	}

	// ---- 敵 AI

	private void aiControl() {
		Fighter f = e;
		Fighter o = p;
		double dist = Math.abs(o.x - f.x);
		f.guard = f.aiGuardT > 0;
		if (f.aiGuardT > 0) f.aiGuardT--;
		if (f.st == S_ATK) {
			Move m = MOVES[f.move];
			// 当たったらコンボ（パンチ→キック）
			if (f.connected && f.move == M_EPUNCH && f.t >= m.su + m.ac - 1 && rng.nextInt(100) < 85 * diff) beginMove(f, M_EKICK);
			return;
		}
		if (!f.isFree() && f.st != S_BLOCK && f.st != S_CBLOCK) return;
		f.face = o.x >= f.x ? 1 : -1;
		// ---- 反応（毎 tick ではなく、相手が動き出したときに 1 回だけ判定）
		boolean oAtk = o.st == S_ATK && o.t <= 2;
		if (oAtk && f.aiReactFor != tickNo - o.t) {
			f.aiReactFor = tickNo - o.t;
			if (dist < 120 && o.move != M_FIRE && rng.nextInt(1000) < 750 * diff + 60) {
				f.aiGuardT = 14;
			}
			if (o.move == M_FIRE) f.aiReactFor = -1;
		}
		// 対空：相手が跳んで近づいたら
		if (o.airborne() && dist < 90 && o.vy < 2.5 && f.aiGuardT == 0 && rng.nextInt(1000) < 800 * diff) {
			beginMove(f, M_EANTI);
			f.aiT = 8;
			return;
		}
		// 飛び道具：ガードか、たまにやり過ごす
		for (Proj pr : projs) {
			if (pr.dead || pr.owner != 0) continue;
			double dx = pr.x - f.x;
			if (Math.abs(dx) < 90 && Math.abs(dx) > 20 && f.aiGuardT == 0 && rng.nextInt(1000) < 70 * diff + 10) f.aiGuardT = 16;
		}
		// 反撃：相手が技のあとの隙・空振りのとき
		if (o.st == S_ATK && o.t >= MOVES[o.move].su + MOVES[o.move].ac && dist < 82 && f.aiGuardT == 0
			&& rng.nextInt(1000) < 120 * diff) {
			beginMove(f, dist < 55 ? (rng.nextBoolean() ? M_EPUNCH : M_EKICK) : M_EKICK);
			return;
		}
		if (f.aiGuardT > 0) {
			f.st = S_BLOCK;
			f.vx = 0;
			return;
		}
		if (f.st == S_BLOCK) f.st = S_IDLE;
		if (--f.aiT > 0) {
			// 現在の方針を実行
			if (f.aiPlan == 1) { // 近づく
				f.st = S_WALK_F;
				f.vx = f.face * 1.35;
				if (dist < 52) f.aiT = 0;
			} else if (f.aiPlan == 2) { // 下がる
				f.st = S_WALK_B;
				f.vx = -f.face * 1.1;
			} else {
				f.st = S_IDLE;
				f.vx = 0;
			}
			return;
		}
		// 次の方針
		f.vx = 0;
		int gap = (int) (6 + (1 - diff) * 40);
		int r = rng.nextInt(100);
		if (dist <= 74) {
			if (r < 38) beginMove(f, M_EPUNCH);
			else if (r < 62) beginMove(f, M_EKICK);
			else if (r < 70 && !o.airborne()) beginMove(f, M_ETHROW);
			else if (r < 80) {
				f.aiPlan = 2;
				f.aiT = 10 + rng.nextInt(10);
				return;
			} else {
				f.aiPlan = 0;
				f.aiT = gap;
				return;
			}
			f.aiT = gap + rng.nextInt(8);
		} else if (dist <= 110) {
			if (r < 35) {
				f.aiPlan = 1;
				f.aiT = 14;
			} else if (r < 55) beginMove(f, M_EKICK);
			else if (r < 75 && !hasProj(1)) beginMove(f, M_ESTOMP);
			else {
				f.aiPlan = 0;
				f.aiT = gap;
			}
			if (f.st == S_ATK) f.aiT = gap + rng.nextInt(8);
		} else {
			if (r < 52) {
				f.aiPlan = 1;
				f.aiT = 24;
			} else if (r < 80 && !hasProj(1)) {
				beginMove(f, M_ESTOMP);
				f.aiT = gap + rng.nextInt(12);
			} else {
				f.aiPlan = 0;
				f.aiT = gap;
			}
		}
	}

	// ---- 1 体ぶんの更新

	private void stepFighter(Fighter f, Fighter o) {
		f.t++;
		switch (f.st) {
			case S_ATK -> {
				Move m = MOVES[f.move];
				if (f.move == M_FIRE && f.t == m.su) spawnProj(f, 0, f.x + f.face * 22, 34, f.face * 3.4);
				if (f.move == M_ESTOMP && f.t == m.su) {
					spawnProj(f, 1, f.x + f.face * 44, 0, f.face * 2.5);
					ev(EV_STOMP);
				}
				if (f.move == M_EKICK && f.t > 0 && f.t < m.su + m.ac) f.vx = f.face * 1.8;
				else if (f.move == M_EPUNCH && f.t < m.su + m.ac) f.vx = f.face * 0.9;
				else if (!m.air && f.move != M_UPPER) f.vx = 0;
				if (f.move == M_GRAB && f.t == m.su) tryThrow(f, o, 34, 140);
				if (f.move == M_ETHROW && f.t == m.su) tryThrow(f, o, 52, 180);
				if (m.air) {
					if (f.y <= 0 && f.vy <= 0 && f.t > 2) {
						f.y = 0;
						f.vy = 0;
						f.st = S_LAND;
						f.t = 0;
						f.landLag = f.move == M_UPPER ? 5 : 1;
						f.vx = 0;
						f.move = -1;
						ev(EV_LAND);
					}
				} else if (f.t >= m.su + m.ac + m.rc) {
					f.st = S_IDLE;
					f.move = -1;
					f.t = 0;
				}
			}
			case S_LAND -> {
				f.vx *= 0.7;
				if (f.t >= f.landLag) {
					f.st = S_IDLE;
					f.t = 0;
				}
			}
			case S_JUMP -> {
				if (f.y <= 0 && f.vy <= 0 && f.t > 1) {
					f.y = 0;
					f.vy = 0;
					f.vx = 0;
					f.st = S_LAND;
					f.landLag = 1;
					f.t = 0;
					ev(EV_LAND);
				}
			}
			case S_HIT, S_BLOCK, S_CBLOCK -> {
				f.vx *= 0.82;
				if (f.stun > 0) f.stun--;
				if (f.stun <= 0) {
					boolean blk = f.st != S_HIT;
					if (f.st == S_HIT) f.combo = 0;
					f.st = S_IDLE;
					f.t = 0;
					if (blk) f.vx = 0;
				}
			}
			case S_KD -> {
				f.vx *= 0.97;
				if (f.y <= 0 && f.vy <= 0) {
					f.y = 0;
					f.vy = 0;
					f.vx = 0;
					f.st = S_LIE;
					f.t = 0;
					f.combo = 0;
					ev(EV_LAND);
					addFx(f.x, 4, 2);
				}
			}
			case S_LIE -> {
				f.inv = 3;
				if (f.t >= (f.giant ? 22 : 11)) {
					f.st = S_GETUP;
					f.t = 0;
				}
			}
			case S_GETUP -> {
				f.inv = 3;
				if (f.t >= 5) {
					f.st = S_IDLE;
					f.t = 0;
					f.inv = 10;
				}
			}
			default -> {}
		}
		f.x += f.vx;
		if (f.y > 0 || f.vy > 0) {
			f.y += f.vy;
			f.vy -= GRAV;
			if (f.y < 0) f.y = 0;
		}
		if (f.x < MIN_X) {
			f.x = MIN_X;
			if (f.st == S_HIT || f.st == S_BLOCK || f.st == S_CBLOCK || f.st == S_KD) o.vx -= o.face * Math.min(2.0, Math.abs(f.vx)) * 0.5;
		}
		if (f.x > MAX_X) {
			f.x = MAX_X;
			if (f.st == S_HIT || f.st == S_BLOCK || f.st == S_CBLOCK || f.st == S_KD) o.vx -= o.face * Math.min(2.0, Math.abs(f.vx)) * 0.5;
		}
	}

	private void separate() {
		if (p.y > 14 || e.y > 40) return;
		double need = p.hw + e.hw - 6;
		double dx = e.x - p.x;
		double over = need - Math.abs(dx);
		if (over <= 0) return;
		boolean pStatic = p.st == S_KD || p.st == S_LIE;
		boolean eStatic = e.st == S_KD || e.st == S_LIE;
		if (pStatic || eStatic) return;
		double dir = dx >= 0 ? 1 : -1;
		p.x -= dir * over / 2;
		e.x += dir * over / 2;
		if (p.x < MIN_X) {
			e.x += MIN_X - p.x;
			p.x = MIN_X;
		}
		if (e.x > MAX_X) {
			p.x -= e.x - MAX_X;
			e.x = MAX_X;
		}
		p.x = Math.max(MIN_X, Math.min(MAX_X, p.x));
		e.x = Math.max(MIN_X, Math.min(MAX_X, e.x));
	}

	private void spawnProj(Fighter f, int kind, double x, double y, double vx) {
		Proj pr = new Proj();
		pr.owner = f == p ? 0 : 1;
		pr.kind = kind;
		pr.x = x;
		pr.px = x;
		pr.y = y;
		pr.vx = vx;
		pr.life = 160;
		projs.add(pr);
		if (kind == 0) {
			f.fireCd = 26;
			ev(EV_FIRE);
		}
	}

	private void stepProjs() {
		for (Proj pr : projs) {
			if (pr.dead) continue;
			pr.age++;
			pr.x += pr.vx;
			if (--pr.life <= 0 || pr.x < -20 || pr.x > W + 20) pr.dead = true;
		}
		// 飛び道具どうし
		for (Proj a : projs) {
			if (a.dead || a.owner != 0) continue;
			for (Proj b : projs) {
				if (b.dead || b.owner != 1) continue;
				if (Math.abs(a.x - b.x) < 14 && a.y < 30 + 20 && b.y + 16 > a.y - 10 && a.y - 10 < b.y + 16) {
					a.dead = true;
					b.dead = true;
					addFx((a.x + b.x) / 2, 12, 0);
					ev(EV_HIT);
				}
			}
		}
		for (Proj pr : projs) {
			if (pr.dead) continue;
			Fighter d = pr.owner == 0 ? e : p;
			Fighter a = pr.owner == 0 ? p : e;
			double hx = pr.kind == 0 ? 7 : 12, h0 = pr.kind == 0 ? pr.y - 7 : 0, h1 = pr.kind == 0 ? pr.y + 7 : 16;
			if (FightRules.overlap(pr.x - hx, h0, pr.x + hx, h1, d.x - d.hw, d.y, d.x + d.hw, d.hurtTop()) && d.inv == 0) {
				pr.dead = true;
				if (pr.kind == 0) applyHit(a, d, 80, 10, 6, FightRules.LVL_MID, 1.2, false, pr.x, pr.y, true, 2);
				else {
					applyHit(a, d, 120, 14, 8, FightRules.LVL_LOW, 2.0, false, pr.x, 8, true, 3);
					ev(EV_WAVE_HIT);
				}
			}
		}
		projs.removeIf(pr -> pr.dead);
	}

	private void tryThrow(Fighter a, Fighter d, double reach, int dmg) {
		boolean grabbable = !d.airborne() && d.inv == 0 && (d.canBlock() || (d.st == S_ATK && d.t >= MOVES[d.move].su + MOVES[d.move].ac)
			|| d.st == S_LAND);
		double dx = (d.x - a.x) * a.face;
		if (!grabbable || dx < -4 || dx > reach + d.hw) return;
		a.connected = true;
		a.hitDone = true;
		int dm = (int) Math.round(dmg * (a == p ? dealt() : taken()));
		d.hp -= dm;
		d.trailWait = 24;
		d.st = S_KD;
		d.t = 0;
		d.vy = d.giant ? 3.5 : 4.5;
		d.vx = a.face * 2.6;
		d.flash = 8;
		d.shake = 10;
		d.combo = 0;
		hitstop = 3;
		addFx(d.x, d.h * 0.5, 0);
		ev(EV_THROW);
		bumpCombo(a, dm);
	}

	/** 敵に与えるダメージ倍率（初回は硬く、負けるほど柔らかく）。 */
	private double dealt() {
		return 0.19 + (1 - diff) * 1.15;
	}

	/** 自分が受けるダメージ倍率。 */
	private double taken() {
		return 1.0 + 0.8 * diff;
	}

	private void attackHit(Fighter a, Fighter d) {
		if (a.st != S_ATK || a.hitDone) return;
		Move m = MOVES[a.move];
		if (a.t < m.su || a.t >= m.su + m.ac) return;
		if (m.dmg <= 0) return;
		if (d.inv > 0) return;
		double[] bx = FightRules.boxX(a.x, a.face, m.x0, m.x1);
		if (!FightRules.overlap(bx[0], a.y + m.y0, bx[1], a.y + m.y1, d.x - d.hw, d.y, d.x + d.hw, d.hurtTop())) return;
		a.hitDone = true;
		double hx = a.face > 0 ? bx[1] : bx[0];
		double hy = a.y + (m.y0 + m.y1) / 2;
		applyHit(a, d, m.dmg, m.hs, m.bs, m.lvl, m.push, m.kd, Math.min(Math.max(hx, d.x - d.hw), d.x + d.hw), hy, false, m.dmg >= 100 ? 3 : 2);
	}

	private void applyHit(Fighter a, Fighter d, int dmg, int hs, int bs, int lvl, double push, boolean kd, double fx, double fy, boolean proj, int stop) {
		boolean holdBack = d.guard;
		boolean crouching = d.st == S_CROUCH || d.st == S_CBLOCK || (d == p && d.crouchHeld);
		boolean blocked = d.canBlock() && !d.airborne() && FightRules.blocks(lvl, holdBack, crouching);
		a.connected = true;
		if (blocked) {
			int chip = Math.max(0, dmg / 10);
			d.hp = Math.max(1, d.hp - chip);
			d.trailWait = 16;
			d.st = crouching ? S_CBLOCK : S_BLOCK;
			d.stun = bs;
			d.t = 0;
			d.vx = a.face * push * 1.2;
			if (!proj) a.vx = -a.face * push * 0.3;
			hitstop = Math.max(hitstop, 1);
			addFx(fx, fy, 1);
			ev(EV_GUARD);
			return;
		}
		int hitNo = d.st == S_HIT || d.st == S_KD ? d.combo + 1 : 1;
		d.combo = hitNo;
		int dm = FightRules.scaledDamage(dmg, hitNo);
		dm = (int) Math.max(1, Math.round(dm * (a == p ? dealt() : taken())));
		d.hp -= dm;
		d.trailWait = 24;
		d.flash = 6;
		d.shake = 8;
		hitstop = Math.max(hitstop, stop);
		addFx(fx, fy, 0);
		bumpCombo(a, dm);
		if (d == p) ev(EV_HURT);
		boolean air = d.airborne();
		if (kd || air || d.hp <= 0) {
			d.st = S_KD;
			d.t = 0;
			d.vy = d.giant ? 3.1 : (air ? 2.8 : 4.3);
			d.vx = a.face * (push > 1.5 ? 2.4 : 1.8);
			ev(EV_HEAVY);
		} else {
			// コンボが続くほど硬直が短くなる（連打で永久に固めない）
			int stun = (int) Math.round(hs * (d.giant ? 0.7 : 1.0)) - (hitNo - 1);
			d.st = S_HIT;
			d.t = 0;
			d.stun = Math.max(1, stun);
			d.vx = a.face * push * 1.1;
			ev(dmg >= 60 ? EV_HEAVY : EV_HIT);
		}
		if (d.st == S_HIT && d.stun <= 0) d.st = S_IDLE;
	}

	private void bumpCombo(Fighter a, int dm) {
		if (a == p) {
			comboHits = comboTimer > 0 ? comboHits + 1 : 1;
			comboDmg = comboTimer > 0 ? comboDmg + dm : dm;
			comboTimer = 36;
			if (comboHits >= 2) ev(EV_COMBO);
		}
	}

	private void addFx(double x, double y, int k) {
		int slot = 0;
		int oldest = -1;
		for (int i = 0; i < FX_N; i++) {
			if (fxT[i] < 0) {
				slot = i;
				oldest = -2;
				break;
			}
			if (fxT[i] > oldest) {
				oldest = fxT[i];
				slot = i;
			}
		}
		fxX[slot] = x;
		fxY[slot] = y;
		fxK[slot] = k;
		fxT[slot] = 0;
	}

	// ---------------------------------------------------------------- ポーズ

	private void animate() {
		for (Fighter f : new Fighter[] {p, e}) {
			
			float[] tg = target(f);
			float k = f.st == S_ATK ? 0.92f : 0.8f;
			for (int i = 0; i < 7; i++) f.pose[i] += (tg[i] - f.pose[i]) * k;
		}
	}

	private static float tri(int t, int period) {
		int m = Math.floorMod(t, period);
		float x = m / (float) period * 4f;
		return x < 1 ? x : x < 3 ? 2 - x : x - 4;
	}

	private static float[] lerp(float[] a, float[] b, float k) {
		float[] o = new float[7];
		for (int i = 0; i < 7; i++) o[i] = a[i] + (b[i] - a[i]) * k;
		return o;
	}

	private float[] target(Fighter f) {
		float[] o;
		switch (f.st) {
			case S_WALK_F -> {
				float s = tri(f.t, 12);
				o = P(6, 0, 30 - 28 * s, 40 + 28 * s, 34 * s, -34 * s);
			}
			case S_WALK_B -> {
				float s = tri(f.t, 14);
				o = P(0, 4, 100, 88, 26 * s, -26 * s);
			}
			case S_CROUCH -> o = POSE_CROUCH.clone();
			case S_BLOCK -> o = POSE_BLOCK.clone();
			case S_CBLOCK -> o = POSE_CBLOCK.clone();
			case S_JUMP, S_LAND -> {
				o = POSE_JUMP.clone();
				if (f.vy < -1) {
					o[4] = 30;
					o[5] = -10;
				}
			}
			case S_HIT -> {
				o = POSE_HIT.clone();
				o[2] += tri(f.t, 4) * 14;
			}
			case S_KD -> {
				o = P(0, -10, -50, -70, 30, 5);
				o[6] = f.y > 1 ? Math.max(-85f, -f.t * 9f) : -90f;
			}
			case S_LIE -> {
				o = P(0, -4, -30, -40, 10, 0);
				o[6] = -90;
			}
			case S_GETUP -> {
				o = POSE_CROUCH.clone();
				o[6] = -90f * (1 - f.t / 5f);
			}
			case S_WIN -> {
				o = POSE_WIN.clone();
				float b = tri(f.t, 10);
				o[2] += b * 8;
				o[3] = 40 - b * 30;
			}
			case S_ATK -> {
				Move m = MOVES[f.move];
				if (f.t < m.su) {
					float k = f.t / (float) Math.max(1, m.su);
					o = k < 0.5f ? lerp(base(f), m.a, k * 2) : lerp(m.a, m.b, (k - 0.5f) * 2);
				} else if (f.t < m.su + m.ac || m.air) {
					o = m.b.clone();
				} else {
					float k = (f.t - m.su - m.ac) / (float) Math.max(1, m.rc);
					o = lerp(m.b, base(f), Math.min(1f, k));
				}
				if (f.move == M_UPPER && f.vy < 0) o = lerp(o, POSE_JUMP, 0.6f);
			}
			default -> {
				float b = tri(f.t, 24);
				o = P(4 + b, 0, 62 + b * 7, 38 - b * 5, 14, -14);
			}
		}
		if (o.length < 7) o = java.util.Arrays.copyOf(o, 7);
		return o;
	}

	private float[] base(Fighter f) {
		return f.move == M_CPUNCH || f.move == M_SWEEP ? POSE_CROUCH : POSE_IDLE;
	}
}
