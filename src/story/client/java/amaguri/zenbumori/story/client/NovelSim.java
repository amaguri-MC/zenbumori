package amaguri.zenbumori.story.client;

import amaguri.zenbumori.client.game.GameArgs;
import amaguri.zenbumori.client.game.GameSim;
import amaguri.zenbumori.client.game.In;
import amaguri.zenbumori.story.NovelScripts;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * ノベルエンジンの中身（MC 非依存・決定的）。台本は args の script ID から NovelScripts.load で読む。
 * 操作：OK=進む（表示中は全文）、SUB=オート切替、SPECIAL=押している間スキップ、BACK=ログ、UP/DOWN=選択肢。
 */
public final class NovelSim implements GameSim {
	public static final int SLOTS = 3;
	/** 立ち絵のフェード（tick）。 */
	public static final int FADE_IN = 10;
	public static final int FADE_OUT = 8;
	public static final int BG_FADE = 16;
	public static final int SHAKE_TICKS = 18;
	public static final int FLASH_TICKS = 14;
	private static final int START_DELAY = 8;
	private static final int END_FADE = 24;

	/** 話者名 → 立ち絵のキャラ名（立ち絵ファイル名の前半）。 */
	private static final String[][] SPEAKERS = {
		{"{NAME}", "heroine"}, {"ノーリ", "shipper"}, {"ガラン", "merchant"}, {"シャロン", "detective"},
		{"ワトソン", "assistant"}, {"チビ", "chibi"}};

	public record LogEntry(String name, String text) {}

	private Map<String, String> vars = new HashMap<>();
	private NovelScripts.Script script;
	private int pc;
	private long tick;
	private int prevIn;
	private boolean done;
	private int endTimer = -1;
	private final List<Integer> choices = new ArrayList<>();
	private int lastChoice = -1;

	// 背景
	private String bg = "none";
	private String prevBg = "none";
	private int bgAge = BG_FADE;
	// 立ち絵（slot ごと）
	private final String[] slotName = new String[SLOTS];
	private final int[] slotAge = new int[SLOTS];
	private final String[] oldName = new String[SLOTS];
	private final int[] oldAge = new int[SLOTS];
	// 演出
	private int shakeT;
	private int flashT;
	private final List<String> pendingSfx = new ArrayList<>();
	private final List<Float> pendingPitch = new ArrayList<>();
	private int sfxCount;

	// 本文
	private static final int M_RUN = 0, M_TEXT = 1, M_WAIT = 2, M_CHOICE = 3, M_PICKED = 4, M_HOWTO = 5;
	private String howto = "";
	private int howtoT;
	private int mode = M_RUN;
	private String speaker = "";
	private String speakerRaw = "";
	private String text = "";
	private int textLen;
	private int shown;
	private int pause;
	private int acc;
	private int fullAge;
	private int waitT;
	// 選択肢
	private List<String> options = List.of();
	private int cursor;
	private int pickedT;
	private int cursorAnim;
	// UI
	private boolean auto;
	private boolean skipHeld;
	private boolean logOpen;
	private int logScroll;
	private final List<LogEntry> log = new ArrayList<>();

	@Override
	public void init(long seed, Map<String, String> args) {
		vars = new HashMap<>(args);
		vars.putIfAbsent("name", "タマコ");
		vars.putIfAbsent("player", "あなた");
		if (vars.get("name").isBlank()) vars.put("name", "タマコ");
		if (vars.get("player").isBlank()) vars.put("player", "あなた");
		script = NovelScripts.load(GameArgs.s(args, "script", ""));
		for (int i = 0; i < SLOTS; i++) {
			slotName[i] = null;
			oldName[i] = null;
		}
	}

	@Override
	public void tick(int in) {
		int pressed = In.pressed(in, prevIn);
		prevIn = in;
		tick++;
		advanceAnims();
		if (done) return;
		if (endTimer >= 0) {
			if (--endTimer < 0) done = true;
			return;
		}
		if (tick <= START_DELAY) return;

		if (In.has(pressed, In.BACK)) {
			logOpen = !logOpen;
			logScroll = 0;
			return;
		}
		if (logOpen) {
			if (In.has(pressed, In.UP)) logScroll = Math.min(logScroll + 1, Math.max(0, log.size() - 1));
			if (In.has(pressed, In.DOWN)) logScroll = Math.max(0, logScroll - 1);
			if (In.has(pressed, In.OK) || In.has(pressed, In.BACK)) logOpen = false;
			return;
		}
		if (In.has(pressed, In.SUB)) auto = !auto;
		skipHeld = In.has(in, In.SPECIAL);

		switch (mode) {
			case M_TEXT -> tickText(pressed);
			case M_WAIT -> {
				waitT -= skipHeld ? 4 : 1;
				if (waitT <= 0) mode = M_RUN; // 間（ツッコミ時間）は OK では飛ばせない。SKIP 中だけ速い
			}
			case M_HOWTO -> {
				howtoT++;
				if (howtoT >= 10 && In.has(pressed, In.OK)) {
					mode = M_RUN;
					howto = "";
				}
			}
			case M_CHOICE -> tickChoice(pressed);
			case M_PICKED -> {
				if (--pickedT <= 0) mode = M_RUN;
			}
			default -> {}
		}
		if (mode == M_RUN) runOps();
	}

