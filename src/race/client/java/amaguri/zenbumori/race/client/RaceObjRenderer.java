package amaguri.zenbumori.race.client;

import amaguri.zenbumori.Zenbumori;
import amaguri.zenbumori.race.RaceObjEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/** アイテムボックス（虹色に回る半透明の箱）・バナナ・トゲボール。 */
public class RaceObjRenderer extends EntityRenderer<RaceObjEntity, RaceObjRenderer.State> {
	public static class State extends EntityRenderState {
		public int kind;
		public boolean hidden;
		public int seed;
	}

	static final Identifier TEX = Zenbumori.id("textures/entity/race/objects.png");

	static final class Simple extends Model<State> {
		Simple(LayerDefinition def, boolean translucent) {
			super(def.bakeRoot(), translucent ? id -> RenderTypes.entityTranslucent(id) : id -> RenderTypes.entityCutout(id));
		}
	}

	private static LayerDefinition box() {
		MeshDefinition m = new MeshDefinition();
		m.getRoot().addOrReplaceChild("box", CubeListBuilder.create().texOffs(0, 0).addBox(-6F, -6F, -6F, 12F, 12F, 12F), PartPose.ZERO);
		return LayerDefinition.create(m, 64, 64);
	}

	private static LayerDefinition banana() {
		MeshDefinition m = new MeshDefinition();
		PartDefinition r = m.getRoot();
		r.addOrReplaceChild("mid", CubeListBuilder.create().texOffs(4, 26).addBox(-1.5F, -1.5F, -3F, 3F, 3F, 6F), PartPose.ZERO);
		r.addOrReplaceChild("a", CubeListBuilder.create().texOffs(4, 26).addBox(-1.2F, -1.2F, -4.5F, 2.4F, 2.4F, 4.5F),
			PartPose.offsetAndRotation(0F, 0F, -2.6F, -0.6F, 0F, 0F));
		r.addOrReplaceChild("b", CubeListBuilder.create().texOffs(4, 26).addBox(-1.2F, -1.2F, 0F, 2.4F, 2.4F, 4.5F),
			PartPose.offsetAndRotation(0F, 0F, 2.6F, 0.6F, 0F, 0F));
		r.addOrReplaceChild("tip", CubeListBuilder.create().texOffs(0, 26).addBox(-0.6F, -0.6F, -1.5F, 1.2F, 1.2F, 1.5F),
			PartPose.offsetAndRotation(0F, -2.6F, -6.2F, -0.9F, 0F, 0F));
		return LayerDefinition.create(m, 64, 64);
	}

	private static LayerDefinition spike() {
		MeshDefinition m = new MeshDefinition();
		PartDefinition r = m.getRoot();
		r.addOrReplaceChild("c1", CubeListBuilder.create().texOffs(0, 40).addBox(-4F, -4F, -2.5F, 8F, 8F, 5F)
			.texOffs(0, 40).addBox(-2.5F, -4F, -4F, 5F, 8F, 8F).texOffs(0, 40).addBox(-4F, -2.5F, -4F, 8F, 5F, 8F), PartPose.ZERO);
		CubeListBuilder sp = CubeListBuilder.create().texOffs(32, 40).addBox(-1F, -7F, -1F, 2F, 3F, 2F);
		float q = (float) (Math.PI / 2);
		float e = (float) (Math.PI / 4);
		float[][] rots = {{0, 0, 0}, {q * 2, 0, 0}, {q, 0, 0}, {-q, 0, 0}, {0, 0, q}, {0, 0, -q},
			{e, 0, e}, {e, 0, -e}, {-e, 0, e}, {-e, 0, -e}, {q + e, 0, e}, {q + e, 0, -e}, {-q - e, 0, e}, {-q - e, 0, -e}};
		for (int i = 0; i < rots.length; i++) {
			r.addOrReplaceChild("s" + i, sp, PartPose.offsetAndRotation(0F, 0F, 0F, rots[i][0], rots[i][1], rots[i][2]));
		}
		return LayerDefinition.create(m, 64, 64);
	}

	private final Simple boxModel = new Simple(box(), true);
	private final Simple bananaModel = new Simple(banana(), false);
	private final Simple spikeModel = new Simple(spike(), false);

	public RaceObjRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
		this.shadowRadius = 0.35F;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(RaceObjEntity e, State s, float partialTick) {
		super.extractRenderState(e, s, partialTick);
		s.kind = e.kind();
		s.hidden = e.hidden();
		s.seed = e.getId();
		s.shadowRadius = s.hidden ? 0F : 0.35F;
	}

	@Override
	public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState cam) {
		if (s.hidden) return;
		float t = s.ageInTicks + s.seed * 7;
		pose.pushPose();
		switch (s.kind) {
			case RaceObjEntity.BOX -> {
				pose.translate(0F, 0.75F + Mth.sin(t * 0.12F) * 0.08F, 0F);
				pose.mulPose(Axis.YP.rotationDegrees(t * 4F));
				pose.mulPose(Axis.XP.rotationDegrees(25F));
				pose.mulPose(Axis.ZP.rotationDegrees(20F));
				int tint = 0xDD000000 | (Mth.hsvToRgb((t * 0.01F) % 1F, 0.55F, 1F) & 0xFFFFFF);
				out.submitModel(boxModel, s, pose, boxModel.renderType(TEX), s.lightCoords, OverlayTexture.NO_OVERLAY, tint, null, s.outlineColor, null);
			}
			case RaceObjEntity.BANANA -> {
				pose.translate(0F, 0.15F, 0F);
				pose.mulPose(Axis.YP.rotationDegrees(s.seed * 37F));
				pose.scale(1.4F, 1.4F, 1.4F);
				out.submitModel(bananaModel, s, pose, bananaModel.renderType(TEX), s.lightCoords, OverlayTexture.NO_OVERLAY, -1, null, s.outlineColor, null);
			}
			default -> {
				pose.translate(0F, 0.45F, 0F);
				pose.mulPose(Axis.YP.rotationDegrees(t * 18F));
				pose.mulPose(Axis.XP.rotationDegrees(t * 11F));
				out.submitModel(spikeModel, s, pose, spikeModel.renderType(TEX), s.lightCoords, OverlayTexture.NO_OVERLAY, -1, null, s.outlineColor, null);
			}
		}
		pose.popPose();
		super.submit(s, pose, out, cam);
	}
}
