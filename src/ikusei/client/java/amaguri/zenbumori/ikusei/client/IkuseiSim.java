package amaguri.zenbumori.ikusei.client;

import amaguri.zenbumori.client.game.GameArgs;
import amaguri.zenbumori.client.game.GameSim;
import amaguri.zenbumori.client.game.In;
import amaguri.zenbumori.farm.client.HelpGate;
import amaguri.zenbumori.ikusei.IkuseiRules;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * 画面ゲーム "ikusei"：携帯育成ゲーム。MC に依存しない（javac 単体で動く）。
 * 1 tick = 1/20 秒。結果は "grown;dish=<料理名>;bond=N"。
 */
public final class IkuseiSim implements GameSim {
	// ---- モード ----
	public static final int M_START = 0, M_MENU = 1, M_MEAL = 2, M_RHYTHM = 3, M_RESULT = 4, M_PLAY = 5, M_BATH = 6,
		M_SLEEP = 7, M_STATUS = 8, M_MSG = 9, M_FINAL = 10, M_DONE = 11, M_REVEAL = 12, M_TALK = 13;

	// ---- 効果音の種類（view が afterTick で鳴らす） ----
	public static final int S_MOVE = 1, S_OK = 2, S_BACK = 3, S_EVOLVE = 4, S_POOP = 5, S_HIT_PERFECT = 6, S_HIT_GOOD = 7,
		S_MISS = 8, S_SCRUB = 9, S_WIN = 10, S_LOSE = 11, S_HEART = 12, S_NG = 13, S_FINAL = 14, S_STAR = 15, S_START = 16,
		S_CLEAN = 17, S_BIRTH = 18;

	public static final int PERFECT_WIN = 2, GOOD_WIN = 5;
	public static final int MENU_ITEMS = 8;
	public static final int FINAL_TICKS = 44;
	public static final int PLAY_ROUNDS = 5;

	SplittableRandom rng;
	public String name = "タマコ";
	public int t;
	public int mode = M_START;
	public int modeT;
	private int prev;
	public int lastInput;
	private long rngAcc;

	// ---- 育成の状態 ----
	public long prog;
	public int stage;
	public int hunger = 300;
	public int mood = 300;
	public int bondT = 200;
	public int poops;
	private int nextPoop;
	public int evoFlash;
	public int sel;
	public int petX;
	public int petDir = 1;
	public int petHop;
	public int petCool;
	public String dish = IkuseiRules.SPECIAL_DISH;
	public int cooked;
	public boolean cookedSpecial;

	// ---- メッセージ ----
	public String msg = "";
	public int msgT;
	public int msgBack = M_MENU;
	public int msgIcon;

	// ---- ごはん（音ゲー） ----
	public int mealSel;
	public int dishIdx;
	public Charts.Chart chart;
	public Charts.Notes notes;
	public boolean[] noteDone = new boolean[200];
	public int rt;
	public int perfect, good, miss, combo, maxCombo;
	public int judge;
	public int judgeAt;
	public int judgeLane;
	public int[] laneHit = new int[4];
	public int resScore, resStars;
	public int resT;

	// ---- あそぶ ----
	public int playRound, playPhase, playT, playTruth, playPick = -1, playWins, playGlanceAt;

	// ---- おふろ ----
	public int bathCount, bathNeed, bathLast, bathT;

	// ---- ねる ----
	public int sleepT;

	// ---- 最終進化（光る → 姿を見せる → 話しかけ → 液晶が割れる） ----
	public int finalT;
	public static final int REVEAL_TICKS = 80;
	public static final int TALK_AUTO_TICKS = 1200;
	/** 0 = なにか話したがっている / 1 = 選択 / 2 = いいえのあとの沈黙。 */
	public int talkPhase;
	public int talkSel;
	public int talkT;
	public int talkIdle;

	// ---- 効果音 ----
	public int sfxSeq;
	public int sfxKind;

	private boolean done;

