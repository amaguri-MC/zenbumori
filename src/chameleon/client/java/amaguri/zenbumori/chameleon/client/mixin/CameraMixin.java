package amaguri.zenbumori.chameleon.client.mixin;

import amaguri.zenbumori.chameleon.client.OrbitCam;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** お絵描きの間はカメラを自分のマネキンのまわりに置く（OrbitCam）。alignWithEntity は Camera 自身の private メソッド。 */
@Mixin(Camera.class)
public abstract class CameraMixin {
	@Shadow
	protected abstract void setRotation(float yaw, float pitch);

	@Shadow
	protected abstract void setPosition(Vec3 pos);

	@Inject(method = "alignWithEntity", at = @At("RETURN"))
	private void zenbumori$orbitMannequin(float partialTicks, CallbackInfo ci) {
		if (!OrbitCam.isActive()) return;
		this.setRotation(OrbitCam.yaw(), OrbitCam.pitch());
		this.setPosition(OrbitCam.position(partialTicks));
	}
}
