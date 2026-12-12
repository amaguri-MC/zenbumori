package amaguri.zenbumori.race.client.mixin;

import amaguri.zenbumori.race.client.KartControl;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** カートに乗っている間はマウスで向きを変えない（カメラはカートが決める）。 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	@Inject(method = "turnPlayer(D)V", at = @At("HEAD"), cancellable = true)
	private void zenbumori$noTurnInKart(double delta, CallbackInfo ci) {
		if (KartControl.cameraActive()) ci.cancel();
	}
}
