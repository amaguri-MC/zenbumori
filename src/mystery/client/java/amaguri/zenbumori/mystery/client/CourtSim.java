package amaguri.zenbumori.mystery.client;

import amaguri.zenbumori.client.game.GameArgs;
import amaguri.zenbumori.client.game.GameSim;
import amaguri.zenbumori.client.game.In;
import amaguri.zenbumori.mystery.CourtScript;
import amaguri.zenbumori.mystery.Evidence;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * 法廷バトル推理 "court" の中身（MC に依存しない。決定的）。
 * 流れ：序幕 → 証言 1〜3（〜証言開始〜 → 1 文ずつ → ゆさぶる / つきつける）→ 犯人の指名 → チビの白状 → 逃走 → solved。
 * ミス 5 回（ライフ 0）で over（その証言からやり直すため "over;case=N" を返す）。
 * 引数：evidence=1,2,3（集めた証拠）, name, player, dish, clones, seen, start=N（やり直し。1〜3 = その証言、4 = 指名）。
 */
public final class CourtSim implements GameSim {
	// ----- 画面の状態 -----
	public static final int P_DIALOGUE = 0;
	public static final int P_BAND = 1;
	public static final int P_TESTIMONY = 2;
	public static final int P_FILE = 3;
	public static final int P_PRESS_FX = 4;
	public static final int P_CUTIN = 5;
	public static final int P_MISS = 6;
	public static final int P_PICK = 7;
	public static final int P_OVER = 8;
	public static final int P_ESCAPE = 9;
	/** 間（ツッコミしろ）：何も進まない 70 tick。 */
	public static final int P_BEAT = 10;
	/** 「くらえ！」（証拠をつきつける演出）。 */
	public static final int P_THROW = 11;
	public static final int THROW_TICKS = 28;
	public int pendingEv = 0;
	public static final int BEAT_TICKS = 70;

	// ----- 次の動き -----
	private static final int AF_BAND = 0;
	private static final int AF_TESTIMONY = 1;
	private static final int AF_NEXT = 2;
	private static final int AF_PICK = 3;
	private static final int AF_CONFESS = 4;
	private static final int AF_ESCAPE = 5;
	private static final int AF_FINISH = 7;

	// ----- 効果音の合図（view が afterTick で読む） -----
	public static final int SFX_BLIP = 1;
	public static final int SFX_PAGE = 2;
	public static final int SFX_CUTIN = 4;
	public static final int SFX_MISS = 8;
	public static final int SFX_FILE = 16;
	public static final int SFX_PRESS = 32;
	public static final int SFX_OVER = 64;
	public static final int SFX_BAND = 128;
	public static final int SFX_SELECT = 256;
	public static final int SFX_LINE = 512;
	public static final int SFX_CLEAR = 1024;
	public static final int SFX_CLOSE = 2048;

	public static final int LIFE_MAX = 5;
	public static final int BAND_TICKS = 72;
	public static final int PRESS_TICKS = 28;
	public static final int CUTIN_TICKS = 84;
	public static final int MISS_TICKS = 44;
	public static final int OVER_TICKS = 120;
	public static final int ESCAPE_TICKS = 110;
	/** OK をこの tick 数以上押し続けると証拠ファイルを開く。 */
	public static final int HOLD_TICKS = 16;

	private SplittableRandom rng;
	private CourtScript script;
	private List<Integer> evList;

	public int phase = P_DIALOGUE;
	public int timer = 0;
	public int t = 0;
	public int life = LIFE_MAX;
	/** 今の証言の番号（1〜3）。4 = 指名の場面。 */
	public int caseNo = 1;
	/** 今の証言の中の文（0 始まり）。 */
	public int stmt = 0;
	/** 見えている文字数（ひと文字ずつ）。 */
	public int chars = 0;
	public int fileIdx = 0;
	public int sel = 0;
	public int sfx = 0;
	public int shake = 0;
	public int flash = 0;
	/** 0 = 証拠の勝ち、1 = 犯人の指名。 */
	public int cutKind = 0;
	public int missReturn = AF_TESTIMONY;
	/** 直前に失ったライフの番号（0 始まり。ゲージの点滅用）。 */
	public int lostLife = -1;
	public int mistakes = 0;
	public int loops = 0;

	/** 引数の受け取り（証拠ファイルの説明文の組み立て用）。 */
	public String dish = "";
	public int clones = 0;
	public int seen = 0;
	public String gateLog = "";