	private void advanceAnims() {
		if (bgAge < BG_FADE) bgAge++;
		for (int i = 0; i < SLOTS; i++) {
			if (slotAge[i] < FADE_IN) slotAge[i]++;
			if (oldName[i] != null && ++oldAge[i] >= FADE_OUT) oldName[i] = null;
		}
		if (shakeT > 0) shakeT--;
		if (flashT > 0) flashT--;
		cursorAnim++;
	}

	private void tickText(int pressed) {
		boolean full = shown >= textLen;
		if (!full) {
			if (In.has(pressed, In.OK) || skipHeld) {
				shown = textLen;
				fullAge = 0;
				return;
			}
			if (pause > 0) {
				pause--;
				return;
			}
			acc += 3;
			int step = acc / 2;
			acc %= 2;
			int before = shown;
			shown = Math.min(textLen, shown + step);
			int[] cps = codePointsAt(before, shown);
			for (int cp : cps) if (cp == '。' || cp == '！' || cp == '？' || cp == '…' || cp == '、') pause = Math.max(pause, cp == '、' ? 3 : 6);
			if (shown >= textLen) fullAge = 0;
			return;
		}
		fullAge++;
		if (In.has(pressed, In.OK)) {
			mode = M_RUN;
		} else if (skipHeld && fullAge >= 2) {
			mode = M_RUN;
		} else if (auto && fullAge >= 36 + textLen) {
			mode = M_RUN;
		}
	}

	private int[] codePointsAt(int from, int to) {
		// text から改行を除いた並びの from〜to 番目
		int[] out = new int[Math.max(0, to - from)];
		int n = 0;
		int idx = 0;
		for (int i = 0; i < text.length() && idx < to; ) {
			int cp = text.codePointAt(i);
			i += Character.charCount(cp);
			if (cp == '\n') continue;
			if (idx >= from && n < out.length) out[n++] = cp;
			idx++;
		}
		return out;
	}

	private void tickChoice(int pressed) {
		if (In.has(pressed, In.UP)) cursor = (cursor + options.size() - 1) % options.size();
		if (In.has(pressed, In.DOWN)) cursor = (cursor + 1) % options.size();
		if (In.has(pressed, In.OK)) {
			choices.add(cursor);
			lastChoice = cursor;
			log.add(new LogEntry("", "▶ " + options.get(cursor)));
			mode = M_PICKED;
			pickedT = 14;
			cursorAnim = 0;
		}
	}

	private void runOps() {
		int guard = 0;
		while (mode == M_RUN && guard++ < 10000) {
			if (pc >= script.ops.size()) {
				finish();
				return;
			}
			NovelScripts.Op o = script.ops.get(pc++);
			switch (o.kind) {
				case NovelScripts.BG -> {
					if (!o.a.equals(bg)) {
						prevBg = bg;
						bg = o.a;
						bgAge = skipHeld ? BG_FADE : 0;
					}
				}
				case NovelScripts.SHOW -> {
					int s = o.n;
					if (slotName[s] != null && !slotName[s].equals(o.a)) {
						oldName[s] = slotName[s];
						oldAge[s] = 0;
					}
					if (!o.a.equals(slotName[s])) {
						slotName[s] = o.a;
						slotAge[s] = skipHeld ? FADE_IN : 0;
					}
				}
				case NovelScripts.HIDE -> {
					for (int s = 0; s < SLOTS; s++) {
						if ((o.n == 3 || o.n == s) && slotName[s] != null) {
							oldName[s] = slotName[s];
							oldAge[s] = 0;
							slotName[s] = null;
						}
					}
				}
				case NovelScripts.SFX -> {
					if (!skipHeld) {
						pendingSfx.add(o.a);
						pendingPitch.add(o.f);
						sfxCount++;
					}
				}
				case NovelScripts.HOWTO -> {
					howto = o.a;
					howtoT = 0;
					mode = M_HOWTO;
				}
				case NovelScripts.SHAKE -> shakeT = SHAKE_TICKS;
				case NovelScripts.FLASH -> flashT = FLASH_TICKS;
				case NovelScripts.WAIT -> {
					waitT = o.n;
					mode = M_WAIT;
				}
				case NovelScripts.SAY, NovelScripts.NARR -> {
					speakerRaw = o.kind == NovelScripts.NARR ? "" : o.a;
					speaker = NovelScripts.subst(speakerRaw, vars);
					text = NovelScripts.subst(o.b, vars);
					textLen = countChars(text);
					shown = 0;
					acc = 0;
					pause = 0;
					fullAge = 0;
					mode = M_TEXT;
					log.add(new LogEntry(speaker, text));
					if (log.size() > 300) log.remove(0);
				}
				case NovelScripts.CHOICE -> {
					List<String> sub = new ArrayList<>();
					for (String s : o.opts) sub.add(NovelScripts.subst(s, vars));
					options = sub;
					cursor = 0;
					cursorAnim = 0;
					mode = M_CHOICE;
				}
				case NovelScripts.IF -> {
					if (!cond(o)) pc = o.n;
				}
				case NovelScripts.ELSE -> pc = o.n;
				case NovelScripts.END -> {
					finish();
					return;
				}
				default -> {}
			}
		}
	}

