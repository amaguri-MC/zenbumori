package amaguri.zenbumori.net;

import amaguri.zenbumori.Zenbumori;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C: 文字入力欄を開く。 */
public record PromptPayload(int id, String title, String hint, int maxLen) implements CustomPacketPayload {
	public static final Type<PromptPayload> TYPE = new Type<>(Zenbumori.id("prompt"));
	public static final StreamCodec<RegistryFriendlyByteBuf, PromptPayload> CODEC = StreamCodec.composite(
		ByteBufCodecs.VAR_INT, PromptPayload::id,
		ByteBufCodecs.STRING_UTF8, PromptPayload::title,
		ByteBufCodecs.STRING_UTF8, PromptPayload::hint,
		ByteBufCodecs.VAR_INT, PromptPayload::maxLen,
		PromptPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
