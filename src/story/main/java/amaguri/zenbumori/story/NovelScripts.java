package amaguri.zenbumori.story;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * ノベル台本の読み込みと構文解析（MC に依存しない純粋な Java）。
 * 書式は CONTRACT.md の「ノベル台本の書式」。台本は /assets/zenbumori/novel/&lt;id&gt;.txt（クラスパス）。
 */
public final class NovelScripts {
	public static final String PATH = "/assets/zenbumori/novel/";

	public static final int BG = 1, SHOW = 2, HIDE = 3, SFX = 4, SHAKE = 5, FLASH = 6, WAIT = 7, SAY = 8, NARR = 9,
		CHOICE = 10, IF = 11, ELSE = 12, ENDIF = 13, END = 14, HOWTO = 15;

	/** 1 命令。a,b: 文字列、n: 数値（WAIT の tick・IF/ELSE の飛び先・SHOW の位置 0〜2）、f: ピッチ、opts: 選択肢。 */
	public static final class Op {
		public final int kind;
		public final int line;
		public String a = "";
		public String b = "";
		public int n;
		public float f = 1f;
		public List<String> opts = List.of();
		/** IF の条件：キー・値・否定。 */
		public String key = "";
		public String val = "";
		public boolean neg;

		Op(int kind, int line) {
			this.kind = kind;
			this.line = line;
		}
	}

	public static final class Script {
		public final List<Op> ops = new ArrayList<>();
		public final List<String> errors = new ArrayList<>();
		/** 選択肢の最大個数（検査用）。 */
		public int maxChoices;
	}

	private NovelScripts() {}

	/** クラスパスから台本を読んで解析する。無ければ errors つきの短い台本を返す（落ちない）。 */
	public static Script load(String id) {
		String text = read(id);
		if (text == null) {
			Script s = new Script();
			s.errors.add("台本が見つからない: " + id);
			Op o = new Op(NARR, 0);
			o.a = "台本「" + id + "」が見つかりませんでした。";
			s.ops.add(o);
			Op e = new Op(END, 0);
			s.ops.add(e);
			return s;
		}
		return parse(text);
	}

