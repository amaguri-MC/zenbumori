package amaguri.zenbumori.fps.client.mixin;

import amaguri.zenbumori.fps.client.FpsClientInit;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** FPS 章の三人称カメラを肩越し（少し右寄り）にする。プレイヤーが画面の左に寄り、中央の照準が見える。 */
@Mixin(Camera.class)
public abstract class FpsCameraMixin {
	@Shadow
	protected abstract void move(float forwards, float up, float left);

	@Inject(method = "alignWithEntity", at = @At("RETURN"))
	private void zenbumori$shoulder(float partialTicks, CallbackInfo ci) {
		if (FpsClientInit.shoulderActive()) this.move(0.0f, 0.0f, -(float) amaguri.zenbumori.fps.FpsMath.SHOULDER);
	}
}
