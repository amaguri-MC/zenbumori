package amaguri.zenbumori.fps;

import amaguri.zenbumori.Director;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 塗りの地図（サーバー）。床・壁のブロックを色付きコンクリートに置き換えて塗る。
 * 元のブロックは ORIG に覚えておき、章を出るとき restore で全部戻す。
 */
final class FpsPaint {
	private FpsPaint() {}

	static final byte NONE = 0;
	static final byte PINK = 1;
	static final byte PURPLE = 2;

	private static final Map<Long, Byte> OWNER = new HashMap<>();
	private static final Map<Long, BlockState> ORIG = new HashMap<>();
	private static int floorY = 63;
	private static int total = 1;
	private static int pink = 0;
	private static int purple = 0;
	private static boolean dirty = false;
	private static int savedChunks = 0;

	static void reset() {
		OWNER.clear();
		ORIG.clear();
		pink = 0;
		purple = 0;
		total = 1;
	}

	/** 床の高さ（ブロックの y）と、塗れる床の数（割合の分母）を数える。 */
	static void init(ServerLevel lv, int floor, double cx, double cz, int half) {
		reset();
		floorY = floor;
		int n = 0;
		int bx = (int) Math.floor(cx);
		int bz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int x = bx - half; x <= bx + half; x++) {
			for (int z = bz - half; z <= bz + half; z++) {
				m.set(x, floor, z);
				if (paintable(lv, m) && lv.getBlockState(m.above()).isAir()) n++;
			}
		}
		total = Math.max(1, n);
	}

	static int total() {
		return total;
	}

	static double pinkRatio() {
		return FpsMath.ratio(pink, total);
	}

	static double purpleRatio() {
		return FpsMath.ratio(purple, total);
	}

	static byte at(BlockPos pos) {
		Byte b = OWNER.get(pos.asLong());
		return b == null ? NONE : b;
	}

	/** その位置の足元の色。 */
	static byte under(double x, double y, double z) {
		return at(BlockPos.containing(x, y - 0.2, z));
	}

	private static BlockState colorState(byte team) {
		String id = team == PINK ? "minecraft:pink_concrete" : "minecraft:purple_concrete";
		Block b = BuiltInRegistries.BLOCK.getValue(Identifier.parse(id));
		return (b == null ? Blocks.STONE : b).defaultBlockState();
	}

	private static boolean paintable(ServerLevel lv, BlockPos pos) {
		BlockState st = lv.getBlockState(pos);
		if (st.isAir()) return false;
		if (st.getBlock() == Blocks.BARRIER || st.getBlock() == Blocks.SEA_LANTERN) return false;
		return st.isCollisionShapeFullBlock(lv, pos);
	}

	private static boolean exposed(ServerLevel lv, BlockPos pos) {
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		int[][] d = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
		for (int[] o : d) {
			m.set(pos.getX() + o[0], pos.getY() + o[1], pos.getZ() + o[2]);
			if (!lv.getBlockState(m).isCollisionShapeFullBlock(lv, m)) return true;
		}
		return false;
	}

	/** 中心 center・半径 r の球の中の表面ブロックを team の色にする。色が変わったマスの数を返す（床だけ数える）。 */
	static int splat(ServerLevel lv, Vec3 center, double r, byte team) {
		int changedFloor = 0;
		int cx = (int) Math.floor(center.x);
		int cy = (int) Math.floor(center.y);
		int cz = (int) Math.floor(center.z);
		int ri = (int) Math.ceil(r);
		BlockState color = colorState(team);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		List<BlockPos> targets = new ArrayList<>();
		for (int x = cx - ri; x <= cx + ri; x++) {
			for (int y = cy - ri; y <= cy + ri; y++) {
				for (int z = cz - ri; z <= cz + ri; z++) {
					double dx = x + 0.5 - center.x;
					double dy = y + 0.5 - center.y;
					double dz = z + 0.5 - center.z;
					if (dx * dx + dy * dy * 1.4 + dz * dz > r * r) continue;
					m.set(x, y, z);
					long key = m.asLong();
					Byte cur = OWNER.get(key);
					if (cur != null && cur == team) continue;
					if (!paintable(lv, m) || !exposed(lv, m)) continue;
					targets.add(m.immutable());
				}
			}
		}
		if (!targets.isEmpty()) dirty = true;
		for (BlockPos p : targets) {
			long key = p.asLong();
			Byte cur = OWNER.get(key);
			ORIG.putIfAbsent(key, lv.getBlockState(p));
			lv.setBlock(p, color, Block.UPDATE_CLIENTS);
			OWNER.put(key, team);
			if (p.getY() == floorY) {
				if (cur != null) {
					if (cur == PINK) pink--;
					else if (cur == PURPLE) purple--;
				}
				if (team == PINK) pink++;
				else purple++;
				changedFloor++;
			}
		}
		return changedFloor;
	}

	// ---------- 再起動対策：元のブロックを Director のテキストに保存する ----------

	/** 変わっていたら保存（数 tick に 1 回呼ぶ）。位置と状態 ID を ; 区切りで、2 万字ごとに分ける。 */
	static void flush(MinecraftServer s) {
		if (!dirty || s == null) return;
		dirty = false;
		List<String> chunks = new ArrayList<>();
		StringBuilder cur = new StringBuilder();
		for (Map.Entry<Long, BlockState> e : ORIG.entrySet()) {
			BlockPos p = BlockPos.of(e.getKey());
			cur.append(p.getX()).append(',').append(p.getY()).append(',').append(p.getZ()).append(',').append(Block.getId(e.getValue())).append(';');
			if (cur.length() > 20000) {
				chunks.add(cur.toString());
				cur.setLength(0);
			}
		}
		if (cur.length() > 0) chunks.add(cur.toString());
		for (int i = 0; i < chunks.size(); i++) Director.setText(s, "fps.paint." + i, chunks.get(i));
		for (int i = chunks.size(); i < savedChunks; i++) Director.setText(s, "fps.paint." + i, "");
		savedChunks = chunks.size();
		Director.setText(s, "fps.paint.n", String.valueOf(savedChunks));
	}

	/** 前に保存されたまま残っている塗り（再起動など）を元に戻す。 */
	static void restoreSaved(MinecraftServer s, ServerLevel lv) {
		if (s == null) return;
		int n = 0;
		try {
			String t = Director.text(s, "fps.paint.n");
			n = t.isEmpty() ? 0 : Integer.parseInt(t);
		} catch (NumberFormatException e) {
			n = 0;
		}
		for (int i = 0; i < n; i++) {
			String chunk = Director.text(s, "fps.paint." + i);
			if (lv != null) {
				for (String ent : chunk.split(";")) {
					String[] f = ent.split(",");
					if (f.length < 4) continue;
					try {
						lv.setBlock(new BlockPos(Integer.parseInt(f[0]), Integer.parseInt(f[1]), Integer.parseInt(f[2])),
							Block.stateById(Integer.parseInt(f[3])), Block.UPDATE_CLIENTS);
					} catch (RuntimeException ignored) {
					}
				}
			}
			Director.setText(s, "fps.paint." + i, "");
		}
		Director.setText(s, "fps.paint.n", "0");
		savedChunks = 0;
	}

	/** 塗ったブロックを全部元に戻す。 */
	static void restore(ServerLevel lv) {
		if (lv != null) {
			for (Map.Entry<Long, BlockState> e : ORIG.entrySet()) {
				lv.setBlock(BlockPos.of(e.getKey()), e.getValue(), Block.UPDATE_CLIENTS);
			}
		}
		if (lv != null) restoreSaved(lv.getServer(), null);
		dirty = false;
		reset();
	}
}
