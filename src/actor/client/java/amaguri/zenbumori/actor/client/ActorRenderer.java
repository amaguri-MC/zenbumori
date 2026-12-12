package amaguri.zenbumori.actor.client;

import amaguri.zenbumori.ActorEntity;
import amaguri.zenbumori.Zenbumori;
import amaguri.zenbumori.client.ActorSkins;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * 登場人物の描画。PathfinderMob ＋ 自作 Renderer（HumanoidMobRenderer の抽出処理 ＋ 64x64 スキン）。
 * テクスチャの決め方：ActorSkins.resolve → "player:UUID"（そのプレイヤーのスキン。無ければ既定スキン）→ textures/entity/actor/名前.png。
 * 頭上の吹き出し（speech）は名札の仕組みで出し、無いときだけ名前（customName）を出す。
 */
public class ActorRenderer extends MobRenderer<ActorEntity, ActorRenderState, HumanoidModel<ActorRenderState>> {
	private static final Map<String, Identifier> FILES = new HashMap<>();

	public ActorRenderer(EntityRendererProvider.Context ctx) {
		super(ctx, new ActorModel(ctx.bakeLayer(ActorClientInit.ACTOR_LAYER)), 0.5F);
		// 手に持ったアイテム（犯人の分身の針など）。extractHumanoidRenderState が手のアイテムを状態へ写す
		addLayer(new ItemInHandLayer<>(this));
	}

	@Override
	public ActorRenderState createRenderState() {
		return new ActorRenderState();
	}

	@Override
	public Identifier getTextureLocation(ActorRenderState state) {
		return state.texture != null ? state.texture : DefaultPlayerSkin.getDefaultTexture();
	}

	@Override
	public void extractRenderState(ActorEntity entity, ActorRenderState state, float partialTick) {
		super.extractRenderState(entity, state, partialTick);
		HumanoidMobRenderer.extractHumanoidRenderState(entity, state, partialTick, this.itemModelResolver);
		// 持っているものがあれば腕を少し前へ上げて、手の中に見えるようにする（小さい分身でも見える）
		state.rightArmPose = entity.getMainHandItem().isEmpty() ? HumanoidModel.ArmPose.EMPTY : HumanoidModel.ArmPose.ITEM;
		state.leftArmPose = HumanoidModel.ArmPose.EMPTY;
		state.isPassenger = false;
		state.actorPose = entity.actorPose();
		state.speech = entity.speech();
		state.texture = textureFor(entity.skin());
		if (state.actorPose == ActorEntity.POSE_LYING || state.actorPose == ActorEntity.POSE_SIT) {
			// 歩きの足振りと首振りを止める
			state.walkAnimationPos = 0.0F;
			state.walkAnimationSpeed = 0.0F;
			if (state.actorPose == ActorEntity.POSE_LYING) {
				state.xRot = 0.0F;
				state.yRot = 0.0F;
			}
		}
	}

	/** skin の文字列 → テクスチャ。ActorSkins（他担当の登録）→ player:UUID → textures/entity/actor/名前.png。 */
	public static Identifier textureFor(String skin) {
		if (skin == null || skin.isEmpty()) skin = "heroine";
		Identifier custom = ActorSkins.resolve(skin);
		if (custom != null) return custom;
		if (skin.startsWith("player:")) return playerTexture(skin.substring("player:".length()));
		return FILES.computeIfAbsent(skin, s -> Zenbumori.id("textures/entity/actor/" + s + ".png"));
	}

	/** オンラインのプレイヤーならそのスキン。いなければ UUID から決まる既定スキン（UUID が壊れていれば Steve 系の既定）。 */
	private static Identifier playerTexture(String uuidText) {
		UUID id;
		try {
			id = UUID.fromString(uuidText);
		} catch (IllegalArgumentException e) {
			return DefaultPlayerSkin.getDefaultTexture();
		}
		ClientPacketListener conn = Minecraft.getInstance().getConnection();
		if (conn != null) {
			PlayerInfo info = conn.getPlayerInfo(id);
			if (info != null) return info.getSkin().body().texturePath();
		}
		return DefaultPlayerSkin.get(id).body().texturePath();
	}

	/**
	 * 姿勢。この時点の座標系は「足元が原点・上が +y・顔は -z」（スケールと上下反転はこの後に掛かる）。
	 * 寝る：X 軸まわりに +90 度で顔が上を向く（頭は +z 側へ倒れる）。体の厚みの半分（頭の奥行き 8px の半分 = 0.25）が床に沈むので
	 * 0.26 持ち上げる（外側の帽子レイヤーは +0.03 ふくらむので、頭の後ろが床にちょうど触れる）。体の中心が実体の位置に来るよう、
	 * 実体の長さ約 1.8 の半分 0.9 だけ -z（足の方）へずらす。いずれも state.scale 倍（スケールは後で掛かるため、ここで先に掛けておく）。
	 * 座る：実体の足元に腰が 0.75 の高さにあるので、腰が足元の高さ（+脚の厚み半分 0.125）に来るよう 0.62 下げる。
	 */
	@Override
	protected void setupRotations(ActorRenderState state, PoseStack pose, float bodyRot, float scale) {
		super.setupRotations(state, pose, bodyRot, scale);
		if (state.actorPose == ActorEntity.POSE_LYING) {
			pose.translate(0.0F, 0.26F * scale, -0.9F * scale);
			pose.mulPose(Axis.XP.rotationDegrees(90.0F));
		} else if (state.actorPose == ActorEntity.POSE_SIT) {
			pose.translate(0.0F, -0.62F * scale, 0.0F);
		}
	}

	@Override
	protected boolean shouldShowName(ActorEntity entity, double distanceToCameraSq) {
		return !entity.speech().isEmpty() || super.shouldShowName(entity, distanceToCameraSq);
	}

	@Override
	protected Component getNameTag(ActorEntity entity) {
		String s = entity.speech();
		if (s.isEmpty()) return super.getNameTag(entity);
		return Component.literal("「" + s + "」").withStyle(ChatFormatting.BOLD, ChatFormatting.WHITE);
	}
}
