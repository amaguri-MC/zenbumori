package amaguri.zenbumori.chameleon.client.mixin;

import amaguri.zenbumori.chameleon.client.HowToScreen;
import amaguri.zenbumori.chameleon.client.PaintScreen;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** お絵描き画面の間は HUD・チャットを描かない（26.2 の Screen は HUD が上に透けるため。中核の HudMixin と同じ）。 */
@Mixin(Hud.class)
public abstract class ChameleonHudMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V", at = @At("HEAD"), cancellable = true)
	private void zenbumori$hideDuringPaint(GuiGraphicsExtractor g, DeltaTracker delta, CallbackInfo ci) {
		var sc = Minecraft.getInstance().gui.screen();
		if (sc instanceof PaintScreen || sc instanceof HowToScreen) ci.cancel();
	}
}
