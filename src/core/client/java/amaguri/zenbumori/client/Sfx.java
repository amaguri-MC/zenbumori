package amaguri.zenbumori.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/** 画面ゲーム用の効果音（UI 音として鳴らす。BGM はバニラの音だけ）。 */
public final class Sfx {
	private Sfx() {}

	public static void play(SoundEvent ev, float pitch) {
		if (ev != null) Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(ev, pitch));
	}

	public static void play(Holder<SoundEvent> ev, float pitch) {
		if (ev != null) Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(ev, pitch));
	}

	public static void play(SoundEvent ev, float pitch, float volume) {
		if (ev != null) Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(ev, pitch, volume));
	}

	/** id で（例 "minecraft:block.note_block.pling"）。 */
	public static void play(String id, float pitch) {
		SoundEvent ev = BuiltInRegistries.SOUND_EVENT.getValue(Identifier.parse(id));
		play(ev, pitch);
	}
}