	// ---- 初出ヒント（同じものは 2 回出さない。キーを押すまで閉じない） ----
	private static final int H_MEAL = 1, H_PLAY = 2, H_BATH = 4, H_SLEEP = 8, H_POOP = 16;
	public int hintSeen;
	/** 開始時の「遊び方」画面（開いている間は sim を進めない）。 */
	public final HelpGate gate = new HelpGate();

	@Override
	public void init(long seed, Map<String, String> args) {
		gate.init(args);
		rng = new SplittableRandom(seed);
		name = GameArgs.s(args, "name", "タマコ");
		if (name.isEmpty()) name = "タマコ";
		nextPoop = 1000 + rnd(400);
		petX = 0;
		sfx(S_BIRTH);
	}

	private int rnd(int n) {
		int v = rng.nextInt(n);
		rngAcc = rngAcc * 31 + v + 1;
		return v;
	}

	private void sfx(int k) {
		sfxSeq++;
		sfxKind = k;
	}

	/** まだ見ていないヒントなら、メッセージを出して true（back はメッセージを閉じたあとのモード）。 */
	private boolean hint(int bit, String text, int back) {
		if ((hintSeen & bit) != 0) return false;
		hintSeen |= bit;
		say(text, 100000, back);
		return true;
	}

	private void setMode(int m) {
		mode = m;
		modeT = 0;
	}

	private void say(String s, int ticks, int back) {
		msg = s;
		msgT = ticks;
		msgBack = back;
		setMode(M_MSG);
	}

	public int bond() {
		return IkuseiRules.bond(bondT);
	}

	public boolean needs() {
		return hunger < 100 || mood < 100 || poops > 0;
	}

	/** ごはんに選べる料理（段階 3 以降は特製オムライスだけ）。 */
	public boolean specialOnly() {
		return stage >= 3;
	}

	public int mealCount() {
		return specialOnly() ? 1 : IkuseiRules.DISHES.length;
	}

	public int mealChartIndex(int sel) {
		return specialOnly() ? 4 : sel;
	}

	@Override
	public void tick(int input) {
		if (done) return;
		if (gate.open) {
			gate.tick(input);
			return;
		}
		input = gate.filter(input);
		int pr = In.pressed(input, prev);
		prev = input;
		lastInput = input;
		t++;
		modeT++;
		if (evoFlash > 0) evoFlash--;
		if (petCool > 0) petCool--;
		if (petHop > 0) petHop--;
		if (mode != M_DONE) {
			world();
		}
		switch (mode) {
			case M_START -> {
				if (modeT >= 70 || (modeT > 12 && pr != 0)) setMode(M_MENU);
			}
			case M_MENU -> menu(pr);
			case M_MEAL -> meal(pr);
			case M_RHYTHM -> rhythm(pr);
			case M_RESULT -> result(pr);
			case M_PLAY -> play(pr);
			case M_BATH -> bath(pr);
			case M_SLEEP -> sleep(pr);
			case M_STATUS -> {
				if (pr != 0 && modeT > 6) {
					sfx(S_BACK);
					setMode(M_MENU);
				}
			}
			case M_MSG -> {
				msgT--;
				if (msgT <= 0 || (modeT > 14 && In.has(pr, In.OK | In.BACK))) setMode(msgBack);
			}
			case M_REVEAL -> {
				if (modeT >= REVEAL_TICKS) {
					talkPhase = 0;
					talkSel = 0;
					talkT = 0;
					talkIdle = 0;
					setMode(M_TALK);
				}
			}
			case M_TALK -> talk(pr);
			case M_FINAL -> {
				finalT++;
				if (finalT >= FINAL_TICKS) {
					done = true;
					setMode(M_DONE);
				}
			}
			default -> {
			}
		}
	}

