package amaguri.zenbumori.race.client;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/** カートに座ってハンドルを握る人（チビ用。プレイヤーのスキン 64×64）。 */
public class DriverModel extends Model<KartRenderState> {
	private final ModelPart head, rightArm, leftArm, rightLeg, leftLeg;

	public DriverModel() {
		super(LayerDefinition.create(HumanoidModel.createMesh(CubeDeformation.NONE, 0.0F), 64, 64).bakeRoot(),
			id -> RenderTypes.entityCutoutNoCull(id));
		head = root.getChild("head");
		rightArm = root.getChild("right_arm");
		leftArm = root.getChild("left_arm");
		rightLeg = root.getChild("right_leg");
		leftLeg = root.getChild("left_leg");
	}

	@Override
	public void setupAnim(KartRenderState s) {
		resetPose();
		// 脚は前へ投げ出す・腕はハンドルへ
		rightLeg.xRot = -1.45f;
		leftLeg.xRot = -1.45f;
		rightLeg.yRot = 0.12f;
		leftLeg.yRot = -0.12f;
		rightArm.xRot = -1.05f + s.steer * 0.25f;
		leftArm.xRot = -1.05f - s.steer * 0.25f;
		rightArm.yRot = -0.12f;
		leftArm.yRot = 0.12f;
		head.yRot = -s.steer * 0.3f;
		head.xRot = 0.1f;
		if (s.spin) {
			head.zRot = (float) Math.sin(s.ageInTicks * 0.9f) * 0.4f;
			rightArm.xRot = -2.8f;
			leftArm.xRot = -2.8f;
		}
	}
}
