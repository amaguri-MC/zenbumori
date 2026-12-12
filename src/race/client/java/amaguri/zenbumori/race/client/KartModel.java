package amaguri.zenbumori.race.client;

import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/**
 * 3D のカート。正面は -Z、地面は y=24（px、1 ブロック=16）。部品と UV は agent/tasks/race/tools/kart_spec.py から生成。
 * テクスチャは UV 128×256 を 4 倍の細かさ（512×1024）で描いた textures/entity/race/kart_<色>.png。
 * 動き：車体の傾き（ドリフト）・前輪の切れ角・ハンドル・4 輪の回転は setupAnim で（提出後に描く時に呼ばれる）。
 */
public class KartModel extends Model<KartRenderState> {
	private final ModelPart body, frontL, frontR, steer;
	private final ModelPart[] wheels;

	public KartModel() {
		super(createLayer().bakeRoot(), id -> RenderTypes.entityCutout(id));
		body = root.getChild("body");
		steer = body.getChild("column").getChild("steer");
		frontL = root.getChild("front_l");
		frontR = root.getChild("front_r");
		wheels = new ModelPart[] {frontL.getChild("wheel_fl"), frontR.getChild("wheel_fr"), root.getChild("wheel_rl"), root.getChild("wheel_rr")};
	}

