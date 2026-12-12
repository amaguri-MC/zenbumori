package amaguri.zenbumori.net;

import amaguri.zenbumori.Zenbumori;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C: 大きな文字。color は 0xRRGGBB。 */
public record TelopPayload(String main, String sub, int color, int ticks) implements CustomPacketPayload {
	public static final Type<TelopPayload> TYPE = new Type<>(Zenbumori.id("telop"));
	public static final StreamCodec<RegistryFriendlyByteBuf, TelopPayload> CODEC = StreamCodec.composite(
		ByteBufCodecs.STRING_UTF8, TelopPayload::main,
		ByteBufCodecs.STRING_UTF8, TelopPayload::sub,
		ByteBufCodecs.VAR_INT, TelopPayload::color,
		ByteBufCodecs.VAR_INT, TelopPayload::ticks,
		TelopPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
