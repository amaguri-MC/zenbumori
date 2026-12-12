package amaguri.zenbumori;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

/**
 * /zenbu start            … はじめる（だれでも。待機中だけ）
 * /zenbu status           … 今の章（だれでも）
 * /zenbu goto <章>        … 章へ飛ぶ（OP）
 * /zenbu skip             … 開いている画面ゲームを結果 skip で終わらせる（OP）
 * /zenbu rep <player>     … 代表者を決める（OP）
 * /zenbu build            … マップを建て直す（OP）
 * /zenbu reset            … 最初から（OP。マップは残す）
 */
public final class ZenbuCommand {
	private ZenbuCommand() {}

	static void init() {
		CommandRegistrationCallback.EVENT.register((d, ctx, sel) -> d.register(build()));
	}

	private static LiteralArgumentBuilder<CommandSourceStack> build() {
		return Commands.literal("zenbu")
			.then(Commands.literal("start").executes(c -> {
				MinecraftServer s = c.getSource().getServer();
				if (Director.chapter(s) != Chapter.IDLE) {
					c.getSource().sendFailure(Component.literal("もう始まっています（今: " + Director.chapter(s).jaName + "）"));
					return 0;
				}
				Intro.start(s);
				return 1;
			}))
			.then(Commands.literal("status").executes(c -> {
				MinecraftServer s = c.getSource().getServer();
				var rep = Director.rep(s);
				c.getSource().sendSuccess(() -> Component.literal("章: " + Director.chapter(s).jaName + " / 名前: " + Director.heroineName(s)
					+ " / 代表者: " + (rep == null ? "-" : rep.getName().getString())), false);
				return 1;
			}))
			.then(Commands.literal("goto").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.argument("chapter", StringArgumentType.word())
					.suggests((c, b) -> {
						for (Chapter ch : Chapter.values()) b.suggest(ch.name().toLowerCase());
						return b.buildFuture();
					})
					.executes(c -> {
						Chapter ch = Chapter.byName(StringArgumentType.getString(c, "chapter"));
						if (ch == null) {
							c.getSource().sendFailure(Component.literal("その章はありません"));
							return 0;
						}
						Director.goTo(c.getSource().getServer(), ch);
						return 1;
					})))
			.then(Commands.literal("skip").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> {
				boolean ok = ScreenGames.skip(c.getSource().getServer());
				if (!ok) c.getSource().sendFailure(Component.literal("開いている画面ゲームはありません"));
				return ok ? 1 : 0;
			}))
			.then(Commands.literal("rep").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.argument("player", EntityArgument.player()).executes(c -> {
					Director.setRep(c.getSource().getServer(), EntityArgument.getPlayer(c, "player"));
					return 1;
				})))
			.then(Commands.literal("build").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> {
				MinecraftServer s = c.getSource().getServer();
				Director.objective(s, "マップを建設中…");
				Stage.buildAll(s, () -> Director.objective(s, "建設完了！"));
				return 1;
			}))
			.then(Commands.literal("reset").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> {
				Director.resetAll(c.getSource().getServer());
				return 1;
			}));
	}
}