	private boolean cond(NovelScripts.Op o) {
		String cur;
		if (o.key.equals("choice")) cur = String.valueOf(lastChoice);
		else cur = vars.getOrDefault(o.key, "");
		boolean eq = cur.equals(o.val);
		return o.neg ? !eq : eq;
	}

	private void finish() {
		if (endTimer < 0 && !done) {
			endTimer = END_FADE;
			mode = M_RUN;
		}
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
		if (choices.isEmpty()) return "end";
		StringBuilder b = new StringBuilder("choices=");
		for (int i = 0; i < choices.size(); i++) {
			if (i > 0) b.append(',');
			b.append(choices.get(i));
		}
		return b.toString();
	}

	@Override
	public long stateHash() {
		long h = 1125899906842597L;
		h = h * 31 + pc;
		h = h * 31 + tick;
		h = h * 31 + shown;
		h = h * 31 + mode;
		h = h * 31 + cursor;
		h = h * 31 + lastChoice;
		h = h * 31 + choices.size();
		h = h * 31 + (auto ? 1 : 0) + (logOpen ? 2 : 0);
		return h;
	}

	// ---------- 見た目が読む ----------

	public long tickCount() { return tick; }
	public boolean ending() { return endTimer >= 0 || done; }
	/** 0〜1：終わりの暗転。 */
	public float endFade() { return endTimer < 0 ? (done ? 1f : 0f) : 1f - endTimer / (float) END_FADE; }
	public String bg() { return bg; }
	public String prevBg() { return prevBg; }
	public float bgFade() { return Math.min(1f, bgAge / (float) BG_FADE); }
	public String slotName(int s) { return slotName[s]; }
	public float slotAlpha(int s) { return Math.min(1f, slotAge[s] / (float) FADE_IN); }
	public String oldSlotName(int s) { return oldName[s]; }
	public float oldSlotAlpha(int s) { return 1f - Math.min(1f, oldAge[s] / (float) FADE_OUT); }
	public int shake() { return shakeT; }
	public float flash() { return flashT / (float) FLASH_TICKS; }
	public boolean typing() { return mode == M_TEXT; }
	public boolean choosing() { return mode == M_CHOICE || mode == M_PICKED; }
	public boolean picked() { return mode == M_PICKED; }
	public String speaker() { return speaker; }
	public String text() { return text; }
	public int shown() { return shown; }
	public int textLen() { return textLen; }
	public boolean pageEnd() { return mode == M_TEXT && shown >= textLen; }
	public int fullAge() { return fullAge; }
	public List<String> options() { return options; }
	public int cursor() { return cursor; }
	public int cursorAnim() { return cursorAnim; }
	public int pickedTicks() { return pickedT; }
	public boolean auto() { return auto; }
	public boolean skipping() { return skipHeld; }
	public boolean logOpen() { return logOpen; }
	public int logScroll() { return logScroll; }
	public List<LogEntry> log() { return log; }
	/** 遊び方画面の名前（出ていなければ空）。 */
	public String howto() { return howto; }
	public int howtoTicks() { return howtoT; }
	public String name() { return vars.get("name"); }
	public int sfxCount() { return sfxCount; }

	/** 鳴らす効果音を取り出す（View の afterTick が呼ぶ）。id, ピッチの順。 */
	public List<Object[]> drainSfx() {
		List<Object[]> out = new ArrayList<>();
		for (int i = 0; i < pendingSfx.size(); i++) out.add(new Object[] {pendingSfx.get(i), pendingPitch.get(i)});
		pendingSfx.clear();
		pendingPitch.clear();
		return out;
	}

	/** 今の話者の立ち絵キャラ名（不明なら null）。 */
	public String speakerChar() {
		if (speakerRaw.isEmpty()) return null;
		for (String[] p : SPEAKERS) if (p[0].equals(speakerRaw) || p[0].equals(speaker)) return p[1];
		return null;
	}

	/** 立ち絵 slot を暗くするか（話者がそこにいて、別の人のとき暗くする）。 */
	public boolean dim(int s) {
		if (slotName[s] == null || mode != M_TEXT && mode != M_WAIT) return false;
		String sc = speakerChar();
		if (sc == null) return false;
		boolean present = false;
		for (int i = 0; i < SLOTS; i++) if (slotName[i] != null && slotName[i].startsWith(sc + "_")) present = true;
		if (!present) return false;
		return !slotName[s].startsWith(sc + "_");
	}
}
