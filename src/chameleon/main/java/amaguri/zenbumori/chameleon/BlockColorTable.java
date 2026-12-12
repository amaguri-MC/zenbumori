package amaguri.zenbumori.chameleon;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * ブロックの平均色の表（agent/tasks/chameleon/gen_colors.py がバニラのテクスチャから作る）。
 * サーバーの判定とクライアントのスポイトが同じ表を使う（見た目どおりの色で判定する）。MC に依存しない。
 */
public final class BlockColorTable {
	public static final String PATH = "/data/zenbumori/chameleon/block_colors.json";
	private static Map<String, int[]> table;

	private BlockColorTable() {}

	private static synchronized Map<String, int[]> table() {
		if (table != null) return table;
		Map<String, int[]> m = new HashMap<>();
		try (InputStream in = BlockColorTable.class.getResourceAsStream(PATH)) {
			if (in != null) {
				JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
				for (Map.Entry<String, JsonElement> e : o.entrySet()) {
					JsonArray a = e.getValue().getAsJsonArray();
					m.put(e.getKey(), new int[] {a.get(0).getAsInt(), a.get(a.size() > 1 ? 1 : 0).getAsInt()});
				}
			}
		} catch (Exception ignored) {
			// 表が読めなくても落とさない（呼ぶ側が地図の色で代用する）
		}
		table = m;
		return m;
	}

	/** id は "minecraft:oak_planks" か "oak_planks"。top=true で上下の面。無ければ -1。 */
	public static int color(String id, boolean top) {
		if (id == null) return -1;
		String key = id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
		int[] c = table().get(key);
		return c == null ? -1 : c[top ? 1 : 0];
	}

	public static int size() {
		return table().size();
	}
}
