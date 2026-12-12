package amaguri.zenbumori;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 舞台（専用ディメンション zenbumori:stage、空っぽの世界）。
 * エリアごとに原点があり、地形は data/zenbumori/stage/<area>.txt を MOD が置く（map 担当が作る）。
 * 地点は data/zenbumori/stage/<area>_points.json（エリア原点からの相対座標）。名前は「エリア.名前」。
 */
public final class Stage {
	public static final ResourceKey<Level> DIM = ResourceKey.create(Registries.DIMENSION, Zenbumori.id("stage"));

	/** エリア名と原点（ブロック座標）。地面の高さは y=64。 */
	public static final Map<String, BlockPos> AREAS = Map.of(
		"farm", new BlockPos(0, 64, 0),
		"arena", new BlockPos(1000, 64, 0),
		"mansion", new BlockPos(2000, 64, 0),
		"track", new BlockPos(3000, 64, 0));
	public static final List<String> AREA_ORDER = List.of("farm", "arena", "mansion", "track");

	/** 地点。pos は絶対座標、yaw は向き（度）。 */
	public record Point(Vec3 pos, float yaw) {
		public BlockPos block() {
			return BlockPos.containing(pos);
		}
	}

	private static final Map<String, Point> POINTS = new HashMap<>();
	private static final Map<String, List<Point>> POINT_LISTS = new HashMap<>();
	private static final Deque<Job> JOBS = new ArrayDeque<>();
	private static Runnable onAllBuilt = null;
	/** 1 tick に置くブロックの上限。 */
	private static final int OPS_PER_TICK = 40000;

	private Stage() {}

	static void init() {
		loadPoints();
		ServerTickEvents.END_SERVER_TICK.register(Stage::tick);
	}

	public static ServerLevel level(MinecraftServer s) {
		return s.getLevel(DIM);
	}

	public static BlockPos origin(String area) {
		return AREAS.get(area);
	}

	// ---------- 地点 ----------

	/** 地点（無ければ例外。名前の一覧は CONTRACT.md）。 */
	public static Point point(String name) {
		Point p = POINTS.get(name);
		if (p != null) return p;
		// 地点が無い（map 統合前など）：エリア原点の少し上で代用する
		String area = name.contains(".") ? name.substring(0, name.indexOf('.')) : "farm";
		BlockPos o = AREAS.getOrDefault(area, AREAS.get("farm"));
		if (WARNED.add(name)) Zenbumori.LOGGER.warn("unknown stage point {} (using area origin)", name);
		return new Point(new Vec3(o.getX() + 0.5, o.getY() + 1, o.getZ() + 0.5), 0f);
	}

	private static final java.util.Set<String> WARNED = new java.util.HashSet<>();

	public static boolean hasPoint(String name) {
		return POINTS.containsKey(name);
	}

	/** 複数の地点（json で配列の配列にしたもの。例 "mansion.keys"）。無ければ空。 */
	public static List<Point> points(String name) {
		return POINT_LISTS.getOrDefault(name, List.of());
	}

	/** プレイヤーを地点へ（ステージのディメンションへ移す）。 */
	public static void tp(ServerPlayer p, String point) {
		Point pt = point(point);
		tp(p, pt.pos(), pt.yaw());
	}

	public static void tp(ServerPlayer p, Vec3 pos, float yaw) {
		ServerLevel lv = level(p.level().getServer());
		p.teleportTo(lv, pos.x, pos.y, pos.z, Set.<Relative>of(), yaw, 0.0f, true);
		p.setDeltaMovement(Vec3.ZERO);
		p.resetFallDistance();
	}

