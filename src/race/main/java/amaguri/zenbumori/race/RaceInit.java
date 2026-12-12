package amaguri.zenbumori.race;

import amaguri.zenbumori.Chapter;
import amaguri.zenbumori.Director;
import amaguri.zenbumori.Zenbumori;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

/** 担当: race。入口（シグネチャは変えない）。 */
public final class RaceInit {
	private RaceInit() {}

	public static final EntityType<KartEntity> KART = register("race_kart",
		EntityType.Builder.<KartEntity>of(KartEntity::new, MobCategory.MISC)
			.sized(1.3F, 0.7F).clientTrackingRange(16).updateInterval(1).noLootTable());
	public static final EntityType<RaceObjEntity> OBJ = register("race_object",
		EntityType.Builder.<RaceObjEntity>of(RaceObjEntity::new, MobCategory.MISC)
			.sized(0.9F, 0.9F).clientTrackingRange(16).updateInterval(1).noSave().noLootTable());

	private static <T extends Entity> EntityType<T> register(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, Zenbumori.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(RaceCtlPayload.TYPE, RaceCtlPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(RaceCtlPayload.TYPE, (p, ctx) -> {
			var player = ctx.player();
			ctx.server().execute(() -> {
				RaceLogic logic = RaceLogic.get();
				if (logic == null) return;
				if (p.action() == RaceCtlPayload.READY) {
					logic.ready(player);
				} else if (p.action() == RaceCtlPayload.USE) {
					logic.useItem(player);
				} else if (p.action() == RaceCtlPayload.VISUAL && player.getVehicle() instanceof KartEntity k
					&& k.getControllingPassenger() == player) {
					k.setVisual(p.value());
				}
			});
		});
		Director.register(Chapter.RACE, new RaceLogic());
	}
}
