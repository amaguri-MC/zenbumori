package amaguri.zenbumori.mystery;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 法廷の台本（data/zenbumori/mystery/court.txt）の読み込みと、つきつけの正誤表。MC に依存しない純粋な Java。
 *
 * 書式（UTF-8、1 行 1 項目、# はコメント）：
 *   [common] [prologue] [case N] [conclusion] [culprit] … 節
 *   key: value                … 項目（同じ key を並べると複数行）
 *   台詞は  話者|立ち絵|本文   （話者 - は地の文、立ち絵が空なら変えない。本文の先頭に {shake} {flash} を付けると画面を揺らす・光る）
 *   {NAME} {PLAYER} {DISH} {CLONES} {SEEN} {EV1}〜{EV5} は読み込み時に置き換える。
 * 節ごとの項目は court.txt の先頭の説明を見る。
 */
public final class CourtScript {
	public static final int FX_SHAKE = 1;
	public static final int FX_FLASH = 2;
	public static final String RESOURCE = "/data/zenbumori/mystery/court.txt";

	/** 台詞 1 つ。portrait は立ち絵の名前（novel/<portrait>）。空なら前のまま。 */
	public record Line(String speaker, String portrait, String text, int fx) {}

	/** 証言 1 つ（法廷の 1 場面）。 */
	public static final class Case {
		public String title = "";
		public String witness = "";
		public String witnessPortrait = "";
		public final List<Line> intro = new ArrayList<>();
		public final List<String> statements = new ArrayList<>();
		/** 各証言の「ゆさぶる」台詞（index = 証言番号 - 1）。 */
		public final List<List<Line>> press = new ArrayList<>();
		public int weakStatement = 0;
		public int weakEvidence = 0;
		public final List<Line> refute = new ArrayList<>();
		public final List<Line> wrong = new ArrayList<>();
	}

	public final List<Line> prologue = new ArrayList<>();
	public final List<Case> cases = new ArrayList<>();
	public final List<Line> commonPress = new ArrayList<>();
	public final List<Line> commonWrong = new ArrayList<>();
	public final List<Line> conclusionIntro = new ArrayList<>();
	public final List<Line> conclusionWrong = new ArrayList<>();
	public final List<Line> conclusionOk = new ArrayList<>();
	public final List<String> candidateNames = new ArrayList<>();
	public final List<String> candidatePortraits = new ArrayList<>();
	/** 犯人の候補の番号（0 始まり）。 */
	public int answer = -1;
	public final List<Line> confession = new ArrayList<>();
	public String escapeText = "逃げたぞ！";

	private CourtScript() {}

	// ---------- 読み込み ----------

	/** 変数の Map を作る（null・空は既定値で補う）。 */
	public static Map<String, String> vars(String name, String player, String dish, int clones, int seen) {
		String n = name == null || name.isBlank() ? "タマコ" : name;
		String p = player == null || player.isBlank() ? "あなた" : player;
		int c = Evidence.clones(clones);
		int s = Evidence.seen(clones, seen);
		java.util.LinkedHashMap<String, String> m = new java.util.LinkedHashMap<>();
		m.put("NAME", n);
		m.put("PLAYER", p);
		m.put("DISH", Evidence.dish(dish));
		m.put("CLONES", String.valueOf(c));
		m.put("SEEN", String.valueOf(s));
		for (int i = 1; i <= Evidence.COUNT; i++) m.put("EV" + i, Evidence.name(i, dish));
		return m;
	}

