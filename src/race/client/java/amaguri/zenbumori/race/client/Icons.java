package amaguri.zenbumori.race.client;

import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** アイテム枠の小さなドット絵（16×16）。1=ダッシュキノコ, 2=バナナ, 3=トゲボール。 */
final class Icons {
	private Icons() {}

	private static final String[] MUSHROOM = {
		"................",
		".....rrrrrr.....",
		"...rrwwrrrrrr...",
		"..rrwwwrrrrwwr..",
		".rrrwwrrrrrwwwr.",
		".rrrrrrrrrrrwwr.",
		"rrrwwrrrrrrrrrrR",
		"rrwwwwrrrrwwrrrR",
		"RrrwwrrrrrwwwrRR",
		".RRRRRRRRRRRRRR.",
		"....cccccccc....",
		"....ckcccckc....",
		"....ckcccckc....",
		"....cccccccc....",
		".....Cccccc.....",
		"......CCCC......",
	};
	private static final String[] BANANA = {
		"................",
		"...........bb...",
		"...........yb...",
		"..........yyy...",
		"..........yyY...",
		".........yyyY...",
		".........yyYY...",
		"........yyyY....",
		".......yyyYY....",
		"......yyyyY.....",
		"....yyyyYY......",
		"..yyyyyYY.......",
		".byyyYYY........",
		"..bYYY..........",
		"................",
		"................",
	};
	private static final String[] SPIKE = {
		".......s........",
		"..s....s....s...",
		"...s.mmmmm.s....",
		"....mmmmmmmm....",
		"...mmhmmmmmmm...",
		"..mmhhmmmmmmmm..",
		"ssmmhmmmmmmmmmss",
		"..mmmmmmmmmmMm..",
		"..mmmmmmmmmMMm..",
		"...mmmmmmmMMm...",
		"....mmmmmMMm....",
		"...s.mMMMMm.s...",
		"..s....s....s...",
		".......s........",
		"................",
		"................",
	};
	private static final Map<Character, Integer> PAL = Map.ofEntries(
		Map.entry('r', 0xFFE8323C), Map.entry('R', 0xFFA41E2A), Map.entry('w', 0xFFFFFFFF),
		Map.entry('c', 0xFFF6E6C8), Map.entry('C', 0xFFC8B494), Map.entry('k', 0xFF3A2A28),
		Map.entry('y', 0xFFFFE04A), Map.entry('Y', 0xFFD8A82A), Map.entry('b', 0xFF7A5A26),
		Map.entry('m', 0xFFB8285A), Map.entry('M', 0xFF7A1A3E), Map.entry('h', 0xFFFF8CB0), Map.entry('s', 0xFFE0E4F0));

	static void draw(GuiGraphicsExtractor g, int id, int x, int y, int px) {
		String[] a = id == 1 ? MUSHROOM : id == 2 ? BANANA : SPIKE;
		for (int j = 0; j < a.length; j++) {
			for (int i = 0; i < a[j].length(); i++) {
				Integer c = PAL.get(a[j].charAt(i));
				if (c != null) g.fill(x + i * px, y + j * px, x + (i + 1) * px, y + (j + 1) * px, c);
			}
		}
	}
}
