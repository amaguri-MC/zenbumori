package amaguri.zenbumori.farm;

import amaguri.zenbumori.Stage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** 畑の作業（耕す・水をやる・種をまく・収穫・片付け）。クワ・じょうろ・種・収穫は中心の 3×3 にまとめて効く。 */
public final class Farming {
	/** 耕した場所 → 元のブロック（exit で戻す）。 */
	private static final Map<Long, BlockState> TILLED = new HashMap<>();

	private Farming() {}

	// ---------- 判定 ----------

	public static boolean isSoil(BlockState s) {
		return s.is(FarmBlocks.SOIL);
	}

	public static boolean isCrop(BlockState s) {
		return s.is(FarmBlocks.CROP);
	}

	/** 耕せる地面か（土・草ブロック・粗い土）。 */
	public static boolean isTillable(BlockState s) {
		return s.is(Blocks.DIRT) || s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.COARSE_DIRT);
	}

	/** 畑の区画の中か（地点が無いとき＝map 統合前はどこでも可）。区画は 5×5。 */
	public static boolean inField(BlockPos pos) {
		List<Stage.Point> fields = Stage.points("farm.fields");
		if (fields.isEmpty()) return true;
		for (Stage.Point f : fields) {
			if (Math.abs(pos.getX() + 0.5 - f.pos().x) <= 3.0 && Math.abs(pos.getZ() + 0.5 - f.pos().z) <= 3.0
				&& Math.abs(pos.getY() + 0.5 - f.pos().y) <= 4.0) return true;
		}
		return false;
	}

	// ---------- 作業 ----------

	private static void sound(ServerLevel lv, BlockPos pos, SoundEvent ev, float vol, float pitch) {
		lv.playSound(null, pos, ev, SoundSource.BLOCKS, vol, pitch);
	}

	private static void puff(ServerLevel lv, BlockPos pos, net.minecraft.core.particles.SimpleParticleType p, int n) {
		lv.sendParticles(p, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, n, 0.25, 0.1, 0.25, 0.0);
	}

	/** クワ：center を中心に 3×3 を耕す。耕した数を返す。 */
	public static int till(ServerLevel lv, BlockPos center) {
		int n = 0;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				BlockPos p = center.offset(dx, 0, dz);
				BlockState st = lv.getBlockState(p);
				if (!isTillable(st) || !inField(p)) continue;
				BlockState above = lv.getBlockState(p.above());
				if (!(above.isAir() || above.canBeReplaced())) continue;
				if (!above.isAir()) lv.setBlock(p.above(), Blocks.AIR.defaultBlockState(), 3);
				TILLED.put(p.asLong(), st);
				lv.setBlock(p, FarmBlocks.SOIL.defaultBlockState(), 3);
				puff(lv, p, ParticleTypes.POOF, 1);
				n++;
			}
		}
		if (n > 0) sound(lv, center, SoundEvents.HOE_TILL, 0.9F, 1.0F);
		return n;
	}

	/** じょうろ：center（土）を中心に 3×3 の土と作物に水をやる。 */
	public static int water(ServerLevel lv, BlockPos center) {
		int n = 0;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				BlockPos p = center.offset(dx, 0, dz);
				BlockState st = lv.getBlockState(p);
				if (!isSoil(st)) continue;
				if (!st.getValue(FarmSoilBlock.WET)) lv.setBlock(p, st.setValue(FarmSoilBlock.WET, true), 3);
				BlockState up = lv.getBlockState(p.above());
				if (isCrop(up) && !up.getValue(FarmCropBlock.WET)) {
					lv.setBlock(p.above(), up.setValue(FarmCropBlock.WET, true), 3);
					if (up.getValue(FarmCropBlock.AGE) < FarmRules.MAX_AGE) lv.scheduleTick(p.above(), FarmBlocks.CROP, FarmRules.STAGE_TICKS);
				}
				puff(lv, p, ParticleTypes.SPLASH, 4);
				n++;
			}
		}
		if (n > 0) sound(lv, center, SoundEvents.BUCKET_EMPTY, 0.6F, 1.7F);
		return n;
	}

	/** 種：center（土）を中心に 3×3 にまく。 */
	public static int plant(ServerLevel lv, BlockPos center, int kind) {
		int n = 0;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				BlockPos p = center.offset(dx, 0, dz);
				BlockState st = lv.getBlockState(p);
				if (!isSoil(st) || !lv.getBlockState(p.above()).isAir()) continue;
				lv.setBlock(p.above(), FarmCropBlock.make(kind, 0, st.getValue(FarmSoilBlock.WET)), 3);
				puff(lv, p, ParticleTypes.HAPPY_VILLAGER, 1);
				n++;
			}
		}
		if (n > 0) sound(lv, center, SoundEvents.CROP_PLANTED, 0.9F, 1.1F);
		return n;
	}

	/** 収穫：center（作物）を中心に 3×3 の育ち切った作物を全部とる。収穫した数を返す。 */
	public static int harvest(ServerPlayer sp, ServerLevel lv, BlockPos center) {
		int n = 0;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				BlockPos p = center.offset(dx, 0, dz);
				BlockState st = lv.getBlockState(p);
				if (!isCrop(st) || st.getValue(FarmCropBlock.AGE) < FarmRules.MAX_AGE) continue;
				int kind = st.getValue(FarmCropBlock.KIND).ordinal();
				ItemStack drop = new ItemStack(FarmItems.CROPS[kind]);
				if (!sp.getInventory().add(drop)) sp.drop(drop, false);
				lv.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
				// 土は乾く（また水やりが要る）
				BlockState below = lv.getBlockState(p.below());
				if (isSoil(below)) lv.setBlock(p.below(), below.setValue(FarmSoilBlock.WET, false), 3);
				puff(lv, p, ParticleTypes.HAPPY_VILLAGER, 3);
				n++;
			}
		}
		if (n > 0) {
			sound(lv, center, SoundEvents.CROP_BREAK, 0.9F, 1.2F);
			FarmHints.once(sp, "harvest", "収穫した作物は持ち物に入る。出荷箱を右クリックで売ろう。スイカは1個80Gでいちばん高いよ");
		}
		return n;
	}

	/** クワで掘り返す（しゃがみ）：土と作物を元に戻す。 */
	public static void dig(ServerLevel lv, BlockPos center) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				BlockPos p = center.offset(dx, 0, dz);
				if (isCrop(lv.getBlockState(p.above()))) lv.setBlock(p.above(), Blocks.AIR.defaultBlockState(), 3);
				if (isSoil(lv.getBlockState(p))) restore(lv, p);
			}
		}
		sound(lv, center, SoundEvents.CROP_BREAK, 0.6F, 0.8F);
	}

	private static void restore(ServerLevel lv, BlockPos p) {
		BlockState orig = TILLED.remove(p.asLong());
		lv.setBlock(p, orig == null ? Blocks.DIRT.defaultBlockState() : orig, 3);
	}

	// ---------- 片付け ----------

	/** 作物・耕した土・卵・孵卵器をすべて元に戻す（enter の最初と exit）。 */
	public static void cleanup(ServerLevel lv, boolean keepIncubator) {
		if (lv == null) return;
		for (Long key : new java.util.ArrayList<>(TILLED.keySet())) {
			BlockPos p = BlockPos.of(key);
			if (isCrop(lv.getBlockState(p.above()))) lv.setBlock(p.above(), Blocks.AIR.defaultBlockState(), 3);
			if (isSoil(lv.getBlockState(p))) restore(lv, p);
		}
		TILLED.clear();
		// 記録が無い（サーバーを再起動した）分も、畑の周りを見て片付ける
		for (Stage.Point f : Stage.points("farm.fields")) {
			BlockPos c = f.block();
			for (int dx = -3; dx <= 3; dx++) {
				for (int dz = -3; dz <= 3; dz++) {
					for (int dy = -3; dy <= 3; dy++) {
						BlockPos p = c.offset(dx, dy, dz);
						BlockState st = lv.getBlockState(p);
						if (isCrop(st)) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
						else if (isSoil(st)) lv.setBlock(p, Blocks.DIRT.defaultBlockState(), 3);
					}
				}
			}
		}
		clearAt(lv, "farm.egg", FarmBlocks.EGG);
		if (!keepIncubator) clearAt(lv, "farm.incubator", FarmBlocks.INCUBATOR);
	}

	/** 孵卵器だけ消す（IKUSEI の exit。どの章へ進んでも残さない）。 */
	public static void clearIncubator(ServerLevel lv) {
		if (lv == null) return;
		clearAt(lv, "farm.incubator", FarmBlocks.INCUBATOR);
	}

	private static void clearAt(ServerLevel lv, String point, net.minecraft.world.level.block.Block b) {
		BlockPos p = Stage.point(point).block();
		if (lv.getBlockState(p).is(b)) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
	}
}
