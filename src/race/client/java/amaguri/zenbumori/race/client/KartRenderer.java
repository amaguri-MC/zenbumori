package amaguri.zenbumori.race.client;

import amaguri.zenbumori.Zenbumori;
import amaguri.zenbumori.race.KartEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/** カートの描画（自作の 3D モデル・色 9 種）。チビのカートは小さく、運転手（チビ）も自分で描く。 */
public class KartRenderer extends EntityRenderer<KartEntity, KartRenderState> {
	private static final Identifier[] TEX = new Identifier[9];
	private final KartModel model = new KartModel();
	private final DriverModel driver = new DriverModel();

	public KartRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
		this.shadowRadius = 0.9F;
	}

	static Identifier texture(int color) {
		int c = Math.floorMod(color, TEX.length);
		if (TEX[c] == null) TEX[c] = Zenbumori.id("textures/entity/race/kart_" + c + ".png");
		return TEX[c];
	}

	@Override
	public KartRenderState createRenderState() {
		return new KartRenderState();
	}

	@Override
	public void extractRenderState(KartEntity e, KartRenderState s, float pt) {
		super.extractRenderState(e, s, pt);
		s.color = e.color();
		s.yaw = e.getYRot(pt);
		s.wheelSpin = Mth.lerp(pt, e.wheelSpinO, e.wheelSpin);
		s.tilt = Mth.lerp(pt, e.tiltO, e.tilt);
		s.steer = Mth.lerp(pt, e.steerVisO, e.steerVis);
		s.small = e.small();
		int v = e.currentVisual();
		s.boost = KartEntity.vBoost(v);
		s.spin = KartEntity.vSpin(v);
		s.driverSkin = skinOf(e.driverSkin());
		s.shadowRadius = s.small ? 0.55F : 0.9F;
	}

	static Identifier skinOf(String skin) {
		if (skin == null || !skin.startsWith("player:")) return null;
		try {
			UUID id = UUID.fromString(skin.substring(7));
			var conn = Minecraft.getInstance().getConnection();
			PlayerInfo info = conn == null ? null : conn.getPlayerInfo(id);
			if (info != null) return info.getSkin().body().texturePath();
			return DefaultPlayerSkin.get(id).body().texturePath();
		} catch (IllegalArgumentException ex) {
			return DefaultPlayerSkin.getDefaultTexture();
		}
	}

	@Override
	public void submit(KartRenderState s, PoseStack pose, SubmitNodeCollector out, CameraRenderState cam) {
		pose.pushPose();
		pose.mulPose(Axis.YP.rotationDegrees(180F - s.yaw));
		if (s.small) pose.scale(0.62F, 0.62F, 0.62F);
		pose.scale(-1F, -1F, 1F);
		pose.translate(0F, -1.501F, 0F);
		out.submitModel(model, s, pose, model.renderType(texture(s.color)), s.lightCoords, OverlayTexture.NO_OVERLAY, -1, null, s.outlineColor, null);
		if (s.driverSkin != null) {
			pose.pushPose();
			// 座席（モデル座標 y=19, z=5）に腰：人のモデルは腰が y=12
			pose.translate(0F, 7F / 16F, 5.5F / 16F);
			out.submitModel(driver, s, pose, driver.renderType(s.driverSkin), s.lightCoords, OverlayTexture.NO_OVERLAY, -1, null, s.outlineColor, null);
			pose.popPose();
		}
		pose.popPose();
		super.submit(s, pose, out, cam);
	}
}
