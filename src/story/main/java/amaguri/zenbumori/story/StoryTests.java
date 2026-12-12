package amaguri.zenbumori.story;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** story のゲームテスト：台本パーサ（純粋関数）と、同梱の全台本が構文エラーを持たないこと。 */
public class StoryTests {
	private static void check(boolean cond, String msg) {
		if (!cond) throw new IllegalStateException("StoryTests: " + msg);
	}

	@GameTest
	public void parserBasics(GameTestHelper h) {
		NovelScripts.Script ok = NovelScripts.parse(String.join("\n",
			"# c", "@bg bg_farm", "@show left heroine_smile", "@sfx minecraft:entity.player.levelup 1.2", "@shake", "@flash", "@wait 20",
			"ノーリ: ようこそ！", "-: 風が吹いた。", "{NAME}: {PLAYER}、すき\\nだよ", "@choice A|B|C", "@if choice=1", "-: b", "@else", "-: x", "@endif",
			"@hide all", "@end", ""));
		check(ok.errors.isEmpty(), "valid script: " + ok.errors);
		check(ok.maxChoices == 3, "choice count");
		check(!NovelScripts.parse("@unknown 1\n").errors.isEmpty(), "unknown command");
		check(!NovelScripts.parse("@if choice=0\n-: a\n").errors.isEmpty(), "unclosed @if");
		check(!NovelScripts.parse("@endif\n").errors.isEmpty(), "stray @endif");
		check(!NovelScripts.parse("@show up heroine\n").errors.isEmpty(), "bad position");
		check(!NovelScripts.parse("@choice only\n").errors.isEmpty(), "single choice");
		check("タマコ、すき".equals(NovelScripts.subst("{NAME}、すき", java.util.Map.of("name", "タマコ"))), "subst");
		check(StoryInit.firstChoice("choices=2,0") == 2 && StoryInit.firstChoice("end") == -1, "firstChoice");
		h.succeed();
	}

	@GameTest
	public void allScriptsParse(GameTestHelper h) {
		List<String> ids = NovelScripts.allIds();
		for (String id : ids) {
			NovelScripts.Script sc = NovelScripts.load(id);
			check(sc.errors.isEmpty(), "script " + id + ": " + sc.errors);
		}
		h.succeed();
	}
}