	/** 時間で進むもの（音ゲー中は止まる）。 */
	private void world() {
		if (mode == M_FINAL || mode == M_START || mode == M_REVEAL || mode == M_TALK) return;
		boolean cooking = mode == M_RHYTHM || mode == M_RESULT;
		// 進化（音ゲー中も時間は進む。最終進化だけは音ゲーが終わってから）
		prog += IkuseiRules.rate100(bondT);
		int ns = IkuseiRules.stageOf(prog);
		if (ns >= IkuseiRules.MAX_STAGE) {
			if (cooking) return;
			stage = IkuseiRules.MAX_STAGE;
			dish = IkuseiRules.SPECIAL_DISH;
			finalT = 0;
			sfx(S_FINAL);
			setMode(M_REVEAL);
			return;
		}
		if (ns > stage) {
			stage = ns;
			evoFlash = 36;
			sfx(S_EVOLVE);
			if (stage == 3) {
				dish = IkuseiRules.SPECIAL_DISH;
				if (mode == M_MENU || mode == M_STATUS || mode == M_MEAL || mode == M_MSG) {
					sel = 0;
					say("まゆが ひかってる…\nとくせい オムライスを\nたべたがってる みたい", 130, M_MENU);
				}
			} else if (mode == M_MENU || mode == M_STATUS || mode == M_MSG) {
				say(IkuseiRules.STAGE_NAME[stage] + " に しんかした！", 80, M_MENU);
			}
		}
		if (cooking) return;
		// ハラ・ゴキゲン
		int hunDiv = mode == M_SLEEP ? 16 : 8;
		if (t % hunDiv == 0 && hunger > 0) hunger--;
		if (mode != M_SLEEP) {
			if (t % 10 == 0 && mood > 0) mood--;
			if (poops > 0 && t % 20 == 0 && mood > 0) mood -= Math.min(mood, Math.min(poops, 3));
		}
		// うんち
		if (t >= nextPoop && mode != M_SLEEP) {
			if (poops < 4) {
				poops++;
				sfx(S_POOP);
			}
			nextPoop = t + 1100 + rnd(500);
		}
		// ほうちするときずなが下がる
		if (t % 100 == 0 && (hunger == 0 || mood == 0) && bondT > 0) bondT = Math.max(0, bondT - 10);
		// ペットの動き
		if (t % 14 == 0 && (mode == M_MENU || mode == M_MSG || mode == M_MEAL)) {
			int r = rnd(5);
			if (r < 2) petDir = -petDir;
			petX += petDir;
			if (petX > 4) {
				petX = 4;
				petDir = -1;
			}
			if (petX < -4) {
				petX = -4;
				petDir = 1;
			}
			if (r == 4) petHop = 6;
		}
	}

