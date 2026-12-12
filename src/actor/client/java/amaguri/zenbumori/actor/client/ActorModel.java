package amaguri.zenbumori.actor.client;

import amaguri.zenbumori.ActorEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/** HumanoidModel に、プレイヤースキンの外側レイヤー（上着・袖・ズボン）と座り・腕上げのポーズを足したもの。 */
public class ActorModel extends HumanoidModel<ActorRenderState> {
	private final ModelPart jacket;
	private final ModelPart leftSleeve;
	private final ModelPart rightSleeve;
	private final ModelPart leftPants;
	private final ModelPart rightPants;

	public ActorModel(ModelPart root) {
		super(root);
		this.jacket = opt(root, "jacket");
		this.leftSleeve = opt(root, "left_sleeve");
		this.rightSleeve = opt(root, "right_sleeve");
		this.leftPants = opt(root, "left_pants");
		this.rightPants = opt(root, "right_pants");
	}

	private static ModelPart opt(ModelPart root, String name) {
		return root.hasChild(name) ? root.getChild(name) : null;
	}

	@Override
	public void setupAnim(ActorRenderState state) {
		super.setupAnim(state);
		switch (state.actorPose) {
			case ActorEntity.POSE_SIT -> {
				// 腰かけ：脚を前へ、手は膝の上
				rightLeg.xRot = -1.5708F;
				leftLeg.xRot = -1.5708F;
				rightLeg.yRot = 0.12F;
				leftLeg.yRot = -0.12F;
				rightArm.xRot = -0.9F;
				leftArm.xRot = -0.9F;
				rightArm.zRot = 0.0F;
				leftArm.zRot = 0.0F;
			}
			case ActorEntity.POSE_ARMS_UP -> {
				// 両腕を前へ（ゆらゆら）
				float sway = Mth.sin(state.ageInTicks * 0.08F) * 0.06F;
				rightArm.xRot = -1.5708F + sway;
				leftArm.xRot = -1.5708F - sway;
				rightArm.yRot = -0.05F;
				leftArm.yRot = 0.05F;
				rightArm.zRot = 0.0F;
				leftArm.zRot = 0.0F;
			}
			case ActorEntity.POSE_LYING -> {
				// 仰向け：手足は自然に伸ばす
				rightArm.xRot = 0.0F;
				leftArm.xRot = 0.0F;
				rightArm.zRot = 0.05F;
				leftArm.zRot = -0.05F;
				rightLeg.xRot = 0.0F;
				leftLeg.xRot = 0.0F;
				head.xRot = 0.0F;
				head.yRot = 0.0F;
			}
			default -> {}
		}
		copy(jacket, body);
		copy(leftSleeve, leftArm);
		copy(rightSleeve, rightArm);
		copy(leftPants, leftLeg);
		copy(rightPants, rightLeg);
	}

	private static void copy(ModelPart to, ModelPart from) {
		if (to == null) return;
		to.x = from.x;
		to.y = from.y;
		to.z = from.z;
		to.xRot = from.xRot;
		to.yRot = from.yRot;
		to.zRot = from.zRot;
	}
}
