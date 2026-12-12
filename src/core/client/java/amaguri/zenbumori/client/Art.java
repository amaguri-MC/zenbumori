package amaguri.zenbumori.client;

import amaguri.zenbumori.Zenbumori;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * 画面用の画像。path は "novel/heroine_normal" のように拡張子なし。
 * 1) .minecraft/config/zenbumori/art/<path>.png があればそれ（外注イラストを入れるだけで差し替わる）
 * 2) 無ければ MOD 同梱の assets/zenbumori/textures/gui/<path>.png
 * 3) どちらも無ければ null（呼ぶ側は四角などで代わりを描く）
 */
public final class Art {
	public record Tex(Identifier id, int w, int h) {}

	private static final Map<String, Tex> CACHE = new HashMap<>();
	private static final Tex MISSING = new Tex(null, 0, 0);

	private Art() {}

	public static Tex get(String path) {
		Tex t = CACHE.get(path);
		if (t == null) {
			t = load(path);
			CACHE.put(path, t == null ? MISSING : t);
		}
		return t == MISSING ? null : t;
	}

	/** 差し替え用フォルダ（無ければ作る）。 */
	public static Path overrideDir() {
		return FabricLoader.getInstance().getConfigDir().resolve("zenbumori").resolve("art");
	}

	private static Tex load(String path) {
		Minecraft mc = Minecraft.getInstance();
		Path file = overrideDir().resolve(path + ".png");
		if (Files.isRegularFile(file)) {
			try (InputStream in = Files.newInputStream(file)) {
				NativeImage img = NativeImage.read(in);
				int w = img.getWidth(), h = img.getHeight();
				Identifier id = Zenbumori.id("dyn/" + path.toLowerCase().replaceAll("[^a-z0-9/._-]", "_"));
				DynamicTexture tex = new DynamicTexture(() -> "zenbumori art " + path, img);
				tex.upload();
				mc.getTextureManager().register(id, tex);
				Zenbumori.LOGGER.info("art override: {}", file);
				return new Tex(id, w, h);
			} catch (Exception e) {
				Zenbumori.LOGGER.warn("cannot load art override {}: {}", file, e.toString());
			}
		}
		Identifier id = Zenbumori.id("textures/gui/" + path + ".png");
		var res = mc.getResourceManager().getResource(id);
		if (res.isEmpty()) return null;
		try (InputStream in = res.get().open(); NativeImage img = NativeImage.read(in)) {
			return new Tex(id, img.getWidth(), img.getHeight());
		} catch (Exception e) {
			Zenbumori.LOGGER.warn("cannot read art {}: {}", id, e.toString());
			return null;
		}
	}

	/** 差し替えを読み直す（/zenbu の F3+T 相当。資源の再読み込み時に呼ぶ）。 */
	public static void clear() {
		CACHE.clear();
	}
}