	// ---------------- メニュー ----------------
	private void menu(int pr) {
		if (poops > 0 && hint(H_POOP, "うんちが でた！\nほうっておくと\nごきげんが さがる\nおふろで きれいに\nしてあげよう", M_MENU)) return;
		if (In.has(pr, In.LEFT)) {
			sel = (sel + MENU_ITEMS - 1) % MENU_ITEMS;
			sfx(S_MOVE);
		}
		if (In.has(pr, In.RIGHT)) {
			sel = (sel + 1) % MENU_ITEMS;
			sfx(S_MOVE);
		}
		if (In.has(pr, In.UP)) {
			sel = (sel + 4) % MENU_ITEMS;
			sfx(S_MOVE);
		}
		if (In.has(pr, In.DOWN)) {
			sel = (sel + 4) % MENU_ITEMS;
			sfx(S_MOVE);
		}
		if (!In.has(pr, In.OK)) return;
		sfx(S_OK);
		switch (sel) {
			case 0 -> {
				if (hunger >= IkuseiRules.FULL_LIMIT && !specialOnly()) {
					sfx(S_NG);
					say("まだ おなかが いっぱい\nみたい…", 60, M_MENU);
				} else {
					mealSel = 0;
					setMode(M_MEAL);
					hint(H_MEAL, "ごはんは\nおんがくゲーム！\n← ↓ ↑ → を\nおんぷが ラインに\nかさなる ときに\nおそう", M_MEAL);
				}
			}
			case 1 -> {
				startPlay();
				hint(H_PLAY, "あそぶ：ペットが\nちらっと みた\nほうを ← → で\nえらぼう！\n5かい しょうぶ", M_PLAY);
			}
			case 2 -> {
				if (poops == 0 && mood > 300) {
					sfx(S_NG);
					say("まだ きれい！", 50, M_MENU);
				} else {
					bathCount = 0;
					bathLast = 0;
					bathT = 0;
					bathNeed = 8 + 4 * poops;
					setMode(M_BATH);
					hint(H_BATH, "おふろ：\n← → を こうごに\nおして ごしごし\nあらおう", M_BATH);
				}
			}
			case 3 -> {
				sleepT = 0;
				setMode(M_SLEEP);
				hint(H_SLEEP, "ねると ごきげんが\nもどるよ。\nX で おきる", M_SLEEP);
			}
			case 4 -> setMode(M_STATUS);
			case 5 -> {
				if (petCool > 0) {
					say("もう じゅうぶん\nなでたよ", 40, M_MENU);
				} else {
					petCool = 100;
					mood = Math.min(IkuseiRules.STAT_MAX, mood + 15);
					bondT = Math.min(1000, bondT + 8);
					petHop = 10;
					sfx(S_HEART);
					msgIcon = 1;
					say("うれしそう！", 40, M_MENU);
				}
			}
			case 6 -> say(attentionText(), 90, M_MENU);
			default -> say(hintText(), 130, M_MENU);
		}
	}

	public String attentionText() {
		if (poops > 0) return "うんちが あるよ！\nおふろで きれいにしよう";
		if (hunger < 100) return "おなかが すいてる！\nごはんを つくろう";
		if (mood < 100) return "ごきげんが ななめ…\nあそんであげよう";
		return "いまは げんき！";
	}

	public String hintText() {
		if (stage >= 3) return "まゆが ひかってる。\nとくせいオムライスを\nつくると はやく うまれる";
		return "ごはんの おんがくゲームで\nきずなが ふえるよ。\nきずなが たかいほど\nはやく おおきくなるよ";
	}

	// ---------------- ごはん（選ぶ） ----------------
	private void meal(int pr) {
		int n = mealCount();
		if (In.has(pr, In.LEFT)) {
			mealSel = (mealSel + n - 1) % n;
			sfx(S_MOVE);
		}
		if (In.has(pr, In.RIGHT)) {
			mealSel = (mealSel + 1) % n;
			sfx(S_MOVE);
		}
		if (In.has(pr, In.BACK)) {
			sfx(S_BACK);
			setMode(M_MENU);
			return;
		}
		if (In.has(pr, In.OK)) {
			sfx(S_OK);
			startRhythm(mealChartIndex(mealSel));
		}
	}

	private void startRhythm(int chartIdx) {
		dishIdx = chartIdx;
		chart = Charts.ALL[chartIdx];
		notes = Charts.build(chart, rng);
		for (int i = 0; i < noteDone.length; i++) noteDone[i] = false;
		rt = -Charts.LEAD;
		perfect = good = miss = combo = maxCombo = 0;
		judge = 0;
		judgeAt = -999;
		for (int i = 0; i < 4; i++) laneHit[i] = -999;
		setMode(M_RHYTHM);
	}

