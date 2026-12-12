package amaguri.zenbumori.net;

import amaguri.zenbumori.Zenbumori;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C: 画面ゲームを開く。history はそれまでの入力（途中参加の追いつき用）。 */
public record OpenGamePayload(int session, String gameId, long seed, String args, String rep, boolean solo, byte[] history) implements CustomPacketPayload {
	public static final Type<OpenGamePayload> TYPE = new Type<>(Zenbumori.id("open_game"));
	public static final StreamCodec<RegistryFriendlyByteBuf, OpenGamePayload> CODEC = StreamCodec.composite(
		ByteBufCodecs.VAR_INT, OpenGamePayload::session,
		ByteBufCodecs.STRING_UTF8, OpenGamePayload::gameId,
		ByteBufCodecs.LONG, OpenGamePayload::seed,
		ByteBufCodecs.STRING_UTF8, OpenGamePayload::args,
		ByteBufCodecs.STRING_UTF8, OpenGamePayload::rep,
		ByteBufCodecs.BOOL, OpenGamePayload::solo,
		ByteBufCodecs.BYTE_ARRAY, OpenGamePayload::history,
		OpenGamePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
