package amaguri.zenbumori.client.game;

import java.util.HashMap;
import java.util.Map;

/** サーバーの ScreenGames.encode と対の引数の読み取り（純粋 Java）。 */
public final class GameArgs {
	private GameArgs() {}

	public static Map<String, String> decode(String s) {
		Map<String, String> m = new HashMap<>();
		if (s == null) return m;
		for (String line : s.split("\n")) {
			int i = line.indexOf('=');
			if (i > 0) m.put(line.substring(0, i), line.substring(i + 1));
		}
		return m;
	}

	public static int i(Map<String, String> a, String k, int def) {
		try {
			return Integer.parseInt(a.getOrDefault(k, "").trim());
		} catch (NumberFormatException e) {
			return def;
		}
	}

	public static String s(Map<String, String> a, String k, String def) {
		String v = a.get(k);
		return v == null ? def : v;
	}
}
