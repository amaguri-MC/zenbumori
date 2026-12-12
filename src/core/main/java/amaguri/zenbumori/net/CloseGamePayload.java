package amaguri.zenbumori.net;

import amaguri.zenbumori.Zenbumori;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C: 画面ゲームを閉じる。 */
public record CloseGamePayload(int session) implements CustomPacketPayload {
	public static final Type<CloseGamePayload> TYPE = new Type<>(Zenbumori.id("close_game"));
	public static final StreamCodec<RegistryFriendlyByteBuf, CloseGamePayload> CODEC = StreamCodec.composite(
		ByteBufCodecs.VAR_INT, CloseGamePayload::session,
		CloseGamePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
