package amaguri.zenbumori.race;

import amaguri.zenbumori.Zenbumori;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** クライアント → サーバー：action 0 = アイテムを使う、1 = 見た目の状態（value = KartEntity.packVisual）、2 = 遊び方を閉じた。 */
public record RaceCtlPayload(int action, int value) implements CustomPacketPayload {
	public static final int USE = 0, VISUAL = 1, READY = 2;
	public static final Type<RaceCtlPayload> TYPE = new Type<>(Zenbumori.id("race_ctl"));
	public static final StreamCodec<RegistryFriendlyByteBuf, RaceCtlPayload> CODEC = StreamCodec.composite(
		ByteBufCodecs.VAR_INT, RaceCtlPayload::action,
		ByteBufCodecs.VAR_INT, RaceCtlPayload::value,
		RaceCtlPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
