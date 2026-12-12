package amaguri.zenbumori.net;

import amaguri.zenbumori.Zenbumori;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S: 代表者が GameSim.result() を送る。 */
public record GameResultPayload(int session, String result) implements CustomPacketPayload {
	public static final Type<GameResultPayload> TYPE = new Type<>(Zenbumori.id("game_result"));
	public static final StreamCodec<RegistryFriendlyByteBuf, GameResultPayload> CODEC = StreamCodec.composite(
		ByteBufCodecs.VAR_INT, GameResultPayload::session,
		ByteBufCodecs.STRING_UTF8, GameResultPayload::result,
		GameResultPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