	// ---------------- 音ゲー ----------------
	private void rhythm(int pr) {
		rt++;
		int[] bits = {In.LEFT, In.DOWN, In.UP, In.RIGHT};
		for (int lane = 0; lane < 4; lane++) {
			if (!In.has(pr, bits[lane])) continue;
			laneHit[lane] = rt;
			int best = -1;
			int bestD = 99;
			for (int i = 0; i < notes.n; i++) {
				if (noteDone[i] || notes.lane[i] != lane) continue;
				int d = Math.abs(notes.time[i] - rt);
				if (d <= GOOD_WIN && d < bestD) {
					best = i;
					bestD = d;
				}
				if (notes.time[i] - rt > GOOD_WIN) break;
			}
			if (best >= 0) {
				noteDone[best] = true;
				if (bestD <= PERFECT_WIN) {
					perfect++;
					judge = 1;
					sfx(S_HIT_PERFECT);
				} else {
					good++;
					judge = 2;
					sfx(S_HIT_GOOD);
				}
				judgeAt = rt;
				judgeLane = lane;
				combo++;
				if (combo > maxCombo) maxCombo = combo;
			}
		}
		for (int i = 0; i < notes.n; i++) {
			if (noteDone[i]) continue;
			if (notes.time[i] < rt - GOOD_WIN) {
				noteDone[i] = true;
				miss++;
				combo = 0;
				judge = 3;
				judgeAt = rt;
				judgeLane = notes.lane[i];
				sfx(S_MISS);
			} else if (notes.time[i] > rt) {
				break;
			}
		}
		if (rt > notes.lastTime + 48) {
			resScore = IkuseiRules.score100(perfect, good, notes.n);
			resStars = IkuseiRules.stars(resScore);
			resT = 0;
			setMode(M_RESULT);
			sfx(S_STAR);
		}
	}

	private void result(int pr) {
		resT++;
		if (resT == 20 || resT == 36 || resT == 52) sfx(S_STAR);
		if ((resT > 70 && In.has(pr, In.OK)) || resT > 700) {
			boolean special = dishIdx == 4;
			hunger = Math.min(IkuseiRules.STAT_MAX, hunger + IkuseiRules.cookHunger(resStars));
			mood = Math.min(IkuseiRules.STAT_MAX, mood + IkuseiRules.cookMood(resStars));
			bondT = Math.min(1000, bondT + IkuseiRules.cookBond(resStars, special));
			if (special) {
				prog += IkuseiRules.specialProgress100(resStars);
				cookedSpecial = true;
				dish = IkuseiRules.SPECIAL_DISH;
			} else {
				dish = IkuseiRules.DISHES[dishIdx];
			}
			cooked++;
			sfx(S_OK);
			petHop = 10;
			say(resStars == 3 ? "ぺろりと たいらげた！\nだいまんぞく！" : resStars == 2 ? "おいしそうに たべた！" : "もぐもぐ… たべた", 70, M_MENU);
		}
	}

	// ---------------- あそぶ（左右当て） ----------------
	private void startPlay() {
		playRound = 0;
		playWins = 0;
		startRound();
		setMode(M_PLAY);
	}

	private void startRound() {
		playPhase = 0;
		playT = 0;
		playPick = -1;
		playTruth = rnd(2);
		playGlanceAt = 16 + rnd(30);
	}

	/** いま、ペットが一瞬だけ横目で見ている（ヒント）か。 */
	public boolean playGlance() {
		return mode == M_PLAY && playPhase == 0 && playT >= playGlanceAt && playT < playGlanceAt + 8;
	}

	private void play(int pr) {
		if (In.has(pr, In.BACK) && modeT > 8) {
			sfx(S_BACK);
			setMode(M_MENU);
			return;
		}
		playT++;
		if (playPhase == 0) {
			int pick = -1;
			if (In.has(pr, In.LEFT)) pick = 0;
			else if (In.has(pr, In.RIGHT)) pick = 1;
			if (pick >= 0 && playT > 4) {
				playPick = pick;
				playPhase = 1;
				playT = 0;
				sfx(playPick == playTruth ? S_WIN : S_LOSE);
				if (playPick == playTruth) playWins++;
			} else if (playT > 100) {
				playPick = -1;
				playPhase = 1;
				playT = 0;
				sfx(S_LOSE);
			}
		} else if (playT >= 40) {
			playRound++;
			if (playRound >= PLAY_ROUNDS) {
				mood = Math.min(IkuseiRules.STAT_MAX, mood + 25 * playWins);
				bondT = Math.min(1000, bondT + 12 * playWins);
				petHop = 10;
				say(playWins >= 4 ? "だいせいかい！ ぜんぜん\nはずれなかったよ" : playWins >= 2 ? "たのしかった！" : "ざんねん… また あそぼう", 70, M_MENU);
			} else {
				startRound();
			}
		}
	}

