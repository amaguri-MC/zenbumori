package amaguri.zenbumori.actor.client;

import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;

/** 登場人物の描画状態（HumanoidRenderState 系。AvatarRenderState はプレイヤー描画器に回されるので使わない）。 */
public class ActorRenderState extends HumanoidRenderState {
	public Identifier texture;
	public int actorPose;
	public String speech = "";
}
