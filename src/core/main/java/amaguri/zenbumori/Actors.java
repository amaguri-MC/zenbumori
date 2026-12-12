package amaguri.zenbumori;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.phys.Vec3;

/** 登場人物の登録・出し入れ・イベント。 */
public final class Actors {
	public static final EntityType<ActorEntity> ACTOR = register("actor",
		EntityType.Builder.<ActorEntity>of(ActorEntity::new, MobCategory.MISC)
			.sized(0.6F, 1.8F).eyeHeight(1.62F).clientTrackingRange(10).updateInterval(2).noLootTable());

	@FunctionalInterface
	public interface Click {
		void click(ServerPlayer player, ActorEntity actor);
	}

	@FunctionalInterface
	public interface Tick {
		void tick(ActorEntity actor, ServerLevel level);
	}

	@FunctionalInterface
	public interface Hurt {
		/** true を返すとダメージを打ち消す（無敵でも呼ばれる。銃の当たり判定などに使う）。 */
		boolean hurt(ActorEntity actor, DamageSource source, float amount);
	}

	private static final Map<String, Click> CLICKS = new LinkedHashMap<>();
	private static final Map<String, Tick> TICKS = new LinkedHashMap<>();
	private static final Map<String, Hurt> HURTS = new LinkedHashMap<>();

	private Actors() {}

	private static <T extends net.minecraft.world.entity.Entity> EntityType<T> register(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, Zenbumori.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	static void init() {
		FabricDefaultAttributeRegistry.register(ACTOR, ActorEntity.createAttributes());
	}

	/** 登場人物を出す。name は頭上の名前（null で出さない）。tag は担当の目印。 */
	public static ActorEntity spawn(ServerLevel level, Vec3 pos, float yaw, String skin, String name, String tag) {
		ActorEntity a = ACTOR.create(level, EntitySpawnReason.COMMAND);
		if (a == null) return null;
		a.setSkin(skin);
		a.setTag(tag);
		a.snapTo(pos.x, pos.y, pos.z, yaw, 0f);
		a.setYHeadRot(yaw);
		a.setYBodyRot(yaw);
		if (name != null) {
			a.setCustomName(Component.literal(name));
			a.setCustomNameVisible(true);
		}
		level.addFreshEntity(a);
		return a;
	}

	public static ActorEntity spawn(MinecraftServer s, Stage.Point p, String skin, String name, String tag) {
		return spawn(Stage.level(s), p.pos(), p.yaw(), skin, name, tag);
	}

	/** tag が prefix で始まる登場人物（ステージのディメンション内）。 */
	public static List<ActorEntity> find(MinecraftServer s, String prefix) {
		List<ActorEntity> out = new ArrayList<>();
		ServerLevel lv = Stage.level(s);
		if (lv == null) return out;
		for (var e : lv.getAllEntities()) {
			if (e instanceof ActorEntity a && a.isAlive() && a.tag().startsWith(prefix)) out.add(a);
		}
		return out;
	}

	/** tag が prefix で始まる登場人物を全部消す。 */
	public static void removeTag(MinecraftServer s, String prefix) {
		for (ActorEntity a : find(s, prefix)) a.discard();
	}

	public static void onClick(String tagPrefix, Click c) {
		CLICKS.put(tagPrefix, c);
	}

	public static void onTick(String tagPrefix, Tick t) {
		TICKS.put(tagPrefix, t);
	}

	public static void onHurt(String tagPrefix, Hurt h) {
		HURTS.put(tagPrefix, h);
	}

	static boolean fireClick(ServerPlayer p, ActorEntity a) {
		for (Map.Entry<String, Click> e : CLICKS.entrySet()) {
			if (!a.tag().isEmpty() && a.tag().startsWith(e.getKey())) {
				try {
					e.getValue().click(p, a);
				} catch (Exception ex) {
					Zenbumori.LOGGER.error("actor click failed {}", a.tag(), ex);
				}
				return true;
			}
		}
		return false;
	}

	static void fireTick(ActorEntity a, ServerLevel lv) {
		if (a.tag().isEmpty()) return;
		for (Map.Entry<String, Tick> e : TICKS.entrySet()) {
			if (a.tag().startsWith(e.getKey())) {
				try {
					e.getValue().tick(a, lv);
				} catch (Exception ex) {
					Zenbumori.LOGGER.error("actor tick failed {}", a.tag(), ex);
				}
			}
		}
	}

	static boolean fireHurt(ActorEntity a, DamageSource src, float amount) {
		if (a.tag().isEmpty()) return false;
		for (Map.Entry<String, Hurt> e : HURTS.entrySet()) {
			if (a.tag().startsWith(e.getKey())) {
				try {
					return e.getValue().hurt(a, src, amount);
				} catch (Exception ex) {
					Zenbumori.LOGGER.error("actor hurt failed {}", a.tag(), ex);
				}
			}
		}
		return false;
	}
}
