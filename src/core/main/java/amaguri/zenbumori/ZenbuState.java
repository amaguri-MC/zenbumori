package amaguri.zenbumori;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** ワールドに1つの進行状態（保存される）。読み書きは Director 経由で。 */
public class ZenbuState extends SavedData {
	public static final Codec<ZenbuState> CODEC = RecordCodecBuilder.create(i -> i.group(
		Codec.STRING.optionalFieldOf("chapter", "IDLE").forGetter(s -> s.chapter),
		Codec.STRING.optionalFieldOf("name", "").forGetter(s -> s.heroineName),
		Codec.STRING.optionalFieldOf("rep", "").forGetter(s -> s.rep),
		Codec.BOOL.optionalFieldOf("built", false).forGetter(s -> s.built),
		Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("flags", Map.of()).forGetter(s -> s.flags),
		Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("texts", Map.of()).forGetter(s -> s.texts)
	).apply(i, ZenbuState::new));

	public static final SavedDataType<ZenbuState> TYPE = new SavedDataType<>(
		Zenbumori.id("state"), ZenbuState::new, CODEC, DataFixTypes.LEVEL);

	String chapter = "IDLE";
	String heroineName = "";
	String rep = "";
	boolean built = false;
	final Map<String, Integer> flags = new HashMap<>();
	final Map<String, String> texts = new HashMap<>();

	public ZenbuState() {}

	private ZenbuState(String chapter, String name, String rep, boolean built, Map<String, Integer> flags, Map<String, String> texts) {
		this.chapter = chapter;
		this.heroineName = name;
		this.rep = rep;
		this.built = built;
		this.flags.putAll(flags);
		this.texts.putAll(texts);
	}

	static ZenbuState get(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(TYPE);
	}
}