	// ---------------- おふろ（うんち掃除） ----------------
	private void bath(int pr) {
		bathT++;
		if (In.has(pr, In.BACK) && bathT > 8) {
			sfx(S_BACK);
			setMode(M_MENU);
			return;
		}
		int dir = In.has(pr, In.LEFT) ? 1 : In.has(pr, In.RIGHT) ? 2 : 0;
		if (dir != 0 && dir != bathLast) {
			bathLast = dir;
			bathCount++;
			sfx(S_SCRUB);
			if (bathCount % 4 == 0 && poops > 0) {
				poops--;
				sfx(S_CLEAN);
			}
		}
		if (bathCount >= bathNeed) {
			poops = 0;
			mood = Math.min(IkuseiRules.STAT_MAX, mood + 60);
			bondT = Math.min(1000, bondT + 20);
			petHop = 10;
			say("ぴかぴか！ きもちいい！", 60, M_MENU);
		} else if (bathT > 260) {
			mood = Math.min(IkuseiRules.STAT_MAX, mood + 20);
			say("のぼせちゃった…", 50, M_MENU);
		}
	}

	// ---------------- ねる ----------------
	private void sleep(int pr) {
		sleepT++;
		if (sleepT % 3 == 0) mood = Math.min(IkuseiRules.STAT_MAX, mood + 1);
		boolean wake = sleepT >= 600 || (In.has(pr, In.BACK) && sleepT > 20);
		if (wake) {
			say(sleepT >= 600 ? "ぐっすり ねた！\nげんきいっぱい" : "ふあぁ… ねむい", 60, M_MENU);
		}
	}

	// ---------------- 最終進化の話しかけ ----------------
	private void talk(int pr) {
		talkT++;
		talkIdle++;
		if (pr != 0) talkIdle = 0;
		boolean auto = talkIdle >= TALK_AUTO_TICKS;
		if (talkPhase == 0) {
			if (talkT >= 70 || (talkT > 20 && In.has(pr, In.OK))) {
				talkPhase = 1;
				talkT = 0;
			}
		} else if (talkPhase == 1) {
			if (In.has(pr, In.LEFT) || In.has(pr, In.RIGHT) || In.has(pr, In.UP) || In.has(pr, In.DOWN)) {
				talkSel = 1 - talkSel;
				sfx(S_MOVE);
			}
			if ((In.has(pr, In.OK) && talkT > 8) || auto) {
				if (auto) talkSel = 0;
				if (talkSel == 0) {
					sfx(S_OK);
					finalT = 0;
					sfx(S_FINAL);
					setMode(M_FINAL);
				} else {
					sfx(S_BACK);
					talkPhase = 2;
					talkT = 0;
				}
			}
		} else if (talkT >= 70) {
			talkPhase = 1;
			talkT = 0;
			talkSel = 0;
			talkIdle = 0;
		}
	}

	// ---------------- 結果 ----------------
	@Override
	public boolean finished() {
		return done;
	}

	@Override
	public String result() {
		return "grown;dish=" + dish + ";bond=" + bond();
	}

	@Override
	public long stateHash() {
		long h = t;
		h = h * 31 + gate.hash();
		h = h * 31 + hintSeen;
		h = h * 31 + mode;
		h = h * 31 + prog;
		h = h * 31 + hunger;
		h = h * 31 + mood;
		h = h * 31 + bondT;
		h = h * 31 + poops;
		h = h * 31 + stage;
		h = h * 31 + rt;
		h = h * 31 + perfect * 7 + good * 3 + miss;
		h = h * 31 + playWins;
		h = h * 31 + bathCount;
		h = h * 31 + rngAcc;
		h = h * 31 + talkPhase * 5 + talkSel;
		return h;
	}
}
