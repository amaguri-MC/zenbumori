package amaguri.zenbumori.actor.client;

import amaguri.zenbumori.Actors;
import amaguri.zenbumori.Zenbumori;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.player.PlayerModel;

/** 担当: actor（クライアント）。入口（シグネチャは変えない）。登場人物の描画器とモデルを登録する。 */
public final class ActorClientInit {
	/** 64x64 のプレイヤースキン配置（外側レイヤー付き・細腕なし）のモデル。 */
	public static final ModelLayerLocation ACTOR_LAYER = new ModelLayerLocation(Zenbumori.id("actor"), "main");

	private ActorClientInit() {}

	public static void init() {
		ModelLayerRegistry.registerModelLayer(ACTOR_LAYER,
			() -> LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, false), 64, 64));
		EntityRendererRegistry.register(Actors.ACTOR, ActorRenderer::new);
	}
}
