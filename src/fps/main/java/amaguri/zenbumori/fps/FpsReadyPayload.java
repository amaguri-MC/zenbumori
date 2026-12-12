package amaguri.zenbumori.fps;

import amaguri.zenbumori.Zenbumori;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S: 「遊び方」画面を読み終えた（キーで閉じた）。中身なし。 */
public record FpsReadyPayload() implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<FpsReadyPayload> TYPE = new CustomPacketPayload.Type<>(Zenbumori.id("fps_ready"));
	public static final StreamCodec<RegistryFriendlyByteBuf, FpsReadyPayload> CODEC = StreamCodec.unit(new FpsReadyPayload());

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
