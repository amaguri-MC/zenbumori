package amaguri.zenbumori.farm;

import amaguri.zenbumori.Stage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** 牧場の動物：牛 3 頭（ブラシでなかよし度・乳しぼり）と鶏 4 羽（毎朝、巣箱にたまご）。exit で全部消す。 */
public final class FarmAnimals {
	static final String TAG = "zb_farm";
	private static final String[] COW_NAMES = {"ハナコ", "モモ", "ユキ"};
	private static final Map<UUID, Integer> FRIEND = new HashMap<>();
	/** 最後に乳をしぼった日 / 最後に話しかけて増えた日。 */
	private static final Map<UUID, Integer> MILKED = new HashMap<>();
	private static final Map<UUID, Integer> TALKED = new HashMap<>();

	private FarmAnimals() {}

	private static List<Vec3> cowSpots() {
		List<Vec3> out = new ArrayList<>();
		for (Stage.Point p : Stage.points("farm.cows")) out.add(p.pos());
		if (out.isEmpty()) {
			Vec3 base = Stage.hasPoint("farm.barn") ? Stage.point("farm.barn").pos() : Stage.point("farm.spawn").pos().add(0, 0, 6);
			for (int i = 0; i < 3; i++) out.add(base.add(i * 2.0 - 2.0, 0, 2));
		}
		return out;
	}

	private static List<Vec3> nestSpots() {
		List<Vec3> out = new ArrayList<>();
		for (Stage.Point p : Stage.points("farm.nests")) out.add(p.pos());
		if (out.isEmpty()) out.add(Stage.point("farm.egg").pos());
		return out;
	}

	private static <T extends Mob> void spawnOne(ServerLevel lv, EntityType<T> type, Vec3 pos, float yaw, String name) {
		T m = type.create(lv, EntitySpawnReason.COMMAND);
		if (m == null) return;
		m.snapTo(pos.x, pos.y, pos.z, yaw, 0f);
		m.setNoAi(true);
		m.setPersistenceRequired();
		m.setInvulnerable(true);
		m.addTag(TAG);
		if (name != null) {
			m.setCustomName(Component.literal(name));
			m.setCustomNameVisible(true);
		}
		lv.addFreshEntity(m);
	}

	/** 牛 3 頭・鶏 4 羽を出す。 */
	public static void spawn(MinecraftServer s) {
		ServerLevel lv = Stage.level(s);
		if (lv == null) return;
		FRIEND.clear();
		MILKED.clear();
		TALKED.clear();
		List<Vec3> cows = cowSpots();
		for (int i = 0; i < 3; i++) spawnOne(lv, EntityTypes.COW, cows.get(i % cows.size()), 180f + i * 20f, COW_NAMES[i]);
		Vec3 coop = Stage.point("farm.coop").pos();
		double[][] off = {{-0.9, -0.9}, {0.9, -0.9}, {-0.9, 0.9}, {0.9, 0.9}};
		for (int i = 0; i < 4; i++) spawnOne(lv, EntityTypes.CHICKEN, coop.add(off[i][0], 0, off[i][1]), i * 90f, null);
	}

	/** 動物・巣箱のたまごを全部片付ける。 */
	public static void clear(MinecraftServer s) {
		ServerLevel lv = Stage.level(s);
		if (lv == null) return;
		List<Entity> all = new ArrayList<>();
		for (Entity e : lv.getAllEntities()) if (e.entityTags().contains(TAG)) all.add(e);
		for (Entity e : all) e.discard();
	}

	/** 朝：巣箱にたまごを置く（前の朝の取り忘れは消す）。 */
	public static void layEggs(MinecraftServer s) {
		ServerLevel lv = Stage.level(s);
		if (lv == null) return;
		List<Entity> old = new ArrayList<>();
		for (Entity e : lv.getAllEntities()) if (e instanceof ItemEntity && e.entityTags().contains(TAG)) old.add(e);
		for (Entity e : old) e.discard();
		List<Vec3> nests = nestSpots();
		int eggs = 4;
		for (int i = 0; i < eggs; i++) {
			Vec3 n = nests.get(i % nests.size());
			ItemEntity ie = new ItemEntity(lv, n.x + (i % 2) * 0.3 - 0.15, n.y + 0.4, n.z + (i / 2 % 2) * 0.3 - 0.15, new ItemStack(Items.EGG));
			ie.addTag(TAG);
			ie.setDeltaMovement(Vec3.ZERO);
			lv.addFreshEntity(ie);
		}
	}