	public String witKey = "";
	public String detKey = "detective_normal";
	/** 今しゃべっている人の立ち絵（無ければ空）。 */
	public String speakerKey = "";

	private List<CourtScript.Line> lines = List.of();
	private int lineIdx = 0;
	private int after = AF_BAND;
	private int prevInput = 0;
	private boolean okArmed = false;
	private int okHold = 0;
	/** 演出のばらつき（吹き出しの向きなど。seed から決まる）。 */
	public int variant = 0;
	private boolean done = false;
	private String result = "";

	@Override
	public void init(long seed, Map<String, String> args) {
		rng = new SplittableRandom(seed);
		String name = GameArgs.s(args, "name", "");
		String player = GameArgs.s(args, "player", "");
		String dish = GameArgs.s(args, "dish", "");
		this.dish = dish;
		this.clones = GameArgs.i(args, "clones", 0);
		this.seen = GameArgs.i(args, "seen", 0);
		this.gateLog = GameArgs.s(args, "log", "");
		script = CourtScript.load(CourtScript.vars(name, player, dish, this.clones, this.seen));
		evList = Evidence.parseList(GameArgs.s(args, "evidence", ""));
		int start = GameArgs.i(args, "start", 0);
		life = LIFE_MAX;
		if (start <= 0) {
			caseNo = 1;
			dialogue(script.prologue, AF_NEXT_FIRST);
		} else if (start > script.caseCount()) {
			startConclusion(false);
		} else {
			startCase(Math.max(1, start), false);
		}
	}

	/** 序幕のあと最初の証言へ（AF_NEXT は caseNo+1 へ進むので別扱い）。 */
	private static final int AF_NEXT_FIRST = 100;

	// ------------------------------------------------------------------ 進行

	private void runAfter(int a) {
		switch (a) {
			case AF_NEXT_FIRST -> startCase(1, true);
			case AF_BAND -> beginBand();
			case AF_TESTIMONY -> {
				phase = P_TESTIMONY;
				timer = 0;
			}
			case AF_NEXT -> {
				if (caseNo < script.caseCount()) startCase(caseNo + 1, true);
				else {
					phase = P_BEAT;
					timer = 0;
					speakerKey = "";
				}
			}
			case AF_FINISH -> {
				done = true;
				result = "solved;life=" + life;
			}
			case AF_CONFESS -> dialogue(script.confession, AF_ESCAPE);
			case AF_ESCAPE -> {
				phase = P_ESCAPE;
				timer = 0;
				shake = 20;
				sfx |= SFX_CLEAR;
			}
			default -> {
			}
		}
	}

	private void dialogue(List<CourtScript.Line> l, int afterAction) {
		if (l == null || l.isEmpty()) {
			runAfter(afterAction);
			return;
		}
		lines = l;
		lineIdx = 0;
		after = afterAction;
		phase = P_DIALOGUE;
		timer = 0;
		enterLine();
	}

	private void enterLine() {
		CourtScript.Line ln = lines.get(lineIdx);
		chars = 0;
		speakerKey = ln.portrait();
		if (!ln.portrait().isEmpty()) {
			if (ln.portrait().startsWith("detective")) detKey = ln.portrait();
			else witKey = ln.portrait();
		}
		if ((ln.fx() & CourtScript.FX_SHAKE) != 0) shake = 16;
		if ((ln.fx() & CourtScript.FX_FLASH) != 0) flash = 8;
		sfx |= SFX_LINE;
	}

	private void startCase(int n, boolean withIntro) {
		caseNo = n;
		stmt = 0;
		CourtScript.Case c = script.cases.get(n - 1);
		witKey = c.witnessPortrait;
		speakerKey = "";
		if (withIntro) dialogue(c.intro, AF_BAND);
		else beginBand();
	}

	private void beginBand() {
		variant = rng.nextInt(1000);
		phase = P_BAND;
		timer = 0;
		stmt = 0;
		chars = 0;
		sfx |= SFX_BAND;
	}

	private void startConclusion(boolean withIntro) {
		caseNo = script.caseCount() + 1;
		sel = 0;
		speakerKey = "";
		dialogue(script.conclusionIntro, AF_FINISH);
	}

	private CourtScript.Case cur() {
		return script.cases.get(Math.min(caseNo, script.caseCount()) - 1);
	}

	// ------------------------------------------------------------------ 公開（view 用）

	public CourtScript script() {
		return script;
	}

	public List<Integer> evidence() {
		return evList;
	}

