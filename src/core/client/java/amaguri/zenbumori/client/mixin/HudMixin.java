package amaguri.zenbumori.client.mixin;

import amaguri.zenbumori.client.GameScreen;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 画面ゲーム中は HUD・チャットを描かない（26.2 の Screen は HUD が透けて上に出るため）。 */
@Mixin(Hud.class)
public abstract class HudMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V", at = @At("HEAD"), cancellable = true)
	private void zenbumori$hideDuringGame(GuiGraphicsExtractor g, DeltaTracker delta, CallbackInfo ci) {
		if (Minecraft.getInstance().gui.screen() instanceof GameScreen) ci.cancel();
	}
}