	private static void hearts(ServerLevel lv, Entity e, int n) {
		lv.sendParticles(ParticleTypes.HEART, e.getX(), e.getY() + e.getBbHeight() + 0.2, e.getZ(), n, 0.4, 0.25, 0.4, 0.0);
	}

	/** 動物を右クリック。扱ったら true。 */
	public static boolean interact(ServerPlayer sp, Entity e, int day) {
		if (!e.entityTags().contains(TAG) || !(sp.level() instanceof ServerLevel lv)) return false;
		Item held = sp.getMainHandItem().getItem();
		Vec3 at = e.position();
		if (e.getType() == EntityTypes.CHICKEN) {
			FarmHints.once(sp, "chicken", "たまごは鶏ではなく巣箱にある。毎朝あたらしく生まれるから、拾って出荷しよう");
			hearts(lv, e, 3);
			FarmLogic.sound(lv, at, "minecraft:entity.chicken.ambient", 0.8F, 1.3F);
			sp.sendOverlayMessage(Component.literal("コッコッ…！ たまごは巣箱にあるよ"));
			return true;
		}
		if (e.getType() != EntityTypes.COW) return false;
		UUID id = e.getUUID();
		String name = e.hasCustomName() ? e.getCustomName().getString() : "牛";
		int fr = FRIEND.getOrDefault(id, 0);
		if (held == FarmItems.BRUSH) {
			FarmHints.once(sp, "brush", "ブラシで牛をなでると、なかよし度が上がる。なかよしだと、しぼれるミルクが大きくなる（S → M → L）");
			fr = Math.min(FarmRules.MAX_FRIEND, fr + 8);
			FRIEND.put(id, fr);
			hearts(lv, e, 6);
			FarmLogic.sound(lv, at, "minecraft:item.brush.brushing.generic", 1.0F, 1.0F);
			FarmLogic.sound(lv, at, "minecraft:entity.cow.ambient", 0.7F, 1.3F);
			sp.sendOverlayMessage(Component.literal(name + "をブラッシング！ なかよし度 " + fr));
		} else if (held == FarmItems.MILKER) {
			FarmHints.once(sp, "milker", "乳しぼり器：牛を右クリックでミルクがしぼれる。1頭につき1日1回。朝になるとまたしぼれるよ");
			if (MILKED.getOrDefault(id, 0) == day) {
				sp.sendOverlayMessage(Component.literal(name + "は、今日はもう乳をしぼったよ"));
				FarmLogic.sound(lv, at, "minecraft:entity.cow.ambient", 0.6F, 1.0F);
				return true;
			}
			MILKED.put(id, day);
			int size = FarmRules.milkSize(fr);
			ItemStack milk = new ItemStack(FarmItems.MILK[size]);
			if (!sp.getInventory().add(milk)) sp.drop(milk, false);
			hearts(lv, e, 3);
			FarmLogic.sound(lv, at, "minecraft:entity.cow.milk", 1.0F, 1.0F);
			FarmLogic.sound(lv, at, "minecraft:item.bucket.fill", 0.6F, 1.4F);
			sp.sendOverlayMessage(Component.literal(name + "のミルク（" + new String[] {"S", "M", "L"}[size] + "）をしぼった！"));
		} else {
			FarmHints.once(sp, "cow", "牛にはブラシ（なかよし度アップ）と乳しぼり器（ミルク）を持って右クリックしよう");
			if (TALKED.getOrDefault(id, 0) != day) {
				TALKED.put(id, day);
				fr = Math.min(FarmRules.MAX_FRIEND, fr + 2);
				FRIEND.put(id, fr);
			}
			hearts(lv, e, 4);
			FarmLogic.sound(lv, at, "minecraft:entity.cow.ambient", 0.9F, 1.1F);
			sp.sendOverlayMessage(Component.literal(name + "「モー」　なかよし度 " + fr + "（ブラシで仲よくなろう）"));
		}
		return true;
	}
}