	public CourtScript.Case currentCase() {
		return caseNo >= 1 && caseNo <= script.caseCount() ? cur() : null;
	}

	public CourtScript.Line line() {
		return phase == P_DIALOGUE && lineIdx < lines.size() ? lines.get(lineIdx) : null;
	}

	public int lineIndex() {
		return lineIdx;
	}

	public int lineCount() {
		return lines.size();
	}

	/** 今の証言（文）の全文。 */
	public String statement() {
		CourtScript.Case c = currentCase();
		return c == null || c.statements.isEmpty() ? "" : c.statements.get(Math.min(stmt, c.statements.size() - 1));
	}

	public int statementCount() {
		CourtScript.Case c = currentCase();
		return c == null ? 0 : c.statements.size();
	}

	/** 見えている部分の文字（ひと文字ずつ）。 */
	public String visible(String full) {
		return full.substring(0, Math.min(chars, full.length()));
	}

	public boolean typingDone(String full) {
		return chars >= full.length();
	}

	public int okHoldTicks() {
		return okArmed ? okHold : 0;
	}

	/** 候補が並ぶ画面を出す場面か（指名の前後。チビの白状の間は出さない）。 */
	public boolean pickScene() {
		return false;
	}

	/** 今は犯人の指名の場面か。 */
	public boolean inConclusion() {
		return caseNo > script.caseCount();
	}

	// ------------------------------------------------------------------ 1 tick

	@Override
	public void tick(int input) {
		if (done) return;
		t++;
		sfx = 0;
		if (shake > 0) shake--;
		if (flash > 0) flash--;
		int pressed = In.pressed(input, prevInput);
		prevInput = input;
		timer++;
		switch (phase) {
			case P_DIALOGUE -> tickDialogue(pressed);
			case P_BAND -> {
				if (timer >= BAND_TICKS) {
					phase = P_TESTIMONY;
					timer = 0;
					chars = 0;
					sfx |= SFX_PAGE;
				}
			}
			case P_TESTIMONY -> tickTestimony(input, pressed);
			case P_FILE -> tickFile(pressed);
			case P_PRESS_FX -> {
				if (timer >= PRESS_TICKS) {
					CourtScript.Case c = cur();
					List<CourtScript.Line> pl = stmt < c.press.size() ? c.press.get(stmt) : List.of();
					if (pl.isEmpty()) pl = List.of(script.commonPress.get(rng.nextInt(script.commonPress.size())));
					dialogue(pl, AF_TESTIMONY);
				}
			}
			case P_CUTIN -> {
				if (timer >= CUTIN_TICKS) {
					if (cutKind == 0) dialogue(cur().refute, AF_NEXT);
					else dialogue(script.conclusionOk, AF_CONFESS);
				}
			}
			case P_MISS -> {
				if (timer >= MISS_TICKS) {
					if (life <= 0) {
						phase = P_OVER;
						timer = 0;
						sfx |= SFX_OVER;
					} else {
						CourtScript.Case c = cur();
						List<CourtScript.Line> w = c.wrong;
						if (w.isEmpty()) w = List.of(script.commonWrong.get(rng.nextInt(script.commonWrong.size())));
						dialogue(w, AF_TESTIMONY);
					}
				}
			}
			case P_PICK -> tickPick(pressed);
			case P_THROW -> {
				if (timer >= THROW_TICKS) resolvePresent(pendingEv);
			}
			case P_BEAT -> {
				if (timer >= BEAT_TICKS) startConclusion(true);
			}
			case P_OVER -> {
				if (timer >= OVER_TICKS) {
					done = true;
					result = "over;case=" + Math.min(caseNo, script.caseCount());
				}
			}
			case P_ESCAPE -> {
				if (timer >= ESCAPE_TICKS) {
					done = true;
					result = "solved";
				}
			}
			default -> {
			}
		}
	}

	private void tickDialogue(int pressed) {
		CourtScript.Line ln = lines.get(lineIdx);
		if (chars < ln.text().length()) {
			chars++;
			if (chars % 3 == 1) sfx |= SFX_BLIP;
		}
		if (In.has(pressed, In.OK)) {
			if (chars < ln.text().length()) {
				chars = ln.text().length();
			} else if (lineIdx + 1 < lines.size()) {
				lineIdx++;
				enterLine();
			} else {
				int a = after;
				speakerKey = "";
				runAfter(a);
			}
		}
	}

