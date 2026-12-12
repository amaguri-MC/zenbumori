package amaguri.zenbumori;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;

/** 中核のゲームテスト：地点がそろっているか・地形ファイルのブロック名が全部読めるか。 */
public class CoreTests {
	/** 各担当が使う地点（CONTRACT.md の地点表と同じ）。 */
	public static final List<String> REQUIRED_POINTS = List.of(
		"farm.spawn", "farm.shipping_box", "farm.shipper", "farm.suika_table", "farm.coop", "farm.egg", "farm.incubator", "farm.watch", "farm.merchant",
		"arena.spawn", "arena.boss",
		"mansion.spawn", "mansion.hide_room", "mansion.gates_start", "mansion.gates_end", "mansion.final_door", "mansion.final_spawn", "mansion.body",
		"mansion.detective", "mansion.assistant", "mansion.shipper", "mansion.merchant", "mansion.clones",
		"track.start", "track.goal", "track.watch");
	public static final List<String> REQUIRED_LISTS = List.of(
		"farm.fields", "arena.cover", "mansion.keys", "mansion.boxes", "mansion.hide_spots", "mansion.checkpoints", "mansion.ghost_path", "mansion.gates", "mansion.evidence", "track.path", "track.items", "track.grid");

	private static void check(boolean cond, String msg) {
		if (!cond) throw new IllegalStateException("CoreTests: " + msg);
	}

	@GameTest
	public void argsRoundTrip(GameTestHelper h) {
		Map<String, String> m = ScreenGames.decode(ScreenGames.encode(Map.of("a", "1", "name", "タマ子")));
		check("1".equals(m.get("a")) && "タマ子".equals(m.get("name")), "encode/decode");
		check(Chapter.INTRO.next() == Chapter.FARM && Chapter.END.next() == Chapter.END, "chapter order");
		h.succeed();
	}

	@GameTest
	public void pointsPresent(GameTestHelper h) {
		if (Stage.class.getResource("/data/zenbumori/stage/farm_points.json") == null) {
			h.succeed(); // map 担当の統合前（担当ブランチの CI）は調べない
			return;
		}
		StringBuilder missing = new StringBuilder();
		for (String p : REQUIRED_POINTS) if (!Stage.hasPoint(p)) missing.append(p).append(' ');
		for (String p : REQUIRED_LISTS) if (Stage.points(p).isEmpty()) missing.append(p).append("[] ");
		check(missing.isEmpty(), "missing points: " + missing);
		h.succeed();
	}

	@GameTest
	public void stageFilesParse(GameTestHelper h) {
		if (Stage.class.getResource("/data/zenbumori/stage/farm.txt") == null) {
			h.succeed();
			return;
		}
		StringBuilder bad = new StringBuilder();
		for (String area : Stage.AREA_ORDER) {
			InputStream in = Stage.class.getResourceAsStream("/data/zenbumori/stage/" + area + ".txt");
			if (in == null) {
				bad.append(area).append(":missing ");
				continue;
			}
			try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
				String line;
				while ((line = r.readLine()) != null) {
					if (!line.startsWith("P ")) continue;
					String state = line.split("\\s+", 3)[2];
					try {
						BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, state.trim(), false);
					} catch (Exception e) {
						bad.append(area).append(':').append(state).append(' ');
					}
				}
			} catch (Exception e) {
				bad.append(area).append(":read ");
			}
		}
		check(bad.isEmpty(), "bad stage blocks: " + bad);
		h.succeed();
	}

	/** 全アイテムの名前が日本語で出るか（lang に item./block. のキーがある、または名前の部品を持つ）。 */
	@GameTest
	public void itemNamesJapanese(GameTestHelper h) {
		java.util.Map<String, String> lang = new java.util.HashMap<>();
		try (InputStream in = Stage.class.getResourceAsStream("/assets/zenbumori/lang/ja_jp.json")) {
			if (in != null) {
				com.google.gson.JsonObject o = com.google.gson.JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
				for (var e : o.entrySet()) lang.put(e.getKey(), e.getValue().getAsString());
			}
		} catch (Exception ignored) {
		}
		StringBuilder missing = new StringBuilder();
		for (var item : BuiltInRegistries.ITEM) {
			var key = BuiltInRegistries.ITEM.getKey(item);
			if (!key.getNamespace().equals(Zenbumori.MOD_ID)) continue;
			String a = "item.zenbumori." + key.getPath(), b = "block.zenbumori." + key.getPath();
			var stack = new net.minecraft.world.item.ItemStack(item);
			boolean ok = lang.containsKey(a) || lang.containsKey(b) || stack.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
			var nm = stack.get(net.minecraft.core.component.DataComponents.ITEM_NAME);
			if (nm != null) {
				if (nm.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc) ok |= lang.containsKey(tc.getKey());
				else ok = true; // 日本語の文字で直接つけた名前
			}
			if (!ok) missing.append(key.getPath()).append(' ');
		}
		check(missing.isEmpty(), "items without Japanese name: " + missing);
		h.succeed();
	}
}
