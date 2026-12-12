package amaguri.zenbumori.net;

import amaguri.zenbumori.Zenbumori;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S: 入力した文字。 */
public record PromptResultPayload(int id, String text) implements CustomPacketPayload {
	public static final Type<PromptResultPayload> TYPE = new Type<>(Zenbumori.id("prompt_result"));
	public static final StreamCodec<RegistryFriendlyByteBuf, PromptResultPayload> CODEC = StreamCodec.composite(
		ByteBufCodecs.VAR_INT, PromptResultPayload::id,
		ByteBufCodecs.STRING_UTF8, PromptResultPayload::text,
		PromptResultPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
