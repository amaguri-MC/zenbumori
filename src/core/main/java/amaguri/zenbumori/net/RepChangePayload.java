package amaguri.zenbumori.net;

import amaguri.zenbumori.Zenbumori;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C: 操作する代表者が変わった。 */
public record RepChangePayload(int session, String rep) implements CustomPacketPayload {
	public static final Type<RepChangePayload> TYPE = new Type<>(Zenbumori.id("rep_change"));
	public static final StreamCodec<RegistryFriendlyByteBuf, RepChangePayload> CODEC = StreamCodec.composite(
		ByteBufCodecs.VAR_INT, RepChangePayload::session,
		ByteBufCodecs.STRING_UTF8, RepChangePayload::rep,
		RepChangePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