	/** 同梱の台本を読む。 */
	public static CourtScript load(Map<String, String> vars) {
		try (InputStream in = CourtScript.class.getResourceAsStream(RESOURCE)) {
			if (in == null) throw new IllegalStateException("court script not found: " + RESOURCE);
			List<String> lines = new ArrayList<>();
			try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
				String l;
				while ((l = r.readLine()) != null) lines.add(l);
			}
			return parse(lines, vars);
		} catch (IOException e) {
			throw new IllegalStateException("cannot read court script", e);
		}
	}

	public static CourtScript parse(List<String> lines, Map<String, String> vars) {
		CourtScript s = new CourtScript();
		String sec = "";
		Case cur = null;
		for (String raw : lines) {
			String line = raw.strip();
			if (line.isEmpty() || line.startsWith("#")) continue;
			if (line.startsWith("[") && line.endsWith("]")) {
				sec = line.substring(1, line.length() - 1).trim();
				cur = null;
				if (sec.startsWith("case")) {
					cur = new Case();
					s.cases.add(cur);
				}
				continue;
			}
			int colon = line.indexOf(':');
			if (colon <= 0) continue;
			String key = line.substring(0, colon).trim();
			String val = subst(line.substring(colon + 1).trim(), vars);
			if (cur != null) {
				s.caseKey(cur, key, val);
				continue;
			}
			switch (sec) {
				case "common" -> {
					if (key.equals("press")) s.commonPress.add(line(val));
					else if (key.equals("wrong")) s.commonWrong.add(line(val));
				}
				case "prologue" -> {
					if (key.equals("line")) s.prologue.add(line(val));
				}
				case "conclusion" -> {
					switch (key) {
						case "intro" -> s.conclusionIntro.add(line(val));
						case "wrong" -> s.conclusionWrong.add(line(val));
						case "ok" -> s.conclusionOk.add(line(val));
						case "cand" -> {
							String[] p = val.split("\\|", -1);
							s.candidateNames.add(p[0].trim());
							s.candidatePortraits.add(p.length > 1 ? p[1].trim() : "");
						}
						case "answer" -> s.answer = parseInt(val, 1) - 1;
						default -> {
						}
					}
				}
				case "culprit" -> {
					if (key.equals("line")) s.confession.add(line(val));
					else if (key.equals("escape")) s.escapeText = val;
				}
				default -> {
				}
			}
		}
		return s;
	}

	private void caseKey(Case c, String key, String val) {
		switch (key) {
			case "title" -> c.title = val;
			case "witness" -> {
				String[] p = val.split("\\|", -1);
				c.witness = p[0].trim();
				c.witnessPortrait = p.length > 1 ? p[1].trim() : "";
			}
			case "intro" -> c.intro.add(line(val));
			case "s" -> {
				c.statements.add(val);
				c.press.add(new ArrayList<>());
			}
			case "weak" -> {
				String[] p = val.split("\\|", -1);
				c.weakStatement = parseInt(p[0], 0);
				c.weakEvidence = p.length > 1 ? parseInt(p[1], 0) : 0;
			}
			case "refute" -> c.refute.add(line(val));
			case "wrong" -> c.wrong.add(line(val));
			default -> {
				// p1, p2 … = 証言 N の「ゆさぶる」
				if (key.length() >= 2 && key.charAt(0) == 'p') {
					int n = parseInt(key.substring(1), 0);
					if (n >= 1) {
						while (c.press.size() < n) c.press.add(new ArrayList<>());
						c.press.get(n - 1).add(line(val));
					}
				}
			}
		}
	}

	private static int parseInt(String s, int def) {
		try {
			return Integer.parseInt(s.trim());
		} catch (NumberFormatException e) {
			return def;
		}
	}

	private static String subst(String s, Map<String, String> vars) {
		if (vars == null || s.indexOf('{') < 0) return s;
		for (Map.Entry<String, String> e : vars.entrySet()) s = s.replace("{" + e.getKey() + "}", e.getValue());
		return s;
	}

	/** 話者|立ち絵|本文 を台詞にする。 */
	static Line line(String v) {
		String[] p = v.split("\\|", 3);
		String speaker, portrait, text;
		if (p.length == 3) {
			speaker = p[0].trim();
			portrait = p[1].trim();
			text = p[2].trim();
		} else if (p.length == 2) {
			speaker = p[0].trim();
			portrait = "";
			text = p[1].trim();
		} else {
			speaker = "-";
			portrait = "";
			text = v.trim();
		}
		int fx = 0;
		boolean again = true;
		while (again) {
			again = false;
			if (text.startsWith("{shake}")) {
				fx |= FX_SHAKE;
				text = text.substring(7).stripLeading();
				again = true;
			} else if (text.startsWith("{flash}")) {
				fx |= FX_FLASH;
				text = text.substring(7).stripLeading();
				again = true;
			}
		}
		return new Line(speaker, portrait, text.replace("\\n", "\n"), fx);
	}

	// ---------- 正誤表 ----------

	/** caseNo・stmt は 1 始まり、ev は証拠番号 1〜5。この証言に、この証拠をつきつけるのが正解か。 */
	public boolean correct(int caseNo, int stmt, int ev) {
		if (caseNo < 1 || caseNo > cases.size()) return false;
		Case c = cases.get(caseNo - 1);
		return stmt == c.weakStatement && ev == c.weakEvidence && ev >= 1;
	}

	/** 結論：候補の番号（0 始まり）が犯人か。 */
	public boolean correctCulprit(int candidate) {
		return candidate == answer && answer >= 0;
	}

	public int caseCount() {
		return cases.size();
	}

	/** 台本の不備（無ければ空）。ゲームテストで確かめる。 */
	public String validate() {
		StringBuilder b = new StringBuilder();
		if (cases.size() != 3) b.append("cases=").append(cases.size()).append(' ');
		for (int i = 0; i < cases.size(); i++) {
			Case c = cases.get(i);
			if (c.statements.size() < 3) b.append("case").append(i + 1).append(" statements ");
			if (c.weakStatement < 1 || c.weakStatement > c.statements.size()) b.append("case").append(i + 1).append(" weak-stmt ");
			if (c.weakEvidence < 1 || c.weakEvidence > Evidence.COUNT) b.append("case").append(i + 1).append(" weak-ev ");
			if (c.refute.isEmpty()) b.append("case").append(i + 1).append(" refute ");
			if (c.witnessPortrait.isEmpty()) b.append("case").append(i + 1).append(" witness ");
		}
		if (candidateNames.size() != 5) b.append("cands=").append(candidateNames.size()).append(' ');
		if (answer < 0 || answer >= candidateNames.size()) b.append("answer ");
		if (confession.isEmpty()) b.append("confession ");
		if (commonWrong.isEmpty() || commonPress.isEmpty()) b.append("common ");
		return b.toString().trim();
	}
}