	public static LayerDefinition createLayer() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		// gen_kart.py で生成（kart_spec.py と同じ部品・UV）
		PartDefinition p_body = root.addOrReplaceChild("body", CubeListBuilder.create()
			.texOffs(0, 0).addBox(-8.000F, -3.000F, -13.000F, 16.000F, 2.000F, 27.000F)
			.texOffs(0, 30).addBox(-6.500F, -6.000F, -15.000F, 13.000F, 4.000F, 11.000F)
			.texOffs(49, 30).addBox(-4.500F, -5.500F, -19.000F, 9.000F, 3.000F, 4.000F)
			.texOffs(76, 30).addBox(-10.000F, -3.000F, -21.500F, 20.000F, 2.000F, 2.500F)
			.texOffs(0, 46).addBox(-4.500F, -5.000F, 1.000F, 9.000F, 2.000F, 8.000F)
			.texOffs(35, 46).addBox(-5.000F, -8.000F, 10.000F, 10.000F, 5.000F, 6.000F)
			.texOffs(68, 46).addBox(-4.000F, -9.500F, 11.000F, 8.000F, 1.500F, 4.000F)
			.texOffs(0, 58).addBox(9.000F, -2.600F, -6.000F, 4.500F, 1.000F, 13.000F)
			.texOffs(36, 58).addBox(-13.500F, -2.600F, -6.000F, 4.500F, 1.000F, 13.000F)
			.texOffs(72, 58).addBox(-5.500F, -2.600F, -19.000F, 2.000F, 1.100F, 5.000F)
			.texOffs(87, 58).addBox(3.500F, -2.600F, -19.000F, 2.000F, 1.100F, 5.000F)
			.texOffs(0, 73).addBox(6.500F, -6.500F, -2.000F, 4.000F, 4.500F, 11.000F)
			.texOffs(31, 73).addBox(-10.500F, -6.500F, -2.000F, 4.000F, 4.500F, 11.000F)
			.texOffs(62, 73).addBox(7.000F, -7.500F, -1.000F, 3.000F, 1.000F, 9.000F)
			.texOffs(87, 73).addBox(-10.000F, -7.500F, -1.000F, 3.000F, 1.000F, 9.000F)
			.texOffs(112, 73).addBox(7.000F, -5.500F, -5.000F, 3.000F, 3.500F, 3.000F)
			.texOffs(0, 90).addBox(-10.000F, -5.500F, -5.000F, 3.000F, 3.500F, 3.000F)
			.texOffs(13, 90).addBox(4.500F, -7.000F, 1.000F, 1.000F, 4.000F, 8.000F)
			.texOffs(32, 90).addBox(-5.500F, -7.000F, 1.000F, 1.000F, 4.000F, 8.000F)
			.texOffs(51, 90).addBox(3.500F, -14.000F, 15.000F, 1.000F, 6.000F, 2.000F)
			.texOffs(58, 90).addBox(-4.500F, -14.000F, 15.000F, 1.000F, 6.000F, 2.000F)
			.texOffs(65, 90).addBox(11.000F, -17.500F, 13.000F, 1.000F, 5.500F, 7.000F)
			.texOffs(82, 90).addBox(-12.000F, -17.500F, 13.000F, 1.000F, 5.500F, 7.000F)
			.texOffs(99, 90).addBox(4.000F, -3.000F, 17.000F, 8.000F, 2.000F, 3.000F)
			.texOffs(0, 104).addBox(-12.000F, -3.000F, 17.000F, 8.000F, 2.000F, 3.000F),
			PartPose.offsetAndRotation(0.000F, 24.000F, 0.000F, 0.00000F, 0.00000F, 0.00000F));
		PartDefinition p_cowl = p_body.addOrReplaceChild("cowl", CubeListBuilder.create()
			.texOffs(23, 104).addBox(-5.500F, -2.000F, -11.000F, 11.000F, 2.000F, 11.000F),
			PartPose.offsetAndRotation(0.000F, -6.000F, -3.000F, 0.17453F, 0.00000F, 0.00000F));
		PartDefinition p_seat_back = p_body.addOrReplaceChild("seat_back", CubeListBuilder.create()
			.texOffs(68, 104).addBox(-4.500F, -9.000F, 0.000F, 9.000F, 9.000F, 2.000F),
			PartPose.offsetAndRotation(0.000F, -5.000F, 9.000F, -0.26180F, 0.00000F, 0.00000F));
		PartDefinition p_wing = p_body.addOrReplaceChild("wing", CubeListBuilder.create()
			.texOffs(0, 118).addBox(-11.000F, -1.500F, -3.500F, 22.000F, 1.500F, 7.000F),
			PartPose.offsetAndRotation(0.000F, -14.000F, 16.500F, 0.13963F, 0.00000F, 0.00000F));
		PartDefinition p_exhaust_l = p_body.addOrReplaceChild("exhaust_l", CubeListBuilder.create()
			.texOffs(59, 118).addBox(-1.000F, -1.000F, 0.000F, 2.000F, 2.000F, 4.500F),
			PartPose.offsetAndRotation(3.000F, -7.000F, 16.000F, 0.34907F, 0.00000F, 0.00000F));
		PartDefinition p_exhaust_r = p_body.addOrReplaceChild("exhaust_r", CubeListBuilder.create()
			.texOffs(73, 118).addBox(-1.000F, -1.000F, 0.000F, 2.000F, 2.000F, 4.500F),
			PartPose.offsetAndRotation(-3.000F, -7.000F, 16.000F, 0.34907F, 0.00000F, 0.00000F));
		PartDefinition p_column = p_body.addOrReplaceChild("column", CubeListBuilder.create()
			.texOffs(87, 118).addBox(-0.600F, -0.600F, -5.000F, 1.200F, 1.200F, 5.000F),
			PartPose.offsetAndRotation(0.000F, -9.000F, -1.000F, 0.64577F, 0.00000F, 0.00000F));
		PartDefinition p_steer = p_column.addOrReplaceChild("steer", CubeListBuilder.create()
			.texOffs(101, 118).addBox(-4.500F, -3.500F, -0.500F, 9.000F, 1.000F, 1.000F)
			.texOffs(0, 128).addBox(-4.500F, 2.500F, -0.500F, 9.000F, 1.000F, 1.000F)
			.texOffs(21, 128).addBox(-5.000F, -2.500F, -0.600F, 1.500F, 5.000F, 1.200F)
			.texOffs(28, 128).addBox(3.500F, -2.500F, -0.600F, 1.500F, 5.000F, 1.200F)
			.texOffs(35, 128).addBox(-3.500F, -0.500F, -0.300F, 7.000F, 1.000F, 0.600F)
			.texOffs(52, 128).addBox(-1.200F, -1.200F, -0.800F, 2.400F, 2.400F, 1.400F),
			PartPose.offsetAndRotation(0.000F, 0.000F, 0.000F, 0.00000F, 0.00000F, 0.00000F));
		PartDefinition p_front_l = root.addOrReplaceChild("front_l", CubeListBuilder.create(),
			PartPose.offsetAndRotation(10.500F, 20.500F, -11.000F, 0.00000F, 0.00000F, 0.00000F));
		PartDefinition p_wheel_fl = p_front_l.addOrReplaceChild("wheel_fl", CubeListBuilder.create()
			.texOffs(61, 128).addBox(-2.000F, -3.500F, -1.470F, 4.000F, 7.000F, 2.940F)
			.texOffs(76, 128).addBox(-2.000F, -1.470F, -3.500F, 4.000F, 2.940F, 7.000F)
			.texOffs(99, 128).addBox(2.000F, -1.925F, -1.925F, 0.500F, 3.850F, 3.850F),
			PartPose.offsetAndRotation(0.000F, 0.000F, 0.000F, 0.00000F, 0.00000F, 0.00000F));
		PartDefinition p_wheel_fl_o = p_wheel_fl.addOrReplaceChild("wheel_fl_o", CubeListBuilder.create()
			.texOffs(109, 128).addBox(-1.980F, -3.500F, -1.470F, 3.960F, 7.000F, 2.940F)
			.texOffs(0, 139).addBox(-1.980F, -1.470F, -3.500F, 3.960F, 2.940F, 7.000F),
			PartPose.offsetAndRotation(0.000F, 0.000F, 0.000F, 0.78540F, 0.00000F, 0.00000F));
		PartDefinition p_wheel_rl = root.addOrReplaceChild("wheel_rl", CubeListBuilder.create()
			.texOffs(23, 139).addBox(-3.000F, -4.500F, -1.890F, 6.000F, 9.000F, 3.780F)
			.texOffs(44, 139).addBox(-3.000F, -1.890F, -4.500F, 6.000F, 3.780F, 9.000F)
			.texOffs(75, 139).addBox(3.000F, -2.475F, -2.475F, 0.500F, 4.950F, 4.950F),
			PartPose.offsetAndRotation(11.000F, 19.500F, 12.000F, 0.00000F, 0.00000F, 0.00000F));
		PartDefinition p_wheel_rl_o = p_wheel_rl.addOrReplaceChild("wheel_rl_o", CubeListBuilder.create()
			.texOffs(87, 139).addBox(-2.980F, -4.500F, -1.890F, 5.960F, 9.000F, 3.780F)
			.texOffs(0, 153).addBox(-2.980F, -1.890F, -4.500F, 5.960F, 3.780F, 9.000F),
			PartPose.offsetAndRotation(0.000F, 0.000F, 0.000F, 0.78540F, 0.00000F, 0.00000F));
		PartDefinition p_front_r = root.addOrReplaceChild("front_r", CubeListBuilder.create(),
			PartPose.offsetAndRotation(-10.500F, 20.500F, -11.000F, 0.00000F, 0.00000F, 0.00000F));
		PartDefinition p_wheel_fr = p_front_r.addOrReplaceChild("wheel_fr", CubeListBuilder.create()
			.texOffs(31, 153).addBox(-2.000F, -3.500F, -1.470F, 4.000F, 7.000F, 2.940F)
			.texOffs(46, 153).addBox(-2.000F, -1.470F, -3.500F, 4.000F, 2.940F, 7.000F)
			.texOffs(69, 153).addBox(-2.500F, -1.925F, -1.925F, 0.500F, 3.850F, 3.850F),
			PartPose.offsetAndRotation(0.000F, 0.000F, 0.000F, 0.00000F, 0.00000F, 0.00000F));
		PartDefinition p_wheel_fr_o = p_wheel_fr.addOrReplaceChild("wheel_fr_o", CubeListBuilder.create()
			.texOffs(79, 153).addBox(-1.980F, -3.500F, -1.470F, 3.960F, 7.000F, 2.940F)
			.texOffs(94, 153).addBox(-1.980F, -1.470F, -3.500F, 3.960F, 2.940F, 7.000F),
			PartPose.offsetAndRotation(0.000F, 0.000F, 0.000F, 0.78540F, 0.00000F, 0.00000F));
		PartDefinition p_wheel_rr = root.addOrReplaceChild("wheel_rr", CubeListBuilder.create()
			.texOffs(0, 167).addBox(-3.000F, -4.500F, -1.890F, 6.000F, 9.000F, 3.780F)
			.texOffs(21, 167).addBox(-3.000F, -1.890F, -4.500F, 6.000F, 3.780F, 9.000F)
			.texOffs(52, 167).addBox(-3.500F, -2.475F, -2.475F, 0.500F, 4.950F, 4.950F),
			PartPose.offsetAndRotation(-11.000F, 19.500F, 12.000F, 0.00000F, 0.00000F, 0.00000F));
		PartDefinition p_wheel_rr_o = p_wheel_rr.addOrReplaceChild("wheel_rr_o", CubeListBuilder.create()
			.texOffs(64, 167).addBox(-2.980F, -4.500F, -1.890F, 5.960F, 9.000F, 3.780F)
			.texOffs(85, 167).addBox(-2.980F, -1.890F, -4.500F, 5.960F, 3.780F, 9.000F),
			PartPose.offsetAndRotation(0.000F, 0.000F, 0.000F, 0.78540F, 0.00000F, 0.00000F));
		return LayerDefinition.create(mesh, 128, 256);
	}

	@Override
	public void setupAnim(KartRenderState s) {
		resetPose();
		body.zRot += (float) Math.toRadians(s.tilt);
		body.xRot += s.boost ? -0.04f : 0f;
		frontL.yRot += s.steer * 0.55f;
		frontR.yRot += s.steer * 0.55f;
		steer.zRot -= s.steer * 1.2f;
		for (ModelPart w : wheels) w.xRot -= s.wheelSpin;
	}
}