	/** 全員を地点へ。複数人は横に1.2ブロックずつずらす。 */
	public static void tpAll(MinecraftServer s, String point) {
		Point pt = point(point);
		int i = 0;
		for (ServerPlayer p : Director.party(s)) {
			double off = (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * 1.2;
			double rad = Math.toRadians(pt.yaw());
			// 向きに対して横方向へずらす
			Vec3 side = new Vec3(Math.cos(rad), 0, Math.sin(rad)).scale(off);
			tp(p, pt.pos().add(side), pt.yaw());
			i++;
		}
	}

	private static void loadPoints() {
		POINTS.clear();
		POINT_LISTS.clear();
		for (String area : AREA_ORDER) {
			InputStream in = Stage.class.getResourceAsStream("/data/zenbumori/stage/" + area + "_points.json");
			if (in == null) {
				Zenbumori.LOGGER.warn("no points for area {}", area);
				continue;
			}
			BlockPos o = AREAS.get(area);
			try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
				JsonObject obj = JsonParser.parseReader(r).getAsJsonObject();
				for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
					String name = area + "." + e.getKey();
					JsonArray a = e.getValue().getAsJsonArray();
					if (a.size() > 0 && a.get(0).isJsonArray()) {
						List<Point> list = new ArrayList<>();
						for (JsonElement el : a) list.add(toPoint(o, el.getAsJsonArray()));
						POINT_LISTS.put(name, list);
					} else {
						POINTS.put(name, toPoint(o, a));
					}
				}
			} catch (Exception ex) {
				Zenbumori.LOGGER.error("bad points file for {}", area, ex);
			}
		}
		Zenbumori.LOGGER.info("stage points: {} single, {} lists", POINTS.size(), POINT_LISTS.size());
	}

	private static Point toPoint(BlockPos o, JsonArray a) {
		double x = a.get(0).getAsDouble(), y = a.get(1).getAsDouble(), z = a.get(2).getAsDouble();
		float yaw = a.size() > 3 ? a.get(3).getAsFloat() : 0f;
		return new Point(new Vec3(o.getX() + x, o.getY() + y, o.getZ() + z), yaw);
	}

	// ---------- 建設 ----------

	public static boolean isBuilt(MinecraftServer s) {
		return ZenbuState.get(s).built;
	}

	public static boolean isBuilding() {
		return !JOBS.isEmpty();
	}

	/** 全エリアを建て直す（終わったら done を呼ぶ）。 */
	public static void buildAll(MinecraftServer s, Runnable done) {
		ZenbuState st = ZenbuState.get(s);
		st.built = false;
		st.setDirty();
		for (String a : AREA_ORDER) queue(a);
		onAllBuilt = () -> {
			ZenbuState st2 = ZenbuState.get(s);
			st2.built = true;
			st2.setDirty();
			if (done != null) done.run();
		};
	}

	/** 1エリアだけ建て直す（リトライで壊れた所を戻す等）。 */
	public static void rebuild(String area) {
		queue(area);
	}

	private static void queue(String area) {
		InputStream in = Stage.class.getResourceAsStream("/data/zenbumori/stage/" + area + ".txt");
		if (in == null) {
			// 地形ファイルが無い（map 統合前）：原点に 64×64 の仮の床を置く
			Zenbumori.LOGGER.warn("no stage file for area {} (placing a test floor)", area);
			JOBS.add(new Job(area, AREAS.get(area), List.of("P 1 minecraft:smooth_stone", "F -32 -1 -32 31 -1 31 1")));
			return;
		}
		try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
			List<String> lines = new ArrayList<>();
			String line;
			while ((line = r.readLine()) != null) {
				line = line.strip();
				if (!line.isEmpty() && !line.startsWith("#")) lines.add(line);
			}
			JOBS.add(new Job(area, AREAS.get(area), lines));
		} catch (Exception e) {
			Zenbumori.LOGGER.error("cannot read stage {}", area, e);
		}
	}

	private static void tick(MinecraftServer s) {
		if (JOBS.isEmpty()) return;
		ServerLevel lv = level(s);
		if (lv == null) return;
		int budget = OPS_PER_TICK;
		while (budget > 0 && !JOBS.isEmpty()) {
			Job j = JOBS.peek();
			budget = j.run(lv, budget);
			if (j.done()) {
				Zenbumori.LOGGER.info("stage area {} built", j.area);
				JOBS.poll();
			}
		}
		if (JOBS.isEmpty() && onAllBuilt != null) {
			Runnable r = onAllBuilt;
			onAllBuilt = null;
			r.run();
		}
	}

	/**
	 * 1エリアの建設。書式（1行1命令、座標はエリア原点からの相対）：
	 * BOX x1 y1 z1 x2 y2 z2   … 最初に空気で消す範囲（1回だけ・先頭）
	 * P i blockstate           … パレット（例 P 3 minecraft:oak_stairs[facing=east]）
	 * F x1 y1 z1 x2 y2 z2 i    … 箱で埋める（両端含む）
	 * B x y z i                … 1ブロック
	 */
	private static final class Job {
		final String area;
		final BlockPos o;
		final List<String> lines;
		final Map<Integer, BlockState> palette = new HashMap<>();
		int line = 0;
		// 進行中の箱
		int[] box = null;
		BlockState boxState = null;
		int cx, cy, cz;

		Job(String area, BlockPos o, List<String> lines) {
			this.area = area;
			this.o = o;
			this.lines = lines;
		}

		boolean done() {
			return box == null && line >= lines.size();
		}

		int run(ServerLevel lv, int budget) {
			BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
			while (budget > 0) {
				if (box != null) {
					m.set(o.getX() + cx, o.getY() + cy, o.getZ() + cz);
					lv.setBlock(m, boxState, 2 | 16);
					budget--;
					if (++cx > box[3]) {
						cx = box[0];
						if (++cz > box[5]) {
							cz = box[2];
							if (++cy > box[4]) box = null;
						}
					}
					continue;
				}
				if (line >= lines.size()) return budget;
				String[] t = lines.get(line++).split("\\s+", 3);
				try {
					switch (t[0]) {
						case "P" -> palette.put(Integer.parseInt(t[1]), parse(t[2]));
						case "BOX" -> startBox(nums(t), Blocks.AIR.defaultBlockState());
						case "F" -> {
							int[] n = nums(t);
							startBox(new int[] {n[0], n[1], n[2], n[3], n[4], n[5]}, palette.get(n[6]));
						}
						case "B" -> {
							int[] n = nums(t);
							BlockState st = palette.get(n[3]);
							if (st != null) lv.setBlock(m.set(o.getX() + n[0], o.getY() + n[1], o.getZ() + n[2]), st, 2 | 16);
							budget--;
						}
						default -> Zenbumori.LOGGER.warn("stage {}: unknown op {}", area, t[0]);
					}
				} catch (Exception e) {
					Zenbumori.LOGGER.warn("stage {} line {}: {}", area, line, e.toString());
				}
			}
			return budget;
		}

		private void startBox(int[] n, BlockState st) {
			if (st == null) return;
			box = new int[] {Math.min(n[0], n[3]), Math.min(n[1], n[4]), Math.min(n[2], n[5]), Math.max(n[0], n[3]), Math.max(n[1], n[4]), Math.max(n[2], n[5])};
			boxState = st;
			cx = box[0];
			cy = box[1];
			cz = box[2];
		}

		private int[] nums(String[] t) {
			String rest = String.join(" ", java.util.Arrays.copyOfRange(t, 1, t.length));
			String[] p = rest.trim().split("\\s+");
			int[] r = new int[p.length];
			for (int i = 0; i < p.length; i++) r[i] = Integer.parseInt(p[i]);
			return r;
		}

		private static BlockState parse(String s) throws Exception {
			return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, s.trim(), false).blockState();
		}
	}
}
