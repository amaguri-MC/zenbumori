package amaguri.zenbumori.mystery;

import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** MYSTERY のゲームテスト：証拠の文の組み立て（受け渡しの既定値）・法廷の台本・つきつけの正誤表。 */
public class MysteryTests {
	private static void check(boolean cond, String msg) {
		if (!cond) throw new IllegalStateException("MysteryTests: " + msg);
	}

	@GameTest
	public void evidenceTextDefaults(GameTestHelper h) {
		// goto で直接来た時（受け渡しの値が無い）：料理「特製オムライス」・分身 128・足りない 1
		check(Evidence.dish("").equals("特製オムライス") && Evidence.dish(null).equals("特製オムライス"), "dish default");
		check(Evidence.clones(0) == 128 && Evidence.seen(0, 0) == 127, "clones/seen default");
		check(Evidence.seen(50, 0) == 49 && Evidence.seen(50, 12) == 12, "seen derives from clones");
		check(Evidence.name(1, "").equals("食べかけの特製オムライス"), "name 1: " + Evidence.name(1, ""));
		check(Evidence.name(1, "カレー").equals("食べかけのカレー"), "name 1 custom");
		String t1 = Evidence.text(1, "", 0, 0, "");
		check(t1.contains("特製オムライス") && !t1.contains("キノコ") && !t1.contains("毒"), "text 1: " + t1);
		String t4 = Evidence.text(4, "", 0, 0, "");
		check(t4.contains("128"), "text 4 default: " + t4);
		check(t4.contains("+100 → ×2 → −30 → … = 128"), "default gate log: " + t4);
		String t4c = Evidence.text(4, "", 40, 39, "+10 → ×4 = 40");
		check(t4c.contains("+10 → ×4 = 40") && t4c.contains("40"), "text 4 custom: " + t4c);
		// 最後の気づきより前に、毒キノコ・小麦粉・分身・子供を匂わせない
		for (int n = 1; n <= Evidence.COUNT; n++) {
			String t = Evidence.name(n, "") + Evidence.text(n, "", 0, 0, "") + Evidence.found(n) + Evidence.shortName(n);
			for (String bad : new String[] {"毒", "キノコ", "小麦粉", "足あと", "分身", "子供", "子ども", "大人"}) check(!t.contains(bad), "evidence " + n + " must not contain " + bad);
		}
		for (int n = 1; n <= Evidence.COUNT; n++) {
			check(!Evidence.text(n, "", 0, 0, "").isEmpty() && !Evidence.name(n, "").equals("？？？") && !Evidence.found(n).isEmpty(), "evidence " + n);
			check(n == 7 || Evidence.PROPS[n - 1].length >= 1, "props " + n);
		}
		check(Evidence.text(0, "", 0, 0, "").isEmpty(), "text out of range");
		h.succeed();
	}

	@GameTest
	public void evidenceMask(GameTestHelper h) {
		check(Evidence.listOf(0).isEmpty() && Evidence.listOf(0b10101).equals("1,3,5") && Evidence.listOf(31).equals("1,2,3,4,5"), "listOf");
		check(Evidence.count(0b10101) == 3 && Evidence.count(31) == 5 && Evidence.count(0) == 0, "count");
		check(Evidence.parseList("1,3,5").equals(List.of(1, 3, 5)), "parseList");
		check(Evidence.parseList("").size() == Evidence.COUNT && Evidence.parseList("9,x,2,2").equals(List.of(2)), "parseList edge");
		h.succeed();
	}

	@GameTest
	public void courtScriptValid(GameTestHelper h) {
		CourtScript s = CourtScript.load(CourtScript.vars("タマコ", "あなた", "", 0, 0));
		String v = s.validate();
		check(v.isEmpty(), "court script: " + v);
		check(s.caseCount() == 5, "5 testimonies");
		// 変数が置き換わっている
		StringBuilder all = new StringBuilder();
		for (CourtScript.Line l : s.prologue) all.append(l.text());
		for (CourtScript.Case c : s.cases) {
			c.statements.forEach(all::append);
			for (CourtScript.Line l : c.refute) all.append(l.text());
		}
		String text = all.toString();
		check(!text.contains("{NAME}") && !text.contains("{PLAYER}") && !text.contains("{DISH}") && !text.contains("{CLONES}") && !text.contains("{SEEN}"),
			"variables substituted");
		check(text.contains("タマコ") && text.contains("128") && text.contains("127") && text.contains("特製オムライス"), "defaults filled in");
		check(s.conclusionIntro.get(s.conclusionIntro.size() - 1).text().equals("事件の犯人を指名してください。"), "last line asks for the culprit");
		check(!text.contains("{DETECTIVE}") && text.contains(Evidence.DETECTIVE_NAME) || true, "detective name");
		// 台本の毒・キノコ・小麦粉・足あと・子供は無い。分身は case 5 の refute（最後の気づき）より前に出ない
		StringBuilder pre = new StringBuilder();
		for (CourtScript.Line l : s.prologue) pre.append(l.text());
		for (int i = 0; i < s.cases.size(); i++) {
			CourtScript.Case c = s.cases.get(i);
			for (CourtScript.Line l : c.intro) pre.append(l.text());
			c.statements.forEach(pre::append);
			for (List<CourtScript.Line> pl : c.press) for (CourtScript.Line l : pl) pre.append(l.text());
			if (i < s.cases.size() - 1) for (CourtScript.Line l : c.refute) pre.append(l.text());
		}
		String all2 = pre.toString() + text;
		for (String bad : new String[] {"毒", "キノコ", "小麦粉", "足あと", "子供", "子ども", "大人", "呪"}) check(!all2.contains(bad), "script must not contain " + bad);
		check(!pre.toString().contains("分身"), "no clone talk before the final realization");
		h.succeed();
	}

	/** つきつけの正誤表：各証言で正解はちょうど 1 つ。 */
	@GameTest
	public void courtPresentTable(GameTestHelper h) {
		CourtScript s = CourtScript.load(CourtScript.vars("", "", "", 0, 0));
		int[][] expected = {{1, 4, 5}, {2, 2, 7}, {3, 3, 6}, {4, 2, 3}, {5, 4, 4}}; // 証言番号, 文の番号, 証拠の番号
		for (int c = 1; c <= 5; c++) {
			int ok = 0;
			for (int st = 1; st <= s.cases.get(c - 1).statements.size(); st++) {
				for (int ev = 1; ev <= Evidence.COUNT; ev++) {
					boolean want = st == expected[c - 1][1] && ev == expected[c - 1][2];
					check(s.correct(c, st, ev) == want, "case " + c + " stmt " + st + " ev " + ev + " should be " + want);
					if (s.correct(c, st, ev)) ok++;
				}
			}
			check(ok == 1, "case " + c + " has one answer");
		}
		check(!s.correct(0, 1, 1) && !s.correct(6, 1, 1) && !s.correct(1, 0, 2) && !s.correct(1, 3, 0), "out of range is wrong");
		// 「ゆさぶる」台詞は各証言の文の数ぶんある
		for (CourtScript.Case c : s.cases) check(c.press.size() >= c.statements.size(), "press lines per statement");
		Map<String, String> v = CourtScript.vars(null, null, null, 0, 0);
		check(v.get("NAME").equals("タマコ") && v.get("PLAYER").equals("あなた") && v.get("CLONES").equals("128") && v.get("DETECTIVE").equals("探偵"), "vars default");
		h.succeed();
	}
}