	/** 台本の文字列（無ければ null）。 */
	public static String read(String id) {
		if (id == null || !id.matches("[A-Za-z0-9_]+")) return null;
		try (InputStream in = NovelScripts.class.getResourceAsStream(PATH + id + ".txt")) {
			if (in == null) return null;
			StringBuilder b = new StringBuilder();
			try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
				String line;
				while ((line = r.readLine()) != null) b.append(line).append('\n');
			}
			return b.toString();
		} catch (IOException e) {
			return null;
		}
	}

	/** 台本の文字列を命令列にする。誤りは errors に（行番号つき）。 */
	public static Script parse(String text) {
		Script sc = new Script();
		String[] lines = text.replace("\r", "").split("\n", -1);
		// 開いている @if/@else の番号
		List<Integer> stack = new ArrayList<>();
		for (int i = 0; i < lines.length; i++) {
			int ln = i + 1;
			String raw = lines[i];
			if (i == 0 && raw.startsWith("﻿")) raw = raw.substring(1);
			String line = raw.strip();
			if (line.isEmpty() || line.startsWith("#")) continue;
			if (line.startsWith("@")) {
				parseCommand(sc, line, ln, stack);
			} else {
				parseSay(sc, line, ln);
			}
		}
		for (int idx : stack) sc.errors.add("行" + sc.ops.get(idx).line + ": @if が閉じていない");
		return sc;
	}

	private static void parseSay(Script sc, String line, int ln) {
		int c = indexOfColon(line);
		if (c <= 0 || c > 12) {
			sc.errors.add("行" + ln + ": 台詞は「名前: 本文」の形（地の文は「-: 本文」）: " + line);
			return;
		}
		String name = line.substring(0, c).strip();
		String body = line.substring(c + 1).strip().replace("\\n", "\n");
		if (body.isEmpty()) {
			sc.errors.add("行" + ln + ": 本文が空");
			return;
		}
		if (body.split("\n", -1).length > 3) sc.errors.add("行" + ln + ": 本文が 3 行を超える");
		boolean narr = name.equals("-");
		Op o = new Op(narr ? NARR : SAY, ln);
		o.a = narr ? "" : name;
		o.b = body;
		sc.ops.add(o);
	}

	private static int indexOfColon(String s) {
		for (int i = 0; i < s.length(); i++) {
			char ch = s.charAt(i);
			if (ch == ':' || ch == '：') return i;
		}
		return -1;
	}

	private static void parseCommand(Script sc, String line, int ln, List<Integer> stack) {
		String[] t = line.split("\\s+", 2);
		String cmd = t[0];
		String rest = t.length > 1 ? t[1].strip() : "";
		String[] w = rest.isEmpty() ? new String[0] : rest.split("\\s+");
		switch (cmd) {
			case "@bg" -> {
				if (w.length != 1) {
					sc.errors.add("行" + ln + ": @bg <名前|none>");
					return;
				}
				Op o = new Op(BG, ln);
				o.a = w[0];
				sc.ops.add(o);
			}
			case "@show" -> {
				int pos = w.length == 2 ? posOf(w[0]) : -1;
				if (pos < 0) {
					sc.errors.add("行" + ln + ": @show <left|center|right> <立ち絵名>");
					return;
				}
				Op o = new Op(SHOW, ln);
				o.n = pos;
				o.a = w[1];
				sc.ops.add(o);
			}
			case "@hide" -> {
				int pos = w.length == 1 ? (w[0].equals("all") ? 3 : posOf(w[0])) : -1;
				if (pos < 0) {
					sc.errors.add("行" + ln + ": @hide <left|center|right|all>");
					return;
				}
				Op o = new Op(HIDE, ln);
				o.n = pos;
				sc.ops.add(o);
			}
			case "@sfx" -> {
				if (w.length < 1 || w.length > 2) {
					sc.errors.add("行" + ln + ": @sfx <id> [ピッチ]");
					return;
				}
				Op o = new Op(SFX, ln);
				o.a = w[0];
				if (w.length == 2) {
					try {
						o.f = Float.parseFloat(w[1]);
					} catch (NumberFormatException e) {
						sc.errors.add("行" + ln + ": ピッチが数でない");
						return;
					}
				}
				sc.ops.add(o);
			}
			case "@shake" -> sc.ops.add(new Op(SHAKE, ln));
			case "@flash" -> sc.ops.add(new Op(FLASH, ln));
			case "@wait" -> {
				Op o = new Op(WAIT, ln);
				try {
					o.n = Integer.parseInt(w.length == 1 ? w[0] : "x");
				} catch (NumberFormatException e) {
					sc.errors.add("行" + ln + ": @wait <tick>");
					return;
				}
				sc.ops.add(o);
			}
			case "@choice" -> {
				List<String> opts = new ArrayList<>();
				for (String s : rest.split("\\|")) if (!s.strip().isEmpty()) opts.add(s.strip());
				if (opts.size() < 2 || opts.size() > 5) {
					sc.errors.add("行" + ln + ": @choice は 2〜5 個を | で区切る");
					return;
				}
				Op o = new Op(CHOICE, ln);
				o.opts = List.copyOf(opts);
				sc.maxChoices = Math.max(sc.maxChoices, opts.size());
				sc.ops.add(o);
			}
			case "@if" -> {
				String cond = rest;
				boolean neg = false;
				int i = cond.indexOf("!=");
				String k;
				String v;
				if (i > 0) {
					neg = true;
					k = cond.substring(0, i).strip();
					v = cond.substring(i + 2).strip();
				} else {
					i = cond.indexOf('=');
					if (i <= 0) {
						sc.errors.add("行" + ln + ": @if <キー>=<値>");
						return;
					}
					k = cond.substring(0, i).strip();
					v = cond.substring(i + 1).strip();
				}
				Op o = new Op(IF, ln);
				o.key = k;
				o.val = v;
				o.neg = neg;
				stack.add(sc.ops.size());
				sc.ops.add(o);
			}
			case "@else" -> {
				if (stack.isEmpty() || sc.ops.get(stack.get(stack.size() - 1)).kind != IF) {
					sc.errors.add("行" + ln + ": @else に対応する @if が無い");
					return;
				}
				int ifIdx = stack.remove(stack.size() - 1);
				Op o = new Op(ELSE, ln);
				sc.ops.get(ifIdx).n = sc.ops.size() + 1; // 偽なら @else の次へ
				stack.add(sc.ops.size());
				sc.ops.add(o);
			}
			case "@endif" -> {
				if (stack.isEmpty()) {
					sc.errors.add("行" + ln + ": @endif に対応する @if が無い");
					return;
				}
				int open = stack.remove(stack.size() - 1);
				Op o = new Op(ENDIF, ln);
				sc.ops.get(open).n = sc.ops.size(); // IF は @endif へ、ELSE は @endif へ飛ぶ
				sc.ops.add(o);
			}
			case "@howto" -> {
				if (w.length != 1) {
					sc.errors.add("行" + ln + ": @howto <遊び方の名前>");
					return;
				}
				Op o = new Op(HOWTO, ln);
				o.a = w[0];
				sc.ops.add(o);
			}
			case "@end" -> sc.ops.add(new Op(END, ln));
			default -> sc.errors.add("行" + ln + ": 未知の命令 " + cmd);
		}
	}

	private static int posOf(String s) {
		return switch (s) {
			case "left" -> 0;
			case "center" -> 1;
			case "right" -> 2;
			default -> -1;
		};
	}

	/** クラスパスにある台本 ID を全部（フォルダ・jar のどちらでも。見つからなければ空）。 */
	public static List<String> allIds() {
		List<String> ids = new ArrayList<>();
		try {
			java.net.URL u = NovelScripts.class.getResource(PATH);
			if (u == null) return ids;
			if ("file".equals(u.getProtocol())) {
				java.io.File[] fs = new java.io.File(u.toURI()).listFiles();
				if (fs != null) for (java.io.File f : fs) addId(ids, f.getName());
			} else if ("jar".equals(u.getProtocol())) {
				java.net.JarURLConnection c = (java.net.JarURLConnection) u.openConnection();
				try (java.util.jar.JarFile jf = c.getJarFile()) {
					String prefix = PATH.substring(1);
					java.util.Enumeration<java.util.jar.JarEntry> en = jf.entries();
					while (en.hasMoreElements()) {
						String n = en.nextElement().getName();
						if (n.startsWith(prefix)) addId(ids, n.substring(prefix.length()));
					}
				}
			}
		} catch (Exception e) {
			// 見つからなくてよい
		}
		java.util.Collections.sort(ids);
		return ids;
	}

	private static void addId(List<String> ids, String file) {
		if (file.endsWith(".txt") && file.indexOf('/') < 0) ids.add(file.substring(0, file.length() - 4));
	}

	/** {NAME} {PLAYER} {変数} を置き換える（無い変数はそのまま）。 */
	public static String subst(String s, java.util.Map<String, String> vars) {
		if (s.indexOf('{') < 0) return s;
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < s.length(); ) {
			char c = s.charAt(i);
			if (c == '{') {
				int e = s.indexOf('}', i);
				if (e > i) {
					String k = s.substring(i + 1, e);
					String v = vars.get(k);
					if (v == null) v = vars.get(k.toLowerCase());
					if (v != null) {
						b.append(v);
						i = e + 1;
						continue;
					}
				}
			}
			b.append(c);
			i++;
		}
		return b.toString();
	}
}
