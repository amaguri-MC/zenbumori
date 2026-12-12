package amaguri.zenbumori.race.client.mixin;

import amaguri.zenbumori.race.client.KartControl;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** カートが速いほど視野（FOV）を少し広げる。 */
@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {
	@Inject(method = "getFieldOfViewModifier(ZF)F", at = @At("RETURN"), cancellable = true)
	private void zenbumori$kartFov(boolean firstPerson, float effectScale, CallbackInfoReturnable<Float> cir) {
		if ((Object) this != Minecraft.getInstance().player || KartControl.myKart() == null) return;
		cir.setReturnValue(cir.getReturnValue() * KartControl.fovFactor());
	}
}
