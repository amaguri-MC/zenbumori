package amaguri.zenbumori.fps;

import amaguri.zenbumori.Zenbumori;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S: スペシャル（ラブボム）を使う。中身なし。 */
public record FpsSpecialPayload() implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<FpsSpecialPayload> TYPE = new CustomPacketPayload.Type<>(Zenbumori.id("fps_special"));
	public static final StreamCodec<RegistryFriendlyByteBuf, FpsSpecialPayload> CODEC = StreamCodec.unit(new FpsSpecialPayload());

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
