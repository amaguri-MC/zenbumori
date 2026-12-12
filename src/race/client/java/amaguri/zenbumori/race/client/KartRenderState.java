package amaguri.zenbumori.race.client;

import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.resources.Identifier;

/** カートの描画用の値（extractRenderState で詰める）。 */
public class KartRenderState extends EntityRenderState {
	public int color;
	public float yaw;
	public float wheelSpin;
	public float tilt;
	public float steer;
	public boolean small;
	/** 自前で描く運転手（チビ）のスキン。null なら描かない。 */
	public Identifier driverSkin;
	public boolean boost;
	public boolean spin;
}