	private void tickTestimony(int input, int pressed) {
		String full = statement();
		if (chars < full.length()) {
			chars++;
			if (chars % 3 == 1) sfx |= SFX_BLIP;
		}
		if (In.has(pressed, In.RIGHT)) {
			moveStatement(1);
			okArmed = false;
			return;
		}
		if (In.has(pressed, In.LEFT)) {
			moveStatement(-1);
			okArmed = false;
			return;
		}
		if (In.has(pressed, In.BACK)) {
			phase = P_PRESS_FX;
			timer = 0;
			okArmed = false;
			shake = 10;
			sfx |= SFX_PRESS;
			return;
		}
		if (In.has(pressed, In.SUB)) {
			openFile();
			okArmed = false;
			return;
		}
		// OK：短く押す = 次へ（離した時）、長押し = 証拠ファイル
		boolean okDown = In.has(input, In.OK);
		if (In.has(pressed, In.OK)) {
			okArmed = true;
			okHold = 0;
		}
		if (okArmed) {
			if (okDown) {
				okHold++;
				if (okHold >= HOLD_TICKS) {
					okArmed = false;
					openFile();
				}
			} else {
				okArmed = false;
				if (chars < full.length()) chars = full.length();
				else moveStatement(1);
			}
		}
	}

	private void moveStatement(int d) {
		int n = statementCount();
		if (n <= 0) return;
		int ns = stmt + d;
		if (ns >= n) {
			ns = 0;
			loops++;
		}
		if (ns < 0) ns = n - 1;
		stmt = ns;
		chars = 0;
		sfx |= SFX_PAGE;
	}

	private void openFile() {
		phase = P_FILE;
		timer = 0;
		fileIdx = Math.min(fileIdx, evList.size() - 1);
		sfx |= SFX_FILE;
	}

	private void tickFile(int pressed) {
		int n = evList.size();
		if (In.has(pressed, In.LEFT) || In.has(pressed, In.UP)) {
			fileIdx = (fileIdx + n - 1) % n;
			sfx |= SFX_SELECT;
		}
		if (In.has(pressed, In.RIGHT) || In.has(pressed, In.DOWN)) {
			fileIdx = (fileIdx + 1) % n;
			sfx |= SFX_SELECT;
		}
		if (In.has(pressed, In.BACK) || In.has(pressed, In.SUB)) {
			phase = P_TESTIMONY;
			timer = 0;
			sfx |= SFX_CLOSE;
			return;
		}
		if (In.has(pressed, In.OK)) present(evList.get(fileIdx));
	}

	/** 証拠をつきつける（今の証言に）。 */
	private void present(int ev) {
		pendingEv = ev;
		phase = P_THROW;
		timer = 0;
		sfx |= SFX_PRESS;
	}

	private void resolvePresent(int ev) {
		variant = rng.nextInt(1000);
		if (script.correct(caseNo, stmt + 1, ev)) {
			phase = P_CUTIN;
			timer = 0;
			cutKind = 0;
			shake = 28;
			flash = 10;
			sfx |= SFX_CUTIN;
		} else {
			miss(AF_TESTIMONY);
		}
	}

	private void miss(int returnTo) {
		variant = rng.nextInt(1000);
		life = Math.max(0, life - 1);
		lostLife = life;
		mistakes++;
		missReturn = returnTo;
		phase = P_MISS;
		timer = 0;
		shake = 20;
		sfx |= SFX_MISS;
	}

	private void tickPick(int pressed) {
		int n = script.candidateNames.size();
		if (In.has(pressed, In.LEFT)) {
			sel = (sel + n - 1) % n;
			sfx |= SFX_SELECT;
		}
		if (In.has(pressed, In.RIGHT)) {
			sel = (sel + 1) % n;
			sfx |= SFX_SELECT;
		}
		if (In.has(pressed, In.OK)) {
			if (script.correctCulprit(sel)) {
				phase = P_CUTIN;
				timer = 0;
				cutKind = 1;
				shake = 28;
				flash = 10;
				sfx |= SFX_CUTIN;
			} else {
				miss(AF_PICK);
			}
		}
	}

	// ------------------------------------------------------------------ GameSim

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
		long h = 1469598103934665603L;
		long[] v = {phase, timer, t, life, caseNo, stmt, chars, fileIdx, sel, lineIdx, shake, cutKind, loops, mistakes, okHold, variant, done ? 1 : 0};
		for (long x : v) h = (h ^ x) * 1099511628211L;
		return h;
	}
}
