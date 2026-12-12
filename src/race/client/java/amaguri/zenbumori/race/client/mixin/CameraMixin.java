package amaguri.zenbumori.race.client.mixin;

import amaguri.zenbumori.race.client.KartControl;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** カートに乗っている間：カメラをカートの後ろ上から滑らかに追わせる（マウスの向きに関係なく）。 */
@Mixin(Camera.class)
public abstract class CameraMixin {
	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Shadow
	protected abstract void setPosition(Vec3 pos);

	@Inject(method = "update(Lnet/minecraft/client/DeltaTracker;)V", at = @At("TAIL"))
	private void zenbumori$raceCamera(DeltaTracker delta, CallbackInfo ci) {
		if (!KartControl.cameraActive()) return;
		double[] c = KartControl.camera(((Camera) (Object) this).getCameraEntityPartialTicks(delta));
		if (c == null) return;
		setRotation((float) c[3], (float) c[4]);
		setPosition(new Vec3(c[0], c[1], c[2]));
	}
}
