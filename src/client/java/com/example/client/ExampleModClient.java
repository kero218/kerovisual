package com.example.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public class ExampleModClient implements ClientModInitializer {
	static boolean fps = true;
	static boolean coords = true;

	@Override
	public void onInitializeClient() {
		KeyMapping key = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"KeroVisual Menu", InputConstants.Type.KEYSYM,
				InputConstants.KEY_RSHIFT, KeyMapping.Category.MISC));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (key.consumeClick()) {
				client.gui.setScreen(new Menu());
			}
		});

		HudElementRegistry.addLast(
				Identifier.fromNamespaceAndPath("modid", "hud"),
				(g, delta) -> {
					Minecraft mc = Minecraft.getInstance();
					if (mc.player == null) return;
					if (fps) g.text(mc.font, "FPS: " + mc.getFps(), 5, 5, 0xFF28DCA0);
					if (coords) g.text(mc.font,
							"XYZ: " + mc.player.getBlockX() + " "
									+ mc.player.getBlockY() + " "
									+ mc.player.getBlockZ(),
							5, 17, 0xFFFFFFFF);
				});
	}

	static class Menu extends Screen {
		Menu() {
			super(Component.literal("KeroVisual"));
		}

		@Override
		protected void init() {
			addRenderableWidget(Button.builder(label("FPS", fps), b -> {
				fps = !fps;
				b.setMessage(label("FPS", fps));
			}).bounds(width / 2 - 75, height / 2 - 24, 150, 20).build());

			addRenderableWidget(Button.builder(label("Координаты", coords), b -> {
				coords = !coords;
				b.setMessage(label("Координаты", coords));
			}).bounds(width / 2 - 75, height / 2 + 4, 150, 20).build());
		}

		private static Component label(String name, boolean on) {
			return Component.literal(name + (on ? ": вкл" : ": выкл"));
		}

		@Override
		public boolean isPauseScreen() {
			return false;
		}
	}
}
